package com.krovex.client.gui.kx.screens;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.features.Crosshair;
import com.krovex.client.features.Features;
import com.krovex.client.gui.kx.Kx;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * "Draw your own crosshair": a 15 x 15 pixel grid. Left click (or drag) paints, right click erases, Mirror copies every
 * stroke to all four quarters. Live preview at real size and 4x. Save & use stores the drawing in the Custom Crosshair
 * module (values r0..r14), picks the "Drawn" shape and switches the module on.
 */
public final class KxCrosshairEditor extends Screen {
    private static final int N = Crosshair.GRID;
    private final Screen back;
    private final String module;           // Custom Crosshair or Crosshair Indicator: each has its own drawing
    private final boolean indicator;
    private final long openedAt = System.nanoTime();
    private final boolean[] grid;
    private final Deque<boolean[]> undo = new ArrayDeque<>();
    private boolean mirror = false;        // off: one click paints one square
    private int held = -1;                 // mouse button held over the grid (0 paint, 1 erase), -1 none
    private float gridX, gridY, cell;
    private int mouseX, mouseY;
    private int press = -1;                // a click waiting to be painted by the next frame (0 paint, 1 erase)
    private int pressAtX, pressAtY;
    private boolean down, dragging;        // the button is still down / the pointer has really moved since the press

    public KxCrosshairEditor(Screen back, String module) {
        super(Text.literal("Draw your crosshair"));
        this.back = back;
        this.module = module;
        this.indicator = Crosshair.INDICATOR.equals(module);
        this.grid = Crosshair.drawnGrid(module);
    }

    @Override
    public void render(DrawContext context, int mx, int my, float delta) {
        mouseX = mx;
        mouseY = my;
        if (client != null && client.world != null && !com.krovex.client.gui.kx.KxPrefs.get().reduceBlur) context.applyBlur();
        KxHost.render(this, context, mx, my, 900f, () -> ui(context));
    }

    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }

    private void ui(DrawContext context) {
        float t = (System.nanoTime() - openedAt) / 1e9f;
        if (client != null && client.world != null) Kx.rect(0, 0, Kx.W, Kx.H, 0, 0xCC12072B);
        else KxHost.background(.45f);
        float pw = 1000, ph = 720, px = (Kx.W - pw) / 2, py = (Kx.H - ph) / 2, pad = 28;
        Kx.enter(t, .45f, 12, .97f, px + pw / 2, py + ph / 2);
        KxHost.panel(px, py, pw, ph);
        float x = px + pad, y = py + pad;
        KxHost.title("Draw your crosshair", "Left click paints, right click erases. Drag to paint lines.", x, y);
        y += 54 + 18;

        // ---------------- the grid
        cell = 36;
        gridX = x;
        gridY = y;
        float gw = cell * N;
        Kx.rect(gridX - 8, gridY - 8, gw + 16, gw + 16, 18, 0x66000000);
        // Painting happens only here: the grid's place and the units are right only while this frame is being drawn.
        // (Outside it the HUD can leave another scale behind, which lit a second square somewhere else.)
        if (press >= 0) {
            if (cellAt(pressAtX, pressAtY) != null) {
                remember();
                paintAt(pressAtX, pressAtY, press == 0);
                held = down ? press : -1;
            }
            press = -1;
        } else if (held >= 0) {
            // a shaky click near an edge is not a drag: the pointer has to travel half a square first
            if (!dragging) dragging = Math.hypot(mouseX - pressAtX, mouseY - pressAtY) * Kx.guiScale() / Kx.u > cell * .5f;
            if (dragging) paintAt(mouseX, mouseY, held == 0);
        }
        int rgb = indicator ? Crosshair.indicatorColour() : Crosshair.colour();
        for (int gy = 0; gy < N; gy++) for (int gx = 0; gx < N; gx++) {
            float cx = gridX + gx * cell, cy = gridY + gy * cell;
            boolean lit = grid[gy * N + gx];
            boolean centre = gx == N / 2 && gy == N / 2;
            Kx.rectRaw(cx + 1.5f, cy + 1.5f, cell - 3, cell - 3, 5,
                    lit ? 0xFF000000 | rgb : centre ? 0x33FFFFFF : (gx + gy) % 2 == 0 ? 0x1AFFFFFF : 0x12FFFFFF);
        }
        // hover cell
        int[] hc = cellAt(mouseX, mouseY);
        if (hc != null) Kx.outline(gridX + hc[0] * cell + 1, gridY + hc[1] * cell + 1, cell - 2, cell - 2, 6, 2, 0xCCFFFFFF);
        // centre guide lines
        Kx.rect(gridX + gw / 2 - .5f, gridY, 1, gw, 0, 0x26FFFFFF);
        Kx.rect(gridX, gridY + gw / 2 - .5f, gw, 1, 0, 0x26FFFFFF);

        // ---------------- right column
        float rx = gridX + gw + 30, rw = px + pw - pad - rx;
        float ry = y;
        Kx.text("Preview", rx, ry, 14, 800, 0xFFFFFFFF);
        ry += 26;
        float pvH = 210;
        // your real view, like the other previews; the drawn sky and grass only where there is no world
        if (!com.krovex.client.visuals.GameView.fill(rx, ry, rw, pvH, 2f)) {
            Kx.rectRaw(rx, ry, rw, pvH, 0, Kx.grad(180, 0xFF6FA8DC, 0xFFB7D7F0));
            Kx.rectRaw(rx, ry + pvH * .62f, rw, pvH * .38f, 0, 0xFF5D8C3A);
        }
        Kx.outline(rx, ry, rw, pvH, 6, 1, 0x40FFFFFF);
        int pixel = Crosshair.drawnPixel(module);
        Crosshair.Mask mask = new Crosshair.Mask(N, grid.clone());
        boolean outline = Features.flag(module, "outline", true);
        float opacity = (float) Features.value(module, "opacity", 1);
        preview(context, mask, rx + rw * .3f, ry + pvH / 2, pixel, rgb, opacity, outline);
        preview(context, mask, rx + rw * .72f, ry + pvH / 2, pixel * 4, rgb, opacity, outline);
        label("Real size", rx + rw * .3f, ry + pvH - 24);
        label("4x", rx + rw * .72f, ry + pvH - 24);
        ry += pvH + 16;

        // mirror switch
        Kx.glass(rx, ry, rw, 60, 16);
        Kx.text("Mirror", rx + 14, ry + 12, 14, 800, 0xFFFFFFFF);
        Kx.text("Paint all four quarters at once", rx + 14, ry + 32, 12, 500, 0xFFD6CCF7);
        mirror = Kx.toggle("xh-mirror", rx + rw - 14 - 56, ry + 8, mirror);
        ry += 70;
        // pixel size
        Kx.glass(rx, ry, rw, 78, 16);
        Kx.text("Pixel size", rx + 14, ry + 12, 14, 800, 0xFFFFFFFF);
        String pv = pixel + " px";
        Kx.chip(pv, rx + rw - 14 - Kx.chipW(pv, 11), ry + 9);
        float nv = Kx.slider("xh-pixel", rx + 14, ry + 36, rw - 28, 36, 1, 6, 1, pixel);
        if (Math.round(nv) != pixel) {
            var store = KrovexClientMod.moduleStateStore();
            store.stateFor(module).setValue("pixel", Math.round(nv));
            store.save();
        }
        ry += 88;
        // tools
        float bw = (rw - 16) / 3;
        if (Kx.pill("xh-clear", "Clear", rx, ry, bw, 44, Kx.Pill.GLASS)) { remember(); java.util.Arrays.fill(grid, false); }
        if (Kx.pill("xh-undo", "Undo", rx + bw + 8, ry, bw, 44, Kx.Pill.GLASS) && !undo.isEmpty())
            System.arraycopy(undo.pop(), 0, grid, 0, grid.length);
        if (Kx.pill("xh-shape", "From shape", rx + 2 * (bw + 8), ry, bw, 44, Kx.Pill.GLASS)) fromShape();
        ry += 54;
        Kx.para("\"From shape\" copies the shape picked in the module settings, so you can start from it and change it.",
                rx, ry, rw, 12, 500, 0xFFD6CCF7, 1.4f);

        // ---------------- bottom buttons
        float by = py + ph - pad - 48, half = (rw - 8) / 2;
        if (KxHost.btn("xh-cancel", "Cancel", rx, by, half, 48, false, true)) close();
        if (KxHost.btn("xh-save", "Save & use", rx + half + 8, by, half, 48, true, true)) save();
        Kx.endEnter();
    }

    /** A preview caption on its own dark tag, so it reads over bright scenery. */
    private static void label(String text, float cx, float y) {
        float w = Kx.textW(text, 11, 700) + 16;
        Kx.rectRaw(cx - w / 2, y - 2, w, 18, 6, 0xC0000000);
        Kx.text(text, cx - (w - 16) / 2, y + 1, 11, 700, 0xFFFFFFFF);
    }

    /** Draws the mask centred on (cx, cy) in design units, each mask pixel {@code pixel} real screen pixels. */
    private void preview(DrawContext context, Crosshair.Mask mask, float cx, float cy, int pixel, int rgb, float opacity, boolean outline) {
        float gs = Kx.guiScale();
        var m = context.getMatrices();
        m.pushMatrix();
        m.translate(Kx.px(cx), Kx.px(cy));
        m.scale(1f / gs, 1f / gs);
        int size = mask.n() * pixel;
        Crosshair.paint(context, mask, -size / 2, -size / 2, pixel, rgb, opacity, outline);
        m.popMatrix();
    }

    private int[] cellAt(double guiX, double guiY) {
        float dx = (float) (guiX * Kx.guiScale() / Kx.u), dy = (float) (guiY * Kx.guiScale() / Kx.u);
        int gx = (int) Math.floor((dx - gridX) / cell), gy = (int) Math.floor((dy - gridY) / cell);
        return gx < 0 || gy < 0 || gx >= N || gy >= N || cell <= 0 ? null : new int[] {gx, gy};
    }

    private void paintAt(double guiX, double guiY, boolean value) {
        int[] c = cellAt(guiX, guiY);
        if (c == null) return;
        set(c[0], c[1], value);
        if (mirror) { set(N - 1 - c[0], c[1], value); set(c[0], N - 1 - c[1], value); set(N - 1 - c[0], N - 1 - c[1], value); }
    }

    private void set(int x, int y, boolean v) { grid[y * N + x] = v; }

    private void remember() {
        undo.push(grid.clone());
        while (undo.size() > 40) undo.removeLast();
    }

    private void fromShape() {
        Crosshair.Mask m;
        if (indicator) {
            Crosshair.Mask now = Crosshair.indicatorMask();
            m = now;
        } else {
            int style = Crosshair.style() == Crosshair.DRAWN ? 0 : Crosshair.style();
            m = Crosshair.build(style, (int) Math.round(Features.value(module, "size", 6)),
                    (int) Math.round(Features.value(module, "thickness", 2)), (int) Math.round(Features.value(module, "gap", 3)), null);
        }
        remember();
        java.util.Arrays.fill(grid, false);
        int off = (m.n() - N) / 2;                           // centre crop / centre pad into 15 x 15
        for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) grid[y * N + x] = m.get(x + off, y + off);
    }

    private void save() {
        Crosshair.saveGrid(module, grid);
        var store = KrovexClientMod.moduleStateStore();
        var s = store.stateFor(module);
        String key = indicator ? "shape" : "style";
        int drawn = indicator ? Crosshair.IND_SHAPES.length - 1 : Crosshair.DRAWN;
        if ((int) Math.round(s.value(key, 0)) != drawn) s.setValue("lastshape", s.value(key, 0));
        s.setValue(key, drawn);
        s.setEnabled(true);
        store.save();
        Kx.toast(indicator ? "Your indicator is saved and in use" : "Your crosshair is saved and in use");
        close();
    }

    @Override public void close() { if (client != null) client.setScreen(back); }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        // Only noted here; the next frame paints it. The spot is the pointer as drawn, never click.x/y: some mod packs
        // report a click somewhere else than the frame's pointer.
        if (click.button() == 0 || click.button() == 1) {
            press = click.button();
            pressAtX = mouseX;
            pressAtY = mouseY;
            down = true;
            dragging = false;
            held = -1;
        }
        return KxHost.click(click);
    }

    @Override
    public boolean mouseReleased(Click click) {
        down = false;
        held = -1;
        return KxHost.release(click);
    }

    @Override public boolean mouseScrolled(double x, double y, double h, double v) { return KxHost.scroll(v); }
    @Override public boolean mouseDragged(Click click, double dx, double dy) { return true; }
    @Override public boolean charTyped(CharInput input) { return KxHost.chars(input); }
    @Override public boolean keyPressed(KeyInput input) {
        if (input.key() == 90 && (input.modifiers() & 2) != 0 && !undo.isEmpty()) { System.arraycopy(undo.pop(), 0, grid, 0, grid.length); return true; }
        return KxHost.key(input, this::close);
    }
    @Override public boolean shouldPause() { return false; }
}
