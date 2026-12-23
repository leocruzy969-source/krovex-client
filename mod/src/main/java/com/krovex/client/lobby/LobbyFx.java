package com.krovex.client.lobby;

import com.krovex.client.features.Features;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Short effects in the lobby: sparks, notes, hearts, thrown snow, fireworks, numbers over the dummy, and soft lights on
 * things under the mouse. The things and people ask for them, the renderer draws them with the air. Render thread, scene blocks.
 * Everything lives in fixed arrays: when they are full the oldest pieces make room.
 */
public final class LobbyFx {
    /** Most quads {@link #write} may add. */
    public static final int MOST = 600;
    private static final int PIECES = 460, LIGHTS = 32, FLYING = 10, WORDS = 8;
    /** Seconds a word stays. */
    private static final float WORD = 1.05f;

    public enum Kind { SPARKS, NOTES, HEARTS, SNOW, PETALS, LEAVES, DUST, FIREWORK }

    /** Words in the scene, drawn by the pages as text: a point in scene blocks and 0..1 visibility. */
    public record Label(String text, float x, float y, float z, int argb, float alpha) {}

    /** How a single piece moves: {@code drag} = how fast the air stops it, {@code fall} = blocks per second faster every second. */
    private enum Look {
        EMBER(1.5f, -1.1f), NOTE(1.1f, -.25f), HEART(2.2f, -.9f), FLAKE(1.1f, 9), PETAL(2.6f, 2.6f), PUFF(3.2f, -.12f), STAR(1.9f, 2.2f), TAIL(2.5f, 1.8f), GLOW(0, 0);

        final float drag, fall;
        Look(float drag, float fall) { this.drag = drag; this.fall = fall; }
    }

    private final Random dice = new Random();
    private boolean calm;

    // pieces: a ring, the next one takes the place of the oldest; life 0 = empty
    private final Look[] look = new Look[PIECES];
    private final float[] x = new float[PIECES], y = new float[PIECES], z = new float[PIECES], vx = new float[PIECES], vy = new float[PIECES], vz = new float[PIECES];
    private final float[] age = new float[PIECES], life = new float[PIECES], size = new float[PIECES], turn = new float[PIECES];
    private final float[] red = new float[PIECES], green = new float[PIECES], blue = new float[PIECES];
    private int next, alive;

    // what is thrown: from, to, how high the arc goes; kind null = empty
    private final Kind[] thrown = new Kind[FLYING];
    private final float[][] from = new float[FLYING][3], to = new float[FLYING][3];
    private final float[] gone = new float[FLYING], takes = new float[FLYING], arc = new float[FLYING], owed = new float[FLYING];
    private final int[] tint = new int[FLYING];
    private final Runnable[] landing = new Runnable[FLYING];
    private int nextThrow;

    private final String[] said = new String[WORDS];
    private final float[][] saidAt = new float[WORDS][3];
    private final float[] saidFor = new float[WORDS];
    private final int[] saidIn = new int[WORDS];
    private int nextWord;
    private final List<Label> labels = new ArrayList<>();

    private final float[] lx = new float[LIGHTS], ly = new float[LIGHTS], lz = new float[LIGHTS], lr = new float[LIGHTS], la = new float[LIGHTS];
    private final int[] lc = new int[LIGHTS];
    private int lit;

    /** Moves everything on; called once per frame before the things and people. {@code reduced} = no flying parts. */
    public void step(float dt, boolean reduced) {
        lit = 0;
        calm = reduced;
        for (int i = 0; i < FLYING; i++) if (thrown[i] != null) fly(i, dt);
        if (alive > 0) {
            alive = 0;
            for (int i = 0; i < PIECES; i++) if (life[i] > 0) move(i, dt);
        }
        labels.clear();
        for (int i = 0; i < WORDS; i++) {
            if (said[i] == null) continue;
            float p = (saidFor[i] += dt) / WORD;
            if (p >= 1) { said[i] = null; continue; }
            float up = calm ? .3f : .75f * (1 - (1 - p) * (1 - p) * (1 - p));
            labels.add(new Label(said[i], saidAt[i][0], saidAt[i][1] + up, saidAt[i][2], saidIn[i], Math.min(1, p * 12) * Math.min(1, (1 - p) * 2.6f)));
        }
    }

    private void move(int i, float dt) {
        if ((age[i] += dt) >= life[i]) { life[i] = 0; return; }
        alive++;
        Look k = look[i];
        float keep = (float) Math.exp(-k.drag * dt);
        vx[i] *= keep;
        vy[i] = (vy[i] - k.fall * dt) * keep;
        vz[i] *= keep;
        float a = age[i], t = turn[i];
        float sideX = 0, sideZ = 0;
        switch (k) {
            case EMBER -> { sideX = .35f * (float) Math.sin(a * 5 + t); sideZ = .35f * (float) Math.cos(a * 4.1f + t * 2); }
            case NOTE, HEART -> sideX = .22f * (float) Math.cos(a * 4 + t);
            case PETAL -> { sideX = .8f * (float) Math.sin(a * 3.4f + t); sideZ = .6f * (float) Math.cos(a * 2.7f + t * 3); }
            default -> { }
        }
        x[i] += (vx[i] + sideX) * dt;
        y[i] += vy[i] * dt;
        z[i] += (vz[i] + sideZ) * dt;
    }

    // ------------------------------------------------------------------ asking for effects

    /**
     * A burst at a point; {@code amount} 1 = usual, small amounts often = a steady stream. {@code rgb} is used by NOTES, DUST and
     * FIREWORK. With reduced animations one still, soft piece appears and fades instead.
     */
    public void burst(Kind kind, float x, float y, float z, int rgb, float amount) {
        amount = Math.clamp(amount, 0, 3);
        if (amount <= 0) return;
        float r = (rgb >> 16 & 255) / 255f, g = (rgb >> 8 & 255) / 255f, b = (rgb & 255) / 255f;
        if (calm) { still(kind, x, y, z, r, g, b, amount); return; }
        switch (kind) {
            case SPARKS -> {
                for (int n = some(30 * amount); n > 0; n--) {
                    double a = dice.nextFloat() * Math.PI * 2;
                    float out = .3f + 1.3f * dice.nextFloat();
                    add(Look.EMBER, x + .12f * mid(), y, z + .12f * mid(), (float) Math.cos(a) * out, 1.4f + 2.6f * dice.nextFloat(), (float) Math.sin(a) * out, .7f + 1.1f * dice.nextFloat(), .018f + .014f * dice.nextFloat(), 1, .62f, .20f);
                }
                if (amount > .4f) add(Look.GLOW, x, y + .1f, z, 0, 0, 0, .7f, .9f, .9f, .45f, .16f);
            }
            case NOTES -> {
                for (int n = few(2.6f * amount, amount); n > 0; n--) {
                    float light = .82f + .30f * dice.nextFloat();
                    add(Look.NOTE, x + .55f * mid(), y + .15f * mid(), z + .35f * mid(), .5f * mid(), 1 + .5f * dice.nextFloat(), .3f * mid(), 1.3f + .5f * dice.nextFloat(), .125f + .03f * dice.nextFloat(), r * light, g * light, b * light);
                }
            }
            case HEARTS -> {
                for (int n = few(4.4f * amount, amount); n > 0; n--)
                    add(Look.HEART, x + .55f * mid(), y + .25f * mid(), z + .45f * mid(), .9f * mid(), 1.1f + .9f * dice.nextFloat(), .6f * mid(), 1 + .5f * dice.nextFloat(), .085f + .045f * dice.nextFloat(), .96f, .24f + .10f * dice.nextFloat(), .36f);
            }
            case SNOW -> {
                for (int n = some(28 * amount); n > 0; n--) spray(Look.FLAKE, x, y, z, 2.6f, 1.4f, .55f + .35f * dice.nextFloat(), .022f + .026f * dice.nextFloat(), .95f, .97f, 1);
                puffs(some(4 * amount), x, y, z, .66f, .70f, .78f);
            }
            case PETALS -> {
                for (int n = some(26 * amount); n > 0; n--) {
                    float tone = .80f + .20f * dice.nextFloat();
                    spray(Look.PETAL, x, y, z, 2.8f, 1.9f, 1.3f + .9f * dice.nextFloat(), .040f + .026f * dice.nextFloat(), tone, .56f * tone, .72f * tone);
                }
            }
            case LEAVES -> {
                for (int n = some(24 * amount); n > 0; n--) {
                    float tone = .75f + .25f * dice.nextFloat(), dry = dice.nextFloat() < .35f ? 1 : 0;
                    spray(Look.PETAL, x, y, z, 2.6f, 1.9f, 1.2f + .9f * dice.nextFloat(), .044f + .030f * dice.nextFloat(), (.44f + .40f * dry) * tone, (.68f - .16f * dry) * tone, .24f * tone);
                }
            }
            case DUST -> puffs(some(9 * amount), x, y, z, r, g, b);
            case FIREWORK -> firework(x, y, z, r, g, b, amount);
        }
    }

    /** Two shells in the colour (never too dark to see) around a bright middle. */
    private void firework(float x, float y, float z, float r, float g, float b, float amount) {
        float top = Math.max(r, Math.max(g, b)), up = top < .04f ? 0 : 1 / top;
        if (up == 0) r = g = b = 1; else { r *= up; g *= up; b *= up; }
        float reach = 6.8f * (float) Math.sqrt(amount);
        for (int i = 0, n = Math.min(200, some(96 * amount)); i < n; i++) {
            // evenly over a ball, the golden angle apart
            float h = 1 - 2 * (i + .5f) / n, flat = (float) Math.sqrt(1 - h * h);
            double a = i * 2.399963 + .25 * mid();
            boolean inner = i % 4 == 0;
            float v = reach * (inner ? .5f : .94f + .10f * dice.nextFloat()), white = inner ? .65f : .14f * dice.nextFloat();
            add(Look.STAR, x, y, z, (float) Math.cos(a) * flat * v, h * v, (float) Math.sin(a) * flat * v, 1.3f + .8f * dice.nextFloat(), inner ? .034f : .044f, r + (1 - r) * white, g + (1 - g) * white, b + (1 - b) * white);
        }
        if (!Features.noFlashing()) add(Look.GLOW, x, y, z, 0, 0, 0, .45f, 2.6f, .4f + .4f * r, .4f + .4f * g, .4f + .4f * b);
    }

    private void still(Kind kind, float x, float y, float z, float r, float g, float b, float amount) {
        // a steady stream of small amounts would pile up here
        if (some(amount) == 0) return;
        switch (kind) {
            case SPARKS -> add(Look.GLOW, x, y + .1f, z, 0, 0, 0, 1.1f, .7f, .8f, .40f, .14f);
            case NOTES -> add(Look.NOTE, x, y + .5f, z, 0, 0, 0, 1.4f, .14f, r, g, b);
            case HEARTS -> add(Look.HEART, x, y + .4f, z, 0, 0, 0, 1.4f, .12f, .96f, .28f, .36f);
            case SNOW -> add(Look.PUFF, x, y + .1f, z, 0, 0, 0, .9f, .34f, .85f, .88f, .95f);
            case PETALS -> add(Look.PUFF, x, y + .1f, z, 0, 0, 0, .9f, .34f, .95f, .55f, .70f);
            case LEAVES -> add(Look.PUFF, x, y + .1f, z, 0, 0, 0, .9f, .34f, .46f, .66f, .24f);
            case DUST -> add(Look.PUFF, x, y + .05f, z, 0, 0, 0, .8f, .28f, r, g, b);
            case FIREWORK -> add(Look.GLOW, x, y, z, 0, 0, 0, 1.8f, 1.5f, .15f + .6f * r, .15f + .6f * g, .15f + .6f * b);
        }
    }

    /**
     * Throws a ball (SNOW), a handful (PETALS, LEAVES) in an arc or a rocket (FIREWORK); it bursts there and {@code landed} runs
     * then (may be null), from {@link #step}. When the place changes before that it never runs. Reduced animations: it is
     * there with the next frame.
     */
    public void toss(Kind kind, float x, float y, float z, float toX, float toY, float toZ, int rgb, Runnable landed) {
        int i = nextThrow;
        nextThrow = (i + 1) % FLYING;
        Kind early = thrown[i];
        Runnable last = landing[i];
        float ex = to[i][0], ey = to[i][1], ez = to[i][2];
        int was = tint[i];
        float dx = toX - x, dy = toY - y, dz = toZ - z, far = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        boolean rocket = kind == Kind.FIREWORK;
        thrown[i] = kind;
        set(from[i], x, y, z);
        set(to[i], toX, toY, toZ);
        gone[i] = owed[i] = 0;
        takes[i] = rocket ? Math.clamp(far / 8, .6f, 1.5f) : Math.clamp(.22f + far / 13, .35f, 1.2f);
        arc[i] = rocket ? 0 : Math.min(2.2f, .25f + far * .13f);
        tint[i] = rgb;
        landing[i] = landed;
        // more in the air than there is room for: the oldest comes down now, nobody waits for it in vain
        if (early != null) land(early, ex, ey, ez, was, last);
    }

    private void land(Kind kind, float x, float y, float z, int rgb, Runnable then) {
        burst(kind, x, y, z, rgb, 1);
        if (then != null) then.run();
    }

    private void fly(int i, float dt) {
        float t = (gone[i] += dt) / takes[i];
        if (t >= 1 || calm) {
            Kind kind = thrown[i];
            Runnable then = landing[i];
            thrown[i] = null;
            landing[i] = null;
            land(kind, to[i][0], to[i][1], to[i][2], tint[i], then);
            return;
        }
        // a rocket leaves sparks behind, a snowball some flakes
        owed[i] += dt * (thrown[i] == Kind.FIREWORK ? 95 : thrown[i] == Kind.SNOW ? 24 : 0);
        float px = spot(i, 0, t), py = spot(i, 1, t), pz = spot(i, 2, t);
        for (; owed[i] >= 1; owed[i]--) {
            if (thrown[i] == Kind.FIREWORK) add(Look.TAIL, px + .05f * mid(), py - .1f - .25f * dice.nextFloat(), pz + .05f * mid(), .7f * mid(), -.8f - 1.4f * dice.nextFloat(), .7f * mid(), .35f + .35f * dice.nextFloat(), .020f + .012f * dice.nextFloat(), 1, .72f, .34f);
            else add(Look.FLAKE, px, py, pz, .5f * mid(), .3f * mid(), .5f * mid(), .3f + .2f * dice.nextFloat(), .018f + .012f * dice.nextFloat(), .95f, .97f, 1);
        }
    }

    /** Where thrown thing {@code i} is on axis {@code c} after part {@code t} of its way. */
    private float spot(int i, int c, float t) {
        float a = from[i][c], b = to[i][c];
        if (thrown[i] == Kind.FIREWORK) {
            // fast at first, slower at the top, never quite straight
            float on = t * (1.5f - .5f * t);
            return a + (b - a) * on + (c == 1 ? 0 : .07f * (float) Math.sin(t * 17 + c * 2) * (1 - t));
        }
        return a + (b - a) * t + (c == 1 ? 4 * arc[i] * t * (1 - t) : 0);
    }

    /** A word that rises and fades (a hit number). */
    public void word(String text, float x, float y, float z, int argb) {
        int i = nextWord;
        nextWord = (i + 1) % WORDS;
        said[i] = text;
        // quick hits stand beside each other, not on top of each other
        set(saidAt[i], x + .16f * (i % 3 - 1), y, z);
        saidFor[i] = 0;
        saidIn[i] = argb;
    }

    /** This frame only: a soft round light of radius {@code r} blocks. */
    public void light(float x, float y, float z, float r, int rgb, float alpha) {
        if (lit == LIGHTS) return;
        lx[lit] = x;
        ly[lit] = y;
        lz[lit] = z;
        lr[lit] = r;
        lc[lit] = rgb;
        la[lit++] = alpha;
    }

    public List<Label> labels() { return labels; }

    /** Everything is gone at once; what was still in the air never lands. */
    public void clear() {
        lit = alive = 0;
        java.util.Arrays.fill(life, 0);
        java.util.Arrays.fill(thrown, null);
        java.util.Arrays.fill(landing, null);
        java.util.Arrays.fill(said, null);
        labels.clear();
    }

    // ------------------------------------------------------------------ pieces

    private void add(Look k, float px, float py, float pz, float sx, float sy, float sz, float seconds, float big, float r, float g, float b) {
        int i = next;
        next = (i + 1) % PIECES;
        if (life[i] <= 0) alive++;
        look[i] = k;
        x[i] = px;
        y[i] = py;
        z[i] = pz;
        vx[i] = sx;
        vy[i] = sy;
        vz[i] = sz;
        age[i] = 0;
        life[i] = seconds;
        size[i] = big;
        turn[i] = dice.nextFloat() * 6.2832f;
        red[i] = Math.min(1, r);
        green[i] = Math.min(1, g);
        blue[i] = Math.min(1, b);
    }

    /** One piece that flies out to the side and up. */
    private void spray(Look k, float px, float py, float pz, float out, float up, float seconds, float big, float r, float g, float b) {
        double a = dice.nextFloat() * Math.PI * 2;
        float v = out * (float) Math.sqrt(dice.nextFloat());
        add(k, px + .1f * mid(), py + .1f * mid(), pz + .1f * mid(), (float) Math.cos(a) * v, up * (.35f + 1.1f * dice.nextFloat()), (float) Math.sin(a) * v, seconds, big, r, g, b);
    }

    private void puffs(int n, float px, float py, float pz, float r, float g, float b) {
        for (; n > 0; n--) {
            double a = dice.nextFloat() * Math.PI * 2;
            float v = .5f + 1.1f * dice.nextFloat();
            add(Look.PUFF, px, py + .06f, pz, (float) Math.cos(a) * v, .25f + .45f * dice.nextFloat(), (float) Math.sin(a) * v, .5f + .4f * dice.nextFloat(), .16f + .10f * dice.nextFloat(), r, g, b);
        }
    }

    /** -1..1 */
    private float mid() { return dice.nextFloat() * 2 - 1; }

    /** A whole number that is {@code n} on average. */
    private int some(float n) { return (int) (n + dice.nextFloat()); }

    /** The same for the few big pictures: a real burst always shows at least one. */
    private int few(float n, float amount) { return Math.max(amount >= .3f ? 1 : 0, some(n)); }

    private static void set(float[] a, float x, float y, float z) {
        a[0] = x;
        a[1] = y;
        a[2] = z;
    }

    // ------------------------------------------------------------------ drawing

    /** Adds quads for the lobby_air shader (see {@link LobbyAir#vertex}); {@code light} = the light of the sky. Returns how many. */
    int write(ByteBuffer out, LobbyCam cam, float[] light) {
        LobbyAir.Pen pen = LobbyAir.pen(out, cam, MOST);
        for (int i = 0; i < lit; i++) {
            // in front of the thing it lies on, so it lights the thing and not the wall behind
            float dx = cam.ex() - lx[i], dy = cam.ey() - ly[i], dz = cam.ez() - lz[i], away = (float) Math.sqrt(dx * dx + dy * dy + dz * dz) + 1e-3f, on = Math.min(lr[i] * .8f, away * .4f) / away;
            pen.spot(lx[i] + dx * on, ly[i] + dy * on, lz[i] + dz * on, lr[i], (lc[i] >> 16 & 255) / 255f, (lc[i] >> 8 & 255) / 255f, (lc[i] & 255) / 255f, la[i], true);
        }
        for (int i = 0; i < FLYING; i++) if (thrown[i] != null) flying(pen, i, light);
        if (alive == 0) return pen.count;
        for (int i = 0; i < PIECES; i++) if (life[i] > 0) piece(pen, i, light);
        // the glow around hot pieces comes last: it is the first to go when there is too much
        for (int i = 0; i < PIECES; i++) {
            if (life[i] <= 0) continue;
            float left = 1 - age[i] / life[i];
            switch (look[i]) {
                case EMBER, TAIL -> pen.spot(x[i], y[i], z[i], .11f, 1, .42f, .12f, .34f * left, true);
                case STAR -> pen.spot(x[i], y[i], z[i], .24f, red[i], green[i], blue[i], .32f * left * Math.min(1, age[i] * 5), true);
                case NOTE -> pen.spot(x[i], y[i], z[i], .30f, red[i], green[i], blue[i], .16f * left, true);
                default -> { }
            }
        }
        return pen.count;
    }

    private void piece(LobbyAir.Pen pen, int i, float[] light) {
        float p = age[i] / life[i], left = 1 - p, s = size[i], r = red[i], g = green[i], b = blue[i];
        switch (look[i]) {
            case EMBER, TAIL -> {
                // white hot, then orange, then dark red
                float glow = Math.min(1, left * 2.2f) * (.82f + .18f * (float) Math.sin(age[i] * 23 + turn[i]));
                pen.streak(x[i], y[i], z[i], vx[i], vy[i], vz[i], s * (.5f + .5f * left), .018f, r, g * (.30f + .70f * left) + .16f * left * left, b * left * left + .22f * left * left * left, glow);
            }
            case STAR -> {
                float twinkle = p < .55f ? 1 : .55f + .45f * (float) Math.sin(age[i] * 31 + turn[i]);
                pen.streak(x[i], y[i], z[i], vx[i], vy[i], vz[i], s * (.45f + .55f * left), .030f, r, g, b, Math.min(1, left * 1.7f) * twinkle);
            }
            case NOTE, HEART -> {
                // comes out a little too big, then settles
                float in = Math.min(1, age[i] * 6), big = calm ? 1 : in * (1 + .35f * (float) Math.sin(in * Math.PI));
                pen.shape(look[i] == Look.HEART ? LobbyAir.HEART : LobbyAir.NOTE, x[i], y[i], z[i], s * big, .16f * (float) Math.sin(age[i] * 3 + turn[i]), r, g, b, Math.min(in, Math.min(1, left * 3)));
            }
            case FLAKE -> {
                float w = LobbyAir.warmth(x[i], y[i], z[i]);
                pen.square(x[i], y[i], z[i], s, s, turn[i] + age[i] * 4, LobbyAir.lit(light, 0, r, w), LobbyAir.lit(light, 1, g, w), LobbyAir.lit(light, 2, b, w), Math.min(1, left * 4));
            }
            case PETAL -> {
                float w = LobbyAir.warmth(x[i], y[i], z[i]), flat = .30f + .70f * Math.abs((float) Math.sin(age[i] * 5 + turn[i]));
                pen.square(x[i], y[i], z[i], s, s * flat, turn[i] + age[i] * 1.6f, LobbyAir.lit(light, 0, r, w), LobbyAir.lit(light, 1, g, w), LobbyAir.lit(light, 2, b, w), Math.min(1, left * 3.5f));
            }
            case PUFF -> {
                float w = LobbyAir.warmth(x[i], y[i], z[i]);
                pen.spot(x[i], y[i], z[i], s * (.7f + 1.3f * (1 - left * left)), LobbyAir.lit(light, 0, r, w), LobbyAir.lit(light, 1, g, w), LobbyAir.lit(light, 2, b, w), .42f * Math.min(1, p * 10) * left, false);
            }
            case GLOW -> pen.spot(x[i], y[i], z[i], s * (.75f + .35f * p), r, g, b, .55f * Math.min(1, p * 7) * left * left, true);
        }
    }

    private void flying(LobbyAir.Pen pen, int i, float[] light) {
        float t = gone[i] / takes[i], px = spot(i, 0, t), py = spot(i, 1, t), pz = spot(i, 2, t), w = LobbyAir.warmth(px, py, pz);
        switch (thrown[i]) {
            case FIREWORK -> {
                pen.square(px, py, pz, .035f, .085f, 0, 1, .93f, .80f, 1);
                pen.spot(px, py - .1f, pz, .32f, 1, .60f, .24f, .55f, true);
            }
            case PETALS, LEAVES -> {
                boolean pink = thrown[i] == Kind.PETALS;
                for (int k = 0; k < 11; k++) {
                    // a handful that slowly comes apart
                    float open = .07f + .30f * t, a = k * 2.4f + t * 5, h = LobbyAir.r(k, 41) * 2 - 1, tone = .78f + .22f * LobbyAir.r(k, 42);
                    float r = pink ? tone : (k % 3 == 0 ? .84f : .44f) * tone, g = (pink ? .56f : k % 3 == 0 ? .52f : .68f) * tone, b = (pink ? .72f : .24f) * tone;
                    pen.square(px + open * (float) Math.cos(a), py + open * h, pz + open * (float) Math.sin(a), .040f, .040f * (.35f + .65f * Math.abs((float) Math.sin(t * 9 + k))), a,
                            LobbyAir.lit(light, 0, r, w), LobbyAir.lit(light, 1, g, w), LobbyAir.lit(light, 2, b, w), 1);
                }
            }
            default -> pen.shape(LobbyAir.BALL, px, py, pz, .115f, 0, LobbyAir.lit(light, 0, .95f, w), LobbyAir.lit(light, 1, .97f, w), LobbyAir.lit(light, 2, 1, w), 1);
        }
    }
}
