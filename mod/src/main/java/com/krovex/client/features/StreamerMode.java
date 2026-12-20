package com.krovex.client.features;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.menu.ModuleSpecs;
import com.krovex.client.modules.ModuleState;
import net.minecraft.client.MinecraftClient;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Streamer Mode: server addresses and coordinates are written as "Hidden" wherever Krovex (and F3) shows them. Nothing else
 * changes: joining, waypoints and what friends get to see work as before. Text asks {@link #address}, {@link #place} and
 * {@link #coords} when it is drawn, so switching the module shows at once.
 */
public final class StreamerMode {
    private StreamerMode() {}

    public static final String ID = "streamer-mode";
    private static final String HIDDEN = "Hidden";

    /** The line under the module's preview. */
    public static final String NOTE = "Server names you typed yourself stay, unless the name is an address. A server can still write its address in chat or on the scoreboard.";

    /** The module's settings, in order. */
    public static void controls(List<ModuleSpecs.Control> l) {
        l.add(new ModuleSpecs.Flag("Hide server addresses", "address", true));
        l.add(new ModuleSpecs.Flag("Hide coordinates (also in F3)", "coords", true));
        l.add(new ModuleSpecs.Flag("Hide where friends play", "friends", true));
        l.add(new ModuleSpecs.Flag("Only while OBS or Streamlabs is open", "obs", false));
    }

    /** Once at start (after the keys of the modules). */
    public static void register() {}

    // ------------------------------------------------------------------ is a recorder open

    private static volatile boolean recorder;
    private static volatile boolean looking;
    private static long lookAt;

    /** Every client tick, also in menus. */
    public static void tick(MinecraftClient client) {
        if (!Features.on(ID) || !Features.flag(ID, "obs", false)) return;
        long now = System.currentTimeMillis();
        if (looking || now < lookAt) return;
        looking = true;
        lookAt = now + 5000;
        Thread t = new Thread(() -> {
            try {
                recorder = ProcessHandle.allProcesses().anyMatch(p -> p.info().command().map(StreamerMode::records).orElse(false));
            } catch (RuntimeException ignored) {
                recorder = true;                                     // can't look: better hidden than shown
            } finally {
                looking = false;
            }
        }, "Krovex streamer mode");
        t.setDaemon(true);
        t.start();
    }

    private static boolean records(String path) {
        String exe = path.substring(Math.max(path.lastIndexOf('\\'), path.lastIndexOf('/')) + 1).toLowerCase(Locale.ROOT);
        return exe.equals("obs64.exe") || exe.equals("obs32.exe") || exe.equals("obs") || exe.startsWith("streamlabs");
    }

    private static boolean on() { return Features.on(ID) && (recorder || !Features.flag(ID, "obs", false)); }

    // ------------------------------------------------------------------ what the screens ask

    /** True while addresses are hidden. */
    public static boolean hidesAddresses() { return on() && Features.flag(ID, "address", true); }

    /** A server address as it may be shown. */
    public static String address(String address) {
        return address == null || address.isBlank() || !hidesAddresses() ? address : HIDDEN + " address";
    }

    private static final Pattern LOOKS_LIKE = Pattern.compile("(?i)\\d{1,3}(?:\\.\\d{1,3}){3}(?::\\d{1,5})?|(?:[a-z0-9_-]+\\.)+[a-z][a-z0-9-]+(?::\\d{1,5})?");

    /** A server's name (or message): only addresses written in it are hidden. */
    public static String place(String name) {
        return name == null || !hidesAddresses() ? name : LOOKS_LIKE.matcher(name).replaceAll(HIDDEN.toLowerCase(Locale.ROOT));
    }

    /** Where a friend plays, as it may be shown. */
    public static String friend(String server) {
        return server == null || server.isEmpty() || !on() || !Features.flag(ID, "friends", true) ? server : "a hidden server";
    }

    /** True while coordinates are hidden. */
    public static boolean hidesCoords() { return on() && Features.flag(ID, "coords", true); }

    /** Coordinates as they may be shown. */
    public static String coords(String text) { return hidesCoords() ? HIDDEN : text; }

    private static final Pattern F3 = Pattern.compile("^((?:\u00a7.)*\\W*(?:XYZ|Block|Chunk|Chunk-relative|Section|Section-relative|Targeted \\w+|Looking at[^:]*)): ?.*\\d.*");

    /** The lines of F3 without the ones that tell where you are. */
    public static List<String> debug(List<String> lines) {
        if (lines == null || lines.isEmpty() || !hidesCoords()) return lines;
        List<String> out = new ArrayList<>(lines.size());
        for (String s : lines) {
            var m = s == null ? null : F3.matcher(s);
            out.add(m != null && m.matches() ? m.group(1) + ": " + HIDDEN.toLowerCase(Locale.ROOT) : s);
        }
        return out;
    }

    /** The preview box in the module's settings (only in a world; Kx units; clipped). */
    public static void preview(ModuleState s, float x, float y, float w, float h) {
        com.krovex.client.visuals.GameView.fill(x, y, w, h, 1f);
        boolean a = s.flag("address", true), c = s.flag("coords", true), f = s.flag("friends", true);
        String[][] rows = {{"Server", a ? HIDDEN + " address" : "play.example.net"}, {"XYZ", c ? HIDDEN : "128 64 -302"},
                {"Friend", f ? "On a hidden server" : "On play.example.net"}};
        float rw = Math.min(w - 32, 300), rh = 38, rx = x + (w - rw) / 2, ry = y + (h - 3 * rh - 16) / 2;
        for (String[] r : rows) {
            Kx.rect(rx, ry, rw, rh, 12, 0xD9100A22);
            Kx.text(r[0], rx + 14, ry + 12, 13, 600, 0xA6FFFFFF);
            Kx.textR(Kx.fit(r[1], rw - 96, 14, 700), rx + rw - 14, ry + 11, 14, 700, 0xFFFFFFFF);
            ry += rh + 8;
        }
    }
}
