package com.krovex.client.features;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.lang.management.ManagementFactory;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.UUID;

/**
 * Discord Rich Presence ("Playing Krovex Client"): talks to the Discord desktop app over its local IPC pipe
 * ({@code \\.\pipe\discord-ipc-N}, Windows) - no library, nothing leaves the PC except through Discord itself.
 *
 * The name "Krovex Client" and the purple K picture come from the Discord application {@link #APP_ID}: the name is the
 * application's name and the picture is its Rich Presence art asset {@link #LOGO}. Without an id the feature stays off.
 *
 * Threads: {@link #tick} (game thread, once a second) only builds a small snapshot of what to show; a daemon thread does all
 * pipe work, request/response only (a blocking read and a write on one synchronous Windows pipe handle would deadlock).
 */
public final class DiscordPresence {
    public static final String ID = "discord-rpc";
    /** Discord application id (Developer Portal > the "Krovex Client" app > Application ID). Blank = feature off. */
    static final String APP_ID = "1577424539044942027";
    /** Rich Presence art asset name of the purple K logo in that application. */
    static final String LOGO = "krovex";

    private static final long STARTED = ManagementFactory.getRuntimeMXBean().getStartTime() / 1000;
    private static volatile Activity wanted;      // null = show nothing
    private static volatile boolean shown;        // Discord took what we show
    private static Thread worker;
    private static int ticks;

    private DiscordPresence() {}

    /** What the profile card shows. */
    private record Activity(String details, String state, boolean time) {}

    /** How it stands, for the account window. */
    public enum Link { OFF, OFF_IN_LAUNCHER, WAITING, SHOWN, UNAVAILABLE }

    public static Link link() {
        if (!isWindows()) return Link.UNAVAILABLE;
        if (!Features.on(ID)) return Link.OFF;
        return !launcherAllows() ? Link.OFF_IN_LAUNCHER : shown ? Link.SHOWN : Link.WAITING;
    }

    /** Called every client tick; cheap. */
    public static void tick(MinecraftClient client) {
        if (++ticks % 20 != 0) return;
        if (APP_ID.isBlank() || !isWindows()) return;
        wanted = Features.on(ID) && launcherAllows() ? snapshot(client) : null;
        if (worker == null && wanted != null) {
            worker = new Thread(DiscordPresence::run, "Krovex Discord presence");
            worker.setDaemon(true);
            worker.start();
        }
    }

    private static Activity snapshot(MinecraftClient client) {
        String details;
        if (client.world == null) details = "In the menus";
        else if (client.isInSingleplayer()) details = "Playing Singleplayer";
        else {
            var server = client.getCurrentServerEntry();
            if (server != null && server.isRealm()) details = "Playing on Realms";
            else if (server != null && FriendWorld.is(server.address)) details = "Playing in a friend's world";
            else if (server != null && Features.flag(ID, "server", false) && server.address != null && !server.address.isBlank())
                details = StreamerMode.hidesAddresses() ? "Playing Multiplayer" : "Playing on " + server.address;
            else details = "Playing Multiplayer";
        }
        String version = FabricLoader.getInstance().getModContainer("minecraft")
                .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("");
        return new Activity(details, version.isEmpty() ? "Krovex Client" : "On Minecraft " + version, Features.flag(ID, "time", true));
    }

    private static long launcherReadAt;
    private static boolean launcherAllowed = true;

    /**
     * The launcher's own switch (Settings > Privacy > Discord Rich Presence, key {@code discord.presence}, default on) in
     * {@code <krovex home>/launcher-settings.properties}; re-read every 5 s so flipping it applies while the game runs.
     */
    private static boolean launcherAllows() {
        long now = System.currentTimeMillis();
        if (now - launcherReadAt < 5000) return launcherAllowed;
        launcherReadAt = now;
        String env = System.getenv("KROVEX_HOME");
        java.nio.file.Path home = env != null && !env.isBlank() ? java.nio.file.Path.of(env)
                : java.nio.file.Path.of(System.getProperty("user.home"), ".krovex");
        java.nio.file.Path file = home.resolve("launcher-settings.properties");
        java.util.Properties p = new java.util.Properties();
        try (var in = java.nio.file.Files.newInputStream(file)) {
            p.load(in);
            launcherAllowed = !"false".equalsIgnoreCase(p.getProperty("discord.presence", "true").strip());
        } catch (java.io.IOException | IllegalArgumentException missing) {
            launcherAllowed = true;                  // no launcher settings yet = the default (on)
        }
        return launcherAllowed;
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win");
    }

    // ------------------------------------------------------------------ pipe thread

    private static void run() {
        RandomAccessFile pipe = null;
        Activity sent = null;
        boolean cleared = true;
        long nextTry = 0, sentAt = 0;
        while (true) {
            try {
                Activity want = wanted;
                if (pipe == null) {
                    if (want == null || System.currentTimeMillis() < nextTry) { sleep(2000); continue; }
                    pipe = connect();
                    if (pipe == null) { nextTry = System.currentTimeMillis() + 20_000; continue; }   // Discord not running: retry later
                    sent = null;
                    cleared = true;
                }
                if (want == null) {
                    if (!cleared) { send(pipe, null); cleared = true; sent = null; }
                    shown = false;
                } else if (!want.equals(sent) || System.currentTimeMillis() - sentAt > 15_000) {
                    // the same one again now and then: only an answer shows that Discord is still there and still takes it
                    shown = send(pipe, want);
                    sent = want;
                    sentAt = System.currentTimeMillis();
                    cleared = false;
                }
                sleep(2000);
            } catch (IOException | RuntimeException error) {
                close(pipe);                                   // Discord closed / restarted: reconnect later
                pipe = null;
                shown = false;
                nextTry = System.currentTimeMillis() + 15_000;
            }
        }
    }

    private static RandomAccessFile connect() {
        for (int i = 0; i < 10; i++) {
            RandomAccessFile pipe = null;
            try {
                pipe = new RandomAccessFile("\\\\.\\pipe\\discord-ipc-" + i, "rw");
                JsonObject hello = new JsonObject();
                hello.addProperty("v", 1);
                hello.addProperty("client_id", APP_ID);
                write(pipe, 0, hello);
                JsonObject ready = read(pipe);
                if (ready != null && "READY".equals(str(ready, "evt"))) return pipe;
                close(pipe);
            } catch (IOException | RuntimeException error) {
                close(pipe);
            }
        }
        return null;
    }

    /** False when Discord refused it. */
    private static boolean send(RandomAccessFile pipe, Activity activity) throws IOException {
        JsonObject args = new JsonObject();
        args.addProperty("pid", ProcessHandle.current().pid());
        if (activity != null) {
            JsonObject a = new JsonObject();
            a.addProperty("details", activity.details());
            a.addProperty("state", activity.state());
            if (activity.time()) {
                JsonObject ts = new JsonObject();
                ts.addProperty("start", STARTED);
                a.add("timestamps", ts);
            }
            JsonObject assets = new JsonObject();
            assets.addProperty("large_image", LOGO);
            assets.addProperty("large_text", "Krovex Client " + com.krovex.client.gui.kx.screens.KxUpdateScreen.label());
            a.add("assets", assets);
            args.add("activity", a);
        }
        JsonObject frame = new JsonObject();
        frame.addProperty("cmd", "SET_ACTIVITY");
        frame.add("args", args);
        frame.addProperty("nonce", UUID.randomUUID().toString());
        write(pipe, 1, frame);
        JsonObject reply = read(pipe);                       // always read the answer, so the pipe never fills up
        boolean refused = reply != null && "ERROR".equals(str(reply, "evt"));
        if (refused && !warned) {
            warned = true;
            org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Discord presence: {}", reply);
        }
        return !refused;
    }

    private static boolean warned;

    private static void write(RandomAccessFile pipe, int op, JsonObject json) throws IOException {
        byte[] body = json.toString().getBytes(StandardCharsets.UTF_8);
        ByteBuffer frame = ByteBuffer.allocate(8 + body.length).order(ByteOrder.LITTLE_ENDIAN);
        frame.putInt(op).putInt(body.length).put(body);
        pipe.write(frame.array());
    }

    private static JsonObject read(RandomAccessFile pipe) throws IOException {
        byte[] header = new byte[8];
        pipe.readFully(header);
        ByteBuffer h = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
        int op = h.getInt(), length = h.getInt();
        if (length < 0 || length > 1 << 20) throw new IOException("bad frame");
        byte[] body = new byte[length];
        pipe.readFully(body);
        if (op == 2) throw new IOException("closed by Discord: " + new String(body, StandardCharsets.UTF_8));
        var element = JsonParser.parseString(new String(body, StandardCharsets.UTF_8));
        return element.isJsonObject() ? element.getAsJsonObject() : null;
    }

    private static String str(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : null;
    }

    private static void close(RandomAccessFile pipe) {
        if (pipe != null) try { pipe.close(); } catch (IOException ignored) { }
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    static boolean configured() { return !Objects.requireNonNullElse(APP_ID, "").isBlank(); }
}
