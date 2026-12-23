package com.krovex.client.hud;

import com.krovex.client.hud.SkyLyricsTiming.Piece;
import com.krovex.client.music.LrcLyrics;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Where every letter of the sky lyrics hangs at this moment. Works out which lines show, breaks long ones into rows, moves them,
 * and writes the shapes for {@link SkyLyricsRenderer}: around the camera, in blocks. Knows nothing about the game, so it can be
 * looked at without it. Sizes are in em (the size of a letter) until {@link Surface} hangs them into the world.
 */
final class SkyLyricsScene {
    /** The looks; saved by name. SKY = arc over the horizon, WALL = karaoke wall, FLOATING = words around you, STARS = written by a comet. */
    enum Style { SKY, WALL, FLOATING, STARS;
        static Style of(String name) {
            for (Style s : values()) if (s.name().equals(name)) return s;
            return SKY;
        }
    }

    /** What the player picked. {@code height} = degrees over the horizon, {@code tracking} = em, {@code font} = file or null (Minecraft's letters). */
    record Look(Style style, float scale, float height, float glow, float tracking, boolean follow, String font) {}

    /**
     * The camera: {@code yaw} (0 = -z, to the right is more) and {@code pitch} (up is more) in radians, {@code tanX / tanY} = half the normal
     * view, {@code far} = how far away the text hangs (blocks), {@code skyline} = how high hills and trees reach where the text hangs.
     */
    record Eye(float yaw, float pitch, float tanX, float tanY, double x, double y, double z, float far, float skyline, boolean calm) {}

    // ------------------------------------------------------------------ a line

    static final class Line {
        final int index;
        final List<Piece> pieces;
        final boolean rtl, dots;
        final long start;
        long over;                              // when the last word is sung
        volatile SkyLetters.Sheet sheet;        // arrives from the other thread
        volatile boolean failed;
        SkyLetters.Word[] words;
        Object picture;                         // the renderer's
        float[] wx, wy;                         // start and middle of each word (em)
        float w, h = 1.2f, fit = 1;             // size of the block (em) and how much a long line is shrunk
        float y, size, alpha, level, gone;      // now; gone 0..1 = dissolving
        boolean seen, leaving;
        // words around you: where each word hangs
        float[] az, el, scale, tilt, lean, near, yaws, lifts;
        boolean[] fixed;
        float emAngle, anchor, lift;             // and which way the line was when its first word was sung
        boolean anchored;

        Line(int index, List<Piece> pieces, boolean dots) {
            this.index = index;
            this.pieces = pieces;
            this.dots = dots;
            start = pieces.get(0).start();
            over = pieces.get(pieces.size() - 1).end();
            StringBuilder all = new StringBuilder();
            for (Piece p : pieces) all.append(p.text());
            rtl = SkyLyricsTiming.rightToLeft(all.toString());
        }

        boolean ready() { return words != null; }
    }

    final List<Line> lines = new ArrayList<>();
    /** Lines whose picture is not needed any more. */
    final List<Line> dead = new ArrayList<>();
    /** Asked to make the letters of a new line on another thread. */
    java.util.function.BiConsumer<Line, Look> maker = (l, k) -> {};

    private LrcLyrics lyrics;
    private Look look;
    private int[] real = {};                    // the lines that have words
    private long ms, lastNow;
    private float yaw, elevation = .4f, target, clock;
    /** Text is laid out at most this high and then tilted up as a whole: near the top of the sky a circle around you is far too small. */
    private static final float LOW = .42f;
    private static float low(float e) { return Math.clamp(e, 0f, LOW); }
    private boolean placed;
    private float laidScale, laidX, laidY;     // what the rows were made for
    private float viewX, viewY, steady;        // the shape of the view, and for how long it has been like that (s)
    private double ax, ay, az;                  // the spot the text hangs around; follows you slowly, so it slides past when you move
    private float off0, off1, off2;

    // ------------------------------------------------------------------ a frame

    static final int VERTEX = 32, MODE_GLOW = 0, MODE_LETTERS = 1, MODE_SPARK = 2, MODE_WALL = 3;
    /** A run of quads that uses the picture of one line. */
    record Run(Line line, int first, int count) {}
    final List<Run> runs = new ArrayList<>();
    private ByteBuffer out = ByteBuffer.allocateDirect(1 << 17).order(ByteOrder.nativeOrder());
    private int quads;

    ByteBuffer vertices() { return out.duplicate().order(ByteOrder.nativeOrder()).flip(); }
    int quads() { return quads; }

    /** Forgets the song. */
    void clear() {
        dead.addAll(lines);
        lines.clear();
        lyrics = null;
        placed = false;
        cometAlpha = 0;
    }

    /** Works out the picture for this moment. {@code now} = milliseconds of any steady clock. */
    void frame(LrcLyrics song, long songMs, long now, Look want, Eye eye) {
        float dt = lastNow == 0 ? 0 : Math.clamp((now - lastNow) / 1000f, 0f, .1f);
        lastNow = now;
        clock = eye.calm ? 0 : (now % 3_600_000L) / 1000f;
        boolean relook = look == null || look.style != want.style || look.tracking != want.tracking || !java.util.Objects.equals(look.font, want.font)
                || look.style == Style.FLOATING && (look.scale != want.scale || look.height != want.height);
        if (song != lyrics || relook) {
            dead.addAll(lines);
            lines.clear();
            lyrics = song;
            overOf = -1;
            real = java.util.stream.IntStream.range(0, song.size()).filter(i -> !song.text(i).isBlank() && !"\u266A".equals(song.text(i).strip())).toArray();
        }
        look = want;
        ms = songMs;
        pick();
        if (!placed) place(eye, 0);
        boolean moved = Math.abs(viewX / eye.tanX - 1) > .02f || Math.abs(viewY / eye.tanY - 1) > .02f;
        if (moved) { viewX = eye.tanX; viewY = eye.tanY; }
        steady = moved ? 0 : steady + dt;
        // another size or shape of the view: new rows (the wobble of a portal changes the shape all the time, that does not count)
        if (want.style != Style.FLOATING && (laidScale != want.scale || steady > .3f && (laidX != viewX || laidY != viewY))) {
            laidScale = want.scale; laidX = viewX; laidY = viewY;
            for (Line l : lines) if (l.ready() && !l.leaving) layout(l, eye);
        }
        for (Line l : lines) if (l.words == null && l.sheet != null) { l.words = l.sheet.words(); layout(l, eye); }
        place(eye, dt);
        move(dt, eye.calm);
        build(eye, dt);
    }

    /** Decides which lines are there: the one being sung, the next ones, and those still dissolving. */
    private void pick() {
        int k = -1;
        for (int lo = 0, hi = real.length - 1; lo <= hi; ) {
            int mid = lo + hi >>> 1;
            if (lyrics.startMs(real[mid]) <= ms) { k = mid; lo = mid + 1; } else hi = mid - 1;
        }
        // the next line moves up a moment before it is sung, when the one before is over
        if (k + 1 < real.length && lyrics.startMs(real[k + 1]) - ms < 260 && (k < 0 || over(real[k]) <= ms + 60)) k++;
        boolean wall = look.style == Style.WALL, words = look.style == Style.FLOATING;
        long over = k < 0 ? 0 : over(real[k]);
        boolean sung = k >= 0 && ms < lyrics.endMs(real[k]) && (k + 1 < real.length || ms < over + 2500) && ms < over + 5000;
        Line cur = sung ? line(real[k]) : null;
        for (Line l : lines) { l.leaving = true; l.level = NONE; }
        if (sung) keep(cur, 0);
        if (wall && k > 0 && sung) { Line p = find(real[k - 1]); if (p != null && p.gone == 0) keep(p, -1); }
        int coming = k + 1;
        if (coming < real.length) {
            long wait = lyrics.startMs(real[coming]) - ms;
            if (wait < (sung ? 14_000 : 7_000)) keep(line(real[coming]), 1);
            if (wall && coming + 1 < real.length && wait < 14_000) keep(line(real[coming + 1]), 2);
            else if (coming + 1 < real.length && wait < 2_500) line(real[coming + 1]).leaving = false;    // only made ready
            // nothing was sung for a while: three dots count down to the next line
            long since = k < 0 ? ms : ms - over;
            if (!sung && wait < 3300 && wait > -200 && since + wait > 5500 && !words) {
                int id = -2 - coming;
                Line d = find(id);
                if (d == null) {
                    long at = lyrics.startMs(real[coming]);
                    d = new Line(id, List.of(new Piece("\u2022", false, at - 3000, at - 2700), new Piece("\u2022", true, at - 2000, at - 1700), new Piece("\u2022", true, at - 1000, at - 700)), true);
                    add(d);
                }
                keep(d, 0);
            }
        }
        // a jump in the song: lines far from here just go
        for (Line l : lines) if (l.leaving && !l.seen) l.gone = 1;
    }

    private int overOf = -1;
    private long overAt;
    /** When the last word of a line is sung; needs no letters, so asking for it does not make the line again. */
    private long over(int index) {
        if (overOf != index) { List<Piece> p = SkyLyricsTiming.pieces(lyrics, index); overAt = p.get(p.size() - 1).end(); overOf = index; }
        return overAt;
    }

    private static final int NONE = 99;
    private static void keep(Line l, int slot) {
        if (l.gone > 0) l.gone = 0;                      // sung again (the song jumped back a little)
        l.leaving = false;
        l.seen = true;
        l.level = slot;
    }

    private Line find(int index) {
        for (Line l : lines) if (l.index == index) return l;
        return null;
    }

    private Line line(int index) {
        Line l = find(index);
        if (l == null) {
            List<Piece> p = SkyLyricsTiming.pieces(lyrics, index);
            add(l = new Line(index, look.style == Style.FLOATING ? SkyLyricsTiming.groups(p) : p, false));
        }
        return l;
    }

    private void add(Line l) {
        l.level = NONE;
        lines.add(l);
        maker.accept(l, look);
    }

    // ------------------------------------------------------------------ rows

    private static final float ROW = 1.27f;

    private float emAngle(Eye eye) {
        float degrees = switch (look.style) { case SKY, STARS -> 5.0f; case WALL -> 4.4f; case FLOATING -> 6.4f; };
        if (eye.tanY > .7f) degrees *= (float) Math.pow(eye.tanY / .7f, .6);        // a wide view makes everything in the middle small
        return (float) Math.min(Math.toRadians(degrees * look.scale), Math.atan(eye.tanY) * .34);
    }

    /** The widest a row may be, in em, so that a line is never cut off by the edge of the view. */
    private float room(Eye eye) {
        float half = (float) Math.atan(eye.tanX), em = emAngle(eye);
        return switch (look.style) {
            case WALL -> 2 * (float) (Math.tan(half * .82f) / Math.tan(em));
default -> {
                // how far along the arc is the edge of the view (or 45 degrees)?
                float most = (float) Math.min(half * .84, Math.toRadians(42) * Math.max(1, Math.pow(eye.tanY / .7f, .4))), lo = 0, hi = 1.2f;
                for (int i = 0; i < 16; i++) {
                    float mid = (lo + hi) / 2;
                    if (Math.atan2(ROUND * Math.sin(mid), 1 - ROUND * (1 - Math.cos(mid))) > most) hi = mid; else lo = mid;
                }
                yield (float) (2 * ROUND * lo * Math.cos(low(target)) / Math.tan(em));
            }
        };
    }

    private void layout(Line l, Eye eye) {
        int n = l.words.length;
        l.wx = new float[n];
        l.wy = new float[n];
        if (look.style == Style.FLOATING) { scatter(l, eye); return; }
        float room = Math.max(3, room(eye)), widest = 0;
        for (var w : l.words) widest = Math.max(widest, w.width());
        int most = look.style == Style.WALL ? 2 : 3;
        l.fit = Math.min(1, room / widest);
        float tall = (look.style == Style.WALL ? .62f : 1.05f) * (float) Math.atan(eye.tanY) / emAngle(eye) / ROW;
        while (l.fit > .2f && (rows(l, room / l.fit, null) > most || rows(l, room / l.fit, null) * l.fit > Math.max(tall, .3f))) l.fit *= .93f;
        // a little smaller is better than one more row
        for (int fewer = rows(l, room / Math.min(l.fit, .80f), null); l.fit > .80f && rows(l, room / l.fit, null) > fewer; ) l.fit -= .02f;
        float wide = room / l.fit;
        int rows = rows(l, wide, null);
        // rows of about the same length: the narrowest block that has no more of them
        float lo = widest, hi = wide;
        for (int i = 0; i < 12 && rows > 1; i++) { float mid = (lo + hi) / 2; if (rows(l, mid, null) > rows) lo = mid; else hi = mid; }
        rows(l, rows > 1 ? hi + .001f : wide, l);
    }

    /** Fills rows of this width; returns how many. With {@code put} the words are placed as well. */
    private int rows(Line l, float width, Line put) {
        int n = l.words.length, row = 0;
        float x = 0;
        int[] of = put == null ? null : new int[n];
        for (int i = 0; i < n; i++) {
            float gap = x == 0 ? 0 : gap(l, i), w = l.words[i].width();
            if (x > 0 && x + gap + w > width) { row++; x = 0; gap = 0; }
            if (put != null) { put.wx[i] = x + gap; of[i] = row; }
            x += gap + w;
        }
        if (put == null) return row + 1;
        put.w = 0;
        put.h = (row + 1) * ROW;
        for (int r = 0, i = 0; r <= row; r++) {
            int from = i;
            while (i < n && of[i] == r) i++;
            float end = put.wx[i - 1] + l.words[i - 1].width();
            put.w = Math.max(put.w, end);
            for (int k = from; k < i; k++) {
                put.wx[k] = (l.rtl ? end - put.wx[k] - l.words[k].width() : put.wx[k]) - end / 2;
                put.wy[k] = (row / 2f - r) * ROW;
            }
        }
        return row + 1;
    }

    private float gap(Line l, int i) { return l.pieces.get(i).space() ? .30f + look.tracking : .03f + look.tracking; }

    /** Words around you: rows again, but loose: every word has its own size, height, distance and lean, and none touches another. */
    private void scatter(Line l, Eye eye) {
        l.fit = 1;
        int n = l.words.length;
        l.az = new float[n]; l.el = new float[n]; l.scale = new float[n]; l.tilt = new float[n]; l.lean = new float[n]; l.near = new float[n]; l.yaws = new float[n]; l.lifts = new float[n];
        l.fixed = new boolean[n];
        Random r = new Random(l.index * 7919L + 17);
        float half = (float) Math.min(Math.atan(eye.tanX) * .80, Math.toRadians(50)), high = (float) Math.atan(eye.tanY);
        float band = Math.min(high * .92f, .7f);                  // room up and down
        for (int i = 0; i < n; i++) l.scale[i] = 1 + (r.nextFloat() - .35f) * .34f;
        l.emAngle = emAngle(eye);
        for (int i = 0; i < 12 && !scatter(l, r.nextLong(), half, band, eye); i++) l.emAngle *= .92f;
    }

    private static float apart(int rows) { return rows == 2 ? 2.15f : 1.9f; }

    /** Places the words; false = they do not fit into the view at this size. */
    private boolean scatter(Line l, long seed, float half, float band, Eye eye) {
        Random r = new Random(seed);
        int n = l.words.length, rows;
        float em = l.emAngle;
        int[] of = new int[n];
        while (true) {
            float x = 0;
            rows = 1;
            boolean wide = false;
            for (int i = 0; i < n; i++) {
                float w = (l.words[i].width() + .75f) * l.scale[i] * em;
                if (x > 0 && x + w > 2 * half * .9f) { rows++; x = 0; }
                wide |= w > 2 * half;
                of[i] = rows - 1;
                x += w;
            }
            if (!wide && rows * apart(rows) * em <= band && rows <= 4 || em < .02f) break;
            em *= .95f;
        }
        if (rows > 1) {                                     // about the same number of words in every row
            int[] first = of.clone();
            float all = 0, x = 0;
            for (int i = 0; i < n; i++) all += (l.words[i].width() + .75f) * l.scale[i] * em;
            float goal = all / rows;
            int row = 0;
            for (int i = 0; i < n; i++) {
                float w = (l.words[i].width() + .75f) * l.scale[i] * em;
                if (row < rows - 1 && i > 0 && x + w / 2 > goal * (row + 1) && of[i - 1] == row) row++;
                of[i] = row;
                x += w;
            }
            // a long word can make a row too wide: then the first way was better
            for (int k = 0; k < rows; k++) {
                float w = 0;
                for (int i = 0; i < n; i++) if (of[i] == k) w += (l.words[i].width() + .75f) * l.scale[i] * em;
                if (w > 2 * half) { of = first; break; }
            }
        }
        l.emAngle = em;
        l.h = rows * apart(rows);
        for (int row = 0, i = 0; row < rows; row++) {
            int from = i;
            float used = 0;
            while (i < n && of[i] == row) used += (l.words[i].width() + .75f) * l.scale[i++] * em;
            int count = i - from;
            float free = Math.max(0, 2 * half - used), x = -half;
            float[] share = new float[count + 1];
            float sum = 0;
            for (int k = 0; k <= count; k++) sum += share[k] = .25f + r.nextFloat();
            for (int k = 0; k < count; k++) {
                int w = l.rtl ? i - 1 - k : from + k;
                float width = (l.words[w].width() + .75f) * l.scale[w] * em;
                x += free * share[k] / sum;
                l.az[w] = x + width / 2;
                x += width;
                l.el[w] = ((rows - 1) / 2f - row) * apart(rows) * em + (rows == 1 ? ((k & 1) == 0 ? 1 : -1) * (.45f + .85f * r.nextFloat()) : rows == 2 ? ((k & 1) == 0 ? 1 : -1) * (.08f + .24f * r.nextFloat()) : (r.nextFloat() - .5f) * .5f) * em - .22f * l.az[w] * l.az[w];
                l.tilt[w] = (r.nextFloat() - .5f) * .13f;
                l.lean[w] = (r.nextFloat() - .5f) * .5f;
                l.near[w] = .62f + .38f * r.nextFloat();
            }
        }
        return bottom(l, lift(l, eye), eye) > -.55f * eye.tanY;
    }

    /** How high the middle of a line of loose words hangs: as high as wished, but with every word inside the view. */
    private float lift(Line l, Eye eye) {
        float e = target;
        for (int i = 0; i < 80 && top(l, e, eye) > .93f * eye.tanY; i++) e -= .015f;
        return e;
    }

    private float top(Line l, float lift, Eye eye) {
        float most = -9;
        for (int i = 0; i < l.words.length; i++) for (int side = -1; side <= 1; side++) most = Math.max(most, onScreen(l, i, side, .62f, lift, eye));
        return most;
    }

    private float bottom(Line l, float lift, Eye eye) {
        float least = 9;
        for (int i = 0; i < l.words.length; i++) for (int side = -1; side <= 1; side++) least = Math.min(least, onScreen(l, i, side, -.62f, lift, eye));
        return least;
    }

    /** Height in the picture of a point of a loose word when you look at the middle of the line. */
    private float onScreen(Line l, int i, int side, float up, float lift, Eye eye) {
        float size = l.emAngle * l.scale[i], base = low(lift), e = l.el[i] + base + up * size, a = (l.az[i] + side * l.words[i].width() / 2 * size) / (float) Math.cos(l.el[i] + base);
        double ce = Math.cos(e) * Math.cos(a), se = Math.sin(e), tilt = eye.pitch - (lift - base), cp = Math.cos(tilt), sp = Math.sin(tilt);
        return (float) ((se * cp - ce * sp) / Math.max(.05, ce * cp + se * sp));
    }

    // ------------------------------------------------------------------ where the text hangs

    private static float turn(float a) { return (float) Math.IEEEremainder(a, Math.PI * 2); }
    private static float ease(float dt, float seconds) { return 1 - (float) Math.exp(-dt / seconds); }

    private Line current() {
        for (Line l : lines) if (!l.leaving && l.level == 0 && !l.dots) return l;
        return null;
    }

    private void place(Eye eye, float dt) {
        float high = (float) Math.atan(eye.tanY), em = emAngle(eye), up, down;
        Line cur = current();
        if (look.style == Style.FLOATING) { up = down = cur == null || !cur.ready() ? 2 * em : Math.max(cur.h / 2, 1.9f) * cur.emAngle; }
        else {
            up = (cur == null ? ROW : cur.h * cur.fit) / 2 * em;
            down = up + 1.4f * em;
            if (look.style == Style.WALL) { up += 1.2f * em; down += .8f * em; }
        }
        float want;
        if (look.follow) want = eye.pitch + Math.max(.36f * high, .04f + (look.style == Style.FLOATING ? 0 : down * .55f));
        else {
            want = (float) Math.toRadians(look.height) * (look.style == Style.FLOATING ? .86f : 1);
            // looking down a little: the text comes down with you as far as the hills allow; looking up: it climbs after you
            want = Math.min(want, eye.pitch + high * (look.style == Style.FLOATING ? .76f : .90f) - up);
            want = Math.max(want, eye.pitch - high * .35f);
            want = Math.max(want, Math.max(eye.skyline, .02f) + .05f + down);
            // but looking a little down, or with a narrow view, being able to read it matters more than hills in front of it
            want = Math.min(want, Math.max(.06f + up * .5f, eye.pitch + high * .88f - up));
        }
        if (look.follow) want = Math.min(want, eye.pitch + high * .88f - up);
        want = Math.clamp(want, look.follow ? -1.5f : .05f, 1.5f);
        target = want;
        float delta = turn(eye.yaw - yaw);
        if (!placed || Math.abs(delta) > 2.6f && !look.follow && !eye.calm && dt == 0) {
            yaw = eye.yaw;
            elevation = want;
            ax = eye.x; ay = eye.y; az = eye.z;
            placed = true;
        } else if (look.follow) {
            yaw += delta * ease(dt, .10f);
            elevation += (want - elevation) * ease(dt, .10f);
        } else {
            // free to look around a little; further than that the text turns after you, and slowly comes back to the middle
            float loose = (float) Math.atan(eye.tanX) * .14f, past = Math.abs(delta) - loose;
            if (past > 0) yaw += Math.signum(delta) * past * ease(dt, .55f);
            yaw += delta * ease(dt, 3.5f);
            elevation += (want - elevation) * ease(dt, .9f);
        }
        yaw = turn(yaw);
        // it hangs in the world: walking slides past it a little, but it never stays behind
        float k = ease(dt, 6), leash = eye.far * .10f;
        ax += (eye.x - ax) * k; ay += (eye.y - ay) * k; az += (eye.z - az) * k;
        double dx = ax - eye.x, dy = ay - eye.y, dz = az - eye.z, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (d > leash) { double f = leash / d; ax = eye.x + dx * f; ay = eye.y + dy * f; az = eye.z + dz * f; }
        off0 = (float) (ax - eye.x); off1 = (float) (ay - eye.y); off2 = (float) (az - eye.z);
        if (look.follow) off0 = off1 = off2 = 0;
    }

    /** Moves the lines to their places. */
    private void move(float dt, boolean calm) {
        Line cur = null;
        for (Line l : lines) if (!l.leaving && l.level == 0) cur = l;
        boolean wall = look.style == Style.WALL, words = look.style == Style.FLOATING, stars = look.style == Style.STARS;
        float small = wall ? .66f : .56f, half = (cur == null || cur.dots ? ROW : cur.h * cur.fit) / 2;
        float step = calm ? 1 : ease(dt, .15f), below = half + (wall ? .30f : .50f);
        float firstHalf = 0;
        for (Line l : lines) if (!l.leaving && l.level == 1) firstHalf = l.h * l.fit * small / 2;
        for (Iterator<Line> it = lines.iterator(); it.hasNext(); ) {
            Line l = it.next();
            float y = 0, size = l.fit, alpha = 1, bright = 1;
            if (l.leaving) {
                if (l.seen) {
                    l.gone += dt / (words ? .75f : 1.25f);
                    y = wall ? half + 1.6f : half + 1.35f + l.h * l.fit / 2;
                    size = l.size;
                    if (!l.ready() || calm && !words) l.gone = 1;         // nothing moves with Reduce animations, so the new line needs its place now
                    if (words) y = 0;
                } else { dead.add(l); it.remove(); continue; }      // made ready, but the song went somewhere else
                if (l.gone >= 1) {
                    boolean wanted = false;
                    for (int r : real) if (r == l.index && lyrics.startMs(r) > ms && lyrics.startMs(r) - ms < 3000) wanted = true;
                    if (!wanted) { dead.add(l); it.remove(); } else { l.gone = 0; l.seen = false; l.alpha = 0; }
                    continue;
                }
                if (!words) l.y += (y - l.y) * ease(dt, .26f);
                continue;
            }
            if (l.level == NONE) continue;                      // only made ready for later
            if (l.dots) { size = .62f; alpha = .95f; }
            else if (l.level == 1) { size *= small; y = -(below + firstHalf); alpha = wall ? .72f : .78f; }
            else if (l.level == 2) { size *= small; y = -(below + 2 * firstHalf + .22f + l.h * l.fit * small / 2); alpha = .42f; }
            else if (l.level == -1) { size *= small; y = half + .30f + l.h * l.fit * small / 2; alpha = .50f; }
            if (words) { y = 0; size = 1; alpha = 1; }
            if (!l.ready()) { l.alpha = 0; continue; }
            if (l.alpha == 0 && l.size == 0 || l.size == 0) { l.y = y - (l.level > 0 ? .5f : 0); l.size = size; }
            if (calm && Math.abs(l.y - y) > .01f) l.alpha = 0;          // a new place: fades in there
            l.y += (y - l.y) * step;
            l.size += (size - l.size) * step;
            l.alpha += (alpha - l.alpha) * ease(dt, .16f);
        }
    }

    // ------------------------------------------------------------------ surfaces

    /** Hangs a point of the text (em, x right, y up) into the world, around the camera, with the way the letters stand there. */
    private final class Surface {
        final float[] p = new float[3], t = new float[3], u = new float[3], c = new float[3];
        float em;                          // blocks
        float dist, sin, cos, tanEl, lean;
        boolean flat;
        private final float[] fixedT = new float[3], fixedU = new float[3], centre = new float[3];

        /** The arc over the horizon, or the wall. */
        void stage(Eye eye) {
            float a = emAngle(eye);
            float e = low(elevation);
            dist = eye.far * (float) Math.cos(e);      // over the ground; the text itself is eye.far away
            tanEl = (float) Math.tan(e);
            frame(yaw, elevation - e);
            em = eye.far * (float) Math.tan(a);
            flat = look.style == Style.WALL;
            lean = e * (flat ? .30f : .72f);
            if (flat) {
                set(centre, 0, tanEl * dist, -dist);
                set(fixedT, 1, 0, 0);
                set(fixedU, 0, (float) Math.cos(lean), (float) Math.sin(lean));
            }
        }

        /** One word hanging on its own. */
        void word(Line l, int i, Eye eye) {
            float up = l.fixed[i] ? l.lifts[i] : elevation, base = low(up), e = l.el[i] + base, a = l.az[i] / (float) Math.cos(e);
            frame(l.fixed[i] ? l.yaws[i] : yaw, up - base);
            float s = (float) Math.sin(a), k = (float) Math.cos(a), se = (float) Math.sin(e), ce = (float) Math.cos(e), d = eye.far * l.near[i];
            flat = true;
            em = d * (float) Math.tan(l.emAngle) * l.scale[i];
            float[] dir = {s * ce, se, -k * ce}, tt = {k, 0, s}, uu = {-s * se, ce, k * se};
            set(centre, dir[0] * d, dir[1] * d, dir[2] * d);
            float ct = (float) Math.cos(l.tilt[i]), st = (float) Math.sin(l.tilt[i]), cl = (float) Math.cos(l.lean[i]), sl = (float) Math.sin(l.lean[i]);
            for (int q = 0; q < 3; q++) {
                float right = tt[q] * ct + uu[q] * st;
                fixedU[q] = uu[q] * ct - tt[q] * st;
                fixedT[q] = right * cl + dir[q] * sl;
            }
        }

        void at(float x, float y) {
            if (flat) {
                System.arraycopy(fixedT, 0, t, 0, 3);
                System.arraycopy(fixedU, 0, u, 0, 3);
                for (int q = 0; q < 3; q++) p[q] = centre[q] + (t[q] * x + u[q] * y) * em;
            } else {
                // part of a circle, flatter than one around you, that sinks to both sides like a rainbow
                float r = ROUND * dist, th = x * em / r, s = (float) Math.sin(th), k = (float) Math.cos(th), back = dist - r;
                float th2 = th * ROUND, h = dist * tanEl * (1 - BOW * th2 * th2);
                float slope = -2 * BOW * th2 * tanEl, len = (float) Math.sqrt(1 + slope * slope);
                set(t, k / len, slope / len, s / len);
                float cl = (float) Math.cos(lean), sl = (float) Math.sin(lean);
                float ux = -s * sl, uy = cl, uz = k * sl, dot = ux * t[0] + uy * t[1] + uz * t[2];
                ux -= t[0] * dot; uy -= t[1] * dot; uz -= t[2] * dot;
                float ul = 1 / (float) Math.sqrt(ux * ux + uy * uy + uz * uz);
                set(u, ux * ul, uy * ul, uz * ul);
                p[0] = s * r + u[0] * y * em;
                p[1] = h + u[1] * y * em;
                p[2] = -k * r - back + u[2] * y * em;
            }
            out(p); out(t); out(u);
            p[0] += off0; p[1] += off1; p[2] += off2;
        }

        private float fs, fc, gs, gc;

        /** Everything is worked out looking to -z; this turns it up and around to where it really hangs. */
        private void frame(float yaw, float up) {
            fs = (float) Math.sin(up); fc = (float) Math.cos(up); gs = (float) Math.sin(yaw); gc = (float) Math.cos(yaw);
        }

        private void out(float[] v) {
            float y = v[1] * fc - v[2] * fs, z = v[2] * fc + v[1] * fs, x = v[0];
            v[0] = x * gc - z * gs;
            v[1] = y;
            v[2] = z * gc + x * gs;
        }

        /** How far the look slants over the letters: moves along them for one step into them. */
        void slant() {
            float nx = t[1] * u[2] - t[2] * u[1], ny = t[2] * u[0] - t[0] * u[2], nz = t[0] * u[1] - t[1] * u[0];
            float n = p[0] * nx + p[1] * ny + p[2] * nz;
            if (n < 0) { nx = -nx; n = -n; }
            n = Math.max(n, 1e-3f);
            c[0] = Math.clamp((p[0] * t[0] + p[1] * t[1] + p[2] * t[2]) / n, -1.5f, 1.5f);
            c[1] = Math.clamp((p[0] * u[0] + p[1] * u[1] + p[2] * u[2]) / n, -1.5f, 1.5f);
        }
    }

    /** Size of the circle the arc is part of (1 = around you, more = flatter), and how much it bends down. */
    private static final float ROUND = 2.6f, BOW = .37f;
    private static void set(float[] v, float x, float y, float z) { v[0] = x; v[1] = y; v[2] = z; }

    // ------------------------------------------------------------------ shapes

    private final Surface surface = new Surface();

    private void build(Eye eye, float dt) {
        out.clear();
        quads = 0;
        runs.clear();
        surface.stage(eye);
        if (look.style == Style.WALL) wall(dt, eye.calm);
        boolean stars = look.style == Style.STARS;
        for (Line l : lines) {
            if (!l.ready() || !l.seen || l.alpha < .01f || l.gone >= 1) continue;
            int first = quads;
            if (look.style == Style.FLOATING) hang(l, eye);
            else for (int pass = 0; pass < 2; pass++) for (int i = 0; i < l.words.length; i++) letters(l, i, pass, l.wx[i], l.wy[i], eye.calm);
            if (!eye.calm) for (int i = 0; i < l.words.length; i++) {
                if (stars && !l.dots) starDust(l, i, eye);
                else sparks(l, i, eye);
            }
            if (quads > first) runs.add(new Run(l, first, quads - first));
        }
        if (stars && !eye.calm) comet(eye, dt);
    }

    private void hang(Line l, Eye eye) {
        for (int i = 0; i < l.words.length; i++) {
            Piece p = l.pieces.get(i);
            if (!l.fixed[i] && ms >= p.start() - 220 && !look.follow) {
                // from now on it stays where it is; the whole line hangs around one spot, a new one when you have turned away
                if (!l.anchored || Math.abs(turn(eye.yaw - l.anchor)) > .5f) { l.anchor = eye.yaw; l.lift = lift(l, eye); l.anchored = true; }
                l.yaws[i] = l.anchor;
                l.lifts[i] = l.lift;
                l.fixed[i] = true;
                free(l, i);
            }
        }
        for (int pass = 0; pass < 2; pass++) for (int i = 0; i < l.words.length; i++) {
            if (ms < l.pieces.get(i).start() - 220) continue;
            surface.word(l, i, eye);
            letters(l, i, pass, -l.words[i].width() / 2, 0, eye.calm);
        }
    }

    /** You turned while the line was sung: a new word looks for the nearest place where nothing hangs yet. */
    private void free(Line l, int i) {
        float e = l.el[i];
        for (int step = 0; step < 24; step++) {
            l.el[i] = Math.clamp(e + (step + 1) / 2 * .05f * (step % 2 == 0 ? 1 : -1), -.36f, .5f);
            boolean hit = false;
            for (int k = 0; k < i && !hit; k++) {
                if (!l.fixed[k] || l.yaws[k] == l.yaws[i] && l.lifts[k] == l.lifts[i]) continue;       // words of one layout never touch
                float ea = l.el[k] + l.lifts[k], eb = l.el[i] + l.lifts[i];
                float across = turn(l.yaws[k] + l.az[k] / (float) Math.cos(ea) - l.yaws[i] - l.az[i] / (float) Math.cos(eb)) * (float) Math.cos(eb);
                float w = ((l.words[k].width() * l.scale[k] + l.words[i].width() * l.scale[i]) / 2 + .4f) * l.emAngle, h = (l.scale[k] + l.scale[i]) / 2 * 1.4f * l.emAngle;
                hit = Math.abs(across) < w && Math.abs(ea - eb) < h;
            }
            if (!hit) return;
        }
        l.el[i] = e;
    }

    /** The time (ms) at which the point {@code x} of a word is sung. */
    private static float sungAt(Line l, int i, float x) {
        Piece p = l.pieces.get(i);
        float f = x / l.words[i].width();
        return p.start() + (p.end() - p.start()) * (l.rtl ? 1 - f : f);
    }

    /** 0..1..0: how much a letter jumps up while it is sung. */
    private float hop(float tau) { return tau < -150 ? 0 : tau < 0 ? (1 + tau / 150) * (1 + tau / 150) : (float) Math.exp(-tau / 280); }

    /** One word as a strip that bends with the surface. pass 0 = glow and shade around it, 1 = the letters. */
    private void letters(Line l, int i, int pass, float x0, float y0, boolean calm) {
        SkyLetters.Word w = l.words[i];
        Piece p = l.pieces.get(i);
        boolean words = look.style == Style.FLOATING, stars = look.style == Style.STARS && !calm && !l.dots;
        float top = (w.midV() - w.v0()) / SkyLetters.EM, bottom = (w.midV() - w.v1()) / SkyLetters.EM, half = Math.max(.5f, l.w / 2);
        float size = words ? 1 : l.size, speed = w.width() / Math.max(60, p.end() - p.start());
        float waiting = words ? .8f * Math.clamp((ms - p.start() + 200) / 250f, 0f, 1f) : l.dots ? .35f : stars ? .62f : 1;
        int n = w.cuts().length;
        float[] a = null;
        for (int k = 0; k < n; k++) {
            float x = k == 0 ? (w.u0() - w.originU()) / SkyLetters.EM : k == n - 1 ? (w.u1() - w.originU()) / SkyLetters.EM : w.cuts()[k];
            float tau = ms - sungAt(l, i, x), hop = calm ? 0 : hop(tau), rise = hop * .085f, lit = Math.clamp(tau * speed, -30f, 30f);
            if (words && !calm) { float in = Math.clamp((ms - p.start() + 200 - 22 * k) / 300f, 0f, 1f); rise -= (1 - in) * (1 - in) * .4f; }
            float across = Math.clamp((x0 + x) / half * .5f + .5f, 0f, 1f), sway = calm ? 0 : .030f * (float) Math.sin(clock * .8f + (x0 + x) * .22f + i * (words ? 1.7f : 0));
            float gone = l.leaving ? Math.clamp(l.gone * 1.55f - .55f * across, 0f, 1f) : 0;
            if (words) gone = l.leaving ? Math.clamp(l.gone * 1.5f - .5f * i / l.words.length, 0f, 1f) : 0;
            float X = (x0 + x) * size, up = rise + sway, u = k == 0 ? w.u0() : k == n - 1 ? w.u1() : w.originU() + x * SkyLetters.EM;
            surface.at(X, (words ? 0 : l.y) + (y0 + bottom + up) * size);
            surface.slant();
            float[] b = {surface.p[0], surface.p[1], surface.p[2], 0, 0, 0, u, lit, hop, gone, surface.c[0], surface.c[1]};
            surface.at(X, (words ? 0 : l.y) + (y0 + top + up) * size);
            b[3] = surface.p[0]; b[4] = surface.p[1]; b[5] = surface.p[2];
            if (a != null) {
                room(1);
                corner(a, 0, w.v1(), bottom, l.alpha, waiting, pass);
                corner(b, 0, w.v1(), bottom, l.alpha, waiting, pass);
                corner(b, 3, w.v0(), top, l.alpha, waiting, pass);
                corner(a, 3, w.v0(), top, l.alpha, waiting, pass);
                quads++;
            }
            a = b;
        }
    }

    private void corner(float[] c, int at, float v, float height, float alpha, float waiting, int mode) {
        vertex(c[at], c[at + 1], c[at + 2], alpha, c[9], waiting, mode, c[6], v, c[7] * 1000, c[8] * 1000, c[10] / 1.5f, c[11] / 1.5f, Math.clamp(height, -1f, 1f));
    }

    private void vertex(float x, float y, float z, float r, float g, float b, int mode, float u, float v, float s, float t, float nx, float ny, float nz) {
        out.putFloat(x).putFloat(y).putFloat(z).put(unit(r)).put(unit(g)).put(unit(b)).put((byte) (mode * 64)).putFloat(u).putFloat(v)
                .putShort((short) Math.clamp(s, -32000f, 32000f)).putShort((short) Math.clamp(t, -32000f, 32000f)).put(signed(nx)).put(signed(ny)).put(signed(nz)).put((byte) 0);
    }

    private static byte unit(float v) { return (byte) Math.round(255 * Math.clamp(v, 0f, 1f)); }
    private static byte signed(float v) { return (byte) Math.round(127 * Math.clamp(v, -1f, 1f)); }

    private void room(int more) {
        if (out.remaining() >= more * 4 * VERTEX) return;
        ByteBuffer bigger = ByteBuffer.allocateDirect(out.capacity() * 2 + more * 4 * VERTEX).order(ByteOrder.nativeOrder());
        out.flip();
        out = bigger.put(out);
    }

    /** A soft veil behind the karaoke wall, so it reads on any sky. */
    private void wall(float dt, boolean calm) {
        Line cur = null, any = null;
        float top = ROW / 2, bottom = -ROW / 2, wide = 6, alpha = 0;
        for (Line l : lines) {
            if (!l.ready() || !l.seen || l.leaving && l.gone > .5f) continue;
            any = l;
            float half = l.h * l.size / 2;
            top = Math.max(top, l.y + half);
            bottom = Math.min(bottom, l.y - half);
            wide = Math.max(wide, l.w * l.size / 2);
            alpha = Math.max(alpha, l.alpha * (1 - l.gone));
        }
        float k = alpha > 0 && wallTop > 0 && !calm ? ease(dt, .25f) : 1;
        wallTop += (top + .75f - wallTop) * k;
        wallBottom += (bottom - .75f - wallBottom) * k;
        wallWide += (wide + 1.3f - wallWide) * k;
        if (any == null || alpha < .01f) { wallTop = 0; return; }
        int first = quads;
        room(1);
        float[][] c = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
        for (float[] q : c) {
            surface.at(q[0] * (wallWide + 1), q[1] < 0 ? wallBottom - 1 : wallTop + 1);
            // the veil hangs a little behind the letters
            for (int i = 0; i < 3; i++) surface.p[i] *= 1.01f;
            vertex(surface.p[0], surface.p[1], surface.p[2], alpha, wallWide / 40, (wallTop - wallBottom) / 40, MODE_WALL, q[0] * (wallWide + 1), q[1] * ((wallTop - wallBottom) / 2 + 1), 0, 0, 0, 0, 0);
        }
        quads++;
        runs.add(new Run(any, first, 1));
    }

    private float wallTop, wallBottom, wallWide = 6;

    // ------------------------------------------------------------------ light

    private static float rnd(int a, int b) {
        int h = a * 374761393 + b * 668265263;
        h = (h ^ h >>> 13) * 1274126177;
        return ((h ^ h >>> 16) & 0xFFFF) / 65535f;
    }

    /** Sparks that rise from letters just sung, and the ones a leaving line turns into. */
    private void sparks(Line l, int i, Eye eye) {
        SkyLetters.Word w = l.words[i];
        float[] s = w.spots();
        int letters = w.cuts().length - 1, count = Math.min(s.length / 2, l.leaving ? letters * 16 : letters * 5);
        boolean words = look.style == Style.FLOATING;
        if (!l.leaving && ms < l.pieces.get(i).start() || !l.leaving && ms > l.pieces.get(i).end() + 1500) return;
        if (words) surface.word(l, i, eye);
        float x0 = words ? -w.width() / 2 : l.wx[i], y0 = words ? 0 : l.wy[i], size = words ? 1 : l.size, y1 = words ? 0 : l.y, half = Math.max(.5f, l.w / 2);
        for (int k = 0; k < count; k++) {
            float hx = s[k * 2], hy = s[k * 2 + 1], r1 = rnd(k, i + l.index * 61), r2 = rnd(k + 911, i), q, far;
            if (l.leaving) {
                float across = words ? (float) i / l.words.length : Math.clamp((x0 + hx) / half * .5f + .5f, 0f, 1f);
                q = l.gone * 1.55f - .45f * across - r1 * .25f;
                far = 1.5f;
            } else {
                q = (ms - sungAt(l, i, hx) - r1 * 220) / 1100;
                far = .75f;
            }
            if (q <= 0 || q >= 1) continue;
            float out = 1 - (1 - q) * (1 - q), drift = (float) Math.sin(q * 5 + r2 * 6.28f) * .16f + (r2 - .5f) * .7f * out;
            surface.at((x0 + hx + drift) * size, y1 + (y0 + hy + out * far * (.45f + r1 * .75f)) * size);
            float bright = Math.min(1, q * 7) * (1 - q) * (l.leaving ? 1 : .8f) * l.alpha;
            spark(surface.p[0], surface.p[1], surface.p[2], surface.em * size * (.045f + .055f * r2) * (1.15f - q * .6f), bright, .25f + .5f * r1, null, 0);
        }
    }

    private final float[] dir = new float[3];

    /** A soft point of light; {@code along} + {@code stretch} = drawn out in the direction it flies. {@code white} 0 = theme colour, 1 = white. */
    private void spark(float x, float y, float z, float r, float alpha, float white, float[] along, float stretch) {
        if (alpha < .004f) return;
        room(1);
        float d = 1 / (float) Math.sqrt(x * x + y * y + z * z), fx = x * d, fy = y * d, fz = z * d;
        float rx, ry, rz, len;
        if (along == null) { rx = -fz; ry = 0; rz = fx; }
        else { float dot = along[0] * fx + along[1] * fy + along[2] * fz; rx = along[0] - fx * dot; ry = along[1] - fy * dot; rz = along[2] - fz * dot; }
        len = (float) Math.sqrt(rx * rx + ry * ry + rz * rz);
        if (len < 1e-5f) { rx = 1; ry = rz = 0; len = 1; }
        rx /= len; ry /= len; rz /= len;
        float ux = ry * fz - rz * fy, uy = rz * fx - rx * fz, uz = rx * fy - ry * fx, a = r * (1 + stretch);
        for (int i = 0; i < 4; i++) {
            float s = i == 0 || i == 3 ? -1 : 1, t = i < 2 ? -1 : 1;
            vertex(x + (rx * s * a + ux * t * r), y + (ry * s * a + uy * t * r), z + (rz * s * a + uz * t * r), alpha, white, stretch > 0 ? 1 : 0, MODE_SPARK, s, t, 0, 0, 0, 0, 0);
        }
        quads++;
    }

    /** Stars leave their places in the sky and gather into the letters; when the line is over they fly off again. */
    private void starDust(Line l, int i, Eye eye) {
        SkyLetters.Word w = l.words[i];
        float[] s = w.spots();
        int all = 0;
        for (var o : l.words) all += o.cuts().length - 1;
        int each = Math.clamp(1500 / Math.max(1, all), 10, 40), count = Math.min(s.length / 2, (w.cuts().length - 1) * each);
        float half = Math.max(.5f, l.w / 2), em = surface.em;
        for (int k = 0; k < count; k++) {
            int seed = i * 1009 + l.index * 7;
            float hx = s[k * 2], hy = s[k * 2 + 1], r1 = rnd(k, seed), r2 = rnd(k + 311, seed), r3 = rnd(k + 977, seed), r4 = rnd(k + 1733, seed);
            float across = Math.clamp((l.wx[i] + hx) / half * .5f + .5f, 0f, 1f);
            float g = Math.clamp((ms - (l.start - 2600 + across * 900 + r4 * 500)) / 900f, 0f, 1f), move = g;
            g = g * g * (3 - 2 * g);
            surface.at((l.wx[i] + hx) * l.size, l.y + (l.wy[i] + hy) * l.size);
            float x = surface.p[0], y = surface.p[1], z = surface.p[2], tw = .72f + .28f * (float) Math.sin(clock * (3 + 5 * r2) + r3 * 6.28f);
            float size = em * l.size * (.030f + .034f * r2 * r2), bright = tw * Math.min(1, l.alpha * 1.3f), stretch = 0;
            float[] along = null;
            if (g < 1) {
                float a = yaw + (r1 - .5f) * 2.3f, e = Math.min(1.35f, elevation + (r3 - .28f) * 1.1f), ce = (float) Math.cos(e);
                float ox = (float) Math.sin(a) * ce * eye.far + off0, oy = (float) Math.sin(e) * eye.far + off1, oz = -(float) Math.cos(a) * ce * eye.far + off2;
                set(dir, x - ox, y - oy, z - oz);
                float bend = (float) Math.sin(g * Math.PI) * eye.far * .10f * (r2 - .5f);
                x = ox + dir[0] * g;
                y = oy + dir[1] * g + bend;
                z = oz + dir[2] * g;
                stretch = 5 * (float) Math.sin(move * Math.PI);
                along = dir;
                bright *= .55f + .45f * g;
            }
            float tau = ms - sungAt(l, i, hx);
            if (tau > 0 && !l.leaving) { float f = (float) Math.exp(-tau / 380); size *= .8f + 1.4f * f; bright *= .55f + .45f * f; }
            if (l.leaving) {
                float q = Math.clamp(l.gone * 1.45f - .3f * across - .15f * r4, 0f, 1f), o = 1 - (1 - q) * (1 - q);
                // away to all sides, most of them ahead of the comet and up
                set(dir, surface.t[0] * (r1 * 1.6f - .35f) + surface.u[0] * (r3 * 1.5f - .25f), surface.t[1] * (r1 * 1.6f - .35f) + surface.u[1] * (r3 * 1.5f - .25f),
                        surface.t[2] * (r1 * 1.6f - .35f) + surface.u[2] * (r3 * 1.5f - .25f));
                float reach = em * (1.5f + 7 * r2) * o;
                x += dir[0] * reach; y += dir[1] * reach; z += dir[2] * reach;
                stretch = q > 0 ? 5 * (1 - q) : 0;
                along = dir;
                bright *= 1 - q;
            }
            spark(x, y, z, size, bright, .45f + .55f * r4, along, stretch);
        }
    }

    // the comet that writes the line

    private static final int TAIL = 34;
    private final float[][] tail = new float[TAIL][3];
    private final float[] head = new float[3];
    private float cometAlpha, tailClock;

    private void comet(Eye eye, float dt) {
        Line l = current();
        float goal = 0;
        float x = 0, y = 0;
        if (l != null && l.ready()) {
            int n = l.words.length;
            float from = lastEdge(l, 0, false);
            x = from - 1.5f;
            y = l.wy[0];
            for (int i = 0; i < n; i++) {
                Piece p = l.pieces.get(i);
                if (ms < p.start()) break;
                float f = Math.clamp((ms - p.start()) / (float) (p.end() - p.start()), 0f, 1f);
                x = l.wx[i] + l.words[i].width() * (l.rtl ? 1 - f : f);
                y = l.wy[i];
                if (f >= 1 && i + 1 < n) {                              // on the way to the next word
                    Piece q = l.pieces.get(i + 1);
                    float g = Math.clamp((ms - p.end()) / (float) Math.max(1, q.start() - p.end()), 0f, 1f);
                    x += (lastEdge(l, i + 1, false) - x) * g;
                    y += (l.wy[i + 1] - y) * g + (l.wy[i + 1] != y ? .5f * (float) Math.sin(g * Math.PI) : 0);
                }
            }
            long over = ms - l.over;
            if (over > 0) x += over / 1000f * 9;                        // and out of the picture
            goal = over > 900 || ms < l.start - 200 ? 0 : 1;
            surface.stage(eye);
            surface.at(x * l.size, l.y + (y + .05f) * l.size);
            boolean fresh = cometAlpha < .02f;
            float k = fresh ? 1 : ease(dt, .055f);
            for (int i = 0; i < 3; i++) head[i] += (surface.p[i] - head[i]) * k;
            if (fresh && goal > 0) for (float[] t : tail) System.arraycopy(head, 0, t, 0, 3);
        }
        cometAlpha += (goal - cometAlpha) * ease(dt, goal > cometAlpha ? .10f : .25f);
        if (cometAlpha < .01f || runs.isEmpty()) return;
        tailClock += dt;
        while (tailClock > .011f) {
            for (int i = TAIL - 1; i > 0; i--) System.arraycopy(tail[i - 1], 0, tail[i], 0, 3);
            System.arraycopy(head, 0, tail[0], 0, 3);
            tailClock -= .011f;
        }
        int first = quads;
        float em = surface.em, size = l == null ? 1 : l.size;
        for (int i = TAIL - 1; i > 0; i--) {
            float f = 1 - (float) i / TAIL;
            set(dir, tail[i - 1][0] - tail[i][0], tail[i - 1][1] - tail[i][1], tail[i - 1][2] - tail[i][2]);
            float len = (float) Math.sqrt(dir[0] * dir[0] + dir[1] * dir[1] + dir[2] * dir[2]), r = em * size * (.05f + .20f * f * f);
            spark(tail[i][0], tail[i][1], tail[i][2], r, cometAlpha * f * f * .5f * Math.min(1, .12f + len / (r * .4f)), f * .6f, len < 1e-4f ? null : dir, Math.min(8, len / r));
        }
        for (int i = 0; i < 26; i++) {                                  // dust it loses
            int at = (int) (rnd(i, 5) * (TAIL - 1));
            float life = (clock * (.9f + rnd(i, 9)) + rnd(i, 13)) % 1, a = rnd(i, (int) (clock * (.9f + rnd(i, 9)) + rnd(i, 13)) + 40) * 6.28f;
            float reach = em * size * .55f * life;
            spark(tail[at][0] + (float) Math.cos(a) * reach, tail[at][1] + (float) Math.sin(a) * reach - reach * .5f, tail[at][2], em * size * .035f, cometAlpha * (1 - life) * (1 - (float) at / TAIL), .8f, null, 0);
        }
        spark(head[0], head[1], head[2], em * size * .80f, cometAlpha * .30f, .15f, null, 0);
        spark(head[0], head[1], head[2], em * size * .13f, cometAlpha, 1, null, 0);
        runs.add(new Run(runs.get(runs.size() - 1).line(), first, quads - first));
    }

    /** The side of a word that is sung first (or last). */
    private static float lastEdge(Line l, int i, boolean end) { return l.wx[i] + (l.rtl != end ? l.words[i].width() : 0); }
}
