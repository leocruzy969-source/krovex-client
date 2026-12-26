package com.krovex.client.features;

/**
 * Two players doing the same duo emote (high five, handshake, fist bump): the clock they share on this PC and where their
 * hands meet. Only maths and only the picture: {@link EmotePoses} moves the drawn bodies, never the players.
 *
 * <p>Clock: each emote runs on its own pose time {@link Run#tau}. Whoever is first stops with the hand raised
 * ({@link #WAIT}) until the other one's emote is known, then both reach {@link EmotePoses#CONTACT} at the same moment.
 * A dance ({@link EmotePoses#dance}) runs on the clock on the wall instead, so everybody dancing it is in step.
 */
public final class EmoteDuo {
    private EmoteDuo() {}

    /** The farthest two players may stand apart, and how much higher one of them may stand (blocks). */
    public static final double REACH = 3.2, STEP = 1.1;
    /** Where in the pose the first one waits with the hand ready: the pose stands still there. */
    static final float[] WAIT = {.72f, .66f, .62f};
    /** Seconds after its start when an emote is over at the latest (the cape server forgets it after 6). */
    static final float LAST = 5.95f;
    /** The hands meet this high over the middle of both players' feet (blocks), and what one block of difference changes. */
    private static final float[] HEIGHT = {1.9f, 1.05f, 1.27f}, UNEVEN = {-.32f, .25f, .1f};
    private static final float UNIT = .9375f / 16;
    /** Both need this long to walk up to each other (seconds). */
    private static final float GATHER = .85f;
    /** The hands stay together at least this long (seconds). */
    private static final float TOUCH = .07f;

    /** A dance fades in and out in this time (seconds). */
    static final float FADE = .35f;

    private static double ahead = Double.NaN;
    /** How far the server's clock is ahead of this PC's (seconds), so that dancers are in step even when their clocks differ. */
    private static volatile double serverAhead;
    private static double syncTrip = 9;
    private static long syncAt;

    /** One look at the server's clock: {@code trip} = seconds the question took. The quickest answer counts, for ten minutes. */
    static synchronized void sync(double serverSeconds, double sentSeconds, double trip) {
        long now = System.nanoTime();
        if (!(trip >= 0 && trip < 2) || trip > syncTrip && now - syncAt < 600_000_000_000L) return;
        syncTrip = trip;
        syncAt = now;
        serverAhead = serverSeconds - (sentSeconds + trip / 2);
    }

    /**
     * The time on the wall in seconds, the same on every PC. The clock of the PC only moves in small jumps, so the fine one
     * is used and led after it; the server's clock corrects both ({@link #sync}). Render thread only.
     */
    public static double wall() {
        double fine = System.nanoTime() / 1e9, off = System.currentTimeMillis() / 1e3 + serverAhead - fine;
        if (!(Math.abs(off - ahead) < .25)) ahead = off;            // the first time, or the PC's clock was set
        else ahead += (off - ahead) * .02;
        return fine + ahead;
    }

    static float contact(int index) { return EmotePoses.CONTACT[index - EmotePoses.FIRST_DUO]; }
    static float hold(int index) { return WAIT[index - EmotePoses.FIRST_DUO]; }

    /** One running emote. Times are System.nanoTime. */
    static final class Run {
        final int index;
        final long start;
        /** Seconds into the pose (not always the seconds since the start). */
        float tau;
        /** 0 = alone .. 1 = together; it changes softly. */
        float close;
        /** Somebody is near who could join: wait for them. */
        boolean waiting;
        boolean released, met, over;
        /** Who it is with, since when, and when the hands meet. */
        Run with;
        int withId;
        long pairedAt, contactAt;
        /** How fast the rest after the contact goes: faster when the first one had to wait long. */
        float haste = 1;
        /** Where the other one was drawn last (feet). */
        double x, y, z;
        /** A dance: goes on until this is false, then it fades out. {@code limit} = over by itself after this many seconds (0 = never). */
        boolean on = true;
        float limit;
        /** How much of a dance shows, 0..1. */
        private float show;
        /** The dance that this one took over from, while it still fades out. */
        Run before;
        private long last;

        Run(int index, long start) {
            this.index = index;
            this.start = last = start;
        }

        boolean duo() { return EmotePoses.duo(index); }
        boolean dance() { return EmotePoses.dance(index); }
        float age(long now) { return (now - start) / 1e9f; }

        /** Moves the pose on to {@code now}; may be called as often as one likes. */
        void advance(long now) {
            float dt = (now - last) / 1e9f;
            if (dt <= 0) return;
            last = now;
            if (before != null) {
                before.on = false;
                before.advance(now);
                if (before.over) before = null;
            }
            if (dance()) {
                tau = EmotePoses.clock(wall());
                if (limit > 0 && age(now) >= limit - FADE) on = false;
                show = Math.clamp(show + (on ? dt : -dt) / FADE, 0f, 1f);
                over = !on && show <= 0;
                return;
            }
            if (!duo()) {
                tau = age(now);
                over = tau >= EmotePoses.SECONDS[index];
                return;
            }
            close = Math.clamp(close + (with != null ? dt : -dt) / .4f, 0f, 1f);
            float ready = hold(index);
            if (contactAt != 0) {                            // the two of them: at contactAt both are at the contact
                float rest = (now - contactAt) / 1e9f - TOUCH, to = contact(index) + TOUCH + (rest > 0 ? rest * haste : rest), goal = Math.max(to, ready);
                if (tau > goal) tau = Math.max(goal, tau - dt * 3.6f);
                else tau = Math.min(goal, tau + (to > ready ? dt * 2.5f * haste : dt));
            } else if (tau <= ready && !released) {
                float more = tau + dt;
                if (more <= ready) tau = more;
                else if (waiting && age(now) < waitUntil(index)) tau = ready;
                else { tau = age(now) - more > .05f ? ready + dt : more; released = true; }
            } else tau += dt;
            over = tau >= EmotePoses.SECONDS[index] || age(now) >= LAST + .1f;
        }

        /** How much of the emote shows. */
        float weight() { return dance() ? soft(show) : EmotePoses.weight(index, tau); }

        /** How far this one has walked up to the other (0..1), before the way back. */
        float step(long now) { return contactAt == 0 ? 0 : soft((now - pairedAt) / 1e9f / Math.max(.3f, (contactAt - pairedAt) / 1e9f - .1f)) * soft(close); }

        /** The other one is gone or has stopped: the rest is played alone. */
        void alone() { with = null; }
    }

    /** The first one waits this long at most, so that the rest still fits. */
    static float waitUntil(int index) { return LAST - .05f - (EmotePoses.SECONDS[index] - hold(index)); }

    /** Could these two emotes become one? (Where the players are is asked elsewhere.) */
    static boolean fits(Run a, Run b, long now) {
        if (a.index != b.index || !a.duo() || a.over || b.over || a.contactAt != 0 || b.contactAt != 0) return false;
        if (Math.abs(a.start - b.start) > 4_500_000_000L) return false;
        Run late = a.start > b.start ? a : b, early = late == a ? b : a;
        return late.tau < contact(a.index) && meet(late, now) - early.start < (long) ((LAST - .5f) * 1e9);
    }

    private static long meet(Run late, long now) {
        return Math.max(late.start + (long) (contact(late.index) * 1e9), now + (long) (GATHER * 1e9));
    }

    static void pair(Run a, int idA, Run b, int idB, long now) {
        long at = meet(a.start > b.start ? a : b, now);
        float left = LAST - (at - Math.min(a.start, b.start)) / 1e9f - TOUCH, rest = EmotePoses.SECONDS[a.index] - contact(a.index) - TOUCH;
        for (Run r : new Run[] {a, b}) {
            r.with = r == a ? b : a;
            r.withId = r == a ? idB : idA;
            r.pairedAt = now;
            r.contactAt = at;
            r.haste = Math.max(1, rest / left);
        }
    }

    static float soft(float k) {
        k = Math.clamp(k, 0f, 1f);
        return k * k * k * (k * (k * 6 - 15) + 10);
    }

    /** How high over the middle of both players' feet the hands meet; {@code dy} = how much higher one stands (blocks). */
    public static float height(int index, double dy) {
        int i = index - EmotePoses.FIRST_DUO;
        return HEIGHT[i] + UNEVEN[i] * (float) Math.min(STEP, Math.abs(dy));
    }

    /** The other one, seen from one player's model (pixels; model space as in {@link EmotePoses}). One per call site. */
    public static final class Meet {
        /** The turn that faces the other one, and the way there (unit vector). */
        float turn, dirX, dirZ;
        /** How far away they are, how high the hands meet over the own feet, how much higher the other one stands. */
        float far, height, higher;
        /** How much of the way to them is done (0..1), and how much of this applies at all. */
        public float step, close;
        public boolean slim;

        /**
         * @param x,y,z   the own feet as drawn without sneaking, {@code yaw} the drawn body (degrees), {@code ox, oy, oz} the other one's feet
         * @param sunk    how much lower the figure is drawn (sneaking), blocks
         * @param scale   size of the player (1 = normal)
         */
        public void set(int index, double x, double y, double z, float yaw, double ox, double oy, double oz, float sunk, float scale, boolean slim) {
            double dx = ox - x, dz = oz - z, d = Math.sqrt(dx * dx + dz * dz), a = Math.toRadians(yaw), c = Math.cos(a), s = Math.sin(a);
            float unit = UNIT * scale;
            if (d > 1e-3) {
                dirX = (float) ((dx * c + dz * s) / d);
                dirZ = (float) ((dx * s - dz * c) / d);
            } else {
                dirX = 0;
                dirZ = -1;
            }
            turn = (float) Math.atan2(-dirX, -dirZ);
            far = (float) d / unit;
            higher = (float) (oy - y) / unit;
            height = ((float) (oy - y) / 2 + height(index, oy - y) + sunk) / unit;
            this.slim = slim;
        }
    }
}
