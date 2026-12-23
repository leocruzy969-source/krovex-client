package com.krovex.client.lobby;

import com.krovex.client.lobby.LobbyPictures.Raw;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;
import org.lwjgl.system.MemoryUtil;

/**
 * All block pictures of a scene in one, made when the scene is loaded: tints are painted in, every tile has a wide border of
 * its own edge colours, and the smaller copies (mip levels) keep see-through leaves as dense as they are up close.
 * Moving pictures (fire, lava, water, lanterns) keep their plain frames; the border and the smaller copies of one are made
 * when it is laid over its tile. The still pictures are outside the Java heap: {@link #free} them on every way out.
 */
final class LobbyAtlas {
    static final int LEVELS = 5, BORDER = 16;
    private static final int MOST = 64, FRAMES = 64;       // tiles of HD packs are shrunk to this; longest strip
    private static final long MOST_MOVING = 16 << 20;      // bytes of all frames together: in a pack with more, the rest stands still

    interface Source {
        /** The picture of this name (see {@link LobbyPictures#read}), or null. */
        Raw read(String name);
    }

    /** A tile that moves: where its cell is in the atlas, and all its frames one after the other ({@code side} x {@code side}, ARGB). */
    record Moving(int x, int y, int side, int cell, int[] tiles, int[] order, float seconds, Work work) {
        int frame(double t) { return order[(int) (t / seconds % order.length)]; }

        /** The pixels of a level of a frame, good until the next call; ask for level 0 first, it makes them all. */
        ByteBuffer pixels(int frame, int level) {
            if (level == 0) work.cell(tiles, frame * side * side, side, cell);
            return work.bytes(level, cell >> level);
        }
    }

    /** Room to make one cell with all its levels, used again and again. */
    private static final class Work {
        final int[][] levels = new int[LEVELS][];
        final ByteBuffer out;

        Work(int most) {
            for (int l = 0; l < LEVELS; l++) levels[l] = new int[(most >> l) * (most >> l)];
            out = ByteBuffer.allocateDirect(most * most * 4).order(ByteOrder.LITTLE_ENDIAN);
        }

        /** The tile that starts at {@code at} in the middle of its cell with the border around it, and every smaller level of that. */
        void cell(int[] tile, int at, int side, int cell) {
            int solid = 0;
            for (int y = 0; y < cell; y++) for (int x = 0; x < cell; x++) {
                levels[0][y * cell + x] = tile[at + Math.clamp(y - BORDER, 0, side - 1) * side + Math.clamp(x - BORDER, 0, side - 1)];
            }
            for (int i = at; i < at + side * side; i++) if (tile[i] >>> 24 >= 128) solid++;
            for (int l = 1; l < LEVELS; l++) {
                int size = cell >> l;
                half(levels[l - 1], levels[l], size);
                if (solid > 0 && solid < side * side) dense(levels[l], size, BORDER >> l, Math.max(1, side >> l), solid / (double) (side * side));
            }
        }

        ByteBuffer bytes(int level, int size) {
            for (int i = 0; i < size * size; i++) out.putInt(i * 4, turned(levels[level][i]));
            return out.slice(0, size * size * 4);
        }
    }

    final int width, height;
    /** RGBA of every level; null after {@link #free}. */
    ByteBuffer[] levels;
    /** u, v of the top left corner and the size (du, dv) of every texture. */
    final float[] uv;
    final List<Moving> moving = new ArrayList<>();

    LobbyAtlas(String[] names, int[] tints, Source source) {
        int n = names.length;
        int[] side = new int[n], cell = new int[n], cx = new int[n], cy = new int[n];
        int[][] tiles = new int[n][];                       // the frames of every texture, one after the other
        int[][] order = new int[n][];
        int[] ticks = new int[n];
        long kept = 0;
        for (int i = 0; i < n; i++) {
            Raw raw = source.read(names[i]);
            if (raw == null || raw.w() < 1 || raw.h() < 1) raw = missing();
            int s = Math.min(raw.w(), raw.h()), there = Math.min(FRAMES, raw.h() / s);
            side[i] = Math.min(MOST, s);
            cell[i] = (side[i] + 2 * BORDER + 15) / 16 * 16;
            long bytes = there * side[i] * side[i] * 4L;
            if (raw.frames() != null && there > 1 && kept + bytes <= MOST_MOVING) {
                int[] play = Arrays.stream(raw.frames()).filter(f -> f >= 0 && f < there).toArray();
                if (play.length > 1) { order[i] = play; kept += bytes; }
                ticks[i] = Math.max(1, raw.ticks());
            }
            int frames = order[i] == null ? 1 : there;
            tiles[i] = new int[frames * side[i] * side[i]];
            for (int f = 0; f < frames; f++) shrink(raw, f, s, side[i], tints[i], tiles[i]);
        }
        Integer[] big = IntStream.range(0, n).boxed().sorted(Comparator.comparingInt((Integer i) -> -cell[i])).toArray(Integer[]::new);
        int w = 256, h;
        while ((h = pack(big, cell, w, cx, cy)) > w && w < 4096) w *= 2;
        width = w;
        height = Math.max(16, h);                           // cells are multiples of 16, so every level has whole pixels
        uv = new float[n * 4];
        for (int i = 0; i < n; i++) {
            uv[i * 4] = (cx[i] + BORDER) / (float) width;
            uv[i * 4 + 1] = (cy[i] + BORDER) / (float) height;
            uv[i * 4 + 2] = side[i] / (float) width;
            uv[i * 4 + 3] = side[i] / (float) height;
        }
        Work work = new Work(n == 0 ? 16 : cell[big[0]]);
        levels = new ByteBuffer[LEVELS];
        try {
            for (int l = 0; l < LEVELS; l++) levels[l] = MemoryUtil.memCalloc((width >> l) * (height >> l) * 4).order(ByteOrder.LITTLE_ENDIAN);
            for (int i = 0; i < n; i++) {
                work.cell(tiles[i], 0, side[i], cell[i]);
                for (int l = 0; l < LEVELS; l++) {
                    int c = cell[i] >> l;
                    for (int y = 0; y < c; y++) for (int x = 0; x < c; x++)
                        levels[l].putInt((((cy[i] >> l) + y) * (width >> l) + (cx[i] >> l) + x) * 4, turned(work.levels[l][y * c + x]));
                }
                if (order[i] != null) moving.add(new Moving(cx[i], cy[i], side[i], cell[i], tiles[i], order[i], ticks[i] / 20f, work));
                tiles[i] = null;
            }
        } catch (Throwable e) {
            free();
            throw e;
        }
    }

    /** The graphics card has the still pictures now, or nobody wants them: they are not needed here any more. */
    void free() {
        if (levels != null) for (ByteBuffer b : levels) MemoryUtil.memFree(b);
        levels = null;
    }

    /** An ARGB number as the bytes R, G, B, A. */
    private static int turned(int c) { return c & 0xFF00FF00 | (c & 255) << 16 | c >> 16 & 255; }

    /** Puts the cells in rows, biggest first; returns the height used. */
    private static int pack(Integer[] order, int[] cell, int width, int[] cx, int[] cy) {
        int x = 0, y = 0, row = 0;
        for (int i : order) {
            if (x + cell[i] > width) { x = 0; y += row; row = 0; }
            cx[i] = x;
            cy[i] = y;
            x += cell[i];
            row = Math.max(row, cell[i]);
        }
        return y + row;
    }

    /** Writes one square frame of a picture into {@code out}, at the size used here and tinted. See-through pixels get the tile's average colour. */
    private static void shrink(Raw raw, int frame, int from, int side, int tint, int[] out) {
        int at = frame * side * side;
        double[] mean = new double[4];
        for (int y = 0; y < side; y++) for (int x = 0; x < side; x++) {
            int x0 = x * from / side, x1 = Math.max(x0 + 1, (x + 1) * from / side), y0 = y * from / side, y1 = Math.max(y0 + 1, (y + 1) * from / side);
            double r = 0, g = 0, b = 0, a = 0;
            for (int v = y0; v < y1; v++) for (int u = x0; u < x1; u++) {
                int c = raw.argb()[(frame * from + v) * raw.w() + u], k = c >>> 24;
                r += (c >> 16 & 255) * k;
                g += (c >> 8 & 255) * k;
                b += (c & 255) * k;
                a += k;
            }
            mean[0] += r; mean[1] += g; mean[2] += b; mean[3] += a;
            if (a > 0) out[at + y * side + x] = argb(a / ((x1 - x0) * (y1 - y0)), r / a, g / a, b / a);
        }
        double all = Math.max(1, mean[3]);
        int fill = argb(0, mean[0] / all, mean[1] / all, mean[2] / all);
        for (int i = at; i < at + side * side; i++) {
            int c = out[i] >>> 24 == 0 ? fill : out[i];
            out[i] = c & 0xFF000000 | (c >> 16 & 255) * (tint >> 16 & 255) / 255 << 16 | (c >> 8 & 255) * (tint >> 8 & 255) / 255 << 8 | (c & 255) * (tint & 255) / 255;
        }
    }

    private static void half(int[] from, int[] out, int size) {
        for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
            double r = 0, g = 0, b = 0, a = 0, all = 0;
            for (int i = 0; i < 4; i++) {
                int c = from[(y * 2 + (i >> 1)) * size * 2 + x * 2 + (i & 1)];
                double k = (c >>> 24) + .5;
                r += (c >> 16 & 255) * (c >> 16 & 255) * k;
                g += (c >> 8 & 255) * (c >> 8 & 255) * k;
                b += (c & 255) * (c & 255) * k;
                a += c >>> 24;
                all += k;
            }
            out[y * size + x] = argb(a / 4, Math.sqrt(r / all), Math.sqrt(g / all), Math.sqrt(b / all));
        }
    }

    /** Changes the see-through-ness of a smaller level so that as much of the tile stays solid as in the full picture. */
    private static void dense(int[] px, int size, int at, int side, double solid) {
        double low = 0, high = 16;
        for (int step = 0; step < 12; step++) {
            double k = (low + high) / 2;
            int is = 0;
            for (int y = 0; y < side; y++) for (int x = 0; x < side; x++) if ((px[(at + y) * size + at + x] >>> 24) * k >= 128) is++;
            if (is < solid * side * side) low = k; else high = k;
        }
        for (int i = 0; i < size * size; i++) px[i] = px[i] & 0xFFFFFF | (int) Math.min(255, (px[i] >>> 24) * high) << 24;
    }

    private static int argb(double a, double r, double g, double b) {
        return (int) Math.min(255, a + .5) << 24 | (int) Math.min(255, r + .5) << 16 | (int) Math.min(255, g + .5) << 8 | (int) Math.min(255, b + .5);
    }

    /** A block some pack does not have: plain stone grey. */
    private static Raw missing() {
        int[] px = new int[256];
        Arrays.fill(px, 0xFF7D7D7D);
        return new Raw(px, 16, 16, null, 1);
    }

    /** Reads the "animation" part of a .png.mcmeta file; {@code count} = the frames in the strip. Null = it stands still. */
    static int[] frames(com.google.gson.JsonObject meta, int count, int[] ticks) {
        if (meta == null || !meta.has("animation") || count < 2) return null;
        var a = meta.getAsJsonObject("animation");
        ticks[0] = a.has("frametime") ? Math.max(1, a.get("frametime").getAsInt()) : 1;
        if (!a.has("frames")) return IntStream.range(0, count).toArray();
        var list = new ArrayList<Integer>();
        for (var e : a.getAsJsonArray("frames")) {
            if (!e.isJsonObject()) { list.add(e.getAsInt()); continue; }
            var o = e.getAsJsonObject();                    // a frame that stays longer: put in several times
            int times = o.has("time") ? Math.clamp(Math.round(o.get("time").getAsInt() / (float) ticks[0]), 1, 20) : 1;
            for (int i = 0; i < times; i++) list.add(o.get("index").getAsInt());
        }
        return list.stream().mapToInt(Integer::intValue).toArray();
    }
}
