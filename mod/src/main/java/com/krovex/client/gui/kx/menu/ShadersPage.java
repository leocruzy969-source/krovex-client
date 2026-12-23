package com.krovex.client.gui.kx.menu;

import com.krovex.client.gui.kx.Kx;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Shaders: the Iris shader packs in the shaderpacks folder, like the Textures page. Pick one (Iris turns shaders on
 * and reloads), turn shaders off, open Iris's own pack settings, open the folder. Iris is reached by reflection
 * (net.irisshaders.iris.Iris + its IrisConfig, checked against iris-fabric 1.10.8+mc1.21.11), so Krovex runs without it.
 */
final class ShadersPage implements Page {
    private final MinecraftClient game = MinecraftClient.getInstance();
    private List<String> packs = new ArrayList<>();
    private long scannedAt;

    private static Class<?> iris() {
        try { return Class.forName("net.irisshaders.iris.Iris"); } catch (ClassNotFoundException | LinkageError e) { return null; }
    }

    private static Object call(Class<?> c, Object target, String name, Object... args) throws ReflectiveOperationException {
        for (Method m : c.getMethods())
            if (m.getName().equals(name) && m.getParameterCount() == args.length) return m.invoke(target, args);
        throw new NoSuchMethodException(name);
    }

    private Path dir(Class<?> iris) {
        try { return (Path) call(iris, null, "getShaderpacksDirectory"); }
        catch (ReflectiveOperationException | RuntimeException e) { return game.runDirectory.toPath().resolve("shaderpacks"); }
    }

    @Override public void shown() { scannedAt = 0; }

    private void scan(Class<?> iris) {
        List<String> out = new ArrayList<>();
        Path d = dir(iris);
        try (Stream<Path> s = Files.list(d)) {
            s.sorted().forEach(p -> {
                try {
                    if (Boolean.TRUE.equals(call(iris, null, "isValidToShowPack", p))) out.add(p.getFileName().toString());
                } catch (ReflectiveOperationException | RuntimeException e) {
                    String n = p.getFileName().toString();
                    if (Files.isDirectory(p) || n.toLowerCase(java.util.Locale.ROOT).endsWith(".zip")) out.add(n);
                }
            });
        } catch (Exception ignored) { }
        packs = out;
        scannedAt = System.nanoTime();
    }

    private static Object config(Class<?> iris) throws ReflectiveOperationException { return call(iris, null, "getIrisConfig"); }

    /** Picks a pack (null = shaders off), saves Iris's config and reloads, the same steps Iris's own screen takes. */
    private void use(Class<?> iris, String pack) {
        try {
            Object cfg = config(iris);
            if (pack != null) call(cfg.getClass(), cfg, "setShaderPackName", pack);
            call(cfg.getClass(), cfg, "setShadersEnabled", pack != null);
            call(cfg.getClass(), cfg, "save");
            call(iris, null, "reload");
            Kx.toast(pack == null ? "Shaders off" : "Using " + pack);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Kx.toastFailed("Iris could not load that pack");
        }
    }

    @Override
    public void draw(KxMenuScreen menu, float x, float y, float w, float h, float t) {
        Class<?> iris = iris();
        if (iris == null) {
            Kx.enter(t, .5f, 12, .97f, x + w / 2, y + 80);
            Kx.glass(x, y, w, 150, 22);
            Kx.head("Iris is not installed", x + 22, y + 22, 18, 500, 0xFFFFFFFF);
            Kx.para("Shader packs need the Iris mod. Add Iris (made for Minecraft 1.21.11) to this instance from the launcher's Explore tab, "
                    + "then restart the game and your packs show up here.", x + 22, y + 58, w - 44, Kx.sz(13), 500, Kx.SUB, 1.5f);
            Kx.endEnter();
            return;
        }
        if (scannedAt == 0 || System.nanoTime() - scannedAt > 3_000_000_000L) scan(iris);
        String current = null;
        boolean enabled = false;
        try {
            Object cfg = config(iris);
            Object name = call(cfg.getClass(), cfg, "getShaderPackName");
            if (name instanceof Optional<?> o && o.isPresent()) current = String.valueOf(o.get());
            enabled = Boolean.TRUE.equals(call(cfg.getClass(), cfg, "areShadersEnabled"));
        } catch (ReflectiveOperationException | RuntimeException ignored) { }

        // toolbar
        float bx = x;
        Kx.text(enabled && current != null ? "Using " + current : "Shaders are off", x, y + 14, Kx.sz(14), 700, 0xFFFFFFFF);
        float rx = x + w;
        float fw = Ui.pillW("Open folder");
        rx -= fw;
        if (Ui.smallPill("sh-folder", "Open folder", rx, y, fw, 44)) {
            try {
                Path d = dir(iris);
                Files.createDirectories(d);
                net.minecraft.util.Util.getOperatingSystem().open(d);
            } catch (Exception e) { Kx.toastFailed("Could not open the folder"); }
        }
        if (enabled && current != null) {
            float sw = Ui.pillW("Pack settings");
            rx -= 8 + sw;
            if (Ui.smallPill("sh-settings", "Pack settings", rx, y, sw, 44)) openIrisScreen();
            float ow = Ui.pillW("Turn shaders off");
            rx -= 8 + ow;
            if (Ui.smallPill("sh-off", "Turn shaders off", rx, y, ow, 44)) use(iris, null);
        }

        float ly = y + 44 + 12, lh = y + h - ly, rh = 70;
        float off = Kx.beginScroll("sh-list", x - 4, ly - 4, w + 8, lh + 8, Math.max(1, packs.size()) * (rh + 12) + 90);
        float ry = ly - off;
        if (packs.isEmpty()) {
            Kx.glass(x, ry, w, rh, 22);
            Kx.text("No shader packs yet", x + 18, ry + rh / 2 - 18, 15, 800, 0xFFFFFFFF);
            Kx.text("Put .zip shader packs in the shaderpacks folder (Open folder), then come back here.", x + 18, ry + rh / 2 + 2, Kx.sz(13), 500, Kx.SUB);
            ry += rh + 12;
        }
        for (int i = 0; i < packs.size(); i++) {
            String p = packs.get(i);
            boolean using = enabled && p.equals(current);
            Kx.enter(t - Math.min(i * .045f, .6f), .5f, 12, .97f, x + w / 2, ry + rh / 2);
            Kx.glass(x, ry, w, rh, 22);
            if (using) Kx.outline(x, ry, w, rh, 22, 2, 0xFFC4B5FD);
            String shown = p.toLowerCase(java.util.Locale.ROOT).endsWith(".zip") ? p.substring(0, p.length() - 4) : p;
            Kx.text(Kx.fit(shown, w - 220, 15, 800), x + 18, ry + rh / 2 - 18, 15, 800, 0xFFFFFFFF);
            Kx.text(using ? "In use" : p.toLowerCase(java.util.Locale.ROOT).endsWith(".zip") ? "Shader pack (.zip)" : "Shader pack (folder)",
                    x + 18, ry + rh / 2 + 2, Kx.sz(13), 500, Kx.SUB);
            String label = using ? "In use" : "Use";
            float uw = Math.max(90, Ui.pillW(label));
            if (using) Ui.smallPill("sh-use-" + i, label, x + w - 18 - uw, ry + (rh - 44) / 2, uw, 44);
            else if (Ui.whitePill("sh-use-" + i, label, x + w - 18 - uw, ry + (rh - 44) / 2, uw, 44)) use(iris, p);
            Kx.endEnter();
            ry += rh + 12;
        }
        Kx.para("Shaders use a lot of your graphics card. If the game gets slow, turn them off here or pick a lighter pack.",
                x + 4, ry + 4, w - 8, Kx.sz(12), 500, Kx.SUB, 1.5f);
        Kx.endScroll();
    }

    /** Iris's own shader pack screen (pack options), through its public API. */
    private void openIrisScreen() {
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            Object inst = api.getMethod("getInstance").invoke(null);
            Object screen = api.getMethod("openMainIrisScreenObj", Object.class).invoke(inst, game.currentScreen);
            if (screen instanceof Screen s) game.setScreen(s);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Kx.toastFailed("Could not open Iris's settings");
        }
    }
}
