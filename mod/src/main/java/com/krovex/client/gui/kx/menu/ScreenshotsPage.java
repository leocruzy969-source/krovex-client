package com.krovex.client.gui.kx.menu;

import com.krovex.client.gui.kx.Kx;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * Screenshots (Main.dc.html isShots): a 4-column grid of your screenshots (newest first, or oldest: the old tab's
 * sort), click one to open it, "Open folder". Thumbnails are loaded off the render thread, scaled down, and freed when
 * the page is left. Empty state from States.dc.html.
 */
final class ScreenshotsPage implements Page {
    private List<Path> files = List.of();
    private boolean newest = true;
    private final Map<Path, Identifier> thumbs = new ConcurrentHashMap<>();
    private final Map<Path, int[]> sizes = new ConcurrentHashMap<>();
    private final Map<Path, Boolean> loading = new ConcurrentHashMap<>();
    private int counter;
    private int seenSaves = com.krovex.client.gui.kx.screens.KxScreenshotEditor.saves();

    private static Path dir() { return MinecraftClient.getInstance().runDirectory.toPath().resolve("screenshots"); }

    @Override
    public void shown() {
        try (Stream<Path> s = Files.list(dir())) {
            files = s.filter(p -> p.toString().toLowerCase().endsWith(".png")).sorted(Comparator.comparingLong(ScreenshotsPage::time).reversed()).toList();
        } catch (Exception e) { files = List.of(); }
    }

    private static long time(Path p) { try { return Files.getLastModifiedTime(p).toMillis(); } catch (Exception e) { return 0; } }

    @Override
    public void draw(KxMenuScreen menu, float x, float y, float w, float h, float t) {
        int saves = com.krovex.client.gui.kx.screens.KxScreenshotEditor.saves();
        if (saves != seenSaves) { seenSaves = saves; shown(); }      // the editor saved a copy: list the folder again
        if (files.isEmpty()) {
            if (Ui.state("shots-empty", "Screenshots · empty", false, "No screenshots yet",
                    "Press F2 in game to take one. They appear here automatically.", "Open screenshots folder", x + w / 2, y + h * .4f, 420))
                openFolder();
            return;
        }
        if (Ui.tabPill("shots-new", "Newest first", x, y, 44, newest)) newest = true;
        if (Ui.tabPill("shots-old", "Oldest first", x + Ui.pillW("Newest first") + 8, y, 44, !newest)) newest = false;
        float ow = Ui.pillW("Open folder");
        if (Ui.smallPill("shots-folder", "Open folder", x + w - ow, y, ow, 44)) openFolder();
        Kx.textR(files.size() + (files.size() == 1 ? " screenshot" : " screenshots"), x + w - ow - 14, y + 14, Kx.sz(13), 500, Kx.SUB);
        List<Path> list = newest ? files : files.reversed();
        float gy = y + 44 + 14, gh = y + h - gy;
        float cw = (w - 3 * 14) / 4, ch = Math.max(110, (gh - 2 * 14) / 3);
        int rows = (list.size() + 3) / 4;
        float off = Kx.beginScroll("shots-grid", x - 4, gy - 4, w + 8, gh + 8, rows * (ch + 14) + 8);
        for (int i = 0; i < list.size(); i++) {
            Path p = list.get(i);
            float cx = x + (i % 4) * (cw + 14), cy = gy + (i / 4) * (ch + 14) - off;
            if (cy + ch < gy - 200 || cy > gy + gh + 200) continue;          // only near the view
            Kx.enter(t - Math.min(i * .045f, .6f), .5f, 12, .97f, cx + cw / 2, cy + ch / 2);
            boolean over = Kx.hover("shot-" + i, cx, cy, cw, ch);
            Kx.glass(cx, cy, cw, ch, 18);
            Identifier id = thumbs.get(p);
            if (id == null) { load(p); Kx.textC("Loading…", cx + cw / 2, cy + ch / 2 - 7, Kx.sz(13), 500, Kx.SUB, Kx.Font.BODY); }
            else {
                int[] sz = sizes.get(p);
                // cover-fit the picture into the tile (a picture of the game: never recoloured)
                Kx.clip(cx + 4, cy + 4, cw - 8, ch - 8);
                float scale = Math.max((cw - 8) / sz[0], (ch - 8) / sz[1]);
                float iw = sz[0] * scale, ih = sz[1] * scale;
                var m = Kx.c.getMatrices();
                m.pushMatrix();
                m.translate(Kx.px(cx + 4 + (cw - 8 - iw) / 2), Kx.px(cy + 4 + (ch - 8 - ih) / 2));
                m.scale(Kx.px(iw) / sz[0], Kx.px(ih) / sz[1]);
                Kx.c.drawTexture(RenderPipelines.GUI_TEXTURED, id, 0, 0, 0f, 0f, sz[0], sz[1], sz[0], sz[1], Kx.raw(0xFFFFFFFF));
                m.popMatrix();
                Kx.unclip();
            }
            if (Kx.fade("shot-" + i + "#h", over, .15f) > 0) Kx.outline(cx, cy, cw, ch, 18, 2, 0xCCFFFFFF);
            if (over) Kx.tip(p.getFileName().toString(), cx + 12, cy, false);
            // Edit (crop / blur) sits on the tile while it is hovered; it takes the click before the tile does
            if ((over || Kx.isActive("shot-edit-" + i)) && id != null
                    && Kx.pill("shot-edit-" + i, "Edit", cx + cw - 10 - 76, cy + ch - 10 - 34, 76, 34, Kx.Pill.DARK))
                com.krovex.client.gui.kx.screens.KxScreenshotEditor.open(menu, p.toFile());
            if (Kx.area("shot-" + i, cx, cy, cw, ch)) {
                try { net.minecraft.util.Util.getOperatingSystem().open(p); } catch (Exception e) { Kx.toastFailed("Could not open the picture"); }
            }
            Kx.endEnter();
        }
        Kx.endScroll();
    }

    private void load(Path p) {
        if (loading.putIfAbsent(p, true) != null) return;
        Thread th = new Thread(() -> {
            try (InputStream in = Files.newInputStream(p)) {
                NativeImage full = NativeImage.read(in);
                int tw = Math.min(320, full.getWidth()), th2 = Math.max(1, full.getHeight() * tw / full.getWidth());
                NativeImage small = new NativeImage(tw, th2, false);
                full.resizeSubRectTo(0, 0, full.getWidth(), full.getHeight(), small);
                full.close();
                MinecraftClient.getInstance().execute(() -> {
                    Identifier id = Identifier.of("krovex-client", "shot/" + (counter++));
                    MinecraftClient.getInstance().getTextureManager().registerTexture(id, new NativeImageBackedTexture(() -> "krovex_shot", small));
                    sizes.put(p, new int[] {tw, th2});
                    thumbs.put(p, id);
                });
            } catch (Exception ignored) { }
        }, "krovex-thumb");
        th.setDaemon(true);
        th.start();
    }

    /** Frees every thumbnail (called when the menu closes or the page is left for good). */
    void free() {
        var tm = MinecraftClient.getInstance().getTextureManager();
        for (Identifier id : new ArrayList<>(thumbs.values())) tm.destroyTexture(id);
        thumbs.clear();
        sizes.clear();
        loading.clear();
    }

    private static void openFolder() {
        try { Files.createDirectories(dir()); net.minecraft.util.Util.getOperatingSystem().open(dir()); }
        catch (Exception e) { Kx.toastFailed("Could not open the folder"); }
    }
}
