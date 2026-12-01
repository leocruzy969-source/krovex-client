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
    private static final String DISCORD = "https://discord.gg/HZk2wXyQRu";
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

    /** A crash report newer than the last one shown, or null. The very first check only remembers the newest one. */
    public static Path pending() {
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
        String t = text.toLowerCase(Locale.ROOT);
        if (t.contains("outofmemoryerror")) return "The game ran out of memory. Give the instance more memory in the launcher, or use fewer mods or a lower render distance.";
        if (t.contains("manually triggered debug crash")) return "The crash was started on purpose (F3 + C held for 10 seconds). Nothing is broken.";
        if (t.contains("mixin apply failed") || t.contains("mixinapplyerror") || t.contains("incompatible mod set")) return "A mod could not load into the game. One of your mods is made for another version or does not work with another mod.";
        if (t.contains("glfw") || t.contains("opengl") || t.contains("gl error") || t.contains("nvoglv") || t.contains("atio6axx") || t.contains("ig9icd")) return "A graphics driver problem. Updating your graphics driver usually fixes this.";
        if (t.contains("com.krovex")) return "Something in Krovex went wrong. Please send the report on Discord so it can be fixed.";
        return "The report below names the error. If it keeps happening, send it on Discord.";
    }

    private String summary() {
        String loader = FabricLoader.getInstance().getModContainer("fabricloader").map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");
        return "Minecraft 1.21.11 · Krovex " + KxUpdateScreen.version() + " · Fabric Loader " + loader;
    }

    private int modCount() {
        return (int) FabricLoader.getInstance().getAllMods().stream().filter(m -> m.getContainingMod().isEmpty()).count();
    }

    /** Versions and the error only; the user folder is hidden. */
    private String safeReport() {
        List<String> out = new ArrayList<>();
        out.add(summary());
        out.add("Mods: " + modCount() + " loaded");
        out.add("Time: " + line("Time:"));
        out.add("Description: " + line("Description:"));
        out.add("");
        String[] ls = text.split("\\R");
        boolean on = false;
        int n = 0;
        for (String l : ls) {
            if (l.startsWith("Description:")) { on = true; continue; }
            if (!on) continue;
            if (l.startsWith("A detailed walkthrough") || l.startsWith("-- ")) break;
            if (l.isBlank() && n == 0) continue;
            out.add(l);
            if (++n >= 40) break;
        }
        String home = System.getProperty("user.home");
        String s = String.join("\n", out);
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
        String err = error();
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
        String[] sum = {summary(), "Mods: " + modCount() + " loaded", "Report: crash-reports/" + report.getFileName(), err.isEmpty() ? line("Description:") : err};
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
        if (KxHost.btn("crash-folder", "Open crash folder", x, y, bw, 52, false, true)) Util.getOperatingSystem().open(dir());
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
            Kx.toast("Custom menu is off. Turn it on again with the corner switch.");
            KxHost.later(() -> MinecraftClient.getInstance().setScreen(new net.minecraft.client.gui.screen.TitleScreen()));
        }
        Kx.endEnter();
        KxCorner.draw(this);
    }
}
