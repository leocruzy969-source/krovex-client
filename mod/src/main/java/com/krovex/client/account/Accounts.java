package com.krovex.client.account;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * The accounts this game can play with: the Krovex launcher's list ({@link AccountFiles}) and the sign-ins made in game,
 * which land in that same list. Other launchers' account files are never read. Minecraft logins stay in memory, the
 * player's Microsoft sign-ins only in the encrypted files. Calls marked "Blocks" belong off the render thread.
 */
public final class Accounts {
    public enum Step { IDLE, BROWSER, WAITING, FINISHING, DONE, FAILED }

    /** The sign-in that is running, or how the last one ended. {@code url}: the sign-in page, while waiting for it. */
    public record Status(Step step, String text, String url) {
        public boolean running() { return step == Step.BROWSER || step == Step.WAITING || step == Step.FINISHING; }
    }

    private record Login(String token, long expiresAt) {}

    private static final Status IDLE = new Status(Step.IDLE, "", null);
    private static final String UNAVAILABLE = "Microsoft sign-in is unavailable in this build.";

    private final AccountFiles files;
    private final String clientId;
    private final MicrosoftSignIn.Web web;
    private final Map<String, Login> logins = new ConcurrentHashMap<>();
    /** Stored sign-ins Microsoft did not take any more, by {@link AccountFiles#signInTime}: a newer one counts again. */
    private final Map<String, Long> refused = new ConcurrentHashMap<>();
    private volatile Status status = IDLE;
    private MicrosoftSignIn running;

    public Accounts(Path home) { this(home, MicrosoftSignIn.bundledClientId(), null); }

    Accounts(Path home, String clientId, MicrosoftSignIn.Web web) {
        this.files = new AccountFiles(home);
        this.clientId = clientId;
        this.web = web;
    }

    /**
     * The Krovex folder: the one the game folder is in ({@code <home>/installations/<instance>}) when the Krovex launcher
     * started the game, else KROVEX_HOME or {@code ~/.krovex}, like the launcher itself. {@code -Dkrovex.home} is for tests.
     */
    public static Path home(Path gameFolder) {
        String test = System.getProperty("krovex.home");
        if (test != null && !test.isBlank()) return Path.of(test);
        Path parent = gameFolder.toAbsolutePath().normalize().getParent(), home = parent == null ? null : parent.getParent();
        if (home != null && parent.endsWith("installations") && Files.exists(home.resolve("installations.json"))) return home;
        String env = System.getenv("KROVEX_HOME");
        return env != null && !env.isBlank() ? Path.of(env) : Path.of(System.getProperty("user.home"), ".krovex");
    }

    /** Blocks. */
    public List<Account> list() throws AccountException {
        try { return files.list(); }
        catch (IOException e) { throw new AccountException("Could not read your accounts. Try again."); }
    }

    /** Blocks. Signs the account out here and in the launcher. */
    public void remove(Account a) throws AccountException {
        try { files.remove(a.id()); }
        catch (IOException e) { throw new AccountException("Could not remove " + a.name() + ". Try again."); }
        logins.remove(a.id());
    }

    /** Blocks. Can this account play online without a new Microsoft sign-in, as far as is known here? */
    public boolean signedIn(Account a) {
        Login known = logins.get(a.id());
        long stored = files.signInTime(a.id());
        return known != null && valid(known.expiresAt()) || stored != 0 && !refused.getOrDefault(a.id(), 0L).equals(stored);
    }

    /** Blocks. Adds an account without a sign-in (for offline servers and LAN), the same entry the launcher makes. */
    public void addOffline(String name) throws AccountException {
        if (!name.matches("[A-Za-z0-9_]{3,16}")) throw new AccountException("Use 3 to 16 letters, numbers or _.");
        UUID id = UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
        try { files.put(new Account("offline:" + id, name, id.toString(), null, true), null); }
        catch (IOException e) { throw new AccountException("Could not save the account. Try again."); }
    }

    /** Blocks. The launcher plays with this account next. Best effort: the game has switched already. */
    public void setActive(Account a) {
        try { files.setActive(a.id()); } catch (IOException ignored) { }
    }

    // ------------------------------------------------------------------ logins

    /** Same rule as the launcher: a login counts as run out 30 seconds early. */
    public static boolean valid(long expiresAt) { return System.currentTimeMillis() < expiresAt - 30_000; }

    /** Blocks. A Minecraft login that works now: the one in memory, else a fresh one from the stored sign-in. */
    public String login(Account a) throws AccountException {
        long stored = files.signInTime(a.id());
        try {
            return freshLogin(a);
        } catch (AccountException e) {
            if (e.signInAgain) refused.put(a.id(), stored);
            throw e;
        }
    }

    private String freshLogin(Account a) throws AccountException {
        Login known = logins.get(a.id());
        if (known != null && valid(known.expiresAt())) return known.token();
        if (!canSignIn()) throw new AccountException(UNAVAILABLE);
        try {
            String stored = files.token(a.id());
            if (stored == null) throw new AccountException("Sign in to " + a.name() + " again.", true);
            MicrosoftSignIn.Result r;
            try {
                r = flow().refresh(stored, a.name());
            } catch (AccountException e) {
                String newer = e.signInAgain ? files.token(a.id()) : null;     // did the launcher renew it just now?
                if (newer == null || newer.equals(stored)) throw e;
                r = flow().refresh(newer, a.name());
            }
            if (!r.account().id().equals(a.id())) throw new AccountException("Sign in to " + a.name() + " again.", true);
            if (!files.update(r.account(), r.refreshToken())) throw new AccountException(a.name() + " was removed. Add it again first.");
            logins.put(a.id(), new Login(r.login(), r.expiresAt()));
            return r.login();
        } catch (IOException e) {
            throw new AccountException("Could not use the stored sign-in. Try again.");
        }
    }

    // ------------------------------------------------------------------ add an account

    public boolean canSignIn() { return !clientId.isEmpty(); }
    public Status status() { return status; }

    private MicrosoftSignIn flow() { return new MicrosoftSignIn(clientId, web); }

    /** Starts the Microsoft sign-in in the background; {@link #status} follows it. {@code browser} opens a web address. */
    public synchronized void add(Consumer<String> browser) {
        if (status.running()) return;
        if (!canSignIn()) { status = new Status(Step.FAILED, UNAVAILABLE, null); return; }
        MicrosoftSignIn flow = flow();
        running = flow;
        status = new Status(Step.BROWSER, "Opening your browser\u2026", null);
        Thread t = new Thread(() -> run(flow, browser), "Krovex account sign-in");
        t.setDaemon(true);
        t.start();
    }

    private void run(MicrosoftSignIn flow, Consumer<String> browser) {
        Status end;
        try {
            MicrosoftSignIn.Result r = flow.signIn(url -> {
                browser.accept(url);
                show(flow, new Status(Step.WAITING, "Waiting for Microsoft\u2026 Sign in in your browser.", url));
            }, () -> show(flow, new Status(Step.FINISHING, "Signing in to Minecraft\u2026", null)), 5, TimeUnit.MINUTES);
            synchronized (this) {
                if (flow.cancelled()) return;                          // nothing of a cancelled sign-in is kept
                if (r.refreshToken() == null) throw new AccountException("Microsoft did not finish the sign-in. Try again.");
                files.put(r.account(), r.refreshToken());
                logins.put(r.account().id(), new Login(r.login(), r.expiresAt()));
            }
            end = new Status(Step.DONE, "Signed in as " + r.account().name() + ".", null);
        } catch (AccountException e) {
            end = new Status(Step.FAILED, e.getMessage(), null);
        } catch (IOException e) {
            end = new Status(Step.FAILED, "Signed in, but the account could not be saved. Try again.", null);
        } catch (RuntimeException e) {
            end = new Status(Step.FAILED, "The sign-in did not finish. Try again.", null);
        }
        show(flow, end);
    }

    /** Stops the running sign-in; nothing of it is kept. */
    public synchronized void cancel() {
        if (!status.running()) return;
        running.cancel();
        running = null;
        status = new Status(Step.FAILED, "Sign-in cancelled.", null);
    }

    /** Forgets how the last sign-in ended (the screen was opened again, or something newer is shown). */
    public synchronized void clearStatus() { if (!status.running()) status = IDLE; }

    private synchronized void show(MicrosoftSignIn flow, Status s) { if (running == flow) status = s; }
}
