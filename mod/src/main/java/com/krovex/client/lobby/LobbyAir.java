package com.krovex.client.lobby;

import java.nio.ByteBuffer;
import org.joml.Vector3f;

/**
 * What drifts through the lobby: embers over the fires, cherry petals, leaves, snow, ash, fireflies or dust, and the soft glow
 * around lamps. Every spot follows from the time alone (nothing is stored), so it costs nothing while the title is not shown.
 * Plain maths without the game; drawn by shaders/core/lobby_air (see there what u and v mean). {@link LobbyFx} draws with the same pen.
 */
final class LobbyAir {
    private LobbyAir() {}

    /** Most quads {@link #write} makes. */
    static final int MOST = 700;
    /** The pictures of the shader. */
    static final int SPOT = 0, SQUARE = 1, HEART = 2, NOTE = 3, BALL = 4;
    /** Light of a fire, as {@link LobbyLook#world} gives it to the blocks. */
    private static final float[] FIRE = {2.6f, 1.22f, .44f};

    private static final Pen PEN = new Pen();
    private static LobbyScene here;
    private static float cx, cy, cz;                        // the middle of the drifting things

    /** Writes the quads for this moment ({@code still} = only the glow, nothing moves); returns how many. */
    static int write(ByteBuffer to, LobbyScene scene, LobbyCam cam, double t, float[] light, boolean still) {
        Pen pen = pen(to, cam, MOST);
        pen.near = 0;
        here = scene;
        glow(scene, t);
        if (still) return pen.count;
        embers(scene, t);
        // They fill a box around what the camera looks at. Each one has its own place in the world: when the camera goes along with
        // you they stay where they are, and only those that leave the box on one side come back on the other.
        cx = cam.tx() + pen.aheadX * 1.5f;
        cy = scene.you.y();
        cz = cam.tz() + pen.aheadZ * 1.5f;
        switch (scene.air) {
            case "embers" -> motes(t, 40, 1, .62f, .30f, .10f);
            case "petals" -> falling(t, light, 230, false);
            case "leaves" -> falling(t, light, 110, true);
            case "snow" -> flakes(t, light, 520, 1, .95f, .96f, 1);
            case "ash" -> { flakes(t, light, 240, .55f, .42f, .38f, .38f); motes(t, 60, 1, .48f, .18f, .16f); }
            case "fireflies" -> fireflies(t);
            default -> motes(t, 150, shine(light, 0), shine(light, 1), shine(light, 2), .20f);
        }
        return pen.count;
    }

    private static float shine(float[] light, int c) { return (float) Math.pow(Math.min(1, .25f + light[c] * .5f + light[3 + c] * .35f), 1 / 2.2); }

    private static void glow(LobbyScene scene, double t) {
        int n = 0;
        for (int i = 0; i < scene.fires.size() && n < 60; i++) {
            LobbyScene.Fire f = scene.fires.get(i);
            float on = Math.min(1.8f, scene.fireLevel[i]);
            n++;
            if (on <= .01f) continue;                       // switched off
            float beat = LobbyLook.flicker(t + n * 13.7) * on, s = (float) Math.sqrt(Math.max(.05f, f.strength()));
            PEN.spot(f.x(), f.y(), f.z(), 1.55f * s, 1, .50f, .18f, .26f * beat, true);
            PEN.spot(f.x(), f.y(), f.z(), .55f * s, 1, .68f, .34f, .30f * beat, true);
        }
    }

    /** Over real fires, whatever else is in the air; a stirred fire throws up more. */
    private static void embers(LobbyScene scene, double t) {
        int fires = 0;
        for (int k = 0; k < scene.fires.size() && fires < 4; k++) {
            LobbyScene.Fire f = scene.fires.get(k);
            if (f.strength() < .8f) continue;
            fires++;
            float many = 34 * Math.min(1.7f, scene.fireLevel[k]);
            for (int i = 0; i < many; i++) {
                int id = fires * 100 + i;
                double life = 2.4 + 2.6 * r(id, 1), age = (t / life + r(id, 2)) % 1, round = Math.floor(t / life + r(id, 2));
                int now = id * 31 + (int) (round % 9973);
                double a = r(now, 3) * Math.PI * 2, out = .10 + .28 * r(now, 4) + age * (.25 + .7 * r(now, 5));
                float x = (float) (f.x() + Math.cos(a) * out + .16 * Math.sin(t * 1.7 + id) * age), z = (float) (f.z() + Math.sin(a) * out + .16 * Math.cos(t * 1.3 + id * 2) * age);
                float y = (float) (f.y() - .1 + age * (1.8 + 2.4 * r(now, 6)) * (1 - .25 * age));
                float dim = (float) (Math.min(1, age * 9) * Math.pow(1 - age, 1.3) * (.75 + .25 * Math.sin(t * 17 + id))) * Math.min(1, many - i), s = .020f + .020f * r(now, 7);
                PEN.quad(x, y, z, s, s, 1, 0, SQUARE, 1, .62f - .30f * (float) age, .22f - .16f * (float) age, dim, true);
                PEN.spot(x, y, z, .10f, 1, .42f, .12f, .35f * dim, true);
            }
        }
    }

    /** Petals, or green and dry leaves: they swing down and turn. */
    private static void falling(double t, float[] light, int n, boolean leaves) {
        for (int i = 0; i < n; i++) {
            double fall = 5.5 + 4 * r(i, 1), age = (t / fall / 1.6 + r(i, 2)) % 1;
            float x = box(r(i, 3), t * .43, 24, cx), z = box(r(i, 4), t * .24, 24, cz), edge = edge(x - cx, 24) * edge(z - cz, 24);
            float dim = (float) Math.min(1, Math.min(age * 6, (1 - age) * 14)) * edge, flat = (float) (.35 + .65 * Math.abs(Math.sin(t * (1.2 + r(i, 5)) + i)));
            x += (float) (.35 * Math.sin(t * .9 + i) + .15 * Math.sin(t * 2.1 + i * 3));
            float tone = .82f + .18f * r(i, 6), s = .046f + .026f * r(i, 7), r = .95f, g = .52f, b = .68f;
            if (leaves) {
                boolean dry = r(i, 9) < .4f;
                r = dry ? .86f : .42f;
                g = dry ? .54f : .66f;
                b = dry ? .22f : .26f;
                s *= 1.15f;
            }
            PEN.square(x, cy + (float) (9 * (1 - age)), z, s, s * flat, (float) (t * (.6 + r(i, 8)) + i), lit(light, 0, r * tone, 0), lit(light, 1, g * tone, 0), lit(light, 2, b * tone, 0), dim);
        }
    }

    /** Snow, or ash that falls {@code speed} times as fast. */
    private static void flakes(double t, float[] light, int n, float speed, float r, float g, float b) {
        for (int i = 0; i < n; i++) {
            double age = (t * speed / (7 + 5 * r(i, 1)) + r(i, 2)) % 1;
            float x = box(r(i, 3), t * .34, 28, cx), z = box(r(i, 4), 0, 28, cz), s = .022f + .022f * r(i, 5);
            float dim = (float) Math.min(1, Math.min(age * 6, (1 - age) * 14)) * .9f * edge(x - cx, 28) * edge(z - cz, 28);
            PEN.square(x + (float) (.25 * Math.sin(t * .8 + i)), cy + (float) (10 * (1 - age)), z + (float) (.2 * Math.cos(t * .7 + i * 2)), s, s, 0, lit(light, 0, r, 0), lit(light, 1, g, 0), lit(light, 2, b, 0), dim);
        }
    }

    private static void fireflies(double t) {
        for (int i = 0; i < 90; i++) {
            double a = t * (.10 + .12 * r(i, 1)) + r(i, 2) * 40;
            float x = box(r(i, 3), 0, 22, cx), z = box(r(i, 4), 0, 22, cz), y = cy + .4f + 3.6f * r(i, 5) + (float) (.4 * Math.sin(a * 3.1 + i * 1.7));
            float dim = (float) Math.pow(Math.max(0, Math.sin(t * (.7 + .8 * r(i, 6)) + i * 2.4)), 1.5) * edge(x - cx, 22) * edge(z - cz, 22);
            x += (float) (1.1 * Math.sin(a * 2.3) + .5 * Math.sin(a * 5.1 + i));
            z += (float) (1.1 * Math.cos(a * 1.9 + i) + .4 * Math.sin(a * 4.3));
            PEN.quad(x, y, z, .022f, .022f, 1, 0, SQUARE, .95f, 1, .55f, dim, true);
            PEN.spot(x, y, z, .16f, .70f, .95f, .25f, .42f * dim, true);
        }
    }

    /** Faint floating dust. */
    private static void motes(double t, int n, float r, float g, float b, float a) {
        for (int i = 0; i < n; i++) {
            float x = box(r(i, 13), t * .08, 20, cx), z = box(r(i, 14), 0, 20, cz), y = cy + .2f + 4.5f * r(i, 15) + (float) (.35 * Math.sin(t * .31 + i * 1.3));
            float dim = (float) (.5 + .5 * Math.sin(t * .6 + i * 2.1)) * edge(x - cx, 20) * edge(z - cz, 20);
            PEN.spot(x + (float) (.4 * Math.sin(t * .23 + i)), y, z + (float) (.4 * Math.cos(t * .19 + i * 2)), .030f + .03f * r(i, 16), r, g, b, a * dim, true);
        }
    }

    /** A place on one axis: part {@code r} of a box of {@code size} blocks plus a drift, repeated so that it lies around {@code middle}. */
    private static float box(float r, double drift, float size, float middle) {
        double v = r * size + drift - middle + size / 2;
        return middle + (float) (v - Math.floor(v / size) * size) - size / 2;
    }

    /** Fades out what is about to jump to the other side of the box. */
    private static float edge(float off, float size) { return Math.min(1, (.5f - Math.abs(off) / size) * 20); }

    // ------------------------------------------------------------------ light

    /** A colour of something that does not glow, in this sky's light and {@code warm} from fires. */
    static float lit(float[] light, int c, float base, float warm) {
        return (float) Math.pow(Math.min(1, base * base * (light[c] * .9f + light[3 + c] * .35f + .02f + FIRE[c] * warm)), 1 / 2.2);
    }

    /** Light of the fires at a point of the place that was written last. */
    static float warmth(float x, float y, float z) {
        if (here == null) return 0;
        float sum = 0;
        for (int i = 0, n = Math.min(40, here.fires.size()); i < n; i++) {
            LobbyScene.Fire f = here.fires.get(i);
            float dx = f.x() - x, dy = f.y() - y, dz = f.z() - z, d2 = dx * dx + dy * dy + dz * dz;
            if (d2 < 60) sum += here.fireLevel[i] * f.strength() * 1.1f / (1 + .55f * d2);
        }
        return Math.min(1, sum);
    }

    // ------------------------------------------------------------------ quads

    /** The one pen, set to a camera; it writes at most {@code most} quads. Render thread. */
    static Pen pen(ByteBuffer out, LobbyCam cam, int most) {
        PEN.start(out, cam, most);
        return PEN;
    }

    /** Draws quads that face the camera. */
    static final class Pen {
        int count;
        private int most;
        /** Nothing closer to the lens than this; 0 = half the way to what is sharp (nothing hangs in your face when the camera is close). */
        private float near;
        private float aheadX, aheadZ;
        private ByteBuffer out;
        private LobbyCam lens;
        private float tan;
        private final Vector3f right = new Vector3f(), up = new Vector3f();

        private void start(ByteBuffer to, LobbyCam cam, int limit) {
            out = to;
            lens = cam;
            most = limit;
            count = 0;
            near = .6f;
            tan = (float) Math.tan(Math.toRadians(cam.fov()) / 2);
            up.set(cam.tx() - cam.ex(), cam.ty() - cam.ey(), cam.tz() - cam.ez()).normalize();
            aheadX = up.x;
            aheadZ = up.z;
            up.cross(0, 1, 0, right);
            if (right.lengthSquared() < 1e-6f) right.set(1, 0, 0);
            right.normalize();
            right.cross(up, up);                            // up held the way ahead until here
        }

        void spot(float x, float y, float z, float size, float r, float g, float b, float a, boolean adds) { quad(x, y, z, size, size, 1, 0, SPOT, r, g, b, a, adds); }

        void square(float x, float y, float z, float w, float h, float turn, float r, float g, float b, float a) { quad(x, y, z, w, h, (float) Math.cos(turn), (float) Math.sin(turn), SQUARE, r, g, b, a, false); }

        void shape(int picture, float x, float y, float z, float size, float turn, float r, float g, float b, float a) { quad(x, y, z, size, size, (float) Math.cos(turn), (float) Math.sin(turn), picture, r, g, b, a, false); }

        /** A small square that is longer along the way it flies: by {@code stretch} seconds of it. */
        void streak(float x, float y, float z, float vx, float vy, float vz, float size, float stretch, float r, float g, float b, float a) {
            float c = vx * right.x + vy * right.y + vz * right.z, s = vx * up.x + vy * up.y + vz * up.z, v = (float) Math.sqrt(c * c + s * s);
            if (v < .05f) quad(x, y, z, size, size, 1, 0, SQUARE, r, g, b, a, false);
            else quad(x, y, z, size + v * stretch, size, c / v, s / v, SQUARE, r, g, b, a, false);
        }

        /** {@code c}, {@code s} = cosine and sine of its turn. Out of focus a small one gets bigger, fainter and round, like through a lens. */
        void quad(float x, float y, float z, float w, float h, float c, float s, int picture, float r, float g, float b, float a, boolean adds) {
            if (count >= most || a <= .004f || w <= 0) return;
            float dx = x - lens.ex(), dy = y - lens.ey(), dz = z - lens.ez(), away = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            float close = near > 0 ? near : w > .3f ? .5f : lens.focus() * .5f;
            if (away <= close) return;
            a *= Math.min(1, (away - close) / close);
            float blur = Math.clamp((Math.abs(away - lens.focus()) / away - .10f) * 1.25f, 0f, 1f) * lens.blur() * .020f * away * tan;
            if (picture < HEART && w < .12f && blur > w * .5f) {
                float was = w * h * (picture == SQUARE ? 4 : 1.2f);
                w = h = w + blur;
                a *= Math.min(1, was * 2.2f / (w * h * 1.2f) + .06f);
                picture = SPOT;
            }
            float ax = (right.x * c + up.x * s) * w, ay = (right.y * c + up.y * s) * w, az = (right.z * c + up.z * s) * w;
            float bx = (up.x * c - right.x * s) * h, by = (up.y * c - right.y * s) * h, bz = (up.z * c - right.z * s) * h;
            int col = rgba(r, g, b, a);
            float u = adds ? 2 : 0, v = picture * 2;
            vertex(out, x - ax - bx, y - ay - by, z - az - bz, u, v, col);
            vertex(out, x + ax - bx, y + ay - by, z + az - bz, u + 1, v, col);
            vertex(out, x + ax + bx, y + ay + by, z + az + bz, u + 1, v + 1, col);
            vertex(out, x - ax + bx, y - ay + by, z - az + bz, u, v + 1, col);
            count++;
        }
    }

    static void vertex(ByteBuffer out, float x, float y, float z, float u, float v, int rgba) {
        out.putFloat(x).putFloat(y).putFloat(z).putFloat(u).putFloat(v)
                .put((byte) rgba).put((byte) (rgba >> 8)).put((byte) (rgba >> 16)).put((byte) (rgba >>> 24));
    }

    static int rgba(float r, float g, float b, float a) { return b(r) | b(g) << 8 | b(b) << 16 | b(a) << 24; }
    private static int b(float v) { return Math.round(255 * Math.clamp(v, 0f, 1f)); }

    /** A fixed random number 0..1 for spot {@code i}, property {@code k}. */
    static float r(int i, int k) {
        int h = i * 374761393 + k * 668265263;
        h = (h ^ h >>> 13) * 1274126177;
        return ((h ^ h >>> 16) & 0xFFFFFF) / 16777216f;
    }
}
