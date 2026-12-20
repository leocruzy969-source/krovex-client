package com.krovex.client.account;

import com.krovex.theme.json.Json;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Microsoft sign-in for Minecraft, the same way the launcher does it (its MicrosoftAuthFlow): the player signs in on
 * Microsoft's own page in the browser (Krovex never sees the password), the answer comes back to {@link RedirectServer}
 * (PKCE and a random state make sure it belongs to this sign-in), then Microsoft, Xbox Live, Minecraft. Logins only
 * go to these addresses and are never logged. All calls block.
 */
public final class MicrosoftSignIn {
    private static final String AUTHORIZE = "https://login.microsoftonline.com/consumers/oauth2/v2.0/authorize";
    private static final String TOKEN = "https://login.microsoftonline.com/consumers/oauth2/v2.0/token";
    private static final String XBOX = "https://user.auth.xboxlive.com/user/authenticate";
    private static final String XSTS = "https://xsts.auth.xboxlive.com/xsts/authorize";
    private static final String MC_LOGIN = "https://api.minecraftservices.com/authentication/login_with_xbox";
    private static final String MC_PROFILE = "https://api.minecraftservices.com/minecraft/profile";
    private static final String SCOPE = "XboxLive.signin offline_access";
    private static final Duration WAIT = Duration.ofSeconds(30);
    private static final String ODD = "The sign-in sent something unexpected. Try again.";

    /** A finished sign-in: the account, its Minecraft login and (when Microsoft sent one) the new refresh token. */
    public record Result(Account account, String login, long expiresAt, String refreshToken) {
        @Override public String toString() { return "Result[" + account.name() + "]"; }       // never the logins
    }

    record Reply(int status, String body) {}

    /** Sends one request (the tests put a fake one here). */
    interface Web { Reply send(HttpRequest request) throws IOException, InterruptedException; }

    private static Web net() {
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        return request -> {
            HttpResponse<String> r = http.send(request, HttpResponse.BodyHandlers.ofString());
            return new Reply(r.statusCode(), r.body());
        };
    }

    private final String clientId;
    private final Web web;
    private volatile RedirectServer waiting;
    private volatile boolean cancelled;

    /** {@code web} null = the real internet. */
    MicrosoftSignIn(String clientId, Web web) {
        this.clientId = clientId;
        this.web = web != null ? web : net();
    }

    /** The app id Krovex is registered with at Microsoft (public, the same file as in the launcher), "" when missing. */
    static String bundledClientId() {
        try (var in = MicrosoftSignIn.class.getResourceAsStream("/krovex-release/microsoft-client-id.txt")) {
            String id = in == null ? "" : new String(in.readNBytes(128), StandardCharsets.UTF_8).strip();
            return id.matches("(?i)[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}") && !id.startsWith("00000000-0000") ? id : "";
        } catch (IOException e) {
            return "";
        }
    }

    // ------------------------------------------------------------------ sign in, refresh

    /** Opens Microsoft's page with {@code browser} and waits for the player; {@code answered} runs when the browser is done. */
    Result signIn(Consumer<String> browser, Runnable answered, long timeout, TimeUnit unit) throws AccountException {
        String verifier = random(64), state = random(24);
        try (RedirectServer server = new RedirectServer(state)) {
            waiting = server;
            if (cancelled) throw new AccountException("Sign-in cancelled.");
            browser.accept(AUTHORIZE + "?client_id=" + enc(clientId) + "&response_type=code&response_mode=query&prompt=select_account"
                    + "&redirect_uri=" + enc(server.uri()) + "&scope=" + enc(SCOPE) + "&state=" + enc(state)
                    + "&code_challenge=" + enc(challenge(verifier)) + "&code_challenge_method=S256");
            Map<String, String> answer = server.await(timeout, unit);
            if (answer.containsKey("error")) {
                if ("access_denied".equals(answer.get("error"))) throw new AccountException("Sign-in was cancelled in the browser.");
                throw new AccountException("Microsoft said no: " + firstLine(answer.getOrDefault("error_description", answer.get("error"))));
            }
            String code = answer.get("code");
            if (code == null || code.isBlank()) throw new AccountException("Microsoft did not finish the sign-in. Try again.");
            answered.run();
            Reply r = token("authorization_code", "code", code, "redirect_uri", server.uri(), "code_verifier", verifier);
            if (r.status() / 100 != 2) throw new AccountException("Microsoft could not finish the sign-in (error " + r.status() + "). Try again.");
            return minecraft(r);
        } catch (IOException e) {
            throw offline();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AccountException("Sign-in cancelled.");
        } catch (RuntimeException e) {
            throw new AccountException(ODD);
        } finally {
            waiting = null;
        }
    }

    void cancel() {
        cancelled = true;
        RedirectServer s = waiting;
        if (s != null) s.cancel();
    }

    boolean cancelled() { return cancelled; }

    /** A fresh Minecraft login from a stored Microsoft sign-in; {@code signInAgain} is set when that one is no longer good. */
    Result refresh(String refreshToken, String name) throws AccountException {
        try {
            Reply r = token("refresh_token", "refresh_token", refreshToken);
            if (r.status() == 400 || r.status() == 401) throw new AccountException("Sign in to " + name + " again.", true);
            if (r.status() / 100 != 2) throw new AccountException("Microsoft is not answering right now (error " + r.status() + "). Try again.");
            return minecraft(r);
        } catch (IOException e) {
            throw offline();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AccountException("Cancelled.");
        } catch (RuntimeException e) {
            throw new AccountException(ODD);
        }
    }

    private static AccountException offline() {
        return new AccountException("Could not reach the sign-in servers. Check your internet and try again.");
    }

    // ------------------------------------------------------------------ Microsoft, Xbox Live, Minecraft

    private Result minecraft(Reply microsoft) throws AccountException, IOException, InterruptedException {
        Map<String, Object> ms = Json.parseObject(microsoft.body());
        Map<String, Object> xbox = json(XBOX, Map.of("Properties", Map.of("AuthMethod", "RPS", "SiteName", "user.auth.xboxlive.com",
                "RpsTicket", "d=" + need(ms, "access_token")), "RelyingParty", "http://auth.xboxlive.com", "TokenType", "JWT"), "Xbox Live");
        Map<String, Object> xsts = json(XSTS, Map.of("Properties", Map.of("SandboxId", "RETAIL", "UserTokens", List.of(need(xbox, "Token"))),
                "RelyingParty", "rp://api.minecraftservices.com/", "TokenType", "JWT"), "Xbox Live");
        Map<String, Object> mc = json(MC_LOGIN, Map.of("identityToken", "XBL3.0 x=" + userHash(xbox) + ";" + need(xsts, "Token")), "Minecraft");
        String login = need(mc, "access_token");
        long seconds = mc.get("expires_in") instanceof Number n ? n.longValue() : 86400;
        Reply p = web.send(HttpRequest.newBuilder(URI.create(MC_PROFILE)).timeout(WAIT).header("Authorization", "Bearer " + login).GET().build());
        if (p.status() == 404) throw new AccountException("This Microsoft account does not own Minecraft: Java Edition.");
        if (p.status() / 100 != 2) throw new AccountException("Minecraft did not send the profile (error " + p.status() + "). Try again.");
        Map<String, Object> profile = Json.parseObject(p.body());
        String uuid = need(profile, "id");
        return new Result(new Account(uuid, need(profile, "name"), uuid, skin(profile), false), login,
                System.currentTimeMillis() + seconds * 1000, ms.get("refresh_token") instanceof String s && !s.isBlank() ? s : null);
    }

    private Map<String, Object> json(String url, Map<String, Object> body, String who) throws AccountException, IOException, InterruptedException {
        Reply r = web.send(HttpRequest.newBuilder(URI.create(url)).timeout(WAIT).header("Content-Type", "application/json")
                .header("Accept", "application/json").POST(HttpRequest.BodyPublishers.ofString(Json.write(body, false))).build());
        if (r.status() / 100 == 2) return Json.parseObject(r.body());
        String b = r.body() == null ? "" : r.body();
        if (b.contains("2148916233")) throw new AccountException("This Microsoft account has no Xbox profile yet. Make one at xbox.com, then try again.");
        if (b.contains("2148916238")) throw new AccountException("This is a child account: an adult has to add it to a Microsoft family first.");
        if (b.contains("2148916235")) throw new AccountException("Xbox Live is not available in this account's country.");
        if (r.status() == 429) throw new AccountException("Too many sign-ins just now. Wait a minute and try again.");
        throw new AccountException(who + " did not accept the sign-in (error " + r.status() + "). Try again.");
    }

    /** Microsoft's token address; {@code extra} = name, value, name, value... */
    private Reply token(String grant, String... extra) throws IOException, InterruptedException {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("client_id", clientId);
        form.put("grant_type", grant);
        form.put("scope", SCOPE);
        for (int i = 0; i < extra.length; i += 2) form.put(extra[i], extra[i + 1]);
        StringBuilder b = new StringBuilder();
        form.forEach((k, v) -> b.append(b.isEmpty() ? "" : "&").append(enc(k)).append('=').append(enc(v)));
        return web.send(HttpRequest.newBuilder(URI.create(TOKEN)).timeout(WAIT).header("Content-Type", "application/x-www-form-urlencoded")
                .header("Accept", "application/json").POST(HttpRequest.BodyPublishers.ofString(b.toString())).build());
    }

    private static String need(Map<String, Object> m, String key) throws AccountException {
        if (m.get(key) instanceof String s && !s.isBlank()) return s;
        throw new AccountException(ODD);
    }

    private static String userHash(Map<String, Object> xbox) throws AccountException {
        if (xbox.get("DisplayClaims") instanceof Map<?, ?> d && d.get("xui") instanceof List<?> l && !l.isEmpty()
                && l.get(0) instanceof Map<?, ?> x && x.get("uhs") instanceof String s) return s;
        throw new AccountException(ODD);
    }

    private static String skin(Map<String, Object> profile) {
        return profile.get("skins") instanceof List<?> l && !l.isEmpty() && l.get(0) instanceof Map<?, ?> s && s.get("url") instanceof String u ? u : null;
    }

    // ------------------------------------------------------------------ small things

    private static String random(int bytes) {
        byte[] b = new byte[bytes];
        new SecureRandom().nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    static String challenge(String verifier) {
        try {
            return Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String firstLine(String s) {
        s = s.split("[\\r\\n]", 2)[0];
        return s.length() > 160 ? s.substring(0, 160) : s;
    }

    private static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }
}
