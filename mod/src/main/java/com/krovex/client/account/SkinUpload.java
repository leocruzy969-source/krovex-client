package com.krovex.client.account;

import com.krovex.theme.json.Json;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Minecraft's own skin service: puts a skin or one of the account's capes on, and looks up the skin another player wears
 * (their name goes to Mojang, no login needed). The account's Minecraft login goes only to api.minecraftservices.com.
 * Everything here blocks: one call at a time, off the render thread.
 */
public final class SkinUpload {
    private SkinUpload() {}

    private static final String PROFILE = "https://api.minecraftservices.com/minecraft/profile";
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{1,16}"), HEX32 = Pattern.compile("[0-9a-f]{32}");
    private static final Pattern TEXTURE = Pattern.compile("https?://textures\\.minecraft\\.net/texture/[A-Za-z0-9]+");
    private static final String TOO_OFTEN = "Minecraft says: too many changes. Wait a minute and try again.";

    private static HttpClient http;

    private static synchronized HttpClient http() {
        if (http == null) http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
        return http;
    }

    /** A reason the player can read. */
    public static final class Problem extends Exception {
        Problem(String message) { super(message); }
    }

    public record Cape(String id, String name, String url, boolean active) {}
    /** What the account wears; {@code skinUrl} null = no skin of its own. */
    public record Profile(String skinUrl, boolean slim, List<Cape> capes) {}
    public record Found(String name, BufferedImage picture, boolean slim) {}

    // ------------------------------------------------------------------ the account

    public static Profile profile(String login) throws Problem { return read(send(signed(PROFILE, login).GET().build())); }

    public static Profile wear(String login, BufferedImage skin, boolean slim) throws Problem {
        ByteArrayOutputStream png = new ByteArrayOutputStream(), body = new ByteArrayOutputStream();
        try { ImageIO.write(skin, "png", png); } catch (IOException e) { throw new Problem("This skin could not be read."); }
        String edge = "krovex" + Long.toHexString(System.nanoTime());
        body.writeBytes(("--" + edge + "\r\nContent-Disposition: form-data; name=\"variant\"\r\n\r\n" + (slim ? "slim" : "classic")
                + "\r\n--" + edge + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"skin.png\"\r\nContent-Type: image/png\r\n\r\n")
                .getBytes(StandardCharsets.UTF_8));
        body.writeBytes(png.toByteArray());
        body.writeBytes(("\r\n--" + edge + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return read(send(signed(PROFILE + "/skins", login).header("Content-Type", "multipart/form-data; boundary=" + edge)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())).build()));
    }

    /** Shows one of the account's own Minecraft capes, or none ({@code id} null). */
    public static Profile cape(String login, String id) throws Problem {
        HttpRequest.Builder b = signed(PROFILE + "/capes/active", login);
        if (id == null) b.DELETE();
        else b.header("Content-Type", "application/json").PUT(HttpRequest.BodyPublishers.ofString("{\"capeId\":" + Json.write(id, false) + "}"));
        return read(send(b.build()));
    }

    private static HttpRequest.Builder signed(String url, String login) {
        return HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20)).header("Authorization", "Bearer " + login);
    }

    private static Profile read(Answer r) throws Problem {
        switch (r.status) {
            case 200 -> { }
            case 401, 403 -> throw new Problem("Your sign-in ran out. Sign in to this account again.");
            case 404 -> throw new Problem("This account has no Minecraft Java profile.");
            case 429 -> throw new Problem(TOO_OFTEN);
            case 400 -> throw new Problem("Minecraft did not accept this skin.");
            default -> throw new Problem("Minecraft's skin service has a problem right now (" + r.status + "). Try again later.");
        }
        try {
            Map<String, Object> m = r.json();
            String skin = null;
            boolean slim = false;
            List<Cape> capes = new ArrayList<>();
            if (m.get("skins") instanceof List<?> l) for (Object o : l)
                if (o instanceof Map<?, ?> s && "ACTIVE".equals(s.get("state")) && s.get("url") instanceof String url) {
                    skin = url;
                    slim = "SLIM".equalsIgnoreCase(String.valueOf(s.get("variant")));
                }
            if (m.get("capes") instanceof List<?> l) for (Object o : l)
                if (o instanceof Map<?, ?> c && c.get("id") instanceof String id && c.get("url") instanceof String url)
                    capes.add(new Cape(id, c.get("alias") instanceof String a ? a : "Cape", url, "ACTIVE".equals(c.get("state"))));
            return new Profile(skin, slim, capes);
        } catch (RuntimeException e) {
            throw new Problem("Minecraft's answer could not be read.");
        }
    }

    // ------------------------------------------------------------------ other players

    /** A skin or cape from Minecraft's texture server; null when it can't be read. */
    public static BufferedImage texture(String url) {
        if (url == null || !TEXTURE.matcher(url).matches()) return null;
        try {
            Answer r = get(url.replaceFirst("^http:", "https:"));
            return r.status == 200 ? SkinShelf.picture(r.body) : null;
        } catch (Problem e) {
            return null;
        }
    }

    /** The skin a player wears now. */
    public static Found byName(String name) throws Problem {
        if (!NAME.matcher(name).matches()) throw new Problem("That is not a Minecraft name.");
        Answer who = get("https://api.mojang.com/users/profiles/minecraft/" + name);
        if (who.status == 404 || who.status == 204) throw new Problem("There is no player called " + name + ".");
        if (who.status == 429) throw new Problem("Too many look-ups. Wait a minute and try again.");
        if (who.status != 200) throw new Problem("Could not look up " + name + " right now. Try again in a minute.");
        try {
            Map<String, Object> m = who.json();
            String id = String.valueOf(m.get("id")), real = m.get("name") instanceof String n && NAME.matcher(n).matches() ? n : name;
            if (!HEX32.matcher(id).matches()) throw new Problem("Could not look up " + name + ".");
            Answer r = get("https://sessionserver.mojang.com/session/minecraft/profile/" + id);
            if (r.status != 200) throw new Problem("Could not load " + real + "'s skin right now. Try again in a minute.");
            if (r.json().get("properties") instanceof List<?> l) for (Object o : l) {
                if (!(o instanceof Map<?, ?> p) || !"textures".equals(p.get("name")) || !(p.get("value") instanceof String value)) continue;
                Map<String, Object> t = Json.parseObject(new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8));
                if (!(t.get("textures") instanceof Map<?, ?> all) || !(all.get("SKIN") instanceof Map<?, ?> skin) || !(skin.get("url") instanceof String url)) continue;
                BufferedImage picture = texture(url);
                if (!SkinShelf.valid(picture)) throw new Problem("Could not load " + real + "'s skin right now. Try again in a minute.");
                return new Found(real, picture, skin.get("metadata") instanceof Map<?, ?> meta && "slim".equals(meta.get("model")));
            }
            throw new Problem(real + " has no skin of their own.");
        } catch (RuntimeException e) {
            throw new Problem("Could not read " + name + "'s skin.");
        }
    }

    // ------------------------------------------------------------------ sending

    private record Answer(int status, byte[] body) {
        Map<String, Object> json() { return Json.parseObject(new String(body, StandardCharsets.UTF_8)); }
    }

    private static Answer get(String url) throws Problem { return send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10)).GET().build()); }

    private static Answer send(HttpRequest request) throws Problem {
        try {
            HttpResponse<InputStream> r = http().send(request, HttpResponse.BodyHandlers.ofInputStream());
            byte[] body;
            try (InputStream in = r.body()) { body = in.readNBytes(SkinShelf.MOST + 1); }
            if (body.length > SkinShelf.MOST) throw new Problem("That answer was too big.");
            return new Answer(r.statusCode(), body);
        } catch (IOException e) {
            throw new Problem("No connection to Minecraft. Check your internet.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new Problem("Stopped.");
        }
    }
}
