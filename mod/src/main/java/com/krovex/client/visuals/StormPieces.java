package com.krovex.client.visuals;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.SplittableRandom;

/**
 * The maths of the falling weather: where every drop, flake and card is this moment, written as four corners each. Nothing here
 * talks to the game or the graphics card.
 * <p>
 * Every piece has a fixed place in a box that repeats through the world, and falls through it with the time. Only the copy of the
 * box around the camera is drawn, so a piece keeps its place in the world while you walk or turn. Three boxes of different sizes
 * lie inside each other: many pieces close by, fewer far away. A piece shows only above the highest block of its column.
 */
final class StormPieces {
    static final int RAIN = 0, SNOW = 1, LOGO = 2, PICTURE = 3;
    /** Bytes of one corner: place, picture place, colour (VertexFormats.POSITION_TEXTURE_COLOR). */
    static final int VERTEX = 24;

    /** The module's settings this frame. dir = where the wind blows to, in radians (0 = north, a quarter turn = east). */
    record Look(int kind, float amount, float speed, float size, float dir, float wind, float opacity, boolean tumble) {}

    /** The camera: place, view + projection (as in Matrix4f.get), its right, up and ahead, the size of one pixel one block away, its own speed. */
    static final class View {
        double x, y, z;
        final float[] m = new float[16];
        float rx, ry, rz, ux, uy, uz, fx, fy, fz, pixel, vx, vy, vz;
    }

    /** The light: colour of the air (rain and snow), light on cards, how thick the fog is per block, how far the storm has come 0..1. */
    static final class Air {
        float r, g, b, light, fog, storm;
    }

    /** What has fallen and blown past since the start, in blocks. Adding it up (not time x speed) keeps every piece calm while a slider moves. */
    static final class Clock {
        double fall, windX, windZ, across, turn, seconds;

        void step(Look k, double dt, View v) {
            double f = fallSpeed(k.kind) * k.speed, w = windSpeed(k.kind) * k.speed * k.wind;
            double wx = Math.sin(k.dir) * w, wz = -Math.cos(k.dir) * w;
            fall += f * dt;
            windX += wx * dt;
            windZ += wz * dt;
            across += (wx * v.rx + wz * v.rz) * dt;
            turn += k.speed * dt;
            seconds += dt;
        }
    }

    /** Blocks a second straight down at normal speed. */
    static double fallSpeed(int kind) { return kind == RAIN ? 17 : kind == SNOW ? 1.9 : 2.1; }
    /** Blocks a second sideways in full wind. */
    static double windSpeed(int kind) { return kind == RAIN ? 15 : kind == SNOW ? 6 : 4.5; }

    /** One box: half its width, its height, how much of it is below the eye, pieces at full amount. */
    private record Box(float half, float high, float low, int most) {}

    private static final Box[] RAINS = {new Box(8, 14, 6, 2400), new Box(17, 28, 13, 6400), new Box(36, 44, 20, 6400)};
    private static final Box[] SNOWS = {new Box(7, 12, 6, 2000), new Box(15, 26, 13, 6400), new Box(30, 40, 19, 6400)};
    private static final Box[] CARDS = {new Box(10, 14, 6, 170), new Box(26, 30, 14, 760)};
    private static final int SPLASHES = 700;
    /** The most quads one frame can need (every piece in view, at its fullest). */
    static final int MOST = 2400 + 6400 + 6400 + SPLASHES;
    static final int MOST_CARD_QUADS = 930 * 14;

    private static final int SEEDS = 6400;
    private static final float[] SEED = new float[SEEDS * 4];
    private static final float[] SIN = new float[4096];
    static {
        var random = new SplittableRandom(20261221);
        for (int i = 0; i < SEED.length; i++) SEED[i] = (float) random.nextDouble();
        for (int i = 0; i < SIN.length; i++) SIN[i] = (float) Math.sin(i * 2 * Math.PI / SIN.length);
    }

    private static float sin(double v) { return SIN[(int) Math.floor(v * (4096 / (2 * Math.PI))) & 4095]; }
    private static float cos(double v) { return sin(v + Math.PI / 2); }
    private static float smooth(float a, float b, float v) {
        float t = Math.clamp((v - a) / (b - a), 0f, 1f);
        return t * t * (3 - 2 * t);
    }
    /** How much is left after so much fog: exp(-v), nearly. */
    private static float clear(float v) {
        float c = Math.max(0, 1 - v / 16);
        c *= c;
        c *= c;
        c *= c;
        return c * c;
    }
    private static int hash(int i, int n) {
        int h = i * 374761393 + n * 668265263;
        h = (h ^ h >>> 13) * 1274126177;
        return h ^ h >>> 16;
    }

    private ByteBuffer buffer = ByteBuffer.allocateDirect(1 << 18).order(ByteOrder.nativeOrder());
    /** Quads written this frame. */
    int quads;

    ByteBuffer data() { return buffer.flip(); }

    private void room(int most) {
        quads = 0;
        if (buffer.capacity() < most * 4 * VERTEX) buffer = ByteBuffer.allocateDirect(most * 4 * VERTEX).order(ByteOrder.nativeOrder());
        buffer.clear();
    }

    private void put(float x, float y, float z, float u, float v, int abgr) {
        buffer.putFloat(x).putFloat(y).putFloat(z).putFloat(u).putFloat(v).putInt(abgr);
    }

    private static int colour(float r, float g, float b, float a) {
        return Math.clamp(Math.round(a * 255), 0, 255) << 24 | Math.clamp(Math.round(b * 255), 0, 255) << 16
                | Math.clamp(Math.round(g * 255), 0, 255) << 8 | Math.clamp(Math.round(r * 255), 0, 255);
    }

    // ------------------------------------------------------------------ in the world

    // the piece place() found last, relative to the eye
    private float px, py, pz, fade, far;

    // the box of this frame: its sizes the other way round and the middle of it, which lies a bit ahead of the eye
    private double high, wide, perHigh, perWide, offX, offY, offZ;
    private float half, ahead, over, beside, perHalf, perUp, perDown, close, behind;

    /**
     * Gets a box ready. It may lie anywhere: the pieces repeat through the whole world, the box only says which of them are drawn.
     * So it is moved ahead of the eye, where the pieces can be seen. {@code near} = where pieces start to fade before they hit the eye.
     */
    private void box(Box b, View v, float near, float reach) {
        high = b.high;
        wide = b.half * 2;
        perHigh = 1 / high;
        perWide = 1 / wide;
        half = b.half;
        ahead = v.fx * .45f * half;
        beside = v.fz * .45f * half;
        over = v.fy * .3f * b.high;
        offX = half - ahead - v.x;
        offZ = half - beside - v.z;
        offY = b.low - over - v.y;
        perHalf = 1 / half;
        perUp = 1 / (b.high - b.low);
        perDown = 1 / b.low;
        close = near;
        behind = reach;
    }

    /** Where piece i of the box is now. False = not in view, or too far or too close to be seen. */
    private boolean place(int i, double fast, View v, Clock t) {
        int s = (i % SEEDS) * 4;
        double down = SEED[s] * high - t.fall * fast + offY, lap = Math.floor(down * perHigh);
        py = (float) (down - lap * high - offY - v.y);
        int h = hash(i, (int) lap);                              // another column every time it starts again from the top
        double gx = (SEED[s + 1] + (h & 1023) * (1 / 1024.)) * wide + t.windX * fast + offX;
        double gz = (SEED[s + 2] + (h >>> 10 & 1023) * (1 / 1024.)) * wide + t.windZ * fast + offZ;
        float sx = (float) (gx - Math.floor(gx * perWide) * wide) - half, sz = (float) (gz - Math.floor(gz * perWide) * wide) - half;
        px = sx + ahead;
        pz = sz + beside;
        float[] m = v.m;
        float w = m[3] * px + m[7] * py + m[11] * pz + m[15];
        if (w < .05f - behind) return false;
        float limit = w * 1.03f + behind + 1;
        if (Math.abs(m[0] * px + m[4] * py + m[8] * pz + m[12]) > limit * 1.2f || Math.abs(m[1] * px + m[5] * py + m[9] * pz + m[13]) > limit * 1.6f) return false;
        far = (float) Math.sqrt(px * px + py * py + pz * pz);
        float up = py - over, edge = Math.max((float) Math.sqrt(sx * sx + sz * sz) * perHalf, up > 0 ? up * perUp : -up * perDown);
        fade = (1 - smooth(.72f, 1, edge)) * smooth(close, close * 2.2f, far);
        return fade > .004f;
    }

    /** True when something upwind keeps the weather off this spot (the dry side of a house). */
    private static boolean sheltered(StormGround g, double x, double y, double z, double slopeX, double slopeZ) {
        for (float up = 1.5f; up < 13; up *= 2.4f) if (g.top(x - slopeX * up, z - slopeZ * up) > y + up) return true;
        return false;
    }

    /** Thicker and thinner patches that travel with the wind. */
    private static float gust(double x, double z, Clock t) {
        double a = (x - t.windX) * .11, b = (z - t.windZ) * .13;
        return .78f + .22f * sin(a + 1.7 * sin(b * .7)) * sin(b + a * .4);
    }

    private static int share(int most, float amount, float storm) { return Math.round(most * Math.clamp(amount, 0f, 1f) * Math.clamp(storm * 1.25f, 0f, 1f)); }

    void rain(Look k, View v, Clock t, Air air, StormGround g) {
        room(MOST);
        double f = fallSpeed(RAIN) * k.speed, w = windSpeed(RAIN) * k.speed * k.wind, wx = Math.sin(k.dir) * w, wz = -Math.cos(k.dir) * w;
        double slopeX = wx / f, slopeZ = wz / f;
        boolean windy = Math.abs(slopeX) + Math.abs(slopeZ) > .05;
        // a drop is seen as the line it travels while the picture is taken, as the moving eye sees it
        float open = .034f;
        float lx = (float) (v.vx - wx) * open, ly = (float) (f + v.vy) * open, lz = (float) (v.vz - wz) * open;
        float len = (float) Math.sqrt(lx * lx + ly * ly + lz * lz), fit = Math.clamp(len, .28f, 1.9f) / Math.max(len, 1e-4f) * (.7f + .3f * k.size);
        lx *= fit;
        ly *= fit;
        lz *= fit;
        float thick = .0082f * k.size, solid = .78f * k.opacity * Math.min(1, air.storm * 3);
        for (Box box : RAINS) {
            int n = share(box.most, k.amount, air.storm);
            box(box, v, .9f, 1);
            for (int i = 0; i < n; i++) {
                float own = SEED[i % SEEDS * 4 + 3];
                if (!place(i, .85 + .3 * own, v, t)) continue;
                double x = v.x + px, y = v.y + py, z = v.z + pz;
                float top = g.top(x, z), hx = px, hy = py, hz = pz, cut = 0;
                if (y < top) {                                   // the front is in the ground already: only the rest of the line shows
                    if (ly <= 0 || y + ly <= top) continue;
                    cut = (float) (top - y) / ly;
                    hx += lx * cut;
                    hy += ly * cut;
                    hz += lz * cut;
                }
                if (windy && sheltered(g, x, y, z, slopeX, slopeZ)) continue;
                float s = .8f + .5f * own, half = Math.max(thick * s, far * v.pixel * .62f);
                float a = solid * fade * gust(x, z, t) * (float) Math.sqrt(thick * s / half) * clear(air.fog * far);
                if (a < .012f) continue;
                float qx = hx + lx * s * (1 - cut), qy = hy + ly * s * (1 - cut), qz = hz + lz * s * (1 - cut);
                // the line turned toward the eye
                float sx = ly * hz - lz * hy, sy = lz * hx - lx * hz, sz = lx * hy - ly * hx, q = half / Math.max(1e-5f, (float) Math.sqrt(sx * sx + sy * sy + sz * sz));
                sx *= q;
                sy *= q;
                sz *= q;
                float lamp = lamp(g.glow(x, z), (float) (y - top));
                int c = colour(air.r + lamp, air.g + lamp * .74f, air.b + lamp * .44f, a);
                put(hx - sx, hy - sy, hz - sz, 0, 1, c);
                put(hx + sx, hy + sy, hz + sz, 1, 1, c);
                put(qx + sx, qy + sy, qz + sz, 1, 0, c);
                put(qx - sx, qy - sy, qz - sz, 0, 0, c);
                quads++;
            }
        }
        splashes(k, v, t, air, g, windy, slopeX, slopeZ);
    }

    /** Light of a lamp {@code level} strong, {@code up} blocks above it. */
    private static float lamp(int level, float up) {
        float l = (level - Math.max(0, up)) / 15f;
        return l <= 0 ? 0 : l * l * .8f;
    }

    private void splashes(Look k, View v, Clock t, Air air, StormGround g, boolean windy, double slopeX, double slopeZ) {
        int n = share(SPLASHES, k.amount, air.storm);
        float wide = 26, aheadX = v.fx * 6, aheadZ = v.fz * 6, solid = .75f * k.opacity * Math.min(1, air.storm * 3);
        for (int i = 0; i < n; i++) {
            int s = i * 4;
            double at = t.seconds * (2.3 + SEED[s + 3]) + SEED[s];                    // as quick in slow rain
            int lap = (int) Math.floor(at), h = hash(i + 9000, lap);
            float step = (float) (at - lap);
            double gx = (SEED[s + 1] + (h & 4095) / 4096.) * wide - v.x - aheadX + wide / 2, gz = (SEED[s + 2] + (h >>> 12 & 4095) / 4096.) * wide - v.z - aheadZ + wide / 2;
            float x = (float) (gx - Math.floor(gx / wide) * wide) - wide / 2, z = (float) (gz - Math.floor(gz / wide) * wide) - wide / 2;
            float out = 1 - smooth(wide * .36f, wide * .5f, (float) Math.sqrt(x * x + z * z));
            x += aheadX;
            z += aheadZ;
            float flat = (float) Math.sqrt(x * x + z * z);
            // the place in the world is the same for the whole splash, unless the box moves on underneath it (it is faded out there)
            double wx = v.x + x, wz = v.z + z;
            if (out <= 0 || flat < .4f) continue;
            if (v.m[3] * x + v.m[11] * z + v.m[15] < -3) continue;
            float top = g.top(wx, wz), y = (float) (top - v.y);
            if (y > 6 || y < -24 || windy && sheltered(g, wx, top + .05, wz, slopeX, slopeZ)) continue;
            float d = (float) Math.sqrt(flat * flat + y * y);
            float a = solid * out * clear(air.fog * d);
            if (a < .02f) continue;
            float lamp = lamp(g.glow(wx, wz), 0);
            int phase = Math.min(31, (int) (step * 32));
            float size = (.075f + .05f * SEED[s + 2]) * (.6f + .4f * k.size), v0 = phase * 2;
            if (g.water(wx, wz)) {
                int c = colour(air.r + lamp, air.g + lamp * .74f, air.b + lamp * .44f, a * .8f);
                float r = size * 2.4f, u = 6;
                y += .015f;
                put(x - r, y, z - r, u, v0, c);
                put(x - r, y, z + r, u, v0 + 1, c);
                put(x + r, y, z + r, u + 1, v0 + 1, c);
                put(x + r, y, z - r, u + 1, v0, c);
                quads++;
                continue;
            }
            size = Math.max(size, d * v.pixel * 5);
            float sx = v.rx, sz = v.rz, q = size / Math.max(1e-4f, (float) Math.sqrt(sx * sx + sz * sz));
            sx *= q;
            sz *= q;
            int c = colour(air.r * 1.1f + lamp, air.g * 1.1f + lamp * .74f, air.b * 1.1f + lamp * .44f, a);
            float up = y + size * 1.5f;
            put(x - sx, y, z - sz, 8, v0, c);
            put(x + sx, y, z + sz, 9, v0, c);
            put(x + sx, up, z + sz, 9, v0 + 1, c);
            put(x - sx, up, z - sz, 8, v0 + 1, c);
            quads++;
        }
    }

    // how something that lands is lying: blocks above the ground (below 0 = so far past it), 0..1 how flat
    private float height;

    /**
     * Snow and cards come to rest where they land instead of diving into the ground. Moves the piece (px, py, pz) back along its
     * way to that spot; false = it never came here (a roof is above it) or it has been lying here long enough.
     */
    private boolean land(View v, StormGround g, double slopeX, double slopeZ, float rest, float lift) {
        double x = v.x + px, y = v.y + py, z = v.z + pz;
        float top = g.top(x, z) + lift;
        height = (float) (y - top);
        if (height >= 0) return true;
        if (height < -rest * 1.5f) return false;
        float back = -height;
        double x2 = x - slopeX * back, z2 = z - slopeZ * back;
        float top2 = g.top(x2, z2) + lift;
        height = (float) (y - top2);
        if (height >= 0 || height < -rest) return false;
        px = (float) (x2 - v.x);
        pz = (float) (z2 - v.z);
        py = (float) (top2 - v.y);
        fade *= 1 - smooth(rest * .55f, rest, -height);
        return true;
    }

    void snow(Look k, View v, Clock t, Air air, StormGround g) {
        room(MOST);
        double slope = windSpeed(SNOW) * k.wind / fallSpeed(SNOW), slopeX = Math.sin(k.dir) * slope, slopeZ = -Math.cos(k.dir) * slope;
        boolean windy = slope > .05;
        float solid = .95f * k.opacity * Math.min(1, air.storm * 3), white = .16f;
        for (int b = 0; b < SNOWS.length; b++) {
            Box box = SNOWS[b];
            box(box, v, .5f, .3f);
            int n = share(box.most, k.amount, air.storm);
            for (int i = 0; i < n; i++) {
                int s = i % SEEDS * 4;
                float own = SEED[s + 3];
                if (!place(i, .7 + .6 * own, v, t)) continue;
                if (!land(v, g, slopeX, slopeZ, .5f, .02f)) continue;
                double x = v.x + px, y = v.y + py, z = v.z + pz;
                if (windy && sheltered(g, x, y + .1, z, slopeX, slopeZ)) continue;
                // three sizes: a lot of fine snow, some flakes, a few big ones
                float kind = SEED[s] * 7 % 1, size = (kind < .5f ? .026f : kind < .88f ? .040f : .060f) * (.8f + .4f * own) * k.size;
                double when = t.turn * (1.1 + own) + i;
                if (height > 0) {
                    float sway = Math.min(1, height) * (.10f + .12f * own);
                    px += sway * sin(when);
                    pz += sway * cos(when * .83 + 2);
                }
                float half = Math.max(size, far * v.pixel * .85f);
                float a = solid * fade * gust(x, z, t) * (float) Math.sqrt(size / half) * clear(air.fog * far);
                if (a < .012f) continue;
                float lamp = lamp(g.glow(x, z), height);
                int c = colour(air.r + white * air.light + lamp, air.g + white * air.light + lamp * .74f, air.b + white * air.light + lamp * .44f, a);
                boolean fine = kind >= .9f && half > far * v.pixel * 7;             // big and close enough to see its arms
                float turn = i + (height > 0 ? (float) when * .4f : i), co = cos(turn) * half * (fine ? 1.5f : 1), si = sin(turn) * half * (fine ? 1.5f : 1);
                float ax = v.rx * co + v.ux * si, ay = v.ry * co + v.uy * si, az = v.rz * co + v.uz * si;
                float bx = v.ux * co - v.rx * si, by = v.uy * co - v.ry * si, bz = v.uz * co - v.rz * si;
                float u = fine ? 4 : 2, w = (i & 15) * 2;
                put(px - ax - bx, py - ay - by, pz - az - bz, u, w, c);
                put(px + ax - bx, py + ay - by, pz + az - bz, u + 1, w, c);
                put(px + ax + bx, py + ay + by, pz + az + bz, u + 1, w + 1, c);
                put(px - ax + bx, py - ay + by, pz - az + bz, u, w + 1, c);
                quads++;
            }
        }
    }

    // ------------------------------------------------------------------ cards: logos and pictures

    private static final int CARDS_MOST = 930;
    private final long[] order = new long[CARDS_MOST];
    private final float[] card = new float[CARDS_MOST * 10];     // place, size, alpha, turn, pitch, roll, light, lamp
    private int cards;

    void cards(Look k, View v, Clock t, Air air, StormGround g, StormPicture.Card shape) {
        room(MOST_CARD_QUADS);
        cards = 0;
        int kind = k.kind;
        double slope = windSpeed(kind) * k.wind / fallSpeed(kind), slopeX = Math.sin(k.dir) * slope, slopeZ = -Math.cos(k.dir) * slope;
        boolean windy = slope > .05;
        for (int b = 0; b < CARDS.length; b++) {
            Box box = CARDS[b];
            box(box, v, .9f + .5f * k.size, .7f * k.size);
            int n = share(box.most, k.amount, air.storm);
            for (int i = 0; i < n; i++) {
                int s = i % SEEDS * 4 + b * 1200 * 4;
                float own = SEED[s + 3], size = .46f * k.size * (.72f + .56f * SEED[s + 1]);
                double fast = .8 + .4 * own;
                if (!place(i + b * 1200, fast, v, t)) continue;
                if (!land(v, g, slopeX, slopeZ, 2.2f, size * .06f + .012f)) continue;
                double x = v.x + px, y = v.y + py, z = v.z + pz;
                if (windy && sheltered(g, x, y + size * .5, z, slopeX, slopeZ)) continue;
                float a = fade * k.opacity * Math.min(1, air.storm * 3) * clear(air.fog * far * .85f);
                if (a < .02f) continue;
                // the turn it lands with is known on the way down, so it can settle flat on the ground without a jump
                double landing = t.turn + height / (fallSpeed(kind) * fast), now = height > 0 ? t.turn : landing;
                float yaw, pitch, roll, phase = SEED[s + 2] * 6.283f;
                if (k.tumble) {
                    // most turn like a coin and rock, some go head over heels
                    double spin = (own < .5f ? -1 : 1) * (.8 + .8 * SEED[s + 1]);
                    boolean over = SEED[s + 1] > .72f;
                    yaw = (float) (phase + now * spin * (over ? .5 : 1.1));
                    roll = .45f * sin(now * .9 + phase);
                    double p = over ? phase + now * spin * 1.5 : .55 * sin(now * 1.3 + phase * 2), at = over ? phase + landing * spin * 1.5 : 0;
                    double flat = Math.round((at - Math.PI / 2) / Math.PI) * Math.PI + Math.PI / 2;
                    pitch = (float) (p + (flat - p) * (1 - smooth(0, 1.1f, height)));
                } else {
                    yaw = (float) Math.atan2(-px, -pz) + .22f * sin(now * .8 + phase);
                    roll = .10f * sin(now * 1.1 + phase);
                    pitch = (float) (-Math.PI / 2 * (1 - smooth(0, 1.1f, height)));
                }
                if (height > 0) {
                    float sway = Math.min(1, height * .6f) * .22f;
                    px += sway * sin(t.turn * 1.2 + phase * 3);
                    pz += sway * cos(t.turn * .9 + phase * 5);
                }
                add(px, py, pz, size, a, yaw, pitch, roll, air.light, lamp(g.glow(x, z), Math.max(0, height)), far);
            }
        }
        write(shape, false, v.pixel);
    }

    private void add(float x, float y, float z, float size, float a, float yaw, float pitch, float roll, float light, float lamp, float far) {
        if (cards >= CARDS_MOST) return;
        int o = cards * 10;
        card[o] = x;
        card[o + 1] = y;
        card[o + 2] = z;
        card[o + 3] = size;
        card[o + 4] = a;
        card[o + 5] = yaw;
        card[o + 6] = pitch;
        card[o + 7] = roll;
        card[o + 8] = light;
        card[o + 9] = lamp;
        order[cards] = (long) Float.floatToIntBits(Math.max(0, far)) << 32 | cards;
        cards++;
    }

    private float ax, ay, az, bx, by, bz, nx, ny, nz, cr, cg, cb;

    /** Writes the cards, the farthest first. {@code flat} = over the screen: everybody looks straight ahead. */
    private void write(StormPicture.Card shape, boolean flat, float pixel) {
        Arrays.sort(order, 0, cards);
        for (int q = cards - 1; q >= 0; q--) {
            int o = (int) order[q] * 10;
            float x = card[o], y = card[o + 1], z = card[o + 2], size = card[o + 3], a = card[o + 4];
            float s = sin(card[o + 5]), c = cos(card[o + 5]), sp = sin(card[o + 6]), cp = cos(card[o + 6]), sr = sin(card[o + 7]), co = cos(card[o + 7]);
            nx = s * cp;
            ny = -sp;
            nz = c * cp;
            float ux = s * sp, uy = cp, uz = c * sp;                                     // up and right before the roll
            ax = c * co + ux * sr;
            ay = uy * sr;
            az = -s * co + uz * sr;
            bx = ux * co - c * sr;
            by = uy * co;
            bz = uz * co + s * sr;
            // to the eye
            float ex = flat ? 0 : -x, ey = flat ? 0 : -y, ez = flat ? 1 : -z, el = 1 / Math.max(1e-4f, (float) Math.sqrt(ex * ex + ey * ey + ez * ez));
            ex *= el;
            ey *= el;
            ez *= el;
            float dist = 1 / el, facing = nx * ex + ny * ey + nz * ez;
            // seen from behind: turned around its own middle line, so a K is never the wrong way round. That happens when only the
            // thin edge can be seen, so nobody notices.
            if (facing < 0) {
                ax = -ax;
                ay = -ay;
                az = -az;
                nx = -nx;
                ny = -ny;
                nz = -nz;
            }
            float light = card[o + 8], lamp = card[o + 9], thick = size * .055f;
            boolean near = flat || size > dist * pixel * 26;
            if (shape.outline() != null) {
                if (near) edges(shape, x, y, z, size, thick, ex, ey, ez, flat, light, lamp, a);
                lit(nx, ny, nz, ex, ey, ez, light, lamp, 0xFFFFFF, .5f);
                face(x, y, z, size, near ? thick : 0, colour(cr, cg, cb, a));
                continue;
            }
            // see-through parts: a few slices behind the front give it a body
            int slices = near ? size > dist * pixel * 90 ? 7 : 4 : 1;
            for (int i = 0; i < slices; i++) {
                boolean last = i == slices - 1;
                lit(nx, ny, nz, ex, ey, ez, light, lamp, 0xFFFFFF, last ? .5f : .27f);
                face(x, y, z, size, slices == 1 ? 0 : thick * (2f * i / (slices - 1) - 1), colour(cr, cg, cb, a));
            }
        }
    }

    /** The colour of a side that looks along (x, y, z): daylight from above, a glint when the light hits it right, lamps. */
    private void lit(float x, float y, float z, float ex, float ey, float ez, float light, float lamp, int rgb, float full) {
        float d = x * .38f + y * .82f + z * .43f, shade = .70f + .34f * Math.max(0, d) - .16f * Math.max(0, -d);
        float hx = ex + .38f, hy = ey + .82f, hz = ez + .43f, h = (x * hx + y * hy + z * hz) / (float) Math.sqrt(hx * hx + hy * hy + hz * hz);
        float glint = 0;
        if (h > .9f) { glint = (h - .9f) * 10; glint = glint * glint * glint * .55f * light; }
        float k = (shade * light + glint) * full;
        cr = (k + lamp * full) * (rgb >> 16 & 255) / 255;
        cg = (k + lamp * full * .78f) * (rgb >> 8 & 255) / 255;
        cb = (k + lamp * full * .50f) * (rgb & 255) / 255;
    }

    /** The picture, {@code off} blocks in front of the middle of the card. */
    private void face(float x, float y, float z, float size, float off, int c) {
        float h = size * StormPicture.Card.SIDE / 2;
        x += nx * off;
        y += ny * off;
        z += nz * off;
        float rx = ax * h, ry = ay * h, rz = az * h, ux = bx * h, uy = by * h, uz = bz * h;
        put(x - rx - ux, y - ry - uy, z - rz - uz, 0, 1, c);
        put(x + rx - ux, y + ry - uy, z + rz - uz, 1, 1, c);
        put(x + rx + ux, y + ry + uy, z + rz + uz, 1, 0, c);
        put(x - rx + ux, y - ry + uy, z - rz + uz, 0, 0, c);
        quads++;
    }

    private final float[] edgeFar = new float[16];
    private final int[] edgeAt = new int[16];

    /** The sides of a solid card that can be seen, the farthest first. */
    private void edges(StormPicture.Card shape, float x, float y, float z, float size, float thick, float ex, float ey, float ez, boolean flat, float light, float lamp, float a) {
        float[] p = shape.outline();
        int n = p.length / 2, seen = 0;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float dx = p[j * 2] - p[i * 2], dy = p[j * 2 + 1] - p[i * 2 + 1];
            float ox = ax * dy - bx * dx, oy = ay * dy - by * dx, oz = az * dy - bz * dx;       // outward
            float mx = (p[i * 2] + p[j * 2]) / 2 * size, my = (p[i * 2 + 1] + p[j * 2 + 1]) / 2 * size;
            float wx = ax * mx + bx * my, wy = ay * mx + by * my, wz = az * mx + bz * my;
            // seen from the eye itself, not from the middle of the card
            float vx = flat ? 0 : -x - wx, vy = flat ? 0 : -y - wy, vz = flat ? 1 : -z - wz;
            if (ox * vx + oy * vy + oz * vz <= 0) continue;
            float near = wx * ex + wy * ey + wz * ez;
            int at = seen++;
            while (at > 0 && edgeFar[at - 1] > near) { edgeFar[at] = edgeFar[at - 1]; edgeAt[at] = edgeAt[at - 1]; at--; }
            edgeFar[at] = near;
            edgeAt[at] = i;
        }
        for (int k = 0; k < seen; k++) {
            int i = edgeAt[k], j = (i + 1) % n;
            float dx = p[j * 2] - p[i * 2], dy = p[j * 2 + 1] - p[i * 2 + 1], l = 1 / Math.max(1e-5f, (float) Math.sqrt(dx * dx + dy * dy));
            lit((ax * dy - bx * dx) * l, (ay * dy - by * dx) * l, (az * dy - bz * dx) * l, ex, ey, ez, light, lamp, shape.edge(), .5f);
            int c = colour(cr, cg, cb, a);
            float x0 = x + (ax * p[i * 2] + bx * p[i * 2 + 1]) * size, y0 = y + (ay * p[i * 2] + by * p[i * 2 + 1]) * size, z0 = z + (az * p[i * 2] + bz * p[i * 2 + 1]) * size;
            float x1 = x + (ax * p[j * 2] + bx * p[j * 2 + 1]) * size, y1 = y + (ay * p[j * 2] + by * p[j * 2 + 1]) * size, z1 = z + (az * p[j * 2] + bz * p[j * 2 + 1]) * size;
            float tx = nx * thick, ty = ny * thick, tz = nz * thick;
            put(x0 - tx, y0 - ty, z0 - tz, 2, 0, c);
            put(x1 - tx, y1 - ty, z1 - tz, 2, 0, c);
            put(x1 + tx, y1 + ty, z1 + tz, 2, 0, c);
            put(x0 + tx, y0 + ty, z0 + tz, 2, 0, c);
            quads++;
        }
    }

    // ------------------------------------------------------------------ flat on the screen: x -aspect..aspect, y -1..1

    private static final float[] DEEP = {.55f, .8f, 1.2f};                               // three distances: small and slow, middle, big and quick

    /** Where piece i is on the screen: into px, py. */
    private void flat(int i, float deep, float aspect, float edge, Clock t, double blocks) {
        int s = i % SEEDS * 4;
        double high = 2 + edge * 2, wide = 2 * aspect + edge * 2;
        double fast = deep * (.85 + .3 * SEED[s + 3]) * blocks;
        double down = SEED[s] * high - t.fall * fast, lap = Math.floor(down / high);
        py = (float) (down - lap * high - high / 2);
        double x = SEED[s + 1] * wide + (hash(i, (int) lap) & 4095) * wide / 4096 + t.across * fast;
        px = (float) (x - Math.floor(x / wide) * wide - wide / 2);
    }

    void overlay(Look k, View v, Clock t, Air air, float aspect, StormPicture.Card shape) {
        boolean soft = k.kind == RAIN || k.kind == SNOW;
        room(soft ? MOST : MOST_CARD_QUADS);
        cards = 0;
        double w = windSpeed(k.kind) * k.wind / fallSpeed(k.kind);
        float lean = (float) ((Math.sin(k.dir) * v.rx - Math.cos(k.dir) * v.rz) * w);        // sideways for every block down
        float solid = k.opacity * Math.min(1, air.storm * 3);
        int n = share(k.kind == RAIN ? 620 : k.kind == SNOW ? 720 : 66, k.amount, air.storm);
        for (int i = 0; i < n; i++) {
            float own = SEED[i % SEEDS * 4 + 3], deep = DEEP[i % 3];
            if (k.kind == RAIN) {
                flat(i, deep, aspect, .3f, t, .24);
                float len = .17f * deep * (.7f + .3f * k.size) * (.8f + .4f * own) * Math.clamp(k.speed, .4f, 2.2f), half = Math.max(.0022f * deep * k.size, v.pixel * .62f);
                float d = 1 / (float) Math.sqrt(1 + lean * lean), dx = -lean * d * len, dy = d * len, sx = d * half, sy = lean * d * half;
                int c = colour(air.r, air.g, air.b, solid * .5f * (.5f + .5f * deep));
                put(px - sx, py - sy, 0, 0, 1, c);
                put(px + sx, py + sy, 0, 1, 1, c);
                put(px + dx + sx, py + dy + sy, 0, 1, 0, c);
                put(px + dx - sx, py + dy - sy, 0, 0, 0, c);
                quads++;
            } else if (k.kind == SNOW) {
                flat(i, deep, aspect, .1f, t, .22);
                double when = t.turn * (1 + own) + i;
                float half = Math.max((.006f + .007f * own) * deep * k.size, v.pixel), x = px + .025f * deep * sin(when), turn = (float) when * .4f;
                boolean fine = half > v.pixel * 9 && i % 5 == 0;
                if (fine) half *= 1.5f;
                float co = cos(turn) * half, si = sin(turn) * half, u = fine ? 4 : 2, u2 = (i & 15) * 2;
                int c = colour(air.r + .16f * air.light, air.g + .16f * air.light, air.b + .16f * air.light, solid * (.45f + .4f * deep));
                put(x - co + si, py - si - co, 0, u, u2, c);
                put(x + co + si, py + si - co, 0, u + 1, u2, c);
                put(x + co - si, py + si + co, 0, u + 1, u2 + 1, c);
                put(x - co - si, py - si + co, 0, u, u2 + 1, c);
                quads++;
            } else {
                float size = .15f * deep * k.size * (.8f + .4f * own), phase = SEED[i % SEEDS * 4 + 2] * 6.283f;
                flat(i, deep, aspect, size, t, .16);
                double spin = (own < .5f ? -1 : 1) * (.7 + .7 * own);
                float yaw = k.tumble ? (float) (phase + t.turn * spin * .9) : .25f * sin(t.turn * .8 + phase);
                float pitch = !k.tumble ? 0 : own > .75f ? (float) (phase * 2 + t.turn * spin * 1.4) : .55f * sin(t.turn * 1.3 + phase * 2), roll = (k.tumble ? .5f : .12f) * sin(t.turn * .9 + phase);
                add(px, py, 0, size, solid * (.6f + .33f * deep), yaw, pitch, roll, air.light, 0, 2 - deep);
            }
        }
        if (!soft && shape != null) write(shape, true, v.pixel);
    }
}
