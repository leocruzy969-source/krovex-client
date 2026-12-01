package com.krovex.client.gui.kx;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import java.awt.Font;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * Very large display text (the 132px KROVEX wordmark, the launch intro) that Minecraft's font cuts cannot draw crisply:
 * rendered once with Java2D from the bundled Unbounded TTF at the exact SCREEN pixel size (with letter spacing), cached
 * as a white texture and tinted when drawn.
 */
public final class KxBigText {
    private KxBigText() {}

    private record Entry(Identifier id, int w, int h, float ascentPx) {}
    private static final Map<String, Entry> CACHE = new HashMap<>();
    private static final Map<String, Font> FONTS = new HashMap<>();
    private static int counter;

    private static Font font(boolean bold) { return font(bold ? "unbounded_bold.ttf" : "unbounded_regular.ttf"); }

    private static Font font(String file) {
        return FONTS.computeIfAbsent(file, f -> {
            try (InputStream in = KxBigText.class.getResourceAsStream("/assets/krovex-client/font/" + f)) {
                return Font.createFont(Font.TRUETYPE_FONT, in);
            } catch (Exception e) {
                return new Font(Font.SANS_SERIF, Font.BOLD, 12);
            }
        });
    }

    private static Entry get(String text, float sizePx, float spacingEm, boolean bold) {
        return get(text, sizePx, spacingEm, bold ? "unbounded_bold.ttf" : "unbounded_regular.ttf");
    }

    private static Entry get(String text, float sizePx, float spacingEm, String file) {
        String key = text + "|" + Math.round(sizePx * 4) + "|" + Math.round(spacingEm * 1000) + "|" + file;
        Entry e = CACHE.get(key);
        if (e != null) return e;
        Font f = font(file).deriveFont(sizePx);
        BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        var pg = probe.createGraphics();
        pg.setFont(f);
        var fm = pg.getFontMetrics();
        float spacing = spacingEm * sizePx;
        float width = 0;
        for (int i = 0; i < text.length(); i++) width += fm.charWidth(text.charAt(i)) + (i < text.length() - 1 ? spacing : 0);
        int pad = Math.round(sizePx * .1f);
        int w = Math.max(1, Math.round(width) + pad * 2), h = Math.max(1, fm.getAscent() + fm.getDescent() + pad * 2);
        pg.dispose();
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        var g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setFont(f);
        g.setColor(java.awt.Color.WHITE);
        float x = pad;
        for (int i = 0; i < text.length(); i++) {
            g.drawString(String.valueOf(text.charAt(i)), x, pad + fm.getAscent());
            x += fm.charWidth(text.charAt(i)) + spacing;
        }
        g.dispose();
        NativeImage ni = new NativeImage(w, h, false);
        for (int yy = 0; yy < h; yy++) for (int xx = 0; xx < w; xx++) ni.setColorArgb(xx, yy, img.getRGB(xx, yy));
        Identifier id = Identifier.of("krovex-client", "bigtext/" + (counter++));
        MinecraftClient.getInstance().getTextureManager().registerTexture(id, new NativeImageBackedTexture(() -> "krovex_bigtext", ni));
        e = new Entry(id, w, h, pad + fm.getAscent());
        CACHE.put(key, e);
        return e;
    }

    /** Width in design units. */
    public static float width(String text, float size, float spacingEm, boolean bold) {
        Entry e = get(text, Kx.px(size), spacingEm, bold);
        return e.w() / Kx.u;
    }

    /** Same, in any bundled font file (e.g. "manrope_bold.ttf"): used for letter-spaced labels. */
    public static void drawCentered(String text, float cx, float y, float size, float spacingEm, String file, int color) {
        Entry e = get(text, Kx.px(size), spacingEm, file);
        var m = Kx.c.getMatrices();
        m.pushMatrix();
        m.translate(Kx.px(cx) - e.w() / 2f, Kx.px(y) - Kx.px(size) * .12f);
        Kx.c.drawTexture(RenderPipelines.GUI_TEXTURED, e.id(), 0, 0, 0f, 0f, e.w(), e.h(), e.w(), e.h(), Kx.a(Kx.col(color)));
        m.popMatrix();
    }

    /** Draws {@code text} centred on {@code cx}, top of the line box at {@code y}, in design units. */
    public static void drawCentered(String text, float cx, float y, float size, float spacingEm, boolean bold, int color) {
        Entry e = get(text, Kx.px(size), spacingEm, bold);
        float x = Kx.px(cx) - e.w() / 2f, top = Kx.px(y) - Kx.px(size) * .12f;
        var m = Kx.c.getMatrices();
        m.pushMatrix();
        m.translate(x, top);
        Kx.c.drawTexture(RenderPipelines.GUI_TEXTURED, e.id(), 0, 0, 0f, 0f, e.w(), e.h(), e.w(), e.h(), Kx.a(Kx.col(color)));
        m.popMatrix();
    }
}
