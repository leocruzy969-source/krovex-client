package com.krovex.client.gui.kx.screens.intro;

import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads the pictures of a loading screen film ahead, on one thread a little below normal priority. The two sequences are one row of
 * frames (IN, then OUT) and at most {@link #RING} decoded ones wait at a time, so the first OUT frames are there while the
 * loop still plays. The still pictures come right after the first IN frames. Files come from our own jar by class loader:
 * Minecraft's resource manager is not ready yet when this starts. Every picture is native memory with one owner: the
 * ring, or whoever took it ({@link Pic#free}).
 */
final class FilmFrames implements AutoCloseable {
    static final int RING = 12;

    /** The menu's accent when the film starts (Kx.accentMap): hue shift in degrees, saturation and brightness in percent. */
    record Accent(float hue, int sat, int bright) {
        static final Accent NONE = new Accent(0, 100, 100);
        boolean none() { return Math.abs(hue % 360) < .5f && sat == 100 && bright == 100; }
    }

    /** One decoded picture, R G B A bytes. */
    static final class Pic {
        final int index, w, h;                      // index = frame number in the row, -1 for a still
        private ByteBuffer rgba;
        Pic(int index, int w, int h, ByteBuffer rgba) { this.index = index; this.w = w; this.h = h; this.rgba = rgba; }
        ByteBuffer pixels() { return rgba; }
        void free() {
            ByteBuffer b = rgba;
            rgba = null;
            if (b != null) STBImage.stbi_image_free(b);
        }
    }

    private final String dir;
    private final int in, total;
    private final Accent accent;
    private final List<String> stills;

    private final Object lock = new Object();
    private final ArrayDeque<Pic> ring = new ArrayDeque<>();
    private final Map<String, Pic> stillPics = new HashMap<>();
    private int want, next, broken, newest = -1;
    private boolean closed, stillsDone, baseBroken, sequenceBroken;
    private String problem;

    /**
     * @param key    folder of the film
     * @param in     frames of the first sequence (0 = none, e.g. Reduce animations)
     * @param out    frames of the last sequence
     * @param stills pictures of the loop, each once, the base picture first (only that one has colours to shift)
     */
    FilmFrames(String key, int in, int out, List<String> stills, Accent accent) {
        this.dir = path(key, "");
        this.in = in;
        this.total = in + out;
        this.accent = accent;
        this.stills = List.copyOf(stills);
    }

    static String path(String key, String file) { return "/assets/krovex-client/intro/" + key + "/" + file; }

    static byte[] read(String path) throws IOException {
        try (InputStream s = FilmFrames.class.getResourceAsStream(path)) {
            if (s == null) throw new IOException("missing " + path);
            return s.readAllBytes();
        }
    }

    void start() {
        Thread t = new Thread(this::run, "krovex-intro-film");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);       // lower would wait behind the resource loading on a small processor
        t.start();
    }

    // ------------------------------------------------------------------ render thread

    /** The newest decoded frame up to {@code index}, or null when there is none yet. Older ones are thrown away and never read again. The caller frees it. */
    Pic take(int index) {
        synchronized (lock) {
            if (index > want) want = index;
            Pic best = null;
            while (!ring.isEmpty() && ring.peekFirst().index <= index) {
                if (best != null) best.free();
                best = ring.pollFirst();
            }
            lock.notifyAll();
            return best;
        }
    }

    /** A still picture that is ready (once; the caller frees it), or null. */
    Pic still(String file) { synchronized (lock) { return stillPics.remove(file); } }

    /** That still is read and waits. */
    boolean has(String file) { synchronized (lock) { return stillPics.containsKey(file); } }

    /** All still pictures were read (or cannot be). */
    boolean stillsDone() { synchronized (lock) { return stillsDone; } }
    boolean baseBroken() { synchronized (lock) { return baseBroken; } }
    /** For FilmClock.tick: the highest frame number read so far of IN or OUT. */
    int newest(boolean out) {
        synchronized (lock) {
            if (sequenceBroken) return FilmClock.FAILED;
            return out ? Math.max(-1, newest - in) : Math.min(newest, in - 1);
        }
    }
    /** What went wrong first, for the log. */
    String problem() { synchronized (lock) { return problem; } }

    /** Stops the thread and frees everything that nobody took. */
    @Override public void close() {
        synchronized (lock) {
            closed = true;
            for (Pic p : ring) p.free();
            ring.clear();
            for (Pic p : stillPics.values()) p.free();
            stillPics.clear();
            lock.notifyAll();
        }
    }

    // ------------------------------------------------------------------ worker

    private void run() {
        try {
            frames(false);                           // something to show at once
            for (int i = 0; i < stills.size(); i++) {
                String f = stills.get(i);
                Pic p = null;
                try { p = decode(dir + f, -1, i == 0); }
                catch (IOException | RuntimeException e) { note(e); }
                synchronized (lock) {
                    if (p == null) baseBroken |= i == 0;
                    else if (closed) p.free();
                    else stillPics.put(f, p);
                    if (closed) return;
                }
                frames(false);                       // the film may be playing already: it goes first
            }
            synchronized (lock) { stillsDone = true; }
            frames(true);
        } catch (InterruptedException e) {
            // nobody interrupts it: only the end of the game
        } catch (Throwable e) {
            note(e);
            synchronized (lock) { sequenceBroken = true; if (!stillsDone) baseBroken = true; stillsDone = true; }
        }
    }

    /** Fills the ring. {@code toTheEnd}: waits for room until the last frame is read. */
    private void frames(boolean toTheEnd) throws InterruptedException {
        while (true) {
            int i;
            synchronized (lock) {
                while (true) {
                    if (closed || sequenceBroken) return;
                    if (next < want) next = want;                       // too slow: go on with the frame that is needed now
                    if (next >= total) return;
                    if (ring.size() < RING) break;
                    if (!toTheEnd) return;
                    lock.wait();
                }
                i = next++;
            }
            Pic p = null;
            try { p = decode(dir + (i < in ? FilmSpec.frame(false, i) : FilmSpec.frame(true, i - in)), i, true); }
            catch (IOException | RuntimeException e) { note(e); }
            synchronized (lock) {
                if (p == null) { if (++broken >= 4) sequenceBroken = true; }
                else if (closed) p.free();
                else { broken = 0; newest = i; ring.addLast(p); }
            }
        }
    }

    private void note(Throwable e) { synchronized (lock) { if (problem == null) problem = e.toString(); } }

    private Pic decode(String path, int index, boolean colour) throws IOException {
        byte[] file = read(path);
        ByteBuffer src = MemoryUtil.memAlloc(file.length);
        try (MemoryStack st = MemoryStack.stackPush()) {
            src.put(file).flip();
            IntBuffer w = st.mallocInt(1), h = st.mallocInt(1), n = st.mallocInt(1);
            ByteBuffer px = STBImage.stbi_load_from_memory(src, w, h, n, 4);
            if (px == null) throw new IOException(path + ": " + STBImage.stbi_failure_reason());
            Pic p = new Pic(index, w.get(0), h.get(0), px);
            if (colour && !accent.none() && n.get(0) >= 3) {
                try { shift(px, p.w, p.h, accent); } catch (RuntimeException e) { p.free(); throw e; }
            }
            return p;
        } finally { MemoryUtil.memFree(src); }
    }

    /** The accent on every pixel, the same sums as Kx.accentMap: black, grey and white stay as they are. */
    static void shift(ByteBuffer rgba, int w, int h, Accent a) {
        double rad = Math.toRadians(a.hue), c = Math.cos(rad), s = Math.sin(rad), sat = Math.clamp(a.sat, 0, 100) / 100.0;
        double[] m = {.213 + c * .787 - s * .213, .715 - c * .715 - s * .715, .072 - c * .072 + s * .928,
                .213 - c * .213 + s * .143, .715 + c * .285 + s * .140, .072 - c * .072 - s * .283,
                .213 - c * .213 - s * .787, .715 - c * .715 + s * .715, .072 + c * .928 + s * .072};
        double[] y = {.2126, .7152, .0722};
        int[] k = new int[9];                                            // saturation x hue, 16 bit fixed point
        for (int col = 0; col < 3; col++) {
            double lum = y[0] * m[col] + y[1] * m[3 + col] + y[2] * m[6 + col];
            for (int row = 0; row < 3; row++) k[row * 3 + col] = (int) Math.round((lum + (m[row * 3 + col] - lum) * sat) * 65536);
        }
        float bright = sat <= 0 ? 0 : a.bright / 100f - 1;
        IntBuffer ib = rgba.duplicate().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
        int[] line = new int[w];
        for (int j = 0; j < h; j++) {
            ib.get(j * w, line);
            matrix(line, k[0], k[1], k[2], k[3], k[4], k[5], k[6], k[7], k[8]);
            if (bright != 0) brighten(line, bright);
            ib.put(j * w, line);
        }
    }

    /** Kept this plain so that Java turns it into vector code. Pixels are 0xAABBGGRR. */
    private static void matrix(int[] line, int rr, int rg, int rb, int gr, int gg, int gb, int br, int bg, int bb) {
        for (int x = 0; x < line.length; x++) {
            int p = line[x], r = p & 255, g = p >> 8 & 255, b = p >> 16 & 255;
            int nr = Math.max(0, Math.min(255, rr * r + rg * g + rb * b + 32768 >> 16));
            int ng = Math.max(0, Math.min(255, gr * r + gg * g + gb * b + 32768 >> 16));
            int nb = Math.max(0, Math.min(255, br * r + bg * g + bb * b + 32768 >> 16));
            line[x] = 0xFF000000 | nb << 16 | ng << 8 | nr;
        }
    }

    /** Only the coloured parts change brightness. */
    private static void brighten(int[] line, float bright) {
        for (int x = 0; x < line.length; x++) {
            int p = line[x], r = p & 255, g = p >> 8 & 255, b = p >> 16 & 255, mx = Math.max(r, Math.max(g, b));
            if (mx == 0) continue;
            float f = 1 + bright * (mx - Math.min(r, Math.min(g, b))) / mx;
            line[x] = 0xFF000000 | byt(Math.round(b * f)) << 16 | byt(Math.round(g * f)) << 8 | byt(Math.round(r * f));
        }
    }

    private static int byt(int v) { return v < 0 ? 0 : Math.min(v, 255); }

    /** A small grey picture as bytes (order.png), or null when it cannot be read. {@code size} gets its width and height. */
    static byte[] grey(String key, String file, int[] size) {
        ByteBuffer src = null, px = null;
        try (MemoryStack st = MemoryStack.stackPush()) {
            byte[] data = read(path(key, file));
            src = MemoryUtil.memAlloc(data.length);
            src.put(data).flip();
            IntBuffer w = st.mallocInt(1), h = st.mallocInt(1), n = st.mallocInt(1);
            px = STBImage.stbi_load_from_memory(src, w, h, n, 1);
            if (px == null) return null;
            byte[] out = new byte[w.get(0) * h.get(0)];
            px.get(0, out);
            size[0] = w.get(0);
            size[1] = h.get(0);
            return out;
        } catch (IOException | RuntimeException e) {
            return null;
        } finally {
            if (px != null) STBImage.stbi_image_free(px);
            if (src != null) MemoryUtil.memFree(src);
        }
    }
}
