package com.krovex.client.gui.deck;

import com.krovex.client.features.EmotePoses;
import com.krovex.client.features.Outfits;
import com.krovex.client.features.Pets;
import com.krovex.client.gui.deck.LobbyPics.Px;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Small still pictures of a player, wings, hats and pets for the Wardrobe cards: the same boxes the game draws, looked at
 * straight on by a tiny painter (no game rendering, so it runs in the background and works before a world is loaded).
 * Boxes are in model pixels like Minecraft's own models: y down, -z = the face, the neck at 0.
 */
final class LobbyFigures {
    private LobbyFigures() {}

    /** The pets' shape methods in {@link Pets}, in the order of {@link Outfits#PET_KEYS} without "none". */
    private static final String[] PETS = {"slime", "cat", "bird", "ghost", "robot", "miniK", "dragon", "bee", "fox", "penguin", "duck"};

    /** One box. {@code tex} null = plain {@code argb}; else a 64-wide picture with the box laid out at (u, v), w x h x d big. */
    record Box(float x0, float y0, float z0, float x1, float y1, float z1, int argb, int[] tex, int u, int v, int w, int h, int d, boolean cape) {}

    /** What a figure wears. {@code skin} = 64x64 pixels; {@code cape} = 64 x 32 cape pixels (or that layout {@link #fine} times as fine) or null; indexes into the Outfits lists, 0 = none. */
    record Wearing(int[] skin, boolean slim, int[] cape, int wings, int hat, int pet, Px sky) {}

    // ------------------------------------------------------------------ pictures

    /** A standing player, turned {@code yaw} degrees (0 = facing you, 180 = from behind); all figures have the same size. */
    static Px person(Wearing p, float yaw, int w, int h) {
        List<Box> all = new ArrayList<>();
        int[] own = boxes(all, p);
        // feet at 24, the hat reaches about -16; both views share this frame, so cards line up
        float unit = h / 43f;
        return paint(all, yaw, 9, 0, 4f, unit, w, h, skyWings(p) ? p.sky : null, own[0], own[1]);
    }

    static boolean skyWings(Wearing p) { return Outfits.WING_KEYS.length > p.wings && "sky".equals(Outfits.WING_KEYS[p.wings]); }

    /** Everything a figure is made of (first the six body parts, each followed by its outer layer); returns where the wings start and end, and where the pet starts. */
    static int[] boxes(List<Box> all, Wearing p) {
        body(all, p.skin, p.slim);
        if (p.cape != null) all.add(new Box(-5, 0, 2.3f, 5, 16, 3.3f, 0, p.cape, 0, 0, 10, 16, 1, true));
        int own = all.size();
        if (p.wings > 0) wings(all, p.wings);
        int wingsEnd = all.size();
        if (p.hat > 0) boxes(all, shape(Outfits.class, "hat", p.hat, 0f, false), 0, 0, 0, 1);
        int pet = all.size();
        if (p.pet > 0) boxes(all, pet(p.pet), 6, -.1f, 0, .9f);
        return new int[] {own, wingsEnd, pet};
    }

    /** One pair of wings from behind; {@code sky} = the picture that shows through the "Your sky" ones. */
    static Px wingsPicture(int style, Px sky, int w, int h) {
        List<Box> all = new ArrayList<>();
        wings(all, style);
        return fit(all, 180, 4, w, h, sky);
    }

    static Px hatPicture(int style, int w, int h) {
        List<Box> all = new ArrayList<>();
        boxes(all, shape(Outfits.class, "hat", style, 0f, false), 0, 0, 0, 1);
        return fit(all, style == 3 ? 145 : 28, 18, w, h, null);
    }

    static Px petPicture(int style, int w, int h) {
        List<Box> all = new ArrayList<>();
        boxes(all, pet(style), 0, 0, 0, 1);
        return fit(all, 30, 14, w, h, null);
    }

    /** The moment of each emote that says most, {seconds, how far the figure is turned}, in the order of {@link Outfits#EMOTE_KEYS}. */
    private static final float[][] MOMENT = {{1.13f, 14}, {.62f, 24}, {.9f, 14}, {1.3f, 20}, {1.34f, 14}, {1.5f, 24}, {1.2f, 38}, {.6f, 14}, {.42f, 10}, {1.6f, 34}, {1.4f, 20}, {.6f, 14}, {.7f, 24}, {1.21f, 10},
            {2.4f, 66}, {1f, 24}, {1.4f, 40}, {1.1f, 20}, {1.4f, 10}, {1f, -58}, {1.1f, -58}, {.86f, -58},
            {1f, 20}, {2.25f, 16}, {1.5f, 24}, {1f, 14}};

    /** Somebody in the middle of an emote, on a square picture. */
    static Px emotePicture(int[] skin, boolean slim, int emote, int size) {
        List<Box> all = new ArrayList<>();
        body(all, skin, slim);
        float[] at = emote < MOMENT.length ? MOMENT[emote] : new float[] {1, 20};       // an emote added later still gets a picture
        EmotePoses.Rig rig = new EmotePoses.Rig();
        EmotePoses.pose(rig, emote, at[0], 0, 0);
        Joint[] joints = new Joint[all.size()];
        for (int i = 0; i < joints.length; i++) joints[i] = new Joint(rig, PARTS[i / 2]);
        return paint(all, joints, at[1], 7, 0, 6.8, size / 40.0, size, size, null, 0, 0);
    }

    /** The parts in the order of {@link #body}, and the point each one turns about in the boxes there. */
    private static final int[] PARTS = {EmotePoses.HEAD, EmotePoses.BODY, EmotePoses.RIGHT_ARM, EmotePoses.LEFT_ARM, EmotePoses.RIGHT_LEG, EmotePoses.LEFT_LEG};
    private static final float[][] PIVOT = new float[6][];
    static {
        PIVOT[EmotePoses.HEAD] = PIVOT[EmotePoses.BODY] = new float[] {0, 0, 0};
        PIVOT[EmotePoses.RIGHT_ARM] = new float[] {-5, 2, 0};
        PIVOT[EmotePoses.LEFT_ARM] = new float[] {5, 2, 0};
        PIVOT[EmotePoses.RIGHT_LEG] = new float[] {-1.9f, 12, 0};
        PIVOT[EmotePoses.LEFT_LEG] = new float[] {1.9f, 12, 0};
    }

    /** A body part out of its resting place: brings a line of sight back to where the part's boxes are written down. */
    private static final class Joint {
        private final Quaternionf back;
        private final Vector3f at, v = new Vector3f();
        private final float[] pivot;
        private final float length;

        Joint(EmotePoses.Rig rig, int part) {
            back = new Quaternionf(rig.turn[part]).conjugate();
            at = rig.at[part];
            pivot = PIVOT[part];
            length = rig.length[part];
        }

        /** {@code ray} = {origin x y z, direction x y z}. */
        void rest(double[] ray, double[] out) {
            back.transform(v.set((float) (ray[0] - at.x), (float) (ray[1] - at.y), (float) (ray[2] - at.z)));
            out[0] = v.x + pivot[0];
            out[1] = v.y / length + pivot[1];
            out[2] = v.z + pivot[2];
            back.transform(v.set((float) ray[3], (float) ray[4], (float) ray[5]));
            out[3] = off(v.x);
            out[4] = off(v.y / length);
            out[5] = off(v.z);
        }

        /** Never exactly along an axis: the painter divides by it. */
        private static double off(double d) { return Math.abs(d) < 1e-5 ? 1e-5 : d; }
    }

    // ------------------------------------------------------------------ shapes

    private static void body(List<Box> out, int[] t, boolean slim) {
        int arm = slim ? 3 : 4;
        part(out, t, -4, -8, -4, 8, 8, 8, 0, 0, 32, 0, .5f);
        part(out, t, -4, 0, -2, 8, 12, 4, 16, 16, 16, 32, .25f);
        part(out, t, -4 - arm, 0, -2, arm, 12, 4, 40, 16, 40, 32, .25f);
        part(out, t, 4, 0, -2, arm, 12, 4, 32, 48, 48, 48, .25f);
        part(out, t, -4, 12, -2, 4, 12, 4, 0, 16, 0, 32, .25f);
        part(out, t, 0, 12, -2, 4, 12, 4, 16, 48, 0, 48, .25f);
    }

    /** A body part and its outer layer, {@code grow} bigger on every side. */
    private static void part(List<Box> out, int[] t, float x, float y, float z, int w, int h, int d, int u, int v, int ou, int ov, float grow) {
        out.add(new Box(x, y, z, x + w, y + h, z + d, 0, t, u, v, w, h, d, false));
        out.add(new Box(x - grow, y - grow, z - grow, x + w + grow, y + h + grow, z + d + grow, 0, t, ou, ov, w, h, d, false));
    }

    /** Both wings, spread, at the shoulder blades. */
    private static void wings(List<Box> out, int style) {
        List<float[]> one = shape(Outfits.class, "wing", style);
        boxes(out, one, 1.2f, 1.5f, 2.6f, .82f);                // a little narrower: in the game they point backwards
        boxes(out, one, -1.2f, 1.5f, 2.6f, -.82f);
    }

    /** {@code sx} = size; negative mirrors the shape left to right. */
    private static void boxes(List<Box> out, List<float[]> in, float x, float y, float z, float sx) {
        float s = Math.abs(sx);
        for (float[] b : in) {
            float a = x + b[0] * sx, c = x + b[3] * sx;
            out.add(new Box(Math.min(a, c), y + b[1] * s, z + b[2] * s, Math.max(a, c), y + b[4] * s, z + b[5] * s, Float.floatToRawIntBits(b[6]), null, 0, 0, 0, 0, 0, false));
        }
    }

    private static List<float[]> pet(int style) {
        return style < 1 || style > PETS.length ? List.of() : shape(Pets.class, PETS[style - 1], 0f);
    }

    /**
     * The boxes a shape method of the game's own cosmetics makes. They are private there; asking them (instead of keeping a copy)
     * means a changed or new cosmetic looks right here too. Nothing comes back when the method is not there: the card then shows
     * its icon.
     */
    private static List<float[]> shape(Class<?> owner, String name, Object... args) {
        List<float[]> out = new ArrayList<>();
        for (Method m : owner.getDeclaredMethods()) {
            if (!m.getName().equals(name) || !Arrays.asList(m.getParameterTypes()).contains(List.class)) continue;
            Class<?>[] types = m.getParameterTypes();
            Object[] all = new Object[types.length];
            int next = 0;
            for (int i = 0; i < types.length; i++) all[i] = types[i] == List.class ? out : next < args.length ? args[next++] : types[i] == int.class ? (Object) 0 : types[i] == boolean.class ? (Object) false : 0f;
            try {
                m.setAccessible(true);
                m.invoke(null, all);
            } catch (IllegalAccessException | InvocationTargetException | RuntimeException e) {
                out.clear();
            }
            return out;
        }
        return out;
    }

    // ------------------------------------------------------------------ painter

    /** Fits the boxes into the picture with a small margin. */
    private static Px fit(List<Box> all, float yaw, float pitch, int w, int h, Px sky) {
        if (all.isEmpty()) return null;
        double[] a = axes(yaw, pitch);
        double x0 = 1e9, x1 = -1e9, y0 = 1e9, y1 = -1e9;
        for (Box b : all) for (int i = 0; i < 8; i++) {
            double x = (i & 1) == 0 ? b.x0 : b.x1, y = (i & 2) == 0 ? b.y0 : b.y1, z = (i & 4) == 0 ? b.z0 : b.z1;
            double sx = x * a[0] + y * a[1] + z * a[2], sy = x * a[3] + y * a[4] + z * a[5];
            x0 = Math.min(x0, sx); x1 = Math.max(x1, sx); y0 = Math.min(y0, sy); y1 = Math.max(y1, sy);
        }
        double unit = Math.min(w / (x1 - x0), h / (y1 - y0)) * .92;
        return paint(all, yaw, pitch, (x0 + x1) / 2, (y0 + y1) / 2, unit, w, h, sky, 0, all.size());
    }

    /** Screen right, screen down and into the screen, as model directions (never exactly along an axis: the painter divides by them). */
    static double[] axes(float yaw, float pitch) {
        double a = Math.toRadians(yaw) + 1e-4, p = Math.toRadians(pitch) + 1e-4, sa = Math.sin(a), ca = Math.cos(a), sp = Math.sin(p), cp = Math.cos(p);
        return new double[] {ca, 0, -sa, -sa * sp, cp, -ca * sp, sa * cp, sp, ca * cp};
    }

    /**
     * Looks through every pixel at the boxes (no perspective). ({@code cx}, {@code cy}) = the middle of the picture in model
     * pixels, {@code unit} = picture pixels per model pixel. Plain boxes number {@code from} to {@code to} show {@code sky}
     * when there is one.
     */
    private static Px paint(List<Box> all, float yaw, float pitch, double cx, double cy, double unit, int w, int h, Px sky, int from, int to) {
        return paint(all, null, yaw, pitch, cx, cy, unit, w, h, sky, from, to);
    }

    /** {@code joints} = where the part of each box has moved to, or null when all of them rest. */
    private static Px paint(List<Box> all, Joint[] joints, float yaw, float pitch, double cx, double cy, double unit, int w, int h, Px sky, int from, int to) {
        double[] a = axes(yaw, pitch);
        double[] ray = new double[6], own = joints == null ? ray : new double[6];
        Box[] boxes = all.toArray(new Box[0]);
        int[] out = new int[w * h];
        for (int py = 0; py < h; py++) for (int px = 0; px < w; px++) {
            double sx = cx + (px + .5 - w / 2.0) / unit, sy = cy + (py + .5 - h / 2.0) / unit;
            for (int i = 0; i < 3; i++) {
                ray[i] = a[i] * sx + a[3 + i] * sy - a[6 + i] * 200;
                ray[3 + i] = a[6 + i];
            }
            double best = 1e9;
            int colour = 0;
            for (int i = 0; i < boxes.length; i++) {
                Box b = boxes[i];
                if (joints != null) joints[i].rest(ray, own);
                double ox = own[0], oy = own[1], oz = own[2], dx = own[3], dy = own[4], dz = own[5];
                double tx0 = (b.x0 - ox) / dx, tx1 = (b.x1 - ox) / dx, ty0 = (b.y0 - oy) / dy, ty1 = (b.y1 - oy) / dy, tz0 = (b.z0 - oz) / dz, tz1 = (b.z1 - oz) / dz;
                double nx = Math.min(tx0, tx1), ny = Math.min(ty0, ty1), nz = Math.min(tz0, tz1);
                double in = Math.max(nx, Math.max(ny, nz)), go = Math.min(Math.max(tx0, tx1), Math.min(Math.max(ty0, ty1), Math.max(tz0, tz1)));
                if (in >= go || in >= best) continue;
                int axis = in == ny ? 1 : in == nx ? 0 : 2;
                int c = hit(b, axis, ox + dx * in, oy + dy * in, oz + dz * in, dx, dy, dz);
                double at = in;
                if (c >>> 24 < 40 && b.tex != null && go < best) {          // through a hole in the outer layer: its far side
                    axis = go == Math.max(ty0, ty1) ? 1 : go == Math.max(tx0, tx1) ? 0 : 2;
                    c = hit(b, axis, ox + dx * go, oy + dy * go, oz + dz * go, -dx, -dy, -dz);
                    at = go;
                }
                if (c >>> 24 < 40) continue;
                if (sky != null && b.tex == null && i >= from && i < to) {
                    int qx = Math.floorMod((int) (px * 1.0 / w * sky.w()), sky.w()), qy = Math.min(sky.h() - 1, (int) (py * .8 / h * sky.h()));
                    c = shade(0xFF000000 | sky.argb()[qy * sky.w() + qx], axis == 2 ? 1.45 : .95);    // brighter than the sky itself: they glow in the game
                }
                best = at;
                colour = 0xFF000000 | c;
            }
            out[py * w + px] = colour;
        }
        return new Px(w, h, out);
    }

    /** How many times as fine as 64 x 32 a cape picture is. */
    static int fine(int[] cape) { return Math.max(1, (int) Math.round(Math.sqrt(cape.length / 2048.0))); }

    /** The colour of the point (x, y, z) on a box, seen along (dx, dy, dz), with a little light from above and the front. */
    static int hit(Box b, int axis, double x, double y, double z, double dx, double dy, double dz) {
        double light = axis == 1 ? dy > 0 ? 1.08 : .62 : axis == 0 ? .80 : 1;
        if (b.tex == null) return shade(b.argb, light);
        double fx = (x - b.x0) / (b.x1 - b.x0) * b.w, fy = (y - b.y0) / (b.y1 - b.y0) * b.h, fz = (z - b.z0) / (b.z1 - b.z0) * b.d;
        double u, v;
        if (b.cape) {                                                       // hangs the other way round: its front is behind you
            u = axis == 2 ? dz < 0 ? 1 + b.w - fx : 12 + fx : axis == 0 ? dx > 0 ? 11.5 : .5 : (dy > 0 ? 1 : 11) + b.w - fx;
            v = axis == 1 ? .5 : 1 + fy;
        } else if (axis == 1) {
            u = b.u + b.d + (dy > 0 ? 0 : b.w) + fx;
            v = b.v + b.d - fz;
        } else {
            v = b.v + b.d + fy;
            if (axis == 2) u = dz > 0 ? b.u + b.d + fx : b.u + 2 * b.d + b.w + b.w - fx;
            else u = dx > 0 ? b.u + b.d - fz : b.u + b.d + b.w + fz;
        }
        int[] r = axis == 2 ? new int[] {b.w, b.h} : axis == 0 ? new int[] {b.d, b.h} : new int[] {b.w, b.d};
        int iu = (int) Math.floor(u), iv = (int) Math.floor(v);
        if (!b.cape) {                                                      // a point exactly on an edge stays on its own face
            int bu = axis == 2 ? dz > 0 ? b.u + b.d : b.u + 2 * b.d + b.w : axis == 0 ? dx > 0 ? b.u : b.u + b.d + b.w : b.u + b.d + (dy > 0 ? 0 : b.w);
            int bv = axis == 1 ? b.v : b.v + b.d;
            iu = Math.clamp(iu, bu, bu + r[0] - 1);
            iv = Math.clamp(iv, bv, bv + r[1] - 1);
        } else {
            int k = fine(b.tex);
            int c = b.tex[Math.clamp((int) Math.floor(v * k), 0, 17 * k - 1) * 64 * k + Math.clamp((int) Math.floor(u * k), 0, 22 * k - 1)];
            return c >>> 24 < 40 ? 0 : shade(c, light);
        }
        int c = b.tex[iv * 64 + iu];
        return c >>> 24 < 40 ? 0 : shade(c, light);
    }

    static int shade(int c, double k) {
        return c & 0xFF000000 | (int) Math.min(255, (c >> 16 & 255) * k) << 16 | (int) Math.min(255, (c >> 8 & 255) * k) << 8 | (int) Math.min(255, (c & 255) * k);
    }
}
