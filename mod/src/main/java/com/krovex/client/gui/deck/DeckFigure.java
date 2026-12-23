package com.krovex.client.gui.deck;

import com.krovex.client.lobby.MenuFigure;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.TextureFormat;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.ScreenRect;
import net.minecraft.client.texture.NativeImage;
import org.joml.Matrix3x2f;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;

/**
 * Puts the picture of a {@link MenuFigure} on the screen: one texture that is written again whenever a new picture is ready.
 * Drawn like any other flat part of the menu.
 */
public final class DeckFigure {
    private DeckGfx.Tex tex;
    private final int[] shown = new int[4];                            // what of the texture is not clear

    /**
     * Draws the figure with the middle of its feet at (cx, feet), {@code perBlock} pixels per block, inside the box
     * (window pixels), {@code alpha} 0..1.
     */
    public void draw(DrawContext c, MenuFigure figure, float cx, float feet, float perBlock, float bx, float by, float bw, float bh, float alpha) {
        if (figure.ready()) {
            try {
                write(figure);
            } finally {
                figure.taken();
            }
        }
        if (tex == null || alpha <= 0 || shown[2] <= shown[0] || shown[3] <= shown[1]) return;
        float k = perBlock * 2 * MenuFigure.SIDE / tex.w, left = cx - MenuFigure.SIDE * perBlock, top = feet - MenuFigure.UP * perBlock;
        if (Math.abs(k - 1) < .01f) {                                  // drawn at its own size: on whole pixels it stays sharp
            k = 1;
            left = Math.round(left);
            top = Math.round(top);
        }
        float x0 = left + shown[0] * k, y0 = top + shown[1] * k, x1 = left + shown[2] * k, y1 = top + shown[3] * k;
        float u0 = shown[0] / (float) tex.w, v0 = shown[1] / (float) tex.h, u1 = shown[2] / (float) tex.w, v1 = shown[3] / (float) tex.h;
        int g = DeckGfx.guiScale();
        ScreenRect box = rect(bx, by, bx + bw, by + bh, g), bounds = box.intersection(rect(x0, y0, x1, y1, g));
        if (bounds == null) return;
        int a = Math.round(255 * Math.min(1, alpha)), white = a << 24 | a << 16 | a << 8 | a;
        c.state.addSimpleElement(new DeckGfx.Quads(RenderPipelines.GUI_TEXTURED_PREMULTIPLIED_ALPHA, tex.setup(false),
                new Matrix3x2f().scale(1f / g, 1f / g),
                new float[] {x0, y0, u0, v0, x0, y1, u0, v1, x1, y1, u1, v1, x1, y0, u1, v0}, new int[] {white, white, white, white}, 4, box, bounds));
    }

    /** Window pixels to whole GUI units, rounded outwards. */
    private static ScreenRect rect(float x0, float y0, float x1, float y1, int g) {
        int x = (int) Math.floor(x0 / g), y = (int) Math.floor(y0 / g);
        return new ScreenRect(x, y, Math.max(1, (int) Math.ceil(x1 / g) - x), Math.max(1, (int) Math.ceil(y1 / g) - y));
    }

    /** Writes the part somebody is in now or was in before (that has to become clear again). */
    private void write(MenuFigure f) {
        int[] now = f.used;
        int x0 = now[0], y0 = now[1], x1 = now[2], y1 = now[3];
        if (tex == null || tex.w != f.width || tex.h != f.height) {
            close();
            var dev = RenderSystem.getDevice();
            GpuTexture t = dev.createTexture(() -> "krovex_menu_figure", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
                    TextureFormat.RGBA8, f.width, f.height, 1, 1);
            tex = new DeckGfx.Tex(t, dev.createTextureView(t), f.width, f.height);
            x0 = y0 = 0;
            x1 = f.width;
            y1 = f.height;
        } else {
            x0 = Math.min(x0, shown[0]);
            y0 = Math.min(y0, shown[1]);
            x1 = Math.max(x1, shown[2]);
            y1 = Math.max(y1, shown[3]);
        }
        int w = x1 - x0, h = y1 - y0;
        if (w > 0 && h > 0) {
            ByteBuffer buf = MemoryUtil.memAlloc(w * h * 4);
            try {
                var ints = buf.asIntBuffer();
                for (int y = 0; y < h; y++) ints.put(y * w, f.pixels, (y0 + y) * f.width + x0, w);
                RenderSystem.getDevice().createCommandEncoder().writeToTexture(tex.tex, buf, NativeImage.Format.RGBA, 0, 0, x0, y0, w, h);
            } finally {
                MemoryUtil.memFree(buf);
            }
        }
        System.arraycopy(now, 0, shown, 0, 4);
    }

    /** Gives the texture back, once the graphics card is done with it. */
    public void close() {
        if (tex == null) return;
        RenderSystem.queueFencedTask(tex::destroy);
        tex = null;
    }
}
