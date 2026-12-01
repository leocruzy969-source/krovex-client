package com.krovex.client.packmaker;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.ColorModel;
import java.awt.image.ComponentColorModel;
import java.awt.image.DataBufferInt;
import java.awt.image.IndexColorModel;
import java.awt.image.Raster;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * A picture in the Pack Maker: the web version's &lt;canvas&gt;. ARGB pixels (not premultiplied) in a BufferedImage
 * whose int array is used directly for the pixel loops (the web version's getImageData / putImageData), and Graphics2D
 * for the few shapes the web version draws with paths (rounded rectangles, the cover). No Minecraft classes, so the
 * whole pack builder also runs outside the game (headless test).
 */
public final class Img {
    public final BufferedImage img;
    public final int w, h;
    public final int[] px;

    public Img(int w, int h) {
        this.w = Math.max(1, w);
        this.h = Math.max(1, h);
        img = new BufferedImage(this.w, this.h, BufferedImage.TYPE_INT_ARGB);
        px = ((DataBufferInt) img.getRaster().getDataBuffer()).getData();
    }

    public int get(int x, int y) { return px[y * w + x]; }
    public void set(int x, int y, int argb) { px[y * w + x] = argb; }

    public Img copy() {
        Img c = new Img(w, h);
        System.arraycopy(px, 0, c.px, 0, px.length);
        return c;
    }

    /** Graphics with the web canvas defaults: antialiased shapes, nearest-neighbour images (imageSmoothingEnabled=false). */
    public Graphics2D g() {
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        return g;
    }

    /** fillRect with an rgba colour (source-over), whole pixels only. */
    public void fill(int x, int y, int fw, int fh, int r, int g, int b, double a) {
        for (int yy = Math.max(0, y); yy < Math.min(h, y + fh); yy++)
            for (int xx = Math.max(0, x); xx < Math.min(w, x + fw); xx++) blend(xx, yy, r, g, b, a);
    }

    public void fill(int x, int y, int fw, int fh, int[] rgb) { fill(x, y, fw, fh, rgb[0], rgb[1], rgb[2], 1); }

    /** One pixel drawn source-over with an rgba colour (canvas compositing, then un-premultiplied like a PNG export). */
    public void blend(int x, int y, int r, int g, int b, double a) {
        if (x < 0 || y < 0 || x >= w || y >= h || a <= 0) return;
        int sa = (int) Math.round(Math.min(1, a) * 255);
        if (sa >= 255) { px[y * w + x] = 0xFF000000 | (r & 255) << 16 | (g & 255) << 8 | (b & 255); return; }
        int d = px[y * w + x];
        int da = d >>> 24;
        if (da == 0) { px[y * w + x] = sa << 24 | (r & 255) << 16 | (g & 255) << 8 | (b & 255); return; }
        double as = sa / 255.0, ad = da / 255.0, ao = as + ad * (1 - as);
        int nr = (int) Math.round((r * as + (d >> 16 & 255) * ad * (1 - as)) / ao);
        int ng = (int) Math.round((g * as + (d >> 8 & 255) * ad * (1 - as)) / ao);
        int nb = (int) Math.round((b * as + (d & 255) * ad * (1 - as)) / ao);
        px[y * w + x] = (int) Math.round(ao * 255) << 24 | Px.c8(nr) << 16 | Px.c8(ng) << 8 | Px.c8(nb);
    }

    public void clear(int x, int y, int cw, int ch) {
        for (int yy = Math.max(0, y); yy < Math.min(h, y + ch); yy++)
            for (int xx = Math.max(0, x); xx < Math.min(w, x + cw); xx++) px[yy * w + xx] = 0;
    }

    /** drawImage(src, sx, sy, sw, sh, dx, dy, dw, dh) with nearest-neighbour scaling, source-over. */
    public void draw(Img src, int sx, int sy, int sw, int sh, int dx, int dy, int dw, int dh) {
        Graphics2D g = g();
        g.drawImage(src.img, dx, dy, dx + dw, dy + dh, sx, sy, sx + sw, sy + sh, null);
        g.dispose();
    }

    public void draw(Img src, int dx, int dy) { draw(src, 0, 0, src.w, src.h, dx, dy, src.w, src.h); }

    public byte[] png() {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(img, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Could not encode a texture.", e);
        }
    }

    /** Reads a PNG / JPEG; raw sample values for grey images (no gamma conversion), palette and RGB as stored. */
    public static Img read(InputStream in) throws IOException {
        BufferedImage b = ImageIO.read(in);
        if (b == null) throw new IOException("not an image");
        return of(b);
    }

    public static Img read(byte[] data) throws IOException { return read(new java.io.ByteArrayInputStream(data)); }

    public static Img of(BufferedImage b) {
        Img o = new Img(b.getWidth(), b.getHeight());
        ColorModel cm = b.getColorModel();
        Raster r = b.getRaster();
        if (cm instanceof ComponentColorModel && cm.getNumColorComponents() == 1 && r.getSampleModel().getSampleSize(0) <= 8) {
            boolean alpha = cm.hasAlpha();
            int[] s = new int[r.getNumBands()];
            for (int y = 0; y < o.h; y++)
                for (int x = 0; x < o.w; x++) {
                    r.getPixel(x, y, s);
                    int v = s[0] & 255, a = alpha ? s[1] & 255 : 255;
                    o.px[y * o.w + x] = a << 24 | v << 16 | v << 8 | v;
                }
            return o;
        }
        if (cm instanceof IndexColorModel || b.getType() != BufferedImage.TYPE_CUSTOM) {
            b.getRGB(0, 0, o.w, o.h, o.px, 0, o.w);
            return o;
        }
        b.getRGB(0, 0, o.w, o.h, o.px, 0, o.w);
        return o;
    }
}
