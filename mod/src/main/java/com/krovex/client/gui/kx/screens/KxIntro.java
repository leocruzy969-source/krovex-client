package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxBigText;
import com.krovex.client.gui.kx.KxPaint;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.screens.intro.FilmPlayer;
import com.krovex.client.gui.kx.screens.title.TitleStyle;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import org.joml.Matrix3x2fStack;

/**
 * The launch intro (design/new-gui/Intro.dc.html). Plays once per game start, drawn over Minecraft's loading screen
 * while the game loads, then over the title screen (or first-time setup) that is already built underneath, into which
 * it hands off. Timeline in seconds (t): glow + ring in 0-0.6, dial (60 ticks, hand) from 0.4, ticks/hand fade and ring
 * thickens 2.5-3.0, ring opens and swings 3.0-4.0, squashes into a slash 4.0-4.35, K logo wipes in 4.25-4.8, slash fades
 * 4.7-5.1, wordmark rises 4.75-5.35, hand-off 5.55-6.25 (layer fades, grows to 106%).
 * All of it up to the finished logo plays while the game is still loading, and the logo waits there, with a thin line that
 * shows how far the loading is. The hand-off comes as soon as the game is ready (minimum 1.5 s) and the picture behind the
 * title is there ({@link TitleStyle#pictureReady}, at most 3 s more), so the intro itself makes nobody wait. (Until 0.1.341
 * it waited at the dial and played the logo part, 3 s, after the loading.) The dial only turns on while the pictures of the
 * logo part are still being built. A game that is ready before the logo gets the rest of the timeline at double speed. Any
 * key or click skips to the hand-off once the game is ready. Reduce animations: a static glowing logo and wordmark while
 * the game loads, then a plain cross-fade.
 */
public final class KxIntro {
    private KxIntro() {}

    private static boolean started, finished, skipToHandoff;
    private static long startNanos = -1, lastNanos, readyNanos = -1, handoffNanos = -1;
    private static float tl;                       // timeline seconds (holds at LOGO while loading)
    private static float extraSpin;                 // degrees the hand keeps turning while the pictures are built
    /** Timeline seconds where it can wait: the turning dial, and the finished logo (the hand-off starts there). */
    private static final float DIAL = 2.5f, LOGO = 5.55f;
    /** Longest wait for the picture behind the title once the game is ready (the logo part took this long before). */
    private static final float PICTURE_S = 3f;
    /** Frames in a row that were quick since the game is ready, and how many it takes (or {@code CALM_S} seconds on a slow PC). */
    private static int calm;
    private static final int CALM = 4;
    private static final float CALM_S = 1f;
    private static float waited;                    // seconds the finished logo has been waiting
    private static float progress, shownProgress;   // how far the loading is, 0..1: Minecraft's number, and the line on screen

    /** Minecraft's loading screen tells how far it is, 0..1. The line never goes back (a load that is tried again starts at 0). */
    public static void progress(float share) { if (share > progress) progress = Math.min(1, share); }

    /** True until the intro has fully handed off (screens draw it over themselves while true). */
    public static boolean active() {
        if (finished) return false;
        if (!started) {
            KxPrefs p = KxPrefs.get();
            if (!p.playIntro || !p.customMenu) {
                finished = true;
                LOG.info("Launch intro: not played ({})", !p.customMenu ? "Custom menu off" : "Play launch intro off");
                return false;
            }
            LOG.info("Launch intro: playing{}", p.reduceAnimations ? " (Reduce animations: static logo)" : "");
            started = true;
            startNanos = System.nanoTime();
            lastNanos = startNanos;
        }
        return true;
    }

    /** Any key or click: jump to the hand-off (a click during the hand-off finishes it). */
    public static void skip() {
        if (finished) return;
        if (handoffNanos > 0) { finish(); return; }
        skipToHandoff = true;
    }

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("krovex-client");

    // ---------------- test aid: frame capture (only with config/krovex-client/intro-capture.flag present)
    private static Boolean captureOn;
    private static long lastCapture, captureUntil = -1;
    private static int captureIndex;

    /** Called after every whole frame; saves screenshots/krovex-intro-NNN.png every 0.25 s from start-up to 3 s after the intro. */
    public static void captureFrame() {
        if (captureOn == null) { captureOn = java.nio.file.Files.exists(com.krovex.client.KrovexConfigPaths.configDir().resolve("intro-capture.flag")); LOG.info("Intro frame capture: {}", captureOn); }
        if (!captureOn) return;
        long now = System.nanoTime();
        if (finished && captureUntil < 0) captureUntil = now + 3_000_000_000L;
        if (captureUntil > 0 && now > captureUntil) { captureOn = false; return; }
        if (now - lastCapture < 250_000_000L) return;
        lastCapture = now;
        var mc = MinecraftClient.getInstance();
        String name = String.format(java.util.Locale.ROOT, "krovex-intro-%03d-t%.2f.png", captureIndex++, started ? (now - startNanos) / 1e9f : -1f);
        try { net.minecraft.client.util.ScreenshotRecorder.saveScreenshot(mc.runDirectory, name, mc.getFramebuffer(), 1, msg -> { }); }
        catch (RuntimeException e) { captureOn = false; LOG.warn("Intro frame capture stopped: {}", e.toString()); }
    }

    private static void finish() {
        if (finished) return;
        finished = true;
        FilmPlayer.finished();
        long now = System.nanoTime();
        // time the intro added = from the game being ready to the end of the hand-off
        LOG.info("Launch intro: done {} s after start, {} s after the game was ready",
                String.format(java.util.Locale.ROOT, "%.2f", (now - startNanos) / 1e9f),
                readyNanos < 0 ? "?" : String.format(java.util.Locale.ROOT, "%.2f", (now - readyNanos) / 1e9f));
    }

    /** Seconds since the hand-off began (title entrances count from here), or -1 before it. */
    public static float sinceHandoff() { return handoffNanos < 0 ? -1 : (System.nanoTime() - handoffNanos) / 1e9f; }

    /** The game is ready when the loading overlay is gone. */
    private static boolean ready() { return MinecraftClient.getInstance().getOverlay() == null; }

    /** Draws the intro over whatever is on screen. Call from the loading overlay and from the first screens. */
    public static void render(DrawContext ctx, int mouseX, int mouseY) {
        if (!active()) return;
        long now = System.nanoTime();
        float took = (now - lastNanos) / 1e9f, dt = Math.min(.25f, took);  // real time at low FPS, but one slow frame never skips a whole phase
        lastNanos = now;
        boolean loaded = ready() && (now - startNanos) / 1e9f >= 1.5f;
        if (loaded && readyNanos < 0) readyNanos = now;
        // a moment more of the logo while the first frames of the new screen are slow (it builds its pictures, which would
        // make the hand-off stutter) and while the picture behind the title (Lobby, Scene, Gateway) is still on its way
        calm = loaded && took < .05f ? calm + 1 : 0;
        float since = loaded ? (now - readyNanos) / 1e9f : 0;
        boolean ready = loaded && (handoffNanos > 0 || skipToHandoff || since >= PICTURE_S || (calm >= CALM || since >= CALM_S) && TitleStyle.pictureReady());
        shownProgress += ((loaded ? 1 : progress) - shownProgress) * Math.min(1, dt * (loaded ? 14 : 6));
        boolean reduced = KxPrefs.get().reduceAnimations;

        // Settings > loading screen: a film (screens.intro) instead of the ring. NONE = Classic, or the film cannot go on
        int film = FilmPlayer.intro(ctx, took, loaded ? 1 : progress, ready, skipToHandoff);
        if (film != FilmPlayer.NONE) {
            if (film == FilmPlayer.FADING && handoffNanos < 0) { handoffNanos = now; KxTitleScreen.revealAt = reduced ? now : now + 150_000_000L; }
            if (film == FilmPlayer.OVER) finish();
            return;
        }

        if (reduced) {
            // static logo + wordmark while the game loads, then a plain cross-fade
            if (ready && handoffNanos < 0) { handoffNanos = now; KxTitleScreen.revealAt = now; }
            float out = handoffNanos < 0 ? 0 : (now - handoffNanos) / 1e9f / .7f;
            if (out >= 1) { finish(); return; }
            Kx.begin(ctx, mouseX, mouseY, 900f);
            try {
                Kx.pushAlpha(1 - Math.clamp(out, 0f, 1f));
                background();
                staticLogo();
                loadingLine((now - startNanos) / 1e9f - 1.5f);
                Kx.popAlpha();
            } finally { Kx.end(); }
            return;
        }

        // advance the timeline: on to the finished logo while the game loads, past it once the game is ready
        if (skipToHandoff && ready) { tl = Math.max(tl, LOGO); skipToHandoff = false; }
        if (tl >= LOGO) {
            if (ready) tl += dt;
            else waited += dt;
        } else if (loaded || warmed > WARM_LAST) tl = Math.min(LOGO, tl + (loaded ? dt * 2 : dt));
        else if (tl + dt < DIAL) tl += dt;
        else { tl = Math.max(tl, DIAL); extraSpin += dt * 390f; }       // the logo's pictures are not built yet
        if (tl >= LOGO && ready && handoffNanos < 0) { handoffNanos = now; KxTitleScreen.revealAt = now + 150_000_000L; }
        if (tl >= 6.25f) { finish(); return; }

        Kx.begin(ctx, mouseX, mouseY, 900f);
        try { draw(tl); } finally { Kx.end(); }
    }

    // ------------------------------------------------------------------ drawing

    private static float seg(float t, float begin, float dur) { return Math.clamp((t - begin) / dur, 0f, 1f); }

    /** cubic-bezier(x1,y1,x2,y2) easing. */
    private static float bez(float t, double x1, double y1, double x2, double y2) {
        double s = t;
        for (int i = 0; i < 8; i++) {
            double x = 3 * (1 - s) * (1 - s) * s * x1 + 3 * (1 - s) * s * s * x2 + s * s * s - t;
            double dx = 3 * (1 - s) * (1 - s) * x1 + 6 * (1 - s) * s * (x2 - x1) + 3 * s * s * (1 - x2);
            if (Math.abs(dx) < 1e-6) break;
            s = Math.clamp(s - x / dx, 0, 1);
        }
        return (float) (3 * (1 - s) * (1 - s) * s * y1 + 3 * (1 - s) * s * s * y2 + s * s * s);
    }

    private static void background() {
        Kx.rectRaw(0, 0, Kx.W, Kx.H, 0, Kx.col(0xFF0A0414));
        KxPaint.glow(Kx.c, Kx.px(Kx.W / 2 - 1000), Kx.px(Kx.H * .46f - 700), Kx.px(2000), Kx.px(1400), Kx.col(0xFF150A2E));
    }

    private static void draw(float t) {
        float W = Kx.W, H = Kx.H, cx = W / 2, cy = H * .44f;
        Matrix3x2fStack m = Kx.c.getMatrices();
        // hand-off: the whole layer fades, grows to 106% (ease-in)
        float out = Kx.easeIn(seg(t, 5.55f, .7f));
        Kx.pushAlpha(1 - out);
        m.pushMatrix();
        float s = 1 + .06f * out;
        m.translate(Kx.px(W / 2), Kx.px(H / 2));
        m.scale(s, s);
        m.translate(-Kx.px(W / 2), -Kx.px(H / 2));
        background();
        if (t <= DIAL) prewarm(cx, cy, H);

        // purple glow (glowin 0-0.9, glowbump 4.3-5.0)
        float g = Kx.easeOut(seg(t, 0, .9f));
        float bump = t < 4.3f ? 1 : t < 4.58f ? 1 + .7f * seg(t, 4.3f, .28f) : 1.7f - .55f * seg(t, 4.58f, .42f);
        float gs = .6f + .4f * g;
        Kx.pushAlpha(g * (1 - .09f * (1 - (float) Math.cos(waited * 2.2f))));       // breathes a little while the logo waits
        KxPaint.glow(Kx.c, Kx.px(cx - 310 * gs), Kx.px(cy - 230 * gs), Kx.px(620 * gs), Kx.px(460 * gs), Kx.col(0xD96D28D9));
        if (t > 4.3f) KxPaint.glow(Kx.c, Kx.px(cx - 310), Kx.px(cy - 230), Kx.px(620), Kx.px(460), Kx.col((Math.round(Math.clamp(bump - 1, 0f, 1f) * 0x8C) << 24) | 0xD946EF));
        Kx.popAlpha();

        // dial: ticks (fade in .4-.9, out 2.5-2.8) and hand (spins .5-2.8, out 2.5-2.8)
        float dialOut = 1 - seg(t, 2.5f, .3f);
        float ticks = seg(t, .4f, .5f) * dialOut * (1 - seg(t, 2.9f, .2f));
        if (ticks > 0) {
            Kx.pushAlpha(ticks);
            KxPaint.raster(Kx.c, "intro-ticks" + Kx.themeKey(), Kx.px(cx - 102), Kx.px(cy - 102), Kx.px(204), Kx.px(204), Kx.col(neon()), (pw, ph) -> (px, py) -> {
                double ux = px / pw * 204 - 102, uy = py / ph * 204 - 102, best = 9e9, k = pw / 204.0;
                for (int i = 0; i < 60; i++) {
                    boolean major = i % 5 == 0;
                    double a = Math.toRadians(i * 6), r0 = major ? 88 : 90, r1 = major ? 100 : 96, half = major ? 1.1 : .6;
                    double sx = Math.sin(a), sy = -Math.cos(a);
                    double d = seg(ux, uy, sx * r0, sy * r0, sx * r1, sy * r1) - half;
                    best = Math.min(best, d);
                }
                double cover = Math.clamp(.5 - best * k, 0, 1);
                return (int) Math.round(cover * 255) << 24 | 0xFFFFFF;
            });
            Kx.popAlpha();
        }
        float handA = (seg(t, .5f, .3f)) * dialOut;
        if (handA > 0) {
            float spin = 900 * bez(seg(t, .5f, 2.3f), .5, 0, .3, 1) + extraSpin;
            Kx.pushAlpha(handA);
            m.pushMatrix();
            m.translate(Kx.px(cx), Kx.px(cy));
            m.rotate((float) Math.toRadians(spin));
            KxPaint.raster(Kx.c, "intro-hand", Kx.px(-3), Kx.px(-68), Kx.px(6), Kx.px(84), Kx.col(0xFFFFFFFF), (pw, ph) -> (px, py) -> {
                double ux = px / pw * 6 - 3, uy = py / ph * 84 - 68, k = pw / 6.0;
                double d = seg(ux, uy, 0, 14, 0, -66) - 1.5;
                return (int) Math.round(Math.clamp(.5 - d * k, 0, 1) * 255) << 24 | 0xFFFFFF;
            });
            m.popMatrix();
            Kx.rect(cx - 5, cy - 5, 10, 10, 5, neon());
            Kx.popAlpha();
        }

        // ring: in (0-0.6, scale .45 -> 1), thick 2.6-3.0 (3 -> 10), opening + swing 3.0-4.0, squash 4.0-4.35, fade 4.7-5.1
        float ringIn = Kx.ease(seg(t, 0, .6f));
        float ringOut = 1 - Kx.easeIn(seg(t, 4.7f, .4f));
        if (ringIn > 0 && ringOut > 0) {
            float stroke = 3 + 7 * seg(t, 2.6f, .4f);
            float open = bez(seg(t, 3f, 1f), .3, .8, .3, 1);
            float frac = 1 - .5f * open;
            float swing = -130 * (1 - open);
            float sq = bez(seg(t, 4f, .35f), .6, 0, .9, .5);
            Kx.pushAlpha(ringIn * ringOut);
            m.pushMatrix();
            m.translate(Kx.px(cx), Kx.px(cy));
            m.rotate((float) Math.toRadians(-58 * sq));
            m.scale(1 + 1.5f * sq, 1 - .99f * sq);
            m.rotate((float) Math.toRadians(swing));
            float rs = .45f + .55f * ringIn;
            m.scale(rs, rs);
            // a glowing arc from 3 o'clock, clockwise (the SVG circle's stroke start)
            int q = Math.round(stroke * 2);
            int fq = Math.round(frac * 48);                 // 48 steps: few enough to build them all while the dial turns
            arcRaster(q, fq);
            m.popMatrix();
            Kx.popAlpha();
        }

        // K logo: wipe 4.25-4.8 outward from the slash, logoin 4.25-4.95 (scale 1.08 -> 1, glow up)
        float wipe = Kx.ease(seg(t, 4.25f, .55f)), logo = Kx.ease(seg(t, 4.25f, .7f));
        if (wipe > 0) logo(cx, H * .5f, wipe, logo);

        // wordmark: rises 46 px 4.75-5.35
        float word = Kx.ease(seg(t, 4.75f, .6f));
        if (word > 0) wordmark(cx, H * .5f + 96 + 46 * (1 - word), word);
        loadingLine(waited - .25f);

        m.popMatrix();
        Kx.popAlpha();
    }

    /** How far the loading is: a thin line under the wordmark, only once the logo has to wait ({@code since} seconds; fades in). */
    private static void loadingLine(float since) {
        float a = Kx.ease(seg(since, 0, .5f)), w = 220, h = 3, x = Kx.W / 2 - w / 2, y = Kx.H * .5f + 96 + 122;
        if (a <= 0) return;
        Kx.pushAlpha(a);
        Kx.rect(x, y, w, h, h / 2, 0x29FFFFFF);
        Kx.rect(x, y, Math.max(h, w * Math.clamp(shownProgress, 0f, 1f)), h, h / 2, neon());
        Kx.popAlpha();
    }

    /** The glowing arc (q = stroke x 2, fq = 48ths of the circle), drawn centred on the current matrix origin. */
    private static void arcRaster(int q, int fq) {
        int core0 = Kx.themed(neon()) & 0xFFFFFF, halo0 = Kx.themed(Kx.night() ? 0xFFA78BFA : 0xFFE879F9) & 0xFFFFFF;
        KxPaint.raster(Kx.c, "intro-arc" + q + ":" + fq + Kx.themeKey(), Kx.px(-110), Kx.px(-110), Kx.px(220), Kx.px(220), Kx.col(0xFFFFFFFF) | 0xFFFFFF, (pw, ph) -> (px, py) -> {
            double k = pw / 220.0, ux = px / k - 110, uy = py / k - 110;
            double ang = Math.atan2(uy, ux); if (ang < 0) ang += Math.PI * 2;
            double end = fq / 48.0 * Math.PI * 2, dist;
            double rr = Math.hypot(ux, uy);
            if (ang <= end) dist = Math.abs(rr - 80) - q / 4.0;
            else {
                double ex = 80 * Math.cos(end), ey = 80 * Math.sin(end);
                dist = Math.min(Math.hypot(ux - ex, uy - ey), Math.hypot(ux - 80, uy)) - q / 4.0;
            }
            double core = Math.clamp(.5 - dist * k, 0, 1);
            double halo = Math.exp(-Math.max(0, dist) / 6.0) * .55;
            int a = (int) Math.round(Math.max(core, halo) * 255);
            int colr = core > .5 ? core0 : halo0;
            return a << 24 | colr;
        });
    }

    private static void arc(float cx, float cy, int q, int fq) {
        var m = Kx.c.getMatrices();
        m.pushMatrix();
        m.translate(Kx.px(cx), Kx.px(cy));
        arcRaster(q, fq);
        m.popMatrix();
    }

    /** The intro's bright accent: pink, or violet under Nightfall (a colour the Nightfall step leaves as it is). */
    private static int neon() { return Kx.night() ? 0xFFC4B5FD : 0xFFF0ABFC; }

    private static int warmed;                      // pictures built so far
    private static final int WARM_LAST = 40;        // 0-2 logo and words, 3-27 the ring while it opens, 28-40 while it gets thicker

    /**
     * Builds the heavy pictures of the later phases (K logo, wordmark, the ring-opening arcs) one per frame while the dial
     * turns and the game is still loading, drawn invisibly; the dial goes on until they are done. Without this a slow PC
     * built them on the frame they first show, and the long frames made the timeline skip past the logo.
     */
    private static void prewarm(float cx, float cy, float H) {
        if (warmed > WARM_LAST) return;
        int step = warmed++;                                   // one that fails is not tried again
        Kx.pushAlpha(0);
        try {
            if (step == 0) kLogo(cx - 180, H * .5f - 150, 1);
            else if (step == 1) wordmark(cx, H * .5f + 96, 1);
            else if (step == 2) KxBigText.drawCentered("CLIENT", cx, H * .5f + 96 + 72, 20, .7f, false, neon());
            else if (step <= 27) arc(cx, cy, 20, 48 - (step - 3));      // stroke 10 (q 20), 48 -> 24 of 48ths
            else arc(cx, cy, 7 + step - 28, 48);                        // the whole ring, q 7 -> 19
        } finally { Kx.popAlpha(); }
    }

    private static double seg(double px, double py, double ax, double ay, double bx, double by) {
        double dx = bx - ax, dy = by - ay, l2 = dx * dx + dy * dy;
        double t = l2 == 0 ? 0 : Math.clamp(((px - ax) * dx + (py - ay) * dy) / l2, 0, 1);
        return Math.hypot(px - (ax + t * dx), py - (ay + t * dy));
    }

    /** The K (the same solid outline as DeckMenuScreen.K and the launcher), 212 units tall in the 360 x 240 logo box. */
    private static final double[][] K = {{2, 1}, {9, 1}, {7.5, 12}, {21, 1}, {29, 1}, {15.5, 13}, {26, 27}, {17.5, 27},
            {9.8, 16.8}, {8.4, 27}, {1.5, 27}};
    static {
        double s = 212 / 26.0;
        for (double[] p : K) { p[0] = 180 + (p[0] - 15.25) * s; p[1] = 14 + (p[1] - 1) * s; }
    }

    /** The K with its gradient and glow. */
    private static void kLogo(float x, float y, float alphaGlow) {
        boolean night = Kx.night();
        int gb = Kx.themed(night ? 0xFFA78BFA : 0xFFC026D3), glowC = Kx.themed(night ? 0xFFA78BFA : 0xFFE879F9) & 0xFFFFFF, white = Kx.themed(0xFFFFFFFF);
        KxPaint.raster(Kx.c, "intro-k" + Kx.themeKey(), Kx.px(x - 40), Kx.px(y - 40), Kx.px(440), Kx.px(320), Kx.col(0xFFFFFFFF) | 0xFFFFFF, (pw, ph) -> (px, py) -> {
            double k = pw / 440.0, ux = px / k - 40, uy = py / k - 40;
            double d = sd(K, ux, uy);
            int col = KxPaintBridge.lerp(white, gb, Math.clamp((ux + uy - 80) / 420, 0, 1));
            double cover = Math.clamp(.5 - d * k, 0, 1);
            double halo = Math.exp(-Math.max(0, d) / 11.0) * .85;
            if (cover <= 0) return (int) Math.round(halo * 255) << 24 | glowC;
            int base = (int) Math.round(Math.max(cover, halo) * 255);
            return base << 24 | (cover > .5 ? col & 0xFFFFFF : glowC);
        });
    }

    /** Signed distance to a closed outline (negative inside). */
    private static double sd(double[][] p, double x, double y) {
        double best = 9e9;
        boolean inside = false;
        for (int i = 0, j = p.length - 1; i < p.length; j = i++) {
            double[] a = p[i], b = p[j];
            best = Math.min(best, seg(x, y, a[0], a[1], b[0], b[1]));
            if (a[1] > y != b[1] > y && x < (b[0] - a[0]) * (y - a[1]) / (b[1] - a[1]) + a[0]) inside = !inside;
        }
        return inside ? -best : best;
    }

    private static void logo(float cx, float cyMid, float wipe, float logo) {
        float x = cx - 180, y = cyMid - 150, px = Kx.px(1);
        Kx.pushAlpha(logo);
        // diagonal wipe from the slash outward, drawn as horizontal scissor bands. They meet on whole pixels (where two
        // overlap the glow would show twice, as a thin line), the outer two take the glow above and below the K along, and the
        // finished logo, which may wait here for a while, is drawn in one piece
        int bands = wipe > .999f ? 0 : 30;
        float topL = 70 - 140 * wipe, topR = 70 + 120 * wipe, botL = 30 - 140 * wipe, botR = 30 + 120 * wipe;   // in %
        for (int i = 0; i < bands; i++) {
            float f0 = (float) i / bands, f1 = (float) (i + 1) / bands, fm = (f0 + f1) / 2;
            float l = (topL + (botL - topL) * fm) / 100 * 360, r = (topR + (botR - topR) * fm) / 100 * 360;
            if (r <= l) continue;
            float top = i == 0 ? y - 56 : (Math.round((y + f0 * 240) * px) + .01f) / px;
            float bottom = i == bands - 1 ? y + 296 : (Math.round((y + f1 * 240) * px) - .01f) / px;
            Kx.clip(x + l, top, r - l, bottom - top);
            grownK(cx, x, y, logo);
            Kx.unclip();
        }
        if (bands == 0) grownK(cx, x, y, logo);
        Kx.popAlpha();
    }

    /** The K a little bigger until {@code logo} is 1. */
    private static void grownK(float cx, float x, float y, float logo) {
        Matrix3x2fStack m = Kx.c.getMatrices();
        float s = 1.08f - .08f * logo;
        m.pushMatrix();
        m.translate(Kx.px(cx), Kx.px(y + 120));
        m.scale(s, s);
        m.translate(-Kx.px(cx), -Kx.px(y + 120));
        kLogo(x, y, logo);
        m.popMatrix();
    }

    private static void wordmark(float cx, float y, float a) {
        Kx.pushAlpha(a);
        KxPaint.glow(Kx.c, Kx.px(cx - 300), Kx.px(y - 40), Kx.px(600), Kx.px(150), Kx.col(0x8CC026D3));
        KxBigText.drawCentered("KROVEX", cx + 64 * .09f, y, 64, .18f, true, 0xFFFFFFFF);
        KxBigText.drawCentered("CLIENT", cx + 20 * .35f, y + 64 + 8, 20, .7f, false, neon());
        Kx.popAlpha();
    }

    private static void staticLogo() {
        float cx = Kx.W / 2, cy = Kx.H * .44f;
        KxPaint.glow(Kx.c, Kx.px(cx - 310), Kx.px(cy - 230), Kx.px(620), Kx.px(460), Kx.col(0xB36D28D9));
        kLogo(cx - 180, Kx.H * .5f - 150 - 24, 1);
        wordmark(cx, Kx.H * .5f + 96, 1);
    }
}
