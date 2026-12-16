package com.krovex.client.gui.deck;

import com.krovex.client.gui.kx.KxPrefs;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Animation helpers of the new menu (PROMPT 9): cubic-bezier easings, frame-rate independent smooth values and the
 * entrance "rise". Everything jumps to its end state while {@code KxPrefs.get().reduceAnimations} is on.
 */
public final class DeckAnim {
    private DeckAnim() {}

    /** cubic-bezier(.16, 1, .3, 1), t clamped 0..1. */
    public static float out(float t) { return bezier(.16, 1, .3, 1, t); }
    /** cubic-bezier(.42, 0, .58, 1). */
    public static float inOut(float t) { return bezier(.42, 0, .58, 1, t); }

    /** CSS cubic-bezier(x1, y1, x2, y2) at progress t: solves x(u) = t by bisection (24 steps), returns y(u). */
    static float bezier(double x1, double y1, double x2, double y2, float t) {
        if (!(t > 0)) return 0;          // also NaN
        if (t >= 1) return 1;
        double lo = 0, hi = 1, u = t;
        for (int i = 0; i < 24; i++) {
            u = (lo + hi) / 2;
            if (curve(x1, x2, u) < t) lo = u; else hi = u;
        }
        u = (lo + hi) / 2;
        return (float) curve(y1, y2, u);
    }

    /** One coordinate of a cubic bezier from 0 to 1 with control values a, b. */
    private static double curve(double a, double b, double u) {
        double v = 1 - u;
        return 3 * v * v * u * a + 3 * v * u * u * b + u * u * u;
    }

    static boolean reduced() {
        try {
            return KxPrefs.get().reduceAnimations;
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    /** rise(delay) of PROMPT 9.3 with elapsed = now - DeckState.openedAtMs; 1 when reduceAnimations. */
    public static float rise(float delayMs) {
        if (reduced()) return 1;
        float elapsed = DeckGfx.nowMs() - DeckState.openedAtMs;
        float t = (elapsed - delayMs) / 1100f;
        return out(Math.max(0, Math.min(1, t)));
    }

    /** PROMPT 9.2: value += (target - value) * (1 - exp(-dt * 9 / duration)), snapped within 0.0001. */
    public static final class Smooth {
        public float value, target;
        private long steppedFrame = -1;

        public Smooth(float v) { value = v; target = v; }

        /** Advances once per frame (repeat calls in the same frame return the value unchanged); uses DeckGfx.dtMs(). */
        public float step(float durationMs) {
            long f = DeckGfx.frame();
            if (f == steppedFrame) return value;
            steppedFrame = f;
            return advance(DeckGfx.dtMs(), durationMs);
        }

        /** Same as {@link #step} with an explicit frame time (pure maths, used by tests). */
        float advance(float dtMs, float durationMs) {
            if (reduced() || durationMs <= 0) { value = target; return value; }
            float dt = Math.max(0, Math.min(100, dtMs));
            double k = 1 - Math.exp(-dt * 9.0 / durationMs);
            value += (float) ((target - value) * k);
            if (Math.abs(target - value) < 1e-4f) value = target;
            return value;
        }

        /** Sets the target and steps. */
        public float to(float target, float durationMs) {
            this.target = target;
            return step(durationMs);
        }

        /** Jumps to a value (no animation). */
        public void snap(float v) { value = v; target = v; }
    }

    private static final class Kept {
        final Smooth smooth;
        long touched;
        Kept(Smooth s) { smooth = s; }
    }

    private static final Map<String, Kept> SMOOTHS = new HashMap<>();
    private static long lastSweep;

    /** Smooth kept by id between frames (cards come and go); entries not used for 5 s are forgotten. */
    public static Smooth smooth(String id, float initial) {
        long now = System.currentTimeMillis();
        Kept k = SMOOTHS.get(id);
        if (k == null) {
            k = new Kept(new Smooth(initial));
            SMOOTHS.put(id, k);
        }
        k.touched = now;
        if (now - lastSweep > 1000) {
            lastSweep = now;
            for (Iterator<Kept> it = SMOOTHS.values().iterator(); it.hasNext(); ) if (now - it.next().touched > 5000) it.remove();
        }
        return k.smooth;
    }
}
