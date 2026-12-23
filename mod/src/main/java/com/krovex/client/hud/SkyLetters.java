package com.krovex.client.hud;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.util.Identifier;

import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.font.TextAttribute;
import java.awt.font.TextHitInfo;
import java.awt.font.TextLayout;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.PathIterator;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Turns the words of a line into a picture the graphics card can draw at any size: not the letters themselves but, for every
 * point, how far away the edge of the nearest letter is. From that the shader makes sharp edges, the glow, the rim and the sides
 * of the letters. Made with Java2D from the font files of the mod; scripts those do not have (Japanese, Korean, Cyrillic, ...)
 * use a font of the computer. Slow (tens of milliseconds), so never on the game thread. One picture for each line.
 */
final class SkyLetters {
    private SkyLetters() {}

    /** Pixels of one em in the picture. Everything else here is measured in em. */
    static final int EM = 96;
    /** Reach of the two fields in pixels: the sharp one around the edge, and the wide one for the glow. */
    static final int NEAR = 8, FAR = 34;
    private static final int PAD = FAR + 2;
    /** Capital letters of every font are made this tall (em), so that all fonts look equally big. */
    private static final float CAP = .72f;

    /**
     * A word in the picture. {@code u0..v1} = its rectangle in pixels; the word starts at {@code originU}, and row {@code midV} is the
     * middle of its capitals. {@code width} = how much room it takes (em), {@code cuts} = where its letters start (em, first 0, last width),
     * {@code spots} = points inside the letters as x, y pairs (em from the start and the middle, y up).
     */
    record Word(float u0, float v0, float u1, float v1, float originU, float midV, float width, float[] cuts, float[] spots) {}

    /** A finished line. The picture goes to the graphics card once and is then freed. */
    record Sheet(NativeImage image, Word[] words, long millis) {}

    // ------------------------------------------------------------------ a line

    /** {@code file} = the font in the mod's files, null = Minecraft's own letters. {@code tracking} = extra room between letters (em). */
    static Sheet make(List<String> words, String file, float tracking, long seed) {
        long began = System.nanoTime();
        int n = words.size();
        Shapes[] s = new Shapes[n];
        int[] x = new int[n], y = new int[n], w = new int[n], h = new int[n];
        int area = 0, widest = 64;
        for (int i = 0; i < n; i++) {
            s[i] = shape(words.get(i), file, tracking);
            Rectangle2D b = s[i].area.getBounds2D();
            s[i].left = (int) Math.floor(b.getMinX()) - PAD;
            s[i].top = (int) Math.floor(b.getMinY()) - PAD;
            w[i] = Math.min(4000, (int) Math.ceil(b.getMaxX()) + PAD - s[i].left);
            h[i] = Math.min(600, (int) Math.ceil(b.getMaxY()) + PAD - s[i].top);
            area += w[i] * h[i];
            widest = Math.max(widest, w[i]);
        }
        int sheetW = Math.max(widest, Math.min(2048, (int) Math.ceil(Math.sqrt(area) * 1.6))), atX = 0, atY = 0, row = 0;
        for (int i = 0; i < n; i++) {
            if (atX > 0 && atX + w[i] > sheetW) { atX = 0; atY += row; row = 0; }
            x[i] = atX;
            y[i] = atY;
            atX += w[i];
            row = Math.max(row, h[i]);
        }
        int sheetH = Math.max(8, atY + row);
        NativeImage image = new NativeImage(sheetW, sheetH, true);
        Word[] out = new Word[n];
        try {
            for (int i = 0; i < n; i++) {
                float[] signed = field(s[i], w[i], h[i]);
                for (int q = 0; q < h[i]; q++) for (int p = 0; p < w[i]; p++) image.setColorArgb(x[i] + p, y[i] + q, pack(signed[q * w[i] + p]));
                out[i] = new Word(x[i], y[i], x[i] + w[i], y[i] + h[i], x[i] - s[i].left, y[i] - s[i].top - CAP / 2 * EM, s[i].width, s[i].cuts,
                        spots(signed, w[i], h[i], s[i], new Random(seed * 31 + i)));
            }
        } catch (RuntimeException | Error e) {
            image.close();
            throw e;
        }
        return new Sheet(image, out, (System.nanoTime() - began) / 1_000_000);
    }

    /** Red = distance close to the edge (.5 = on it), green = how near a letter is from outside, blue = how deep inside. */
    private static int pack(float d) {
        int r = Math.round(255 * Math.clamp(.5f + d / (2 * NEAR), 0f, 1f)), g = Math.round(255 * Math.clamp(1 + d / FAR, 0f, 1f)), b = Math.round(255 * Math.clamp(d / 16, 0f, 1f));
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    // ------------------------------------------------------------------ outlines

    private static final class Shapes { Area area; float width; float[] cuts; int left, top; }

    private static final FontRenderContext FRC = new FontRenderContext(null, true, true);
    private static final Map<String, Font> FILES = new HashMap<>();
    private static Set<String> installed;
    /** Tried in this order for text the mod's fonts do not have; the first one that has every letter is used. */
    private static final String[] SYSTEM = {"Yu Gothic UI", "Malgun Gothic", "Microsoft YaHei UI", "Segoe UI", "Nirmala UI", "Leelawadee UI", "Hiragino Sans",
            "Apple SD Gothic Neo", "PingFang SC", "Helvetica Neue", "Noto Sans CJK JP", "Noto Sans CJK KR", "Noto Sans", "DejaVu Sans"};

    private static synchronized Shapes shape(String word, String file, float tracking) {
        if (file == null) {
            Shapes s = pixels(word, tracking);
            if (s != null) return s;
            file = "poppins_bold.ttf";
        }
        Font font = FILES.computeIfAbsent(file, SkyLetters::read);
        boolean own = font != null && font.canDisplayUpTo(word) < 0;
        if (!own) font = system(word);
        boolean joined = file.startsWith("pacifico") && own || SkyLyricsTiming.rightToLeft(word);
        Map<TextAttribute, Object> style = new HashMap<>();
        style.put(TextAttribute.KERNING, TextAttribute.KERNING_ON);
        style.put(TextAttribute.LIGATURES, TextAttribute.LIGATURES_ON);
        if (!joined && tracking > .001f) style.put(TextAttribute.TRACKING, tracking);
        double cap = new TextLayout("H", font.deriveFont(100f), FRC).getOutline(null).getBounds2D().getHeight() / 100;
        if (cap < .3 || cap > 1.4) cap = CAP;
        TextLayout layout = new TextLayout(word, font.deriveFont((float) (EM * CAP / cap)).deriveFont(style), FRC);
        Shapes s = new Shapes();
        s.area = new Area(layout.getOutline(null));             // one outline: letters made of overlapping parts would show the seams
        s.width = Math.max(.12f, layout.getAdvance() / EM - (joined ? 0 : tracking));
        var stops = new java.util.TreeSet<Float>();
        stops.add(0f);
        for (int i = 1; i < word.length(); i++) {
            if (Character.isLowSurrogate(word.charAt(i))) continue;
            float at = layout.getCaretInfo(TextHitInfo.leading(i))[0] / EM;
            if (at > .1f && at < s.width - .1f && at - stops.floor(at) > .1f) stops.add(at);
        }
        s.cuts = new float[stops.size() + 1];
        int k = 0;
        for (float f : stops) s.cuts[k++] = f;
        s.cuts[k] = s.width;
        return s;
    }

    private static Font read(String file) {
        try (InputStream in = SkyLetters.class.getResourceAsStream("/assets/krovex-client/font/" + file)) {
            return in == null ? null : Font.createFont(Font.TRUETYPE_FONT, in);
        } catch (Exception e) {
            return null;
        }
    }

    private static Font system(String word) {
        if (installed == null) installed = new HashSet<>(Arrays.asList(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames(java.util.Locale.ROOT)));
        for (String name : SYSTEM) {
            if (!installed.contains(name)) continue;
            Font f = new Font(name, Font.BOLD, 100);
            if (f.canDisplayUpTo(word) < 0) return f;
        }
        return new Font(Font.SANS_SERIF, Font.BOLD, 100);
    }

    // Minecraft's own letters, as blocks

    private static BufferedImage ascii;

    private static Shapes pixels(String word, float tracking) {
        // the curly marks of lyrics files: Minecraft's picture only has the plain ones
        word = word.replace('\u2019', '\'').replace('\u2018', '\'').replace('\u201C', '"').replace('\u201D', '"')
                .replace('\u2013', '-').replace('\u2014', '-').replace("\u2026", "...");
        for (int i = 0; i < word.length(); i++) if (word.charAt(i) < 33 || word.charAt(i) > 126) return null;
        try {
            if (ascii == null) {
                try (InputStream in = MinecraftClient.getInstance().getResourceManager().getResourceOrThrow(Identifier.ofVanilla("textures/font/ascii.png")).getInputStream()) {
                    ascii = javax.imageio.ImageIO.read(in);
                }
            }
        } catch (Exception e) {
            return null;
        }
        int cell = ascii.getWidth() / 16, step = Math.max(1, cell / 8);
        double px = CAP * EM / 7;
        Shapes s = new Shapes();
        s.area = new Area();
        s.cuts = new float[word.length() + 1];
        double at = 0;
        for (int i = 0; i < word.length(); i++) {
            int c = word.charAt(i), right = 0;
            s.cuts[i] = (float) (at / EM);
            for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) {
                int run = 0;
                while (x + run < 8 && (ascii.getRGB(c % 16 * cell + (x + run) * step, c / 16 * cell + y * step) >>> 24) > 127) run++;
                if (run == 0) continue;
                s.area.add(new Area(new Rectangle2D.Double(at + x * px, (y - 7) * px, run * px, px)));
                x += run;
                right = Math.max(right, x);
            }
            at += (right + 1) * px + tracking * EM;
        }
        s.width = (float) ((at - px - tracking * EM) / EM);
        s.cuts[word.length()] = s.width;
        return s;
    }

    // ------------------------------------------------------------------ distances

    /** For every pixel the distance to the outline: more than 0 inside. */
    private static float[] field(Shapes s, int w, int h) {
        BufferedImage mask = new BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = mask.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.translate(-s.left, -s.top);
        g.fill(s.area);
        g.dispose();
        byte[] in = ((DataBufferByte) mask.getRaster().getDataBuffer()).getData();
        float[] best = new float[w * h];
        Arrays.fill(best, (float) FAR * FAR);
        double[] c = new double[6];
        double px = 0, py = 0, sx = 0, sy = 0;
        for (PathIterator it = s.area.getPathIterator(AffineTransform.getTranslateInstance(-s.left - .5, -s.top - .5), .12); !it.isDone(); it.next()) {
            int kind = it.currentSegment(c);
            if (kind == PathIterator.SEG_MOVETO) { px = sx = c[0]; py = sy = c[1]; continue; }
            double qx = kind == PathIterator.SEG_CLOSE ? sx : c[0], qy = kind == PathIterator.SEG_CLOSE ? sy : c[1];
            // Java cuts some letters in two halves: the seam between them is not an edge. The drawn picture answers that at once for
            // nearly all of them (asking the outline takes seconds for a long word in joined letters)
            boolean flat = Math.abs(py - qy) <= 1e-3;
            int col = Math.clamp(Math.round((px + qx) / 2), 0, w - 1), up = (int) Math.ceil(py - .02) - 1, down = (int) Math.floor(py + .02) + 1;
            if (flat && up >= 0 && down < h && in[up * w + col] != 0 && in[down * w + col] != 0) { px = qx; py = qy; continue; }
            double mx = (px + qx) / 2 + s.left + .5, my = (py + qy) / 2 + s.top + .5;
            if (!flat || !s.area.contains(mx, my - .1) || !s.area.contains(mx, my + .1)) near(best, w, h, (float) px, (float) py, (float) qx, (float) qy);
            px = qx;
            py = qy;
        }
        for (int i = 0; i < best.length; i++) best[i] = in[i] != 0 ? (float) Math.sqrt(best[i]) : -(float) Math.sqrt(best[i]);
        return best;
    }

    private static void near(float[] best, int w, int h, float ax, float ay, float bx, float by) {
        float dx = bx - ax, dy = by - ay, len = dx * dx + dy * dy;
        if (len < 1e-9f) return;
        int x0 = Math.max(0, (int) (Math.min(ax, bx) - FAR)), x1 = Math.min(w - 1, (int) (Math.max(ax, bx) + FAR + 1));
        int y0 = Math.max(0, (int) (Math.min(ay, by) - FAR)), y1 = Math.min(h - 1, (int) (Math.max(ay, by) + FAR + 1));
        for (int y = y0; y <= y1; y++) {
            float ey = y - ay;
            for (int x = x0, i = y * w + x0; x <= x1; x++, i++) {
                float ex = x - ax, t = (ex * dx + ey * dy) / len;
                t = t < 0 ? 0 : t > 1 ? 1 : t;
                float fx = ex - t * dx, fy = ey - t * dy, d = fx * fx + fy * fy;
                if (d < best[i]) best[i] = d;
            }
        }
    }

    /** Points spread evenly over the letters, in no order: the first few are spread as well as all of them. */
    private static float[] spots(float[] d, int w, int h, Shapes s, Random r) {
        List<float[]> out = new ArrayList<>();
        int cell = 5, gw = w / cell + 1, gh = h / cell + 1, letters = Math.max(1, s.cuts.length - 1), most = Math.min(700, letters * 46);
        boolean[] used = new boolean[gw * gh];
        for (int i = 0; i < most * 40 && out.size() < most; i++) {
            float x = PAD + r.nextFloat() * (w - 2 * PAD), y = PAD + r.nextFloat() * (h - 2 * PAD);
            int k = (int) y * w + (int) x, g = (int) y / cell * gw + (int) x / cell;
            if (d[k] < 1.5f || used[g]) continue;
            used[g] = true;
            out.add(new float[] {(x + s.left) / EM, -(y + s.top) / EM - CAP / 2});
        }
        float[] flat = new float[out.size() * 2];
        for (int i = 0; i < out.size(); i++) { flat[i * 2] = out.get(i)[0]; flat[i * 2 + 1] = out.get(i)[1]; }
        return flat;
    }
}
