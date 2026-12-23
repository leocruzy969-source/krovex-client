package com.krovex.client.visuals;

import com.krovex.client.KrovexConfigPaths;
import com.krovex.client.gui.kx.Kx;
import net.minecraft.client.MinecraftClient;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * The pictures that can fall in the storm: the Krovex logo (drawn here from its outline) and one picture of the player's own.
 * The own picture is copied, at most 256 pixels wide and high, to config/krovex-client/storm-picture.png. It is personal: it never
 * goes into a share code or an exported modpack. Reading and drawing happen on their own thread.
 */
final class StormPicture {
    static final int SIZE = 256, LEVELS = 6;
    /** Empty pixels around every picture, so its edge stays soft and never bleeds. */
    private static final int MARGIN = 8;

    /**
     * A picture ready for the graphics card, with its smaller copies. {@code outline} = its edge (x, y pairs, counter-clockwise
     * seen from the front, longest side of the picture = 1, y up) for a solid card; null = see-through parts, so the edge follows
     * the picture itself. */
    record Card(int[][] levels, float[] outline, int edge) {
        /** Side of the whole square picture, margin included, when the longest side of what is on it is 1. */
        static final float SIDE = SIZE / (float) (SIZE - 2 * MARGIN);
    }

    private static volatile Card logo, own;
    private static volatile boolean logoAsked, ownAsked, choosing;

    private StormPicture() {}

    static Path file() { return KrovexConfigPaths.configDir().resolve("storm-picture.png"); }

    /** The logo; null for the moment it is being drawn. */
    static Card logo() {
        if (logo == null && !logoAsked) {
            logoAsked = true;
            background("krovex-storm-logo", () -> logo = drawLogo());
        }
        return logo;
    }

    /** The player's picture; the logo stands in while there is none. */
    static Card own() {
        if (!ownAsked) {
            ownAsked = true;
            background("krovex-storm-picture", () -> {
                Path f = file();
                if (Files.isRegularFile(f)) try { own = card(read(Files.readAllBytes(f))); } catch (IOException | RuntimeException e) {
                    org.slf4j.LoggerFactory.getLogger("krovex-client").warn("The storm picture could not be read: {}", e.toString());
                }
            });
        }
        Card c = own;
        return c != null ? c : logo();
    }

    private static void background(String name, Runnable run) {
        Thread t = new Thread(() -> {
            try { run.run(); } catch (RuntimeException | LinkageError e) {
                org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Storm picture: {}", e.toString());
            }
        }, name);
        t.setDaemon(true);
        t.start();
    }

    // ------------------------------------------------------------------ choosing

    /** Opens the file window (not on the game's own thread) and takes over the picture picked there. */
    static void choose() {
        if (choosing) return;
        choosing = true;
        Thread t = new Thread(() -> {
            try {
                String path = org.lwjgl.util.tinyfd.TinyFileDialogs.tinyfd_openFileDialog("Choose the picture that falls", null, null, "Pictures (*.png, *.jpg)", false);
                if (path == null) return;
                String error = take(Path.of(path));
                MinecraftClient.getInstance().execute(() -> Kx.toast(error == null, error != null ? error : "Your picture is falling now"));
            } catch (RuntimeException | LinkageError e) {
                MinecraftClient.getInstance().execute(() -> Kx.toastFailed("The file window could not be opened."));
            } finally {
                choosing = false;
            }
        }, "krovex-storm-choose");
        t.setDaemon(true);
        t.start();
    }

    /** Copies a picture (made smaller) into the config folder and uses it from now on. Null = done, otherwise what to tell the player. */
    static String take(Path from) {
        BufferedImage small;
        try {
            if (Files.size(from) > 64L << 20) return "That picture is too big. Pick one under 64 MB.";
            small = read(Files.readAllBytes(from));
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            return "That file is not a picture. Try a PNG or JPG.";
        }
        Card made = card(small);
        if (made == null) return "That picture is empty: everything in it is see-through.";
        try {
            var bytes = new ByteArrayOutputStream();
            ImageIO.write(small, "png", bytes);
            Path to = file(), next = to.resolveSibling("storm-picture.png.tmp");
            Files.createDirectories(to.getParent());
            Files.write(next, bytes.toByteArray());
            Files.move(next, to, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            return "Your picture could not be saved. Is the disk full?";
        }
        ownAsked = true;
        own = made;
        return null;
    }

    /** Reads a PNG or JPG, at most 256 pixels wide and high. Huge pictures are read with fewer pixels, so they never fill the memory. */
    static BufferedImage read(byte[] data) throws IOException {
        try (InputStream in = new ByteArrayInputStream(data); var stream = ImageIO.createImageInputStream(in)) {
            var readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) throw new IOException("not a picture");
            var reader = readers.next();
            BufferedImage src;
            try {
                reader.setInput(stream, true, true);
                int w = reader.getWidth(0), h = reader.getHeight(0), skip = Math.max(1, Math.max(w, h) / 2048);
                var how = reader.getDefaultReadParam();
                how.setSourceSubsampling(skip, skip, 0, 0);
                src = reader.read(0, how);
            } finally {
                reader.dispose();
            }
            return shrink(src, SIZE);
        }
    }

    /** Halves the picture until one last step brings it to {@code most} pixels (sharp, without flicker). Small pictures stay as they are. */
    private static BufferedImage shrink(BufferedImage src, int most) {
        int w = src.getWidth(), h = src.getHeight();
        double k = Math.min(1, most / (double) Math.max(w, h));
        int tw = Math.max(1, (int) Math.round(w * k)), th = Math.max(1, (int) Math.round(h * k));
        do {
            int nw = Math.max(tw, w / 2), nh = Math.max(th, h / 2);
            if (w == tw && h == th) { nw = tw; nh = th; }
            src = scaled(src, nw, nh);
            w = nw;
            h = nh;
        } while (w != tw || h != th);
        return src;
    }

    private static BufferedImage scaled(BufferedImage src, int w, int h) {
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, 0, 0, w, h, null);
        g.dispose();
        return out;
    }

    /** Lays a picture on the square, with its edge; null when there is nothing on it. */
    static Card card(BufferedImage src) {
        int room = SIZE - 2 * MARGIN;
        double k = room / (double) Math.max(src.getWidth(), src.getHeight());
        int w = Math.max(1, (int) Math.round(src.getWidth() * k)), h = Math.max(1, (int) Math.round(src.getHeight() * k));
        // pixel art (a skin, a block, an item) stays sharp: every pixel becomes a square
        boolean pixels = Math.max(src.getWidth(), src.getHeight()) <= 64;
        BufferedImage on = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = on.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, pixels ? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR : RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        int x0 = (SIZE - w) / 2, y0 = (SIZE - h) / 2;
        g.drawImage(src, x0, y0, w, h, null);
        g.dispose();
        int[] px = on.getRGB(0, 0, SIZE, SIZE, null, 0, SIZE);
        boolean solid = true, any = false;
        long r = 0, gr = 0, b = 0, n = 0;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int c = px[(y0 + y) * SIZE + x0 + x], a = c >>> 24;
            any |= a > 20;
            solid &= a > 250;
            if (a > 128) { r += c >> 16 & 255; gr += c >> 8 & 255; b += c & 255; n++; }
        }
        if (!any) return null;
        int edge = n == 0 ? 0xFFFFFF : (int) (r / n) << 16 | (int) (gr / n) << 8 | (int) (b / n);
        float hw = w / (float) room / 2, hh = h / (float) room / 2;
        return new Card(levels(px), solid ? new float[] {-hw, -hh, hw, -hh, hw, hh, -hw, hh} : null, edge);
    }

    // ------------------------------------------------------------------ the logo

    /** The Krovex K (the same outline as DeckMenuScreen.K and tools/make-logo.py). */
    private static final float[] K = {2, 1, 9, 1, 7.5f, 12, 21, 1, 29, 1, 15.5f, 13, 26, 27, 17.5f, 27, 9.8f, 16.8f, 8.4f, 27, 1.5f, 27};
    private static final float K_WIDE = 27.5f, K_X = 15.25f, K_Y = 14;

    private static Card drawLogo() {
        BufferedImage on = new BufferedImage(SIZE * 4, SIZE * 4, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = on.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        double k = (SIZE - 2 * MARGIN) * 4 / (double) K_WIDE, mid = SIZE * 2;
        Path2D.Double p = new Path2D.Double();
        for (int i = 0; i < K.length; i += 2) {
            double x = mid + (K[i] - K_X) * k, y = mid + (K[i + 1] - K_Y) * k;
            if (i == 0) p.moveTo(x, y); else p.lineTo(x, y);
        }
        p.closePath();
        g.setPaint(new LinearGradientPaint(MARGIN * 4, MARGIN * 4, (SIZE - MARGIN) * 4, (SIZE - MARGIN) * 4, new float[] {0, .4f, 1},
                new Color[] {new Color(0xFFFFFF), new Color(0xF1ECFF), new Color(0xB9A3FF)}));
        g.fill(p);
        g.dispose();
        BufferedImage small = scaled(scaled(on, SIZE * 2, SIZE * 2), SIZE, SIZE);
        // around the other way with y up: K lists its corners clockwise on the screen, which is clockwise seen from the front
        float[] outline = new float[K.length];
        int n = K.length / 2;
        for (int i = 0; i < n; i++) {
            outline[i * 2] = (K[(n - 1 - i) * 2] - K_X) / K_WIDE;
            outline[i * 2 + 1] = -(K[(n - 1 - i) * 2 + 1] - K_Y) / K_WIDE;
        }
        return new Card(levels(small.getRGB(0, 0, SIZE, SIZE, null, 0, SIZE)), outline, 0x7C4DFF);
    }

    // ------------------------------------------------------------------ smaller copies

    /** The picture and its smaller copies. See-through pixels take the colour of what is next to them, so no dark rim shows around an edge. */
    private static int[][] levels(int[] full) {
        int[][] out = new int[LEVELS][];
        out[0] = full;
        for (int l = 1, w = SIZE / 2; l < LEVELS; l++, w /= 2) {
            int[] from = out[l - 1], to = new int[w * w];
            for (int y = 0; y < w; y++) for (int x = 0; x < w; x++) {
                int a = 0, r = 0, g = 0, b = 0;
                for (int j = 0; j < 4; j++) {
                    int c = from[(y * 2 + (j >> 1)) * w * 2 + x * 2 + (j & 1)], q = c >>> 24;
                    a += q;
                    r += (c >> 16 & 255) * q;
                    g += (c >> 8 & 255) * q;
                    b += (c & 255) * q;
                }
                to[y * w + x] = a == 0 ? 0 : (a + 2) / 4 << 24 | r / a << 16 | g / a << 8 | b / a;
            }
            out[l] = to;
        }
        for (int l = LEVELS - 1; l >= 0; l--) {
            int w = SIZE >> l;
            int[] px = out[l], below = l == LEVELS - 1 ? null : out[l + 1];
            for (int i = 0; i < px.length; i++) if (px[i] >>> 24 == 0) {
                px[i] = below == null ? 0x808080 : below[(i / w / 2) * (w / 2) + i % w / 2] & 0xFFFFFF;
            }
        }
        return out;
    }
}
