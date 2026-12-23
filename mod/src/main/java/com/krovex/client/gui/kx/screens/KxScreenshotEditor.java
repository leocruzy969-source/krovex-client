package com.krovex.client.gui.kx.screens;

import com.krovex.client.KrovexConfigPaths;
import com.krovex.client.features.ScreenshotTools;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPrefs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Screenshot editor: crop (a rectangle with handles) and blur (one or more rectangles that get pixelated so names can't
 * be read, each with its own strength), Undo, Reset, Copy to the clipboard and Save copy ("name-edited.png" next to the
 * original). The original file is only ever READ. The picture shown is a preview texture (at most 1920 x 1200) that a
 * worker thread rebuilds when the blur rectangles change; the full-size result is made on a worker thread only for
 * Copy / Save copy.
 */
public final class KxScreenshotEditor extends Screen {
    private static final AtomicInteger SAVES = new AtomicInteger(), IDS = new AtomicInteger();
    /** Counts saved copies, so the Screenshots page knows when to list its folder again. */
    public static int saves() { return SAVES.get(); }
    private static final int NONE = 0, NEW_CROP = 1, MOVE_CROP = 2, HANDLE = 3, NEW_BLUR = 4, MOVE_BLUR = 5;
    private static final int MIN_CROP = 8, MIN_BLUR = 6;
    private final Screen back;
    private final File file;
    private final long openedAt = System.nanoTime();

    // the picture (set on the client thread once the loader is done)
    private int imgW, imgH, pvW, pvH;
    private int[] base;                              // preview pixels without any blur
    private Identifier tex;
    private NativeImageBackedTexture texture;
    private String error;
    private boolean closed;
    private int wanted, built;
    private boolean building;
    private String busy;

    // what the player made
    private int cropX, cropY, cropW, cropH;
    private final List<int[]> blurs = new ArrayList<>();   // {x, y, w, h, strength 1..10} in picture pixels
    private int selected = -1;
    private final Deque<Object[]> undo = new ArrayDeque<>();
    private boolean blurTool;
    private int strength = 5;
    private boolean sliderGesture;

    // the drag in progress (picture pixels)
    private int drag = NONE, handle;
    private float anchorX, anchorY, offX, offY;
    private int[] temp;
    private boolean dragChanged;

    // where the picture is on screen (design units), from the last frame
    private float ix, iy, is = 1, canvasX, canvasY, canvasW, canvasH;
    public KxScreenshotEditor(Screen back, File file) {
        super(Text.literal("Edit screenshot"));
        this.back = back;
        this.file = file;
        load();
    }

    /** Opens the editor for {@code file} after the current frame / click handler. */
    public static void open(Screen back, File file) {
        MinecraftClient mc = MinecraftClient.getInstance();
        mc.send(() -> mc.setScreen(new KxScreenshotEditor(back, file)));
    }

    // ------------------------------------------------------------------ loading and the preview texture
    private void load() {
        MinecraftClient mc = MinecraftClient.getInstance();
        Thread th = new Thread(() -> {
            try (InputStream in = Files.newInputStream(file.toPath())) {
                NativeImage full = NativeImage.read(in);
                int w = full.getWidth(), h = full.getHeight();
                int[] px = full.copyPixelsArgb();
                full.close();
                float f = Math.max(1f, Math.max(w / 1920f, h / 1200f));
                int pw = Math.max(1, Math.round(w / f)), ph = Math.max(1, Math.round(h / f));
                int[] small = pw == w && ph == h ? px : downscale(px, w, h, pw, ph);
                NativeImage img = toImage(small, pw, ph);
                mc.execute(() -> {
                    if (closed) { img.close(); return; }
                    imgW = w; imgH = h; pvW = pw; pvH = ph;
                    base = small;
                    cropX = 0; cropY = 0; cropW = w; cropH = h;
                    texture = new NativeImageBackedTexture(() -> "krovex_shot_edit", img);
                    tex = Identifier.of("krovex-client", "shot_edit/" + IDS.incrementAndGet());
                    mc.getTextureManager().registerTexture(tex, texture);
                });
            } catch (Exception | OutOfMemoryError e) {
                mc.execute(() -> error = "Could not open the picture");
            }
        }, "krovex-shot-edit-load");
        th.setDaemon(true);
        th.start();
    }

    private static int[] downscale(int[] src, int w, int h, int pw, int ph) {
        int[] out = new int[pw * ph];
        float fx = w / (float) pw, fy = h / (float) ph;
        for (int y = 0; y < ph; y++) {
            int y0 = Math.min(h - 1, (int) (y * fy)), y1 = Math.min(h, Math.max(y0 + 1, (int) ((y + 1) * fy)));
            for (int x = 0; x < pw; x++) {
                int x0 = Math.min(w - 1, (int) (x * fx)), x1 = Math.min(w, Math.max(x0 + 1, (int) ((x + 1) * fx)));
                out[y * pw + x] = average(src, w, x0, y0, x1, y1);
            }
        }
        return out;
    }

    private static int average(int[] px, int w, int x0, int y0, int x1, int y1) {
        long r = 0, g = 0, b = 0;
        int n = 0;
        for (int y = y0; y < y1; y++) {
            int row = y * w;
            for (int x = x0; x < x1; x++) {
                int c = px[row + x];
                r += c >> 16 & 255; g += c >> 8 & 255; b += c & 255;
                n++;
            }
        }
        if (n == 0) return 0xFF000000;
        return 0xFF000000 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
    }

    private static NativeImage toImage(int[] px, int w, int h) {
        NativeImage img = new NativeImage(w, h, false);
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) img.setColorArgb(x, y, px[row + x] | 0xFF000000);
        }
        return img;
    }

    /** Pixelates the rectangle: squares of {@code block} pixels, each filled with its average colour. */
    private static void pixelate(int[] px, int w, int h, float rx, float ry, float rw, float rh, float block) {
        int x0 = Math.clamp((int) Math.floor(rx), 0, w), y0 = Math.clamp((int) Math.floor(ry), 0, h);
        int x1 = Math.clamp((int) Math.ceil(rx + rw), 0, w), y1 = Math.clamp((int) Math.ceil(ry + rh), 0, h);
        block = Math.max(1f, block);
        for (int j = 0; ; j++) {
            int ay = Math.round(y0 + j * block), by = Math.min(y1, Math.round(y0 + (j + 1) * block));
            if (ay >= y1) break;
            if (by <= ay) continue;
            for (int i = 0; ; i++) {
                int ax = Math.round(x0 + i * block), bx = Math.min(x1, Math.round(x0 + (i + 1) * block));
                if (ax >= x1) break;
                if (bx <= ax) continue;
                int c = average(px, w, ax, ay, bx, by);
                for (int y = ay; y < by; y++) java.util.Arrays.fill(px, y * w + ax, y * w + bx, c);
            }
        }
    }

    /** Block size in picture pixels for a strength of 1..10 (bigger pictures get bigger blocks, so text stays unreadable). */
    private static float block(int strength, int pictureHeight) {
        return (4 + 4 * strength) * Math.max(1f, pictureHeight / 1080f);
    }

    private static List<int[]> copy(List<int[]> list) {
        List<int[]> out = new ArrayList<>(list.size());
        for (int[] b : list) out.add(b.clone());
        return out;
    }

    /** Asks for a new preview with the current blur rectangles (built on a worker thread, one at a time). */
    private void rebuild() {
        wanted++;
        if (building || base == null) return;
        building = true;
        startBuild();
    }

    private void startBuild() {
        final int version = wanted, w = pvW, h = pvH, fullH = imgH;
        final float k = pvW / (float) imgW;
        final int[] src = base;
        final List<int[]> ops = copy(blurs);
        MinecraftClient mc = MinecraftClient.getInstance();
        Thread th = new Thread(() -> {
            NativeImage img;
            try {
                int[] px = src.clone();
                for (int[] b : ops) pixelate(px, w, h, b[0] * k, b[1] * k, b[2] * k, b[3] * k, block(b[4], fullH) * k);
                img = toImage(px, w, h);
            } catch (RuntimeException | OutOfMemoryError e) {
                mc.execute(() -> building = false);
                return;
            }
            mc.execute(() -> {
                if (closed || texture == null) { img.close(); building = false; return; }
                texture.setImage(img);                    // closes the picture it replaces
                texture.upload();
                built = version;
                if (wanted != version) startBuild(); else building = false;
            });
        }, "krovex-shot-edit-preview");
        th.setDaemon(true);
        th.start();
    }

    // ------------------------------------------------------------------ undo
    private Object[] snapshot() { return new Object[] {new int[] {cropX, cropY, cropW, cropH, selected}, copy(blurs)}; }
    private void remember() {
        undo.push(snapshot());
        while (undo.size() > 60) undo.removeLast();
    }

    @SuppressWarnings("unchecked")
    private void undo() {
        if (undo.isEmpty() || drag != NONE) return;
        Object[] s = undo.pop();
        int[] c = (int[]) s[0];
        cropX = c[0]; cropY = c[1]; cropW = c[2]; cropH = c[3];
        blurs.clear();
        blurs.addAll((List<int[]>) s[1]);
        selected = c[4] < blurs.size() ? c[4] : -1;
        rebuild();
    }

    private void reset() {
        if (!edited()) return;
        remember();
        cropX = 0; cropY = 0; cropW = imgW; cropH = imgH;
        blurs.clear();
        selected = -1;
        rebuild();
    }

    private boolean edited() { return !blurs.isEmpty() || cropX != 0 || cropY != 0 || cropW != imgW || cropH != imgH; }

    // ------------------------------------------------------------------ frame
    @Override
    public void render(DrawContext context, int mx, int my, float delta) {
        if (client != null && client.world != null && !KxPrefs.get().reduceBlur) context.applyBlur();
        KxHost.render(this, context, mx, my, 900f, this::ui);
    }

    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }
    private void ui() {
        float t = (System.nanoTime() - openedAt) / 1e9f;
        if (client != null && client.world != null) Kx.rect(0, 0, Kx.W, Kx.H, 0, 0xCC12072B);
        else KxHost.background(.45f);
        float pad = 24, px = 36, py = 28, pw = Kx.W - 72, ph = Kx.H - 56;
        Kx.enter(t, .45f, 12, .97f, px + pw / 2, py + ph / 2);
        KxHost.panel(px, py, pw, ph);
        float rw = 300, rx = px + pw - pad - rw, x = px + pad, y = py + pad;
        KxHost.title("Edit screenshot", Kx.fit(file.getName(), rx - x - 20, 13, 500), x, y);
        canvasX = x;
        canvasY = y + 54 + 14;
        canvasW = rx - 20 - x;
        canvasH = py + ph - pad - canvasY;
        fill(canvasX, canvasY, canvasW, canvasH, 0x66000000);
        if (tex == null) {
            String msg = error != null ? error : "Loading\u2026";
            Kx.textC(msg, canvasX + canvasW / 2, canvasY + canvasH / 2 - 8, 15, 600, 0xFFD6CCF7, Kx.Font.BODY);
        } else {
            canvas();
        }
        side(rx, y, rw, py + ph - pad);
        Kx.endEnter();
    }

    private void canvas() {
        is = Math.min(canvasW / imgW, canvasH / imgH);
        float dw = imgW * is, dh = imgH * is;
        ix = canvasX + (canvasW - dw) / 2;
        iy = canvasY + (canvasH - dh) / 2;
        dragStep();
        var m = Kx.c.getMatrices();
        m.pushMatrix();
        m.translate(Kx.px(ix), Kx.px(iy));
        m.scale(Kx.px(dw) / pvW, Kx.px(dh) / pvH);
        Kx.c.drawTexture(RenderPipelines.GUI_TEXTURED, tex, 0, 0, 0f, 0f, pvW, pvH, pvW, pvH, Kx.raw(0xFFFFFFFF));
        m.popMatrix();
        // blur rectangles
        for (int i = 0; i < blurs.size(); i++) {
            int[] b = blurs.get(i);
            boolean sel = i == selected && blurTool;
            if (built != wanted || (drag == MOVE_BLUR && sel)) fillImg(b[0], b[1], b[2], b[3], 0x55000000);   // not in the preview yet
            frameImg(b[0], b[1], b[2], b[3], sel ? 0xFFFFFFFF : blurTool ? 0xB3C4B5FD : 0x59C4B5FD, sel ? 2 : 1);
        }
        if (temp != null) {
            fillImg(temp[0], temp[1], temp[2], temp[3], 0x66C4B5FD);
            frameImg(temp[0], temp[1], temp[2], temp[3], 0xFFFFFFFF, 2);
        }
        // crop: dim what is cut away, frame, thirds while dragging, handles
        boolean cropped = cropX != 0 || cropY != 0 || cropW != imgW || cropH != imgH;
        if (cropped) {
            int dim = 0xA6000000;
            fillImg(0, 0, imgW, cropY, dim);
            fillImg(0, cropY + cropH, imgW, imgH - cropY - cropH, dim);
            fillImg(0, cropY, cropX, cropH, dim);
            fillImg(cropX + cropW, cropY, imgW - cropX - cropW, cropH, dim);
        }
        if (!blurTool || cropped) frameImg(cropX, cropY, cropW, cropH, blurTool ? 0x80FFFFFF : 0xFFFFFFFF, blurTool ? 1 : 2);
        if (!blurTool) {
            if (drag == NEW_CROP || drag == MOVE_CROP || drag == HANDLE) {
                for (int i = 1; i < 3; i++) {
                    fill(sx(cropX + cropW * i / 3f) - .5f, sy(cropY), 1, cropH * is, 0x59FFFFFF);
                    fill(sx(cropX), sy(cropY + cropH * i / 3f) - .5f, cropW * is, 1, 0x59FFFFFF);
                }
            }
            for (int hnd = 0; hnd < 8; hnd++) {
                float hx = handleX(hnd), hy = handleY(hnd);
                fill(hx - 6, hy - 6, 12, 12, 0xFF1A0B3D);
                fill(hx - 4.5f, hy - 4.5f, 9, 9, 0xFFFFFFFF);
            }
        }
        if (drag != NONE) {
            int[] r = drag == NEW_BLUR ? temp : drag == MOVE_BLUR && selected >= 0 && selected < blurs.size() ? blurs.get(selected)
                    : new int[] {cropX, cropY, cropW, cropH};
            if (r != null) {
                String label = r[2] + " x " + r[3];
                float lw = Kx.textW(label, 12, 700) + 14;
                float lx = Math.clamp(sx(r[0]), canvasX, Math.max(canvasX, canvasX + canvasW - lw));
                float ly = sy(r[1]) - 26 < canvasY ? sy(r[1]) + 6 : sy(r[1]) - 26;
                fill(lx, ly, lw, 20, 0xD9000000);
                Kx.text(label, lx + 7, ly + 4, 12, 700, 0xFFFFFFFF);
            }
        }
    }

    private void side(float x, float top, float w, float bottom) {
        boolean ready = tex != null && busy == null;
        float y = top, half = (w - 8) / 2;
        Kx.text("Tool", x, y, 13, 800, 0xFFFFFFFF);
        y += 24;
        if (Kx.pill("se-crop", "Crop", x, y, half, 44, blurTool ? Kx.Pill.GLASS : Kx.Pill.PRIMARY)) blurTool = false;
        if (Kx.pill("se-blur", "Blur", x + half + 8, y, half, 44, blurTool ? Kx.Pill.PRIMARY : Kx.Pill.GLASS)) blurTool = true;
        y += 56;
        if (!blurTool) {
            Kx.glass(x, y, w, 150, 16);
            Kx.text("Crop", x + 14, y + 12, 14, 800, 0xFFFFFFFF);
            String size = tex == null ? "" : cropW + " x " + cropH;
            if (!size.isEmpty()) Kx.chip(size, x + w - 14 - Kx.chipW(size, 11), y + 9);
            Kx.para("Drag on the picture to choose the part to keep. Drag a handle to change it, or drag inside it to move it.",
                    x + 14, y + 40, w - 28, 12, 500, 0xFFD6CCF7, 1.4f);
            boolean cropped = tex != null && (cropX != 0 || cropY != 0 || cropW != imgW || cropH != imgH);
            if (Kx.pill("se-whole", "Whole picture", x + 14, y + 150 - 14 - 36, w - 28, 36, Kx.Pill.SOFT, 18, ready && cropped)) {
                remember();
                cropX = 0; cropY = 0; cropW = imgW; cropH = imgH;
            }
            y += 160;
        } else {
            Kx.glass(x, y, w, 196, 16);
            Kx.text("Blur", x + 14, y + 12, 14, 800, 0xFFFFFFFF);
            String count = blurs.size() + (blurs.size() == 1 ? " area" : " areas");
            Kx.chip(count, x + w - 14 - Kx.chipW(count, 11), y + 9);
            Kx.para("Drag over a name or anything else to hide. Click an area to pick it, drag it to move it, right click to remove it.",
                    x + 14, y + 40, w - 28, 12, 500, 0xFFD6CCF7, 1.4f);
            boolean has = selected >= 0 && selected < blurs.size();
            int now = has ? blurs.get(selected)[4] : strength;
            Kx.text("Strength", x + 14, y + 108, 13, 800, 0xFFFFFFFF);
            String sv = Integer.toString(now);
            Kx.chip(sv, x + w - 14 - Kx.chipW(sv, 11), y + 104);
            int nv = Math.round(Kx.slider("se-strength", x + 14, y + 130, w - 28, 36, 1, 10, 1, now));
            if (nv != now && busy == null) {
                if (has) {
                    if (!sliderGesture) remember();
                    blurs.get(selected)[4] = nv;
                    rebuild();
                }
                strength = nv;
                sliderGesture = true;
            }
            if (!Kx.dragging("se-strength")) sliderGesture = false;
            y += 206;
            if (Kx.pill("se-remove", "Remove this area", x, y, w, 40, Kx.Pill.SOFT, 20, ready && has)) removeBlur(selected);
            y += 50;
        }
        if (Kx.pill("se-undo", "Undo", x, y, half, 44, Kx.Pill.GLASS, 22, ready && !undo.isEmpty())) undo();
        if (Kx.pill("se-reset", "Reset", x + half + 8, y, half, 44, Kx.Pill.GLASS, 22, ready && edited())) reset();
        y += 56;
        if (tex != null) {
            Kx.para("Your original screenshot is never changed. Save copy makes a new picture next to it.",
                    x, y, w, 12, 500, 0xFFD6CCF7, 1.4f);
        }
        float by = bottom - 48;
        if (KxHost.btn("se-cancel", "Cancel", x, by, half, 48, false, true)) close();
        if (KxHost.btn("se-save", "Save copy", x + half + 8, by, half, 48, true, ready)) export(false);
        by -= 56;
        if (KxHost.btn("se-copy", "Copy to clipboard", x, by, w, 48, false, ready)) export(true);
        if (busy != null) Kx.textC(busy, x + w / 2, by - 26, 13, 600, 0xFFD6CCF7, Kx.Font.BODY);
    }

    // ------------------------------------------------------------------ drawing helpers (plain quads: sizes change every frame)
    private float sx(float imageX) { return ix + imageX * is; }
    private float sy(float imageY) { return iy + imageY * is; }
    private static void fill(float x, float y, float w, float h, int argb) {
        int x0 = Math.round(Kx.px(x)), y0 = Math.round(Kx.px(y)), x1 = Math.round(Kx.px(x + w)), y1 = Math.round(Kx.px(y + h));
        if (x1 <= x0) x1 = x0 + 1;
        if (y1 <= y0) y1 = y0 + 1;
        Kx.c.fill(x0, y0, x1, y1, Kx.raw(argb));
    }

    private void fillImg(float x, float y, float w, float h, int argb) {
        if (w <= 0 || h <= 0) return;
        fill(sx(x), sy(y), w * is, h * is, argb);
    }

    private void frameImg(float x, float y, float w, float h, int argb, float thick) {
        float t = thick / Math.max(.05f, Kx.u) * Math.max(1f, Math.round(Kx.u));   // whole screen pixels
        float l = sx(x), tp = sy(y), dw = w * is, dh = h * is;
        fill(l - t, tp - t, dw + 2 * t, t, argb);
        fill(l - t, tp + dh, dw + 2 * t, t, argb);
        fill(l - t, tp, t, dh, argb);
        fill(l + dw, tp, t, dh, argb);
    }

    /** Handles 0..7: corners (0 top left, 1 top right, 2 bottom left, 3 bottom right), then top, bottom, left, right. */
    private float handleX(int hnd) {
        return switch (hnd) { case 0, 2, 6 -> sx(cropX); case 1, 3, 7 -> sx(cropX + cropW); default -> sx(cropX + cropW / 2f); };
    }

    private float handleY(int hnd) {
        return switch (hnd) { case 0, 1, 4 -> sy(cropY); case 2, 3, 5 -> sy(cropY + cropH); default -> sy(cropY + cropH / 2f); };
    }

    // ------------------------------------------------------------------ mouse on the picture
    private float designX(double guiX) { return (float) (guiX * Kx.guiScale() / Kx.u); }
    private float designY(double guiY) { return (float) (guiY * Kx.guiScale() / Kx.u); }
    private float imgX(float designX) { return Math.clamp((designX - ix) / is, 0f, imgW); }
    private float imgY(float designY) { return Math.clamp((designY - iy) / is, 0f, imgH); }
    private int blurAt(float px, float py) {
        for (int i = blurs.size() - 1; i >= 0; i--) {
            int[] b = blurs.get(i);
            if (px >= b[0] && py >= b[1] && px < b[0] + b[2] && py < b[1] + b[3]) return i;
        }
        return -1;
    }

    private boolean press(float dx, float dy, int button) {
        if (tex == null || busy != null || is <= 0) return false;
        if (dx < canvasX || dy < canvasY || dx >= canvasX + canvasW || dy >= canvasY + canvasH) return false;
        if (button != 0 && button != 1) return false;
        float px = imgX(dx), py = imgY(dy);
        boolean inPicture = dx >= ix - 8 && dy >= iy - 8 && dx < ix + imgW * is + 8 && dy < iy + imgH * is + 8;
        if (blurTool) {
            int hit = inPicture ? blurAt(px, py) : -1;
            if (button == 1) {
                if (hit >= 0) removeBlur(hit);
                return true;
            }
            if (!inPicture) return true;
            remember();
            dragChanged = false;
            if (hit >= 0) {
                selected = hit;
                strength = blurs.get(hit)[4];
                offX = px - blurs.get(hit)[0];
                offY = py - blurs.get(hit)[1];
                drag = MOVE_BLUR;
            } else {
                selected = -1;
                anchorX = px; anchorY = py;
                temp = new int[] {Math.round(px), Math.round(py), 0, 0};
                drag = NEW_BLUR;
            }
            return true;
        }
        if (button != 0) return true;
        for (int hnd = 0; hnd < 8; hnd++) {
            if (Math.abs(dx - handleX(hnd)) <= 11 && Math.abs(dy - handleY(hnd)) <= 11) {
                remember();
                dragChanged = false;
                handle = hnd;
                drag = HANDLE;
                return true;
            }
        }
        if (!inPicture) return true;
        remember();
        dragChanged = false;
        boolean cropped = cropX != 0 || cropY != 0 || cropW != imgW || cropH != imgH;
        if (cropped && px >= cropX && py >= cropY && px < cropX + cropW && py < cropY + cropH) {
            offX = px - cropX;
            offY = py - cropY;
            drag = MOVE_CROP;
        } else {
            anchorX = px; anchorY = py;
            drag = NEW_CROP;
        }
        return true;
    }

    /** Follows the mouse while a drag is held (once per frame). */
    private void dragStep() {
        if (drag == NONE) return;
        float px = imgX(Kx.mx), py = imgY(Kx.my);
        switch (drag) {
            case NEW_CROP -> {
                int x0 = Math.round(Math.min(anchorX, px)), y0 = Math.round(Math.min(anchorY, py));
                int x1 = Math.round(Math.max(anchorX, px)), y1 = Math.round(Math.max(anchorY, py));
                if (x1 - x0 >= MIN_CROP && y1 - y0 >= MIN_CROP) { setCrop(x0, y0, x1 - x0, y1 - y0); }
            }
            case MOVE_CROP -> setCrop(Math.clamp(Math.round(px - offX), 0, imgW - cropW), Math.clamp(Math.round(py - offY), 0, imgH - cropH), cropW, cropH);
            case HANDLE -> {
                int l = cropX, tp = cropY, r = cropX + cropW, b = cropY + cropH;
                int mxI = Math.round(px), myI = Math.round(py);
                if (handle == 0 || handle == 2 || handle == 6) l = Math.min(mxI, r - MIN_CROP);
                if (handle == 1 || handle == 3 || handle == 7) r = Math.max(mxI, l + MIN_CROP);
                if (handle == 0 || handle == 1 || handle == 4) tp = Math.min(myI, b - MIN_CROP);
                if (handle == 2 || handle == 3 || handle == 5) b = Math.max(myI, tp + MIN_CROP);
                l = Math.clamp(l, 0, imgW); r = Math.clamp(r, 0, imgW); tp = Math.clamp(tp, 0, imgH); b = Math.clamp(b, 0, imgH);
                if (r - l >= 1 && b - tp >= 1) setCrop(l, tp, r - l, b - tp);
            }
            case NEW_BLUR -> {
                int x0 = Math.round(Math.min(anchorX, px)), y0 = Math.round(Math.min(anchorY, py));
                int x1 = Math.round(Math.max(anchorX, px)), y1 = Math.round(Math.max(anchorY, py));
                temp = new int[] {x0, y0, x1 - x0, y1 - y0};
            }
            case MOVE_BLUR -> {
                if (selected < 0 || selected >= blurs.size()) { drag = NONE; return; }
                int[] b = blurs.get(selected);
                int nx = Math.clamp(Math.round(px - offX), 0, Math.max(0, imgW - b[2])), ny = Math.clamp(Math.round(py - offY), 0, Math.max(0, imgH - b[3]));
                if (nx != b[0] || ny != b[1]) { b[0] = nx; b[1] = ny; dragChanged = true; }
            }
            default -> { }
        }
    }

    private void setCrop(int x, int y, int w, int h) {
        if (x == cropX && y == cropY && w == cropW && h == cropH) return;
        cropX = x; cropY = y; cropW = w; cropH = h;
        dragChanged = true;
    }

    private void release() {
        int was = drag;
        drag = NONE;
        if (was == NEW_BLUR) {
            int[] r = temp;
            temp = null;
            if (r != null && r[2] >= MIN_BLUR && r[3] >= MIN_BLUR) {
                blurs.add(new int[] {r[0], r[1], r[2], r[3], strength});
                selected = blurs.size() - 1;
                rebuild();
                return;
            }
            undo.poll();                      // a click on nothing: no step to undo
            return;
        }
        if (!dragChanged) { undo.poll(); return; }
        if (was == MOVE_BLUR) rebuild();
    }

    private void removeBlur(int index) {
        if (index < 0 || index >= blurs.size() || drag != NONE) return;
        remember();
        blurs.remove(index);
        selected = -1;
        rebuild();
    }

    // ------------------------------------------------------------------ copy / save (worker thread)
    private void export(boolean toClipboard) {
        if (busy != null || tex == null) return;
        busy = toClipboard ? "Copying\u2026" : "Saving\u2026";
        final int cx = cropX, cy = cropY, cw = cropW, ch = cropH;
        final List<int[]> ops = copy(blurs);
        MinecraftClient mc = MinecraftClient.getInstance();
        Thread th = new Thread(() -> {
            String done;
            boolean ok = false;
            String savedName = null;
            try {
                NativeImage out = result(ops, cx, cy, cw, ch);
                try {
                    if (toClipboard) {
                        Path tmp = KrovexConfigPaths.configDir().resolve("screenshot-clipboard.png");
                        Files.createDirectories(tmp.getParent());
                        out.writeTo(tmp);
                        ok = ScreenshotTools.copyFileToClipboard(tmp.toAbsolutePath().toString());
                        try { Files.deleteIfExists(tmp); } catch (IOException ignored) { }
                        done = ok ? "Copied the edited screenshot" : "Could not copy the screenshot";
                    } else {
                        Path target = editedName(file.toPath());
                        Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
                        out.writeTo(tmp);
                        Files.move(tmp, target);          // fails instead of replacing if something took the name meanwhile
                        ok = true;
                        savedName = target.getFileName().toString();
                        done = "Saved " + savedName;
                    }
                } finally {
                    out.close();
                }
            } catch (Exception | OutOfMemoryError e) {
                done = toClipboard ? "Could not copy the screenshot" : "Could not save the copy";
            }
            final String message = done;
            final boolean good = ok;
            mc.execute(() -> {
                busy = null;
                Kx.toast(good, message);
                if (good && !toClipboard) {
                    SAVES.incrementAndGet();
                    if (!closed) {
                        close();
                        if (mc.currentScreen == null && mc.inGameHud != null) mc.inGameHud.setOverlayMessage(Text.literal(message), false);
                    }
                }
            });
        }, "krovex-shot-edit-export");
        th.setDaemon(true);
        th.start();
    }

    /** The edited picture at full size: blur areas pixelated, then cropped. Reads the original file again. */
    private NativeImage result(List<int[]> ops, int cx, int cy, int cw, int ch) throws IOException {
        int w, h;
        int[] px;
        try (InputStream in = Files.newInputStream(file.toPath())) {
            NativeImage full = NativeImage.read(in);
            w = full.getWidth();
            h = full.getHeight();
            px = full.copyPixelsArgb();
            full.close();
        }
        for (int[] b : ops) pixelate(px, w, h, b[0], b[1], b[2], b[3], block(b[4], h));
        cx = Math.clamp(cx, 0, w - 1);
        cy = Math.clamp(cy, 0, h - 1);
        cw = Math.clamp(cw, 1, w - cx);
        ch = Math.clamp(ch, 1, h - cy);
        NativeImage out = new NativeImage(cw, ch, false);
        for (int y = 0; y < ch; y++) {
            int row = (cy + y) * w + cx;
            for (int x = 0; x < cw; x++) out.setColorArgb(x, y, px[row + x] | 0xFF000000);
        }
        return out;
    }

    /** "name.png" -> "name-edited.png" in the same folder; "-edited-2", "-edited-3"... when that exists. Never an existing file. */
    private static Path editedName(Path original) throws IOException {
        String name = original.getFileName().toString();
        String stem = name.toLowerCase(Locale.ROOT).endsWith(".png") ? name.substring(0, name.length() - 4) : name;
        for (int i = 1; i < 1000; i++) {
            Path p = original.resolveSibling(stem + "-edited" + (i == 1 ? "" : "-" + i) + ".png");
            if (!Files.exists(p)) return p;
        }
        throw new IOException("no free name");
    }

    // ------------------------------------------------------------------ screen plumbing
    @Override
    public void removed() {
        super.removed();
        closed = true;
        drag = NONE;
        if (tex != null && client != null) client.getTextureManager().destroyTexture(tex);
        tex = null;
        texture = null;
        base = null;
    }

    @Override public void close() { if (client != null) client.setScreen(back); }
    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (press(designX(click.x()), designY(click.y()), click.button())) return true;
        return KxHost.click(click);
    }

    @Override
    public boolean mouseReleased(Click click) {
        if (drag != NONE) { release(); return true; }
        return KxHost.release(click);
    }

    @Override public boolean mouseScrolled(double x, double y, double h, double v) { return KxHost.scroll(v); }
    @Override public boolean mouseDragged(Click click, double dx, double dy) { return true; }
    @Override public boolean charTyped(CharInput input) { return KxHost.chars(input); }
    @Override
    public boolean keyPressed(KeyInput input) {
        if (busy == null && tex != null) {
            if (input.key() == 90 && (input.modifiers() & 2) != 0) { undo(); return true; }                       // Ctrl+Z
            if ((input.key() == 261 || input.key() == 259) && blurTool && selected >= 0) { removeBlur(selected); return true; }   // Delete / Backspace
        }
        return KxHost.key(input, this::close);
    }

    @Override public boolean shouldPause() { return back != null && back.shouldPause(); }
}
