package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.KxScreen;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Util;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Krovex crash screen (design/new-gui/Crash.dc.html). Minecraft writes its crash report to crash-reports/ and closes;
 * Krovex finds the new report on the next start and shows this screen before the title screen: a plain-English likely
 * cause, a short summary, Copy report (versions and the error only: no account, chat, play stats or sign-ins; the user
 * folder is replaced by ~), Discord support, the crash folder, and going on normally or in safe mode (Custom menu off).
 */
public final class KxCrashScreen extends KxScreen implements KxSwap.Custom {
    static final String DISCORD = "https://discord.gg/HZk2wXyQRu";
    private final Path report;
    private final String text;

    public KxCrashScreen(Path report, Screen next) {
        super(Text.literal("Minecraft crashed"), next);
        this.report = report;
        String s;
        try { s = Files.readString(report, StandardCharsets.UTF_8); } catch (IOException | RuntimeException e) { s = ""; }
        this.text = s;
        layoutHeight = 900f;
    }

    private static Path dir() { return FabricLoader.getInstance().getGameDir().resolve("crash-reports"); }

    /** A crash report or hard-crash log newer than the last one shown, or null. */
    public static Path pending() {
        // this screen opens the folder these files are in: take the login out first
        com.krovex.client.config.CrashLogCleaner.cleanFolder(FabricLoader.getInstance().getGameDir());
        Path report = pendingReport();
        return report != null ? report : pendingNative();
    }

    /**
     * Hard Java crashes (the JVM itself died, e.g. inside a graphics driver or freetype.dll) write no crash report, only
     * {@code hs_err_pid<N>.log} in the game folder. The first check after this feature arrives only remembers the newest
     * one, so crashes from before it are never shown.
     */
    private static Path pendingNative() {
        KxPrefs p = KxPrefs.get();
        Path newest = null;
        long time = 0;
        try (Stream<Path> files = Files.list(FabricLoader.getInstance().getGameDir())) {
            for (Path f : (Iterable<Path>) files::iterator) {
                String n = f.getFileName().toString();
                if (!n.startsWith("hs_err_pid") || !n.endsWith(".log")) continue;
                long t = Files.getLastModifiedTime(f).toMillis();
                if (t > time) { time = t; newest = f; }
            }
        } catch (IOException | RuntimeException e) { return null; }
        if (p.lastNativeCrashSeen == 0) { p.lastNativeCrashSeen = Math.max(1, time); p.save(); return null; }
        if (newest == null || time <= p.lastNativeCrashSeen) return null;
        p.lastNativeCrashSeen = time;
        p.save();
        return newest;
    }

    private boolean isNative() { return report.getFileName().toString().startsWith("hs_err_pid"); }

    /** The crash-report check (crash-reports/*.txt). The very first check only remembers the newest one. */
    private static Path pendingReport() {
        KxPrefs p = KxPrefs.get();
        Path newest = null;
        long time = 0;
        try (Stream<Path> files = Files.list(dir())) {
            for (Path f : (Iterable<Path>) files::iterator) {
                if (!f.getFileName().toString().endsWith(".txt")) continue;
                long t = Files.getLastModifiedTime(f).toMillis();
                if (t > time) { time = t; newest = f; }
            }
        } catch (IOException | RuntimeException e) { return null; }
        if (newest == null) { initBaseline(); return null; }
        if (p.lastCrashSeen == 0) { p.lastCrashSeen = time; p.save(); return null; }   // old crashes from before Krovex
        if (time <= p.lastCrashSeen) return null;
        p.lastCrashSeen = time;
        p.save();
        return newest;
    }

    /**
     * True when the Krovex launcher already showed this crash the moment the game closed (it writes the file name to
     * config/krovex-client/crash-shown.txt), so it is not shown a second time at the next start.
     */
    public static boolean shownByLauncher(Path crash) {
        try {
            Path marker = FabricLoader.getInstance().getConfigDir().resolve("krovex-client").resolve("crash-shown.txt");
            return Files.isRegularFile(marker) && Files.readString(marker).trim().equals(crash.getFileName().toString());
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /** Remembers "no crash yet" for a brand-new install so only later crashes are shown. */
    public static void initBaseline() {
        KxPrefs p = KxPrefs.get();
        if (p.lastCrashSeen == 0) { p.lastCrashSeen = Math.max(1, System.currentTimeMillis() - 1); p.save(); }
    }

    @Override public Screen vanilla() { return parent; }
    @Override
    public void render(net.minecraft.client.gui.DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        if (KxIntro.active()) KxIntro.render(context, mouseX, mouseY);     // the launch intro hands off into this screen
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.gui.Click click, boolean doubled) {
        if (KxIntro.active()) { KxIntro.skip(); return true; }
        return super.mouseClicked(click, doubled);
    }

    @Override protected void drawBackdrop(net.minecraft.client.gui.DrawContext context, int mouseX, int mouseY, float delta) { }
    @Override public boolean shouldCloseOnEsc() { return true; }

    private String line(String prefix) {
        for (String l : text.split("\\R")) if (l.trim().startsWith(prefix)) return l.trim().substring(prefix.length()).trim();
        return "";
    }

    /** The exception line right after "Description:" (the first non-empty line). */
    private String error() {
        String[] ls = text.split("\\R");
        for (int i = 0; i < ls.length; i++) {
            if (!ls[i].startsWith("Description:")) continue;
            for (int j = i + 1; j < ls.length; j++) if (!ls[j].isBlank()) return ls[j].trim();
        }
        return "";
    }

    private String cause() {
        String base = isNative() ? nativeCause() : reportCause();
        Culprit c = culprit();
        if (c == null) return base;
        if (c.id().equals("krovex-client")) return "It started in Krovex itself. Please send the report on Discord so it can be fixed.";
        if (base == null) return "It started in the mod " + c.name() + ". Update " + c.name() + " or take it out of the mods folder, then try again.";
        return base + " It started in the mod " + c.name() + ".";
    }

    /** Plain-English cause from a crash report, or null when nothing specific is recognised. */
    private String reportCause() {
        String t = text.toLowerCase(Locale.ROOT);
        if (t.contains("outofmemoryerror")) return "The game ran out of memory. Give the instance more memory in the launcher, or use fewer mods or a lower render distance.";
        if (t.contains("manually triggered debug crash")) return "The crash was started on purpose (F3 + C held for 10 seconds). Nothing is broken.";
        if (t.contains("mixin apply failed") || t.contains("mixinapplyerror") || t.contains("incompatible mod set")) return "A mod could not load into the game. One of your mods is made for another version or does not work with another mod.";
        if (t.contains("unsupportedclassversionerror")) return "A mod needs a newer version of Java than the one the game started with.";
        if (t.contains("stackoverflowerror")) return "The game got stuck in an endless loop, usually two mods fighting over the same thing.";
        if (t.contains("ticking entity") || t.contains("entity being ticked")) return "Something in your world (a mob, item or other entity) crashed the game while it was moving.";
        if (t.contains("ticking block entity") || t.contains("block entity being ticked")) return "A block in your world (like a chest, furnace or modded machine) crashed the game.";
        if (t.contains("exception in server tick loop")) return "The world itself crashed while it was running.";
        if (t.contains("glfw") || t.contains("opengl") || t.contains("gl error") || t.contains("nvoglv") || t.contains("atio6axx") || t.contains("ig9icd")) return "A graphics driver problem. Updating your graphics driver usually fixes this.";
        if (t.contains("com.krovex")) return "Something in Krovex went wrong. Please send the report on Discord so it can be fixed.";
        return null;
    }

    /** Plain-English cause of a hard Java crash (hs_err log): the "Problematic frame" names the file that crashed. */
    private String nativeCause() {
        String t = text.toLowerCase(Locale.ROOT);
        if (t.contains("insufficient memory") || t.contains("out of memory")) return "Your PC ran out of memory. Close other programs, or give the instance less memory if it is set higher than your PC has.";
        String frame = problematicFrame().toLowerCase(Locale.ROOT);
        if (frame.contains("freetype")) return "Java crashed while loading fonts, usually when the game was closed right after leaving a world. Krovex 0.1.110 and newer wait for that to finish.";
        if (frame.contains("nvoglv") || frame.contains("atio6axx") || frame.contains("amdxc") || frame.contains("ig9icd") || frame.contains("ig7icd") || frame.contains("igxelpicd") || frame.contains("opengl32") || frame.contains("glfw"))
            return "Java crashed inside your graphics driver. Updating your graphics driver usually fixes this.";
        return "Java itself crashed (a hard crash). This is often a graphics driver or a mod that uses native code.";
    }

    /** The line after "# Problematic frame:" in an hs_err log, e.g. "C  [freetype.dll+0x4765]". */
    private String problematicFrame() {
        String[] ls = text.split("\\R");
        for (int i = 0; i + 1 < ls.length && i < 60; i++) if (ls[i].startsWith("# Problematic frame")) return ls[i + 1].replaceFirst("^#\\s*", "").trim();
        return "";
    }

    /** The mod the crash started in, or null. */
    private record Culprit(String id, String name) {}
    private Culprit culprit;
    private boolean culpritDone;

    private static final java.util.regex.Pattern PROVIDED = java.util.regex.Pattern.compile("provided by '([^']+)'");
    private static final java.util.regex.Pattern MIXIN_ID = java.util.regex.Pattern.compile("\\$[a-z]{3}\\d{3}\\$([a-z0-9_.\\-]+)\\$");
    private static final java.util.regex.Pattern FRAME = java.util.regex.Pattern.compile("^\\s*(?:at\\s+(?:[\\w.\\-]+//)?|[Jj]\\s+\\d+\\s+(?:c[12]\\s+)?|[Jj]\\s+)([\\w$]+(?:\\.[\\w$]+)+)\\.[\\w$<>]+\\(");
    private static final String[] NOT_MODS = {"java.", "javax.", "jdk.", "sun.", "com.sun.", "net.minecraft.", "com.mojang.", "org.lwjgl.",
            "org.joml.", "it.unimi.", "com.google.", "io.netty.", "net.fabricmc.", "org.spongepowered.", "org.slf4j.", "org.apache.",
            "com.llamalad7.", "kotlin.", "kotlinx."};

    /**
     * Finds the mod a crash started in: Fabric's "provided by 'id'" first, then the stack frames of the deepest
     * "Caused by" (then the rest), where a mixin handler name carries its mod id and any other class is looked up in the
     * loaded mods' jars. Minecraft, Java, Fabric itself and libraries are skipped.
     */
    private Culprit culprit() {
        if (culpritDone) return culprit;
        culpritDone = true;
        try {
            String[] ls = text.split("\\R");
            int end = ls.length;
            for (int i = 0; i < ls.length; i++) if (ls[i].startsWith("-- Head --") || ls[i].startsWith("A detailed walkthrough") || ls[i].startsWith("Registers:")) { end = i; break; }
            for (int i = 0; i < end; i++) {
                var m = PROVIDED.matcher(ls[i]);
                if (m.find() && usable(m.group(1))) return culprit = named(m.group(1));
            }
            int lastCause = 0;
            for (int i = 0; i < end; i++) if (ls[i].startsWith("Caused by:")) lastCause = i;
            List<String> order = new ArrayList<>();
            for (int i = lastCause; i < end; i++) order.add(ls[i]);
            for (int i = 0; i < lastCause; i++) order.add(ls[i]);
            java.util.Map<String, String> classMods = new java.util.HashMap<>();
            for (String l : order) {
                var mx = MIXIN_ID.matcher(l);
                if (mx.find() && usable(mx.group(1))) return culprit = named(mx.group(1));
                var fm = FRAME.matcher(l);
                if (!fm.find()) continue;
                String cls = fm.group(1);
                if (skipped(cls)) continue;
                String id = classMods.computeIfAbsent(cls, KxCrashScreen::modOf);
                if (id != null && !id.isEmpty() && usable(id)) return culprit = named(id);
            }
        } catch (RuntimeException ignored) {
        }
        return null;
    }

    private static boolean skipped(String cls) {
        for (String p : NOT_MODS) if (cls.startsWith(p)) return true;
        return false;
    }

    private static boolean usable(String id) {
        return !(id.equals("minecraft") || id.equals("java") || id.equals("fabricloader") || id.equals("mixinextras")
                || id.startsWith("fabric-") || id.equals("fabric") || id.startsWith("fabric_") || id.equals("fabric-language-kotlin"));
    }

    /** The loaded top-level mod whose jar holds this class, or "" when none does. */
    private static String modOf(String cls) {
        String path = cls.replace('.', '/') + ".class";
        int dollar = path.indexOf('$');
        if (dollar > 0) path = path.substring(0, dollar) + ".class";
        for (var c : FabricLoader.getInstance().getAllMods()) {
            try {
                if (c.findPath(path).isEmpty()) continue;
            } catch (RuntimeException e) { continue; }
            var top = c;
            while (top.getContainingMod().isPresent()) top = top.getContainingMod().get();
            return top.getMetadata().getId();
        }
        return "";
    }

    private static Culprit named(String id) {
        String name = FabricLoader.getInstance().getModContainer(id).map(c -> c.getMetadata().getName()).orElse(id);
        return new Culprit(id, name);
    }

    /** The one-line error for the summary card. */
    private String headline() {
        if (isNative()) {
            String f = problematicFrame();
            return f.isEmpty() ? "Hard crash (Java stopped)" : "Hard crash in " + f.replaceFirst("^[A-Za-z]\\s+", "");
        }
        String err = error();
        return err.isEmpty() ? line("Description:") : err;
    }

    private String summary() {
        String loader = FabricLoader.getInstance().getModContainer("fabricloader").map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");
        return "Minecraft 1.21.11 · Krovex " + KxUpdateScreen.labelAndNumber() + " · Fabric Loader " + loader;
    }

    private int modCount() {
        return (int) FabricLoader.getInstance().getAllMods().stream().filter(m -> m.getContainingMod().isEmpty()).count();
    }

    /** Versions and the error only; the user folder is hidden. */
    private String safeReport() {
        List<String> out = new ArrayList<>();
        out.add(summary());
        out.add("Mods: " + modCount() + " loaded");
        Culprit c = culprit();
        if (c != null) out.add("Started in: " + c.name() + " (" + c.id() + ")");
        out.add("Time: " + line("Time:"));
        String[] ls = text.split("\\R");
        if (isNative()) {
            // hs_err: the "#" header (error + problematic frame), then the first Java frames; no registers, memory or environment
            out.add("Hard crash: " + report.getFileName());
            out.add("");
            int n = 0;
            for (String l : ls) { if (!l.startsWith("#")) { if (n > 0) break; continue; } out.add(l); n++; }
            boolean frames = false;
            int f = 0;
            for (String l : ls) {
                if (l.startsWith("Java frames")) { frames = true; out.add(""); out.add(l); continue; }
                if (!frames) continue;
                if (l.isBlank() || ++f > 20) break;
                out.add(l.replaceAll("\\s+@\\s+0x.*$", ""));
            }
        }
        if (!isNative()) out.add("Description: " + line("Description:"));
        out.add("");
        boolean on = false;
        int n = 0;
        for (String l : isNative() ? new String[0] : ls) {
            if (l.startsWith("Description:")) { on = true; continue; }
            if (!on) continue;
            if (l.startsWith("A detailed walkthrough") || l.startsWith("-- ")) break;
            if (l.isBlank() && n == 0) continue;
            out.add(l);
            if (++n >= 40) break;
        }
        String home = System.getProperty("user.home");
        String s = com.krovex.client.config.CrashLogCleaner.strip(String.join("\n", out));
        if (home != null && !home.isBlank()) s = s.replace(home, "~").replace(home.replace('\\', '/'), "~");
        return s;
    }

    @Override
    protected void ui() {
        float W = Kx.W, H = Kx.H, t = age();
        KxHost.background(0);
        Kx.rect(0, 0, W, H, 0, Kx.grad(180, 0x9946061E, 0xE0080218));
        float px = 400 + KxHost.ox(), pw = 640, pad = 26, w = pw - 2 * pad;
        List<String> cause = Kx.wrap(cause(), w - 32, 14, 500);
        float ph = pad + 26 + 12 + 36 + 6 + 42 + 14 + (16 + 18 + cause.size() * 21 + 14) + 14 + (14 + 4 * 19 + 14) + 14 + 40 + 14 + 52 * 2 + 10 + 14 + 36 + pad;
        float py = Math.max(30, Math.min(120, (H - ph) / 2));
        Kx.enter(t, .5f, 12, .97f, px + pw / 2, py + ph / 2);
        KxHost.panel(px, py, pw, ph);
        float x = px + pad, y = py + pad;
        Kx.chip("Crash", x, y, 0xFF991B1B, 11);
        y += 26 + 12;
        Kx.head("Minecraft crashed", x, y, 28, 500, 0xFFFFFFFF);
        y += 36 + 6;
        Kx.para("Krovex caught it and saved a report. Your world kept its last autosave.", x, y, w, 14, 500, 0xFFD6CCF7, 1.5f);
        y += 42 + 14;
        float ch = 16 + 18 + cause.size() * 21 + 14;
        Kx.glass(x, y, w, ch, 18);
        Kx.head("Likely cause", x + 16, y + 14, 12, 500, 0xFFFFFFFF);
        float cy = y + 14 + 20;
        for (String l : cause) { Kx.text(l, x + 16, cy, 14, 500, 0xFFFFFFFF); cy += 21; }
        y += ch + 14;
        float sh = 14 + 4 * 19 + 14;
        Kx.glass(x, y, w, sh, 18);
        String[] sum = {summary(), "Mods: " + modCount() + " loaded", "Report: " + (isNative() ? "" : "crash-reports/") + report.getFileName(), headline()};
        for (int i = 0; i < sum.length; i++) Kx.text(Kx.fit(sum[i], w - 32, 12, 600), x + 16, y + 14 + i * 19, 12, 600, 0xFFE6DEFB);
        y += sh + 14;
        Kx.para("The report holds game and mod versions and the error. It never includes your account, chat or sign-ins.", x, y, w, 13, 500, 0xFFD6CCF7, 1.5f);
        y += 40 + 14;
        float bw = (w - 10) / 2;
        if (KxHost.btn("crash-copy", "Copy report", x, y, bw, 52, true, true)) {
            MinecraftClient.getInstance().keyboard.setClipboard(safeReport());
            Kx.toast("Report copied");
        }
        if (KxHost.btn("crash-discord", "Open Discord support", x + bw + 10, y, bw, 52, false, true)) Util.getOperatingSystem().open(java.net.URI.create(DISCORD));
        y += 62;
        if (KxHost.btn("crash-folder", "Open crash folder", x, y, bw, 52, false, true)) Util.getOperatingSystem().open(isNative() ? FabricLoader.getInstance().getGameDir() : dir());
        if (KxHost.btn("crash-go", "Continue to title", x + bw + 10, y, bw, 52, false, true)) close();
        y += 52 + 14;
        String safe = "Continue in safe mode (Krovex menus off)";
        float sw = Kx.chipW(safe, 12);
        boolean over = Kx.hover("crash-safe", x + (w - sw) / 2, y, sw, 36);
        Kx.box(x + (w - sw) / 2, y, sw, 36, 8, Kx.solid(over ? 0xE02A1560 : 0xB81A0B3D), 1, 0x33FFFFFF);
        Kx.textC(safe, x + w / 2, y + 11, 12, 700, 0xFFFFFFFF, Kx.Font.BODY);
        if (Kx.area("crash-safe", x + (w - sw) / 2, y, sw, 36)) {
            KxPrefs p = KxPrefs.get();
            p.customMenu = false;
            p.save();
            Kx.toast("Krovex menus are off. Turn them on again at the top right: \"Title: Vanilla\"");
            KxHost.later(() -> MinecraftClient.getInstance().setScreen(new net.minecraft.client.gui.screen.TitleScreen()));
        }
        Kx.endEnter();
    }
}
