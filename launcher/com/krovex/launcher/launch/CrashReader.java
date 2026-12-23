package com.krovex.launcher.launch;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Reads the crash a game left behind (crash-reports/*.txt, or hs_err_pid*.log for a hard Java crash) so the launcher
 * can explain it the moment the game closes. Same plain-English rules as the mod's own crash screen (KxCrashScreen).
 * {@link #markShown} writes config/krovex-client/crash-shown.txt so the mod does not show the same crash again.
 */
public final class CrashReader {
    private CrashReader() {}

    public record Crash(Path file, boolean hard, String cause, String error, String mod, String report,
                        boolean sendable) {}

    private static final Pattern PROVIDED = Pattern.compile("provided by '([^']+)'");
    private static final Pattern MIXIN_ID = Pattern.compile("\\$[a-z]{3}\\d{3}\\$([a-z0-9_.\\-]+)\\$");
    private static final Pattern FROM_MOD = Pattern.compile("from mod ([a-z0-9_.\\-]+)");

    /** The newest crash file written at or after {@code sinceMs} (a little slack for clocks), or null. */
    public static Crash find(Path gameDir, long sinceMs) {
        CrashLogCleaner.cleanFolder(gameDir);            // the popup offers this file: take the login out first
        Path newest = null;
        long time = sinceMs - 2000;
        for (Path f : candidates(gameDir)) {
            try {
                long t = Files.getLastModifiedTime(f).toMillis();
                if (t >= time) { time = t; newest = f; }
            } catch (IOException ignored) { }
        }
        if (newest == null) return null;
        boolean sendable = CrashLogCleaner.clean(newest);
        try {
            String text = Files.readString(newest, StandardCharsets.ISO_8859_1);
            return read(newest, text, sendable);
        } catch (IOException | RuntimeException error) {
            return new Crash(newest, false, "Minecraft crashed. The report could not be read.", "", null, "", sendable);
        }
    }

    private static List<Path> candidates(Path gameDir) {
        List<Path> out = new ArrayList<>();
        try (Stream<Path> s = Files.list(gameDir.resolve("crash-reports"))) {
            s.filter(p -> p.getFileName().toString().endsWith(".txt")).forEach(out::add);
        } catch (IOException | RuntimeException ignored) { }
        try (Stream<Path> s = Files.list(gameDir)) {
            s.filter(p -> { String n = p.getFileName().toString(); return n.startsWith("hs_err_pid") && n.endsWith(".log"); }).forEach(out::add);
        } catch (IOException | RuntimeException ignored) { }
        return out;
    }

    static Crash read(Path file, String text, boolean sendable) {
        boolean hard = file.getFileName().toString().startsWith("hs_err_pid");
        String[] ls = text.split("\\R");
        String base = hard ? nativeCause(text, ls) : reportCause(text);
        String mod = culprit(ls);
        String cause;
        if (mod != null && mod.equals("krovex-client")) cause = "It started in Krovex itself. Please send the report on Discord so it can be fixed.";
        else if (mod != null && base == null) cause = "It started in the mod " + mod + ". Update " + mod + " or take it out of the mods folder, then try again.";
        else if (mod != null) cause = base + " It started in the mod " + mod + ".";
        else cause = base != null ? base : "Minecraft crashed. Send the report on Discord if it keeps happening.";
        String error;
        if (hard) {
            String frame = frame(ls);
            error = frame.isEmpty() ? "Hard crash (Java stopped)" : "Hard crash in " + frame.replaceFirst("^[A-Za-z]\\s+", "");
        } else {
            error = afterDescription(ls);
        }
        return new Crash(file, hard, cause, error, mod, safeReport(file, ls, hard, mod), sendable);
    }

    private static String reportCause(String text) {
        String t = text.toLowerCase(Locale.ROOT);
        if (t.contains("outofmemoryerror")) return "The game ran out of memory. Give the instance more memory in its settings, or use fewer mods or a lower render distance.";
        if (t.contains("manually triggered debug crash")) return "The crash was started on purpose (F3 + C held for 10 seconds). Nothing is broken.";
        if (t.contains("mixin apply") || t.contains("mixinapplyerror") || t.contains("mixin transformation") || t.contains("incompatible mod set"))
            return "A mod could not load into the game. One of your mods is made for another version or does not work with another mod.";
        if (t.contains("unsupportedclassversionerror")) return "A mod needs a newer version of Java than the one the game started with.";
        if (t.contains("stackoverflowerror")) return "The game got stuck in an endless loop, usually two mods fighting over the same thing.";
        if (t.contains("ticking entity") || t.contains("entity being ticked")) return "Something in your world (a mob, item or other entity) crashed the game while it was moving.";
        if (t.contains("ticking block entity") || t.contains("block entity being ticked")) return "A block in your world (like a chest, furnace or modded machine) crashed the game.";
        if (t.contains("exception in server tick loop")) return "The world itself crashed while it was running.";
        if (t.contains("glfw") || t.contains("opengl") || t.contains("gl error") || t.contains("nvoglv") || t.contains("atio6axx") || t.contains("ig9icd"))
            return "A graphics driver problem. Updating your graphics driver usually fixes this.";
        return null;
    }

    private static String nativeCause(String text, String[] ls) {
        String t = text.toLowerCase(Locale.ROOT);
        if (t.contains("insufficient memory") || t.contains("out of memory")) return "Your PC ran out of memory. Close other programs, or give the instance less memory if it is set higher than your PC has.";
        String f = frame(ls).toLowerCase(Locale.ROOT);
        if (f.contains("freetype")) return "Java crashed while loading fonts, usually when the game was closed right after leaving a world.";
        if (f.contains("nvoglv") || f.contains("atio6axx") || f.contains("amdxc") || f.contains("ig9icd") || f.contains("ig7icd") || f.contains("igxelpicd") || f.contains("opengl32") || f.contains("glfw"))
            return "Java crashed inside your graphics driver. Updating your graphics driver usually fixes this.";
        return "Java itself crashed (a hard crash). This is often a graphics driver or a mod that uses native code.";
    }

    private static String frame(String[] ls) {
        for (int i = 0; i + 1 < ls.length && i < 60; i++) if (ls[i].startsWith("# Problematic frame")) return ls[i + 1].replaceFirst("^#\\s*", "").trim();
        return "";
    }

    private static String afterDescription(String[] ls) {
        for (int i = 0; i < ls.length; i++) {
            if (!ls[i].startsWith("Description:")) continue;
            for (int j = i + 1; j < ls.length; j++) if (!ls[j].isBlank()) return ls[j].trim();
            return ls[i].substring("Description:".length()).trim();
        }
        return "";
    }

    /** The mod a crash started in: "provided by 'id'", a mixin handler's mod id, or "... from mod id". */
    private static String culprit(String[] ls) {
        int end = ls.length;
        for (int i = 0; i < ls.length; i++) if (ls[i].startsWith("-- Head --") || ls[i].startsWith("A detailed walkthrough") || ls[i].startsWith("Registers:")) { end = i; break; }
        for (Pattern p : new Pattern[] {PROVIDED, FROM_MOD, MIXIN_ID}) {
            for (int i = 0; i < end; i++) {
                Matcher m = p.matcher(ls[i]);
                if (m.find() && usable(m.group(1))) return m.group(1);
            }
        }
        return null;
    }

    private static boolean usable(String id) {
        return !(id.equals("minecraft") || id.equals("java") || id.equals("fabricloader") || id.equals("mixinextras")
                || id.startsWith("fabric-") || id.equals("fabric") || id.startsWith("fabric_"));
    }

    /** What "Copy report" copies: the error and its stack trace (no system details, the user folder shortened to ~). */
    private static String safeReport(Path file, String[] ls, boolean hard, String mod) {
        List<String> out = new ArrayList<>();
        out.add("Krovex crash report: " + file.getFileName());
        if (mod != null) out.add("Started in: " + mod);
        out.add("");
        int n = 0;
        if (hard) {
            for (String l : ls) { if (!l.startsWith("#")) { if (n > 0) break; continue; } out.add(l); n++; }
            boolean frames = false;
            int f = 0;
            for (String l : ls) {
                if (l.startsWith("Java frames")) { frames = true; out.add(""); out.add(l); continue; }
                if (!frames) continue;
                if (l.isBlank() || ++f > 20) break;
                out.add(l.replaceAll("\\s+@\\s+0x.*$", ""));
            }
        } else {
            for (String l : ls) {
                if (l.startsWith("A detailed walkthrough") || l.startsWith("-- Head --")) break;
                if (++n > 120) break;
                out.add(l);
            }
        }
        return hideHome(CrashLogCleaner.strip(String.join("\n", out)), System.getProperty("user.home", ""));
    }

    /**
     * The user folder (it holds the Windows user name) as "~", in every way a report writes it: with single or double backslashes or /, as part
     * of a file: address (%20 for a space) and in any upper / lower case, since Windows does not care about that.
     */
    static String hideHome(String text, String home) {
        StringBuilder p = new StringBuilder();
        for (String part : home.split("[\\\\/]+")) {
            if (part.isEmpty()) continue;
            if (p.length() > 0) p.append("[\\\\/]+");
            String[] words = part.split(" ", -1);
            for (int i = 0; i < words.length; i++) p.append(i == 0 ? "" : "(?: |%20)").append(Pattern.quote(words[i]));
        }
        if (p.length() == 0) return text;
        if (home.startsWith("/")) p.insert(0, "/");
        return Pattern.compile(p.toString(), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(text).replaceAll("~");
    }

    /** Tells the mod's own crash screen that the launcher already showed this crash. */
    public static void markShown(Path gameDir, Path crashFile) {
        try {
            Path marker = gameDir.resolve("config").resolve("krovex-client").resolve("crash-shown.txt");
            Files.createDirectories(marker.getParent());
            Files.writeString(marker, crashFile.getFileName().toString(), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException ignored) { }
    }
}
