package com.krovex.client.features.anim;

/**
 * The maths behind Screen Animations (features/ScreenAnims): where a menu, the hotbar box, a chat line, a list, a tooltip
 * or a heart is at a moment of its motion. No Minecraft classes, so the offline preview runs exactly this code.
 *
 * <p>Every motion ends at "nothing changed" (offset 0, size 1, fully visible) at t = 1. Lists of styles are saved by
 * index: only append to them.
 */
public final class ScreenMotion {
    private ScreenMotion() {}

    public static final int OFF = 0;

    // menus (inventory, chests ...)
    public static final int POP = 1, SLIDE_UP = 2, DROP_IN = 3, UNFOLD = 4, FADE_SCALE = 5;
    // hotbar box
    public static final int GLIDE = 1, SPRING = 2, STRETCH = 3;
    // chat lines
    public static final int SLIDE = 1, RISE = 2;
    // Tab list and scoreboard
    public static final int DROP = 1, FADE = 2;
    // hearts
    public static final int BUMP = 1, WAVE = 2;

    /** How long the parts take, in seconds at speed 1x. */
    public static final float CHAT = .22f, LIST = .17f, TOOLTIP = .11f, BOUNCE = .24f, HEART = .26f;
    /** Wave: how much later each heart starts than the one before it (share of HEART). */
    private static final float WAVE_STEP = .11f;

    /** Result of a motion: offset in gui pixels, size around the pivot, opacity. */
    public static final class Pose {
        public float x, y, sx = 1, sy = 1, alpha = 1;

        public Pose set(float x, float y, float sx, float sy, float alpha) {
            this.x = x; this.y = y; this.sx = sx; this.sy = sy; this.alpha = alpha;
            return this;
        }

        public Pose still() { return set(0, 0, 1, 1, 1); }
    }

    // ------------------------------------------------------------------ curves

    public static float clamp(float v) { return v < 0 ? 0 : Math.min(v, 1); }

    /** Fast start, soft landing. */
    public static float out(float t) { float u = 1 - clamp(t); return 1 - u * u * u; }

    /** Like {@link #out}, a longer tail. */
    public static float outLong(float t) { float u = 1 - clamp(t); return 1 - u * u * u * u; }

    /** Goes {@code over} past the target (about over x 9%), then settles. */
    public static float outBack(float t, float over) {
        float u = clamp(t) - 1;
        return 1 + (over + 1) * u * u * u + over * u * u;
    }

    public static float smooth(float t) { t = clamp(t); return t * t * (3 - 2 * t); }

    // ------------------------------------------------------------------ menus

    /** Seconds a menu takes to open. */
    public static float openTime(int style) {
        return switch (style) {
            case POP -> .22f;
            case SLIDE_UP -> .22f;
            case DROP_IN -> .25f;
            case UNFOLD -> .24f;
            default -> .18f;
        };
    }

    /** A menu while it opens; sizes are around the menu's middle. */
    public static Pose open(int style, float t, Pose p) {
        t = clamp(t);
        if (t >= 1) return p.still();
        return switch (style) {
            case POP -> {
                float s = .84f + .16f * outBack(t, 1.9f);
                yield p.set(0, 0, s, s, smooth(t / .38f));
            }
            case SLIDE_UP -> p.set(0, 40 * (1 - outLong(t)), 1, 1, smooth(t / .5f));
            case DROP_IN -> p.set(0, -52 * (1 - outBack(t, 1.25f)), 1, 1, smooth(t / .42f));
            case UNFOLD -> {
                float o = outBack(t, .9f);
                yield p.set(0, 0, .93f + .07f * out(t), .05f + .95f * o, smooth(t / .3f));
            }
            case FADE_SCALE -> {
                float s = .955f + .045f * out(t);
                yield p.set(0, 0, s, s, smooth(t));
            }
            default -> p.still();
        };
    }

    // ------------------------------------------------------------------ hotbar

    /**
     * The hotbar box: two edges, each a damped spring that is worked out exactly for any frame time, so it looks the same
     * at 60 and at 300 FPS and can be sent somewhere else halfway without a jump. Unit: slots.
     */
    public static final class Box {
        private float a, va, b, vb, target;
        private boolean known;
        private final float[] s = new float[2];

        /** Puts the box on a slot at once. */
        public void jump(float slot) { a = b = target = slot; va = vb = 0; known = true; }

        public void forget() { known = false; }

        public boolean moving() {
            return Math.abs(a - target) > .002f || Math.abs(b - target) > .002f || Math.abs(va) + Math.abs(vb) > .02f;
        }

        /** Moves toward {@code slot} for {@code dt} seconds (already multiplied by the speed). */
        public void step(int style, float slot, float dt) {
            if (!known || style == OFF) { jump(slot); return; }
            target = slot;
            if (!moving()) { a = b = slot; va = vb = 0; return; }
            switch (style) {
                case SPRING -> { spring(a, va, slot, 34, .52f, dt); a = b = s[0]; va = vb = s[1]; }
                case STRETCH -> {
                    // the edge in front runs ahead, the other one follows
                    boolean right = slot * 2 > a + b;
                    spring(a, va, slot, right ? 21 : 52, 1, dt); a = s[0]; va = s[1];
                    spring(b, vb, slot, right ? 52 : 21, 1, dt); b = s[0]; vb = s[1];
                }
                default -> { spring(a, va, slot, 38, 1, dt); a = b = s[0]; va = vb = s[1]; }
            }
        }

        private void spring(float x, float v, float to, float w, float damping, float dt) {
            double d = x - to, t = Math.max(0, dt);
            if (damping >= 1) {
                double c = v + w * d, e = Math.exp(-w * t);
                s[0] = (float) (to + (d + c * t) * e);
                s[1] = (float) ((c - w * (d + c * t)) * e);
            } else {
                double wd = w * Math.sqrt(1 - damping * damping), k = damping * w, e = Math.exp(-k * t);
                double c2 = (v + k * d) / wd, cos = Math.cos(wd * t), sin = Math.sin(wd * t);
                s[0] = (float) (to + e * (d * cos + c2 * sin));
                s[1] = (float) (e * ((c2 * wd - k * d) * cos - (d * wd + k * c2) * sin));
            }
        }

        /** Left edge and size, in slots (1 = one slot wide). */
        public float left() { return Math.min(a, b); }
        public float width() { return 1 + Math.abs(a - b); }
    }

    /** The chosen item: a small hop and swell. */
    public static Pose bounce(float t, Pose p) {
        t = clamp(t);
        if (t >= 1) return p.still();
        float up = (float) Math.sin(Math.PI * Math.pow(t, .72)) * (1 - .25f * t);
        return p.set(0, -2.4f * up, 1 + .17f * up, 1 + .17f * up, 1);
    }

    // ------------------------------------------------------------------ chat

    /** A new line coming in from the left. */
    public static Pose chatSlide(float t, Pose p) {
        t = clamp(t);
        return t >= 1 ? p.still() : p.set(-26 * (1 - outLong(t)), 0, 1, 1, smooth(t / .7f));
    }

    /** Rise: how much of its line height a new line still lacks (1 = just added, 0 = in place). */
    public static float chatMissing(float t) { return 1 - out(t); }

    /** Rise: opacity of the new line itself. */
    public static float chatRiseAlpha(float t) { return smooth(t / .8f); }

    // ------------------------------------------------------------------ Tab list and scoreboard

    /** @param side false = comes from above (Tab list), true = comes from the right edge (scoreboard) */
    public static Pose list(int style, boolean side, float t, Pose p) {
        t = clamp(t);
        if (t >= 1 || style == OFF) return p.still();
        float left = style == DROP ? 1 - outLong(t) : 0;
        return p.set(side ? 34 * left : 0, side ? 0 : -18 * left, 1, 1, smooth(t / (style == DROP ? .75f : 1)));
    }

    // ------------------------------------------------------------------ tooltips

    /** A tooltip growing out of the mouse pointer. */
    public static Pose tooltip(float t, Pose p) {
        t = clamp(t);
        if (t >= 1) return p.still();
        float s = .88f + .12f * out(t);
        return p.set(0, 0, s, s, .15f + .85f * smooth(t / .8f));
    }

    // ------------------------------------------------------------------ hearts

    /** Seconds the whole row takes (Wave runs through the hearts one after another). */
    public static float heartTime(int style) { return style == WAVE ? HEART * (1 + 9 * WAVE_STEP) : HEART; }

    /**
     * One heart of the row.
     *
     * @param t      0..1 of {@link #heartTime}
     * @param column 0..9 from the left
     * @param hurt   true = you lost health (the row dips), false = you healed (it hops)
     */
    public static Pose heart(int style, float t, int column, boolean hurt, Pose p) {
        t = clamp(t);
        if (style == OFF || t >= 1) return p.still();
        if (style == WAVE) {
            float own = t * (1 + 9 * WAVE_STEP) - (hurt ? 9 - Math.clamp(column, 0, 9) : Math.clamp(column, 0, 9)) * WAVE_STEP;
            if (own <= 0 || own >= 1) return p.still();
            float up = (float) Math.sin(Math.PI * own);
            return p.set(0, (hurt ? 2.6f : -3.2f) * up, 1 + .1f * up, 1 + .1f * up, 1);
        }
        float k = (float) Math.sin(Math.PI * Math.pow(t, .62)) * (1 - .35f * t);
        return hurt ? p.set(0, 1.2f * k, 1 + .24f * k, 1 - .16f * k, 1) : p.set(0, -1.6f * k, 1 + .22f * k, 1 + .22f * k, 1);
    }
}
