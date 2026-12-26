package com.krovex.client.gui.kx.screens.intro;

/**
 * What a loading screen film shows at which moment: IN (pictures) -> LOOP (the locked stills, lit by the progress, for as long
 * as the game loads) -> OUT (pictures) -> DONE. Runs by time, not by frames: pictures that come too late are skipped, but one
 * slow frame moves it by 0.1 s at most, so a blocked game never eats the best moment. No Minecraft classes.
 */
public final class FilmClock {
    public enum Phase { IN, LOOP, OUT, DONE }

    /** For {@link #tick}: this part has no readable pictures. */
    public static final int FAILED = -2;

    private static final float SLOWEST = .1f;       // one frame moves the film by this much at most
    private static final float CROSS = .2f;         // crossfade at both joins
    private static final float HOLD = .1f;          // OUT stands on its first picture for the first half of the crossfade
    private static final float FULL = 2f;           // fastest progress a second (0.5 s from nothing to all)
    private static final float WAKE = .8f, REST = .4f;      // seconds the moving parts of the loop take to grow in / calm down
    private static final float ALMOST = .92f;       // the light waits here until the game really is ready
    private static final int BEHIND = 3;            // pictures the reader may be late before the film waits for it
    private static final float PATIENCE = 1.5f;     // longest wait for the reader in one part
    private static final float LATEST = 5;          // real seconds after the game is ready: let the player in whatever is missing (2 fps)
    private static final float FADE_REDUCED = .5f;

    private final FilmSpec spec;
    private final boolean reduced;
    private Phase phase = Phase.IN;
    private float inTime, loopTime, cross, outTime, held, late;
    private float load, progress, speed, wake, line;
    private float fade = -1;
    private boolean ready, skip, noIn, noOut;

    /** {@code reduced} = Reduce animations: only the still with its light, then a plain fade. */
    public FilmClock(FilmSpec spec, boolean reduced) {
        this.spec = spec;
        this.reduced = reduced;
        noOut = reduced || spec.out == 0;
        if (reduced || spec.in == 0) toLoop(true);
    }

    /**
     * One screen frame.
     * @param seconds since the last frame
     * @param loading how far Minecraft is, 0..1 (may jump or start again, the light never goes back)
     * @param ready   the title may be shown now
     * @param newest  the highest picture number that is decoded for the part {@link #wantsOut()} names, -1 = none yet, FAILED = never
     * @param stills  the pictures of the loop are there
     */
    public void tick(float seconds, float loading, boolean ready, int newest, boolean stills) {
        if (phase == Phase.DONE) return;
        float dt = seconds > 0 ? Math.min(SLOWEST, seconds) : 0;
        this.ready = ready;
        if (loading > load) load = Math.min(1, loading);
        if (ready && seconds > 0) late += seconds;
        if (fade >= 0) {
            fade += Math.max(dt, Math.min(seconds, .25f));              // the fade runs by real time
            if (fade >= fadeSeconds()) { phase = Phase.DONE; return; }
        } else if (ready && (skip || late > LATEST)) fade = 0;
        boolean leaving = fade >= 0;                    // whatever is on screen goes on under the fade, but no new part begins
        switch (phase) {
            case IN -> {
                if (newest == FAILED && !leaving) { toLoop(inTime == 0); return; }
                if (waits(newest, inFrame(), dt)) return;
                if (newest < 0 && !leaving) { toLoop(true); return; }
                inTime += dt;
                float over = inTime - spec.inSeconds();
                if (over < 0 || leaving) return;
                inTime = spec.inSeconds();
                if (stills) { toLoop(false); loopTime = Math.min(over, dt); }
                else if (ready && (held += dt) > PATIENCE * 2) fade = 0;        // the stills never came: at least let the player in
            }
            case LOOP -> {
                loopTime += dt;
                moveProgress(dt);
                boolean calm = reduced || ready;
                wake = Math.clamp(wake + (calm ? -dt / REST : dt / WAKE), 0, 1);
                line = Math.clamp(line + (loopTime > .5f && (!ready || line > 0) ? dt / .4f : 0), 0, 1);
                if (leaving || !ready || progress < 1 || wake > .3f) return;      // nearly calm: the rest goes under the crossfade
                if (noOut || newest == FAILED) fade = 0;
                else if (newest >= 0) { phase = Phase.OUT; held = 0; }
                else if ((held += dt) > PATIENCE) fade = 0;
            }
            case OUT -> {
                wake = Math.max(0, wake - dt / REST);
                line = Math.max(0, line - dt / .25f);
                if (waits(newest, outFrame(), dt)) return;
                cross += dt;
                outTime = Math.max(0, cross - HOLD);
                float over = outTime - (spec.outSeconds() - fadeSeconds());
                if (fade < 0 && over >= 0) fade = Math.min(over, dt);
            }
            default -> { }
        }
    }

    /** The reader is far behind (or has nothing yet): stand still a little rather than skip what the player came for. */
    private boolean waits(int newest, int wanted, float dt) {
        if (newest >= 0 && newest >= wanted - BEHIND || held >= PATIENCE) return false;
        held += dt;
        return true;
    }

    private void toLoop(boolean withoutIn) {
        phase = Phase.LOOP;
        noIn = withoutIn;
        held = 0;
    }

    private void moveProgress(float dt) {
        float goal = ready ? 1 : Math.min(load, ALMOST);
        float want = ready ? FULL : Math.clamp((goal - progress) * 6, 0, FULL);
        speed = Math.min(want, speed + dt * FULL * 8);                  // starts softly
        progress = Math.max(progress, Math.min(goal, progress + speed * dt));
    }

    /** A key or click: straight into the fade as soon as the game is ready. In the fade: end at once. */
    public void skip() {
        if (fade >= 0) phase = Phase.DONE;
        else skip = true;
    }

    // ---------------------------------------------------------------- what to draw, in this order

    public Phase phase() { return phase; }
    public boolean done() { return phase == Phase.DONE; }

    /** Which pictures to read (and to report to {@link #tick}): false = IN, true = OUT. */
    public boolean wantsOut() { return phase != Phase.IN; }

    /** 1. The loop stills are on screen, this strong (below 1 only when there was no IN: they come up out of the dark). */
    public float loopAlpha() {
        if (phase == Phase.IN || phase == Phase.OUT && cross >= CROSS) return 0;
        return noIn ? smooth(loopTime / .5f) : 1;
    }

    /** 2. Over it a picture of IN: its number and how strong it is. At the join the last one fades away over the stills. */
    public int inFrame() { return Math.clamp((int) (inTime * spec.fps + .001f), 0, Math.max(0, spec.in - 1)); }
    public float inAlpha() {
        if (phase == Phase.IN) return 1;
        return phase == Phase.LOOP && !noIn ? 1 - smooth(loopTime / CROSS) : 0;
    }

    /** 3. Over it a picture of OUT. */
    public int outFrame() { return Math.clamp((int) (outTime * spec.fps + .001f), 0, Math.max(0, spec.out - 1)); }
    public float outAlpha() { return phase == Phase.OUT ? smooth(cross / CROSS) : 0; }

    /** Seconds in the loop, for {@link FilmLight}. */
    public float loopTime() { return loopTime; }
    /** 0 = everything in the loop is at rest (its start and its end), 1 = moves fully. */
    public float wake() { return smooth(wake) * (1 - outAlpha()); }
    /** The light the loading turned on, 0..1. Never goes back. */
    public float progress() { return progress; }
    /** The thin line: only when the loading takes a while, away when OUT begins. */
    public float lineAlpha() { return smooth(line); }

    /** True from the moment the hand-over to the title begins (set handoffNanos / revealAt then). */
    public boolean handoff() { return fade >= 0; }
    /** 0 = all there, 1 = gone. The whole picture fades by this (soft start). */
    public float fade() {
        float f = fade < 0 ? 0 : phase == Phase.DONE ? 1 : Math.min(1, fade / fadeSeconds());
        return reduced ? smooth(f) : f * f * (2 - f);
    }
    /** The picture grows while it fades. */
    public float grow() { return reduced ? 1 : 1 + .06f * fade(); }
    public float fadeSeconds() { return reduced ? FADE_REDUCED : spec.fade; }

    static float smooth(float t) {
        t = Math.clamp(t, 0f, 1f);
        return t * t * (3 - 2 * t);
    }
}
