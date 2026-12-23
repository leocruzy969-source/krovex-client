package com.krovex.client.gui.deck;

import com.krovex.client.gui.deck.DeckGfx.Grad;
import com.krovex.client.gui.deck.DeckGfx.R;
import com.krovex.client.gui.deck.DeckGfx.Square;
import com.krovex.client.gui.deck.DeckType.Style;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

/**
 * A whole notification card ({@link KrovexToast}) painted into ONE picture: shadow, glass, icon and words. Made on a worker, because fonts,
 * shadows and text cost a lot the first time and a card may come in the middle of a fight; the render thread only has to upload it once and
 * draw one quad a frame. Nothing here reads the game: what it needs from there (faces, colours) is handed in.
 */
final class ToastPicture {
    /** Height of a card and of what is in it, in card units ({@link Spec#unit} pixels each). */
    static final float TITLE_H = 60, GAME_H = 56;

    /**
     * How big: {@code unit} = pixels per card unit, {@code game} = the look while playing (bigger words, flatter), {@code maxW} = in units,
     * {@code arrow} = room for the arrow at the end.
     */
    record Spec(boolean game, float unit, float maxW, boolean arrow) {
        float h() { return game ? GAME_H : TITLE_H; }
    }

    /** The theme's colours, read on the render thread. */
    record Colours(Grad glass, Grad tile, int accent, int onAccent) {}

    /** What is at the left: faces (null = no skin, then the first letter of the name), a path icon, the K, or a picture. */
    record Art(List<int[]> faces, List<String> names, int dot, String mark, String icon, boolean warning, boolean logo, BufferedImage picture) {}

    /** Ready for the upload ({@link DeckGfx#keep}): R, G, B, A, premultiplied. */
    final ByteBuffer rgba;
    /** The same while it is painted, {@code w} x {@code h} pixels; the card itself is {@code cw} x {@code ch} at ({@code pad}, {@code pad}). */
    final int[] pm;
    final int w, h, pad, cw, ch;
    /** The width it would like to have, in units. */
    final float natural;

    private static final int RIM = 0xFF10131F;
    static final int WARNING = LobbyKit.RED;

    private ToastPicture(int w, int h, int pad, int cw, int ch, float natural) {
        this.w = w; this.h = h; this.pad = pad; this.cw = cw; this.ch = ch; this.natural = natural;
        pm = new int[w * h];
        rgba = ByteBuffer.allocateDirect(w * h * 4);
    }

    private ToastPicture done() {
        var to = rgba.order(ByteOrder.BIG_ENDIAN).asIntBuffer();
        for (int i = 0; i < pm.length; i++) to.put(i, pm[i] << 8 | pm[i] >>> 24);
        return this;
    }

    static ToastPicture paint(Spec sp, Colours c, Art art, String title, String line) {
        float u = sp.unit, h = sp.h();
        title = clean(title);
        line = clean(line);
        float artW = art.picture != null ? 64 : 36 + 21 * (Math.max(1, art.faces.size()) - 1), left = art.picture != null ? 9 : 12, tx = left + artW + 12, end = sp.arrow ? 42 : 18;
        float ts = sp.game ? 15.5f : 13.5f, ls = sp.game ? 13.5f : 12;
        float room = sp.maxW - tx - end, wide = Math.max(advance(Style.L_ROW, title, ts * u), advance(Style.L_SUB, line, ls * u)) / u;
        float natural = tx + end + wide + 2;
        List<String> heads = List.of(title), lines = List.of(line);
        if (wide > room) {                                            // two lines rather than half a sentence; the title has the news, so it goes first
            boolean longLine = advance(Style.L_SUB, line, ls * u) / u > room;
            if (longLine) { ts -= 1; ls -= sp.game ? 1 : .5f; }
            float least = ts * .9f;
            while (ts > least && advance(Style.L_ROW, title, ts * u) / u > room) ts = Math.max(least, ts - .25f);
            if (advance(Style.L_ROW, title, ts * u) / u > room) {
                heads = wrap(Style.L_ROW, title, ts * u, room * u);
                if (!longLine) ls -= sp.game ? 1 : .5f;
            }
            else if (longLine) lines = wrap(Style.L_SUB, line, ls * u, room * u);
            wide = 0;
            for (String t : heads) wide = Math.max(wide, advance(Style.L_ROW, t, ts * u) / u);
            for (String l : lines) wide = Math.max(wide, advance(Style.L_SUB, l, ls * u) / u);
        }
        float w = Math.min(sp.maxW, Math.max(sp.game ? 210 : 230, tx + end + wide + 2));
        room = w - tx - end;

        float r = sp.game ? 15 : 18, blur = sp.game ? 16 : 34, down = sp.game ? 4 : 10;
        double sigma = blur / 2.0 * u;
        int cw = Math.round(w * u), ch = Math.round(h * u), pad = (int) Math.ceil(2.6 * sigma + down * u) + 1;
        ToastPicture p = new ToastPicture(cw + 2 * pad, ch + 2 * pad, pad, cw, ch, natural);
        p.shadow(sigma, r * u, Math.round(down * u), sp.game ? 0x8C000000 : 0x99000000);
        p.put(R.box(cw, ch, r * u, Square.NONE, c.glass, LobbyKit.white(.16), LobbyKit.white(.10), Math.max(1, u)), cw, ch, 0, 0, -1);

        float cy = h / 2;
        if (art.picture != null) p.place(art.picture, left, cy - 21, 64, 42, 10, u);
        else if (!art.faces.isEmpty()) p.faces(art, c, left, cy, u);
        else p.sign(art, c, left, cy, u);

        // the middles of the rows: a line's own rows close together, a bit more between title and line
        float titleGap = ts * 1.14f, gap = ls * 1.17f, between = heads.size() + lines.size() > 2 ? 16.8f : sp.game ? 19.4f : 19;
        float rowY = cy - ((heads.size() - 1) * titleGap + (line.isEmpty() ? 0 : between + (lines.size() - 1) * gap)) / 2;
        for (int i = 0; i < heads.size(); i++)
            p.words(Style.L_ROW, cut(Style.L_ROW, heads.get(i), ts * u, room * u), ts * u, tx * u, (rowY + i * titleGap) * u, LobbyKit.WHITE);
        rowY += (heads.size() - 1) * titleGap + between;
        for (int i = 0; i < lines.size(); i++)
            p.words(Style.L_SUB, cut(Style.L_SUB, lines.get(i), ls * u, room * u), ls * u, tx * u, (rowY + i * gap) * u, 0xFFD3D6E0);
        return p.done();
    }

    // ------------------------------------------------------------------ what is at the left

    private void faces(Art art, Colours c, float x, float cy, float u) {
        int n = art.faces.size();
        for (int i = n - 1; i >= 0; i--) {                           // the first friend lies on top
            float cx = x + 18 + 21 * i;
            if (n > 1) disc(cx, cy, 40, RIM, u);
            int[] face = art.faces.get(i);
            int d = Math.round(36 * u);
            if (face != null) put(DeckGfx.premultiply(DeckHeads.raster(face, d, d, .5)), d, d, at(cx - 18, u), at(cy - 18, u), -1);
            else {
                put(R.box(d, d, d / 2.0, Square.NONE, c.tile, 0, 0, 1), d, d, at(cx - 18, u), at(cy - 18, u), -1);
                String name = art.names.get(i), letter = name.isEmpty() ? "?" : name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase(java.util.Locale.ROOT);
                words(Style.L_ROW, letter, 16 * u, cx * u - advance(Style.L_ROW, letter, 16 * u) / 2, cy * u, LobbyKit.WHITE);
            }
        }
        float mx = x + 18 + 21 * (n - 1) + 13, my = cy + 13;
        if (art.dot != 0) {
            disc(mx, my, 15, RIM, u);
            disc(mx, my, 10.5f, art.dot, u);
        } else if (art.mark != null) {
            disc(mx, my, 22, RIM, u);
            disc(mx, my, 18, c.accent, u);
            icon(art.mark, mx - 5.5f, my - 5.5f, 11, 2.7f, c.onAccent, u);
        }
    }

    private void sign(Art art, Colours c, float x, float cy, float u) {
        int d = Math.round(36 * u), px = at(x, u), py = at(cy - 18, u);
        if (art.warning) put(R.box(d, d, 12 * u, Square.NONE, Grad.solid(DeckTheme.a(WARNING, .20)), DeckTheme.a(WARNING, .45), 0, Math.max(1, u)), d, d, px, py, -1);
        else put(R.box(d, d, 12 * u, Square.NONE, c.tile, LobbyKit.white(.12), 0, Math.max(1, u)), d, d, px, py, -1);
        if (art.logo) {
            int kw = Math.round(23 * u), kh = Math.round(23 * DeckMenuScreen.LOGO_H / DeckMenuScreen.LOGO_W * u);
            put(DeckGfx.premultiply(DeckMenuScreen.kLogo(kw, kh)), kw, kh, px + (d - kw) / 2, py + (d - kh) / 2, -1);
        } else icon(art.icon, x + 8, cy - 10, 20, 1.9f, art.warning ? WARNING : LobbyKit.WHITE, u);
    }

    /** A picture that fills the round box, cut at its sides. */
    private void place(BufferedImage img, float x, float y, float w, float h, float r, float u) {
        int bw = Math.round(w * u), bh = Math.round(h * u);
        int[] small = shrink(img, bw, bh), mask = R.boxMask(bw, bh, r * u, Square.NONE, 0);
        for (int i = 0; i < small.length; i++) small[i] = mul(small[i], mask[i]);
        int px = at(x, u), py = at(y, u);
        put(small, bw, bh, px, py, -1);
        put(R.ringMask(bw, bh, r * u, Square.NONE, Math.max(1, u)), bw, bh, px, py, R.pm(LobbyKit.white(.22)));
    }

    /** The middle of {@code img} averaged down (or up) to {@code w} x {@code h}. */
    static int[] shrink(BufferedImage img, int w, int h) {
        double k = Math.min(img.getWidth() / (double) w, img.getHeight() / (double) h);
        double ox = (img.getWidth() - w * k) / 2, oy = (img.getHeight() - h * k) / 2;
        int n = Math.clamp((int) Math.ceil(k), 1, 8);
        int[] out = new int[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int r = 0, g = 0, b = 0;
            for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
                int c = img.getRGB(Math.clamp((int) (ox + (x + (i + .5) / n) * k), 0, img.getWidth() - 1), Math.clamp((int) (oy + (y + (j + .5) / n) * k), 0, img.getHeight() - 1));
                r += c >> 16 & 255; g += c >> 8 & 255; b += c & 255;
            }
            int q = n * n;
            out[y * w + x] = 0xFF000000 | r / q << 16 | g / q << 8 | b / q;
        }
        return out;
    }

    // ------------------------------------------------------------------ painting

    /** A place in card units, in pixels of the card. */
    private static int at(float v, float u) { return Math.round(v * u); }

    private void disc(float cx, float cy, float size, int argb, float u) {
        int d = Math.max(1, Math.round(size * u));
        put(R.boxMask(d, d, d / 2.0, Square.NONE, 0), d, d, Math.round(cx * u - d / 2f), Math.round(cy * u - d / 2f), R.pm(argb));
    }

    private void icon(String path, float x, float y, float size, float stroke, int argb, float u) {
        int d = Math.max(1, Math.round(size * u));
        put(R.icon(d, d, path, stroke), d, d, at(x, u), at(y, u), R.pm(argb));
    }

    private void shadow(double sigma, double r, int down, int argb) {
        int[] mask = R.shadow(w, h, 1, pad, cw, ch, Math.min(r, ch / 2.0), sigma);
        int tint = R.pm(argb);
        for (int y = down; y < h; y++) for (int x = 0; x < w; x++) pm[y * w + x] = mul(tint, mask[(y - down) * w + x]);
    }

    /** One line of text; {@code x} and the middle {@code cy} in pixels of the card. */
    private void words(Style st, String text, float px, float x, float cy, int argb) {
        if (text.isBlank()) return;
        float k = px / st.size;
        DeckType.Raster r = DeckType.measureRaster(st, text, k);
        if (r.w() <= 0 || r.h() <= 0) return;
        float base = cy + (DeckType.ascent(st) - DeckType.descent(st)) / 2 * k;
        put(DeckGfx.premultiply(DeckType.rasterise(r, r.w(), r.h())), r.w(), r.h(), Math.round(x) - r.originX(), Math.round(base) - r.baseRow(), R.pm(argb));
    }

    /** Lays {@code src} over the card at ({@code x}, {@code y}) of the card; {@code tint} (premultiplied) multiplies it, -1 = as it is. */
    private void put(int[] src, int sw, int sh, int x, int y, int tint) {
        int ox = x + pad, oy = y + pad;
        for (int j = Math.max(0, -oy); j < sh && j + oy < h; j++) for (int i = Math.max(0, -ox); i < sw && i + ox < w; i++) {
            int s = src[j * sw + i];
            if (s == 0) continue;
            if (tint != -1) s = mul(s, tint);
            int o = (j + oy) * w + i + ox, d = pm[o], keep = 255 - (s >>> 24);
            pm[o] = keep == 0 ? s : s + (scale(d >>> 24, keep) << 24 | scale(d >> 16 & 255, keep) << 16 | scale(d >> 8 & 255, keep) << 8 | scale(d & 255, keep));
        }
    }

    private static int scale(int v, int k) { return (v * k + 127) / 255; }

    private static int mul(int a, int b) {
        return scale(a >>> 24, b >>> 24) << 24 | scale(a >> 16 & 255, b >> 16 & 255) << 16 | scale(a >> 8 & 255, b >> 8 & 255) << 8 | scale(a & 255, b & 255);
    }

    // ------------------------------------------------------------------ words

    private static String clean(String s) { return s == null ? "" : s.replaceAll("\\s+", " ").strip(); }

    /** Not {@link DeckType#width}: its memory belongs to the render thread. */
    private static float advance(Style st, String text, float px) { return text.isBlank() ? 0 : DeckType.layout(st, text, px).getAdvance(); }

    private static String cut(Style st, String text, float px, float room) {
        if (advance(st, text, px) <= room) return text;
        int lo = 0, hi = text.codePointCount(0, text.length());
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            if (advance(st, text.substring(0, text.offsetByCodePoints(0, mid)).stripTrailing() + "\u2026", px) <= room) lo = mid; else hi = mid - 1;
        }
        return text.substring(0, text.offsetByCodePoints(0, lo)).stripTrailing() + "\u2026";
    }

    /** Two lines; what does not fit in the second one is cut there. */
    private static List<String> wrap(Style st, String text, float px, float room) {
        if (advance(st, text, px) <= room) return List.of(text);
        int at = 0;
        for (int next = text.indexOf(' '); next > 0; next = text.indexOf(' ', next + 1)) {
            if (advance(st, text.substring(0, next), px) > room) break;
            at = next;
        }
        int from = at == 0 ? 0 : at + 1, end = text.indexOf(' ', from);
        if (end < 0) end = text.length();
        if (advance(st, text.substring(from, end), px) > room || at > 0 && advance(st, text.substring(0, at), px) < room * .4f) {
            // a very long word (a server's name) is broken, after a dot or dash if there is one: no single word alone in the first line
            int fits = from, dot = 0;
            for (int i = from; i < end; i += Character.charCount(text.codePointAt(i))) {
                int next = i + Character.charCount(text.codePointAt(i));
                if (advance(st, text.substring(0, next), px) > room) break;
                fits = next;
                if (end - next > 4 && ".-/_".indexOf(text.charAt(i)) >= 0) dot = next;
            }
            int cut = dot > from && advance(st, text.substring(0, dot), px) > room * .5f ? dot : fits;
            if (cut > from + 3) return List.of(text.substring(0, cut), text.substring(cut));
        }
        if (at == 0) return List.of(text);
        if (st == Style.L_ROW) {                                      // a title in two halves of about the same length, not one word below it
            for (int b = text.lastIndexOf(' ', at - 1); b > 0 && advance(st, text.substring(b + 1), px) <= advance(st, text.substring(0, at), px); b = text.lastIndexOf(' ', b - 1)) at = b;
        }
        return List.of(text.substring(0, at), text.substring(at + 1));
    }
}
