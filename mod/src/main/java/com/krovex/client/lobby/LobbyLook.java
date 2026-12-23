package com.krovex.client.lobby;

import com.krovex.client.lobby.LobbyScene.Fire;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The numbers of one lobby frame: light colours taken from the sky, the view of the sky, the uniform blocks of the shaders and
 * the sizes of the pictures. Plain maths without the game, so the offline pictures use exactly the same.
 */
final class LobbyLook {
    private LobbyLook() {}

    /** Floats in the KrovexLobby block (a matrix and 8 vectors), in KrovexLobbyPost, in KrovexSkyView and in KrovexLobbyFires. */
    static final int WORLD = 16 + 8 * 4, POST = 12, SKY = 12, FIRES = 4 + 6 * 4 + 6 * 16;
    /** How many fires the shader can be told about. */
    static final int MOST_FIRES = 24;
    /** The biggest picture the blocks are drawn into. */
    private static final double MOST_PIXELS = 6_500_000;

    // ------------------------------------------------------------------ light

    /**
     * What a sky does to the place under it, from its preview picture ({@code w} x {@code h}, RGB): {sky r g b, sun r g b,
     * haze r g b}, linear. Sky = the average above the horizon; sun = its brightest part; haze = the colour at the horizon.
     */
    static float[] lightOf(int[] px, int w, int h) {
        int n = w * (h * 3 / 5);
        double[] sum = new double[3], top = new double[3], low = new double[3];
        int[] count = new int[256];
        for (int i = 0; i < n; i++) {
            count[luma(px[i])]++;
            for (int c = 0; c < 3; c++) sum[c] += linear(px[i], c) / n;
        }
        int bright = 255, seen = 0;
        while (bright > 0 && (seen += count[bright]) < n * .05) bright--;
        for (int i = 0; i < n; i++) if (luma(px[i]) >= bright) for (int c = 0; c < 3; c++) top[c] += linear(px[i], c);
        int from = h * 64 / 100, to = h * 69 / 100;
        for (int y = from; y < to; y++) for (int x = 0; x < w; x++) for (int c = 0; c < 3; c++) low[c] += linear(px[y * w + x], c) / (w * (to - from));
        double lum = Math.max(.002, lum(sum)), most = Math.max(1e-6, Math.max(top[0], Math.max(top[1], top[2])));
        double day = Math.clamp((lum - .03) / .27, 0, 1), level = .13 + .42 * Math.pow(lum, .5), sun = .42 + 1.5 * day * (2 - day);
        double[] white = {1, .93, .80};                    // the sun of a bright day, whatever the colour of its clouds
        float[] out = new float[9];
        for (int c = 0; c < 3; c++) {
            // a strongly coloured sky colours the place, but not so much that the blocks lose their own colours
            double tint = sum[c] / lum;
            out[c] = (float) (level * (.42 + .58 * Math.min(tint, 2.6)));
            out[3 + c] = (float) (sun * (.30 + .70 * (top[c] / most * (1 - .75 * day) + white[c] * .75 * day)));
            out[6 + c] = (float) low[c];
        }
        return out;
    }

    private static double linear(int rgb, int c) { return Math.pow((rgb >> 16 - 8 * c & 255) / 255.0, 2.2); }
    private static double lum(double[] c) { return c[0] * .21 + c[1] * .72 + c[2] * .07; }
    private static int luma(int c) { return ((c >> 16 & 255) * 54 + (c >> 8 & 255) * 183 + (c & 255) * 19) >> 8; }

    /** The light until the sky's picture is there. */
    static final float[] FIRST_LIGHT = {.30f, .32f, .40f, .7f, .7f, .8f, .05f, .06f, .10f};

    /** How bright the fires are now (around 1): a slow breath and some quick flicker. */
    static float flicker(double t) {
        return (float) (1 + .045 * Math.sin(t * 7.3) * Math.sin(t * 3.1 + 1.7) + .035 * Math.sin(t * 11.9 + .6) + .03 * Math.sin(t * 1.7));
    }

    // ------------------------------------------------------------------ uniform blocks

    /** Projection x view for the graphics card: LobbyCam's matrix; {@code mirror} = seen in the water at height {@code level}. */
    static Matrix4f matrix(LobbyCam cam, float aspect, boolean mirror, float level) {
        Matrix4f m = cam.matrix(aspect);
        return mirror ? m.translate(0, 2 * level, 0).scale(1, -1, 1) : m;
    }

    /**
     * The KrovexLobby block. {@code water} = height of the water or NaN; {@code topDown} = pictures drawn earlier are stored
     * upside down (VulkanMod).
     */
    static float[] world(LobbyCam cam, float aspect, double seconds, float[] light, float haze, float water, boolean mirror, boolean topDown) {
        float[] out = new float[WORLD];
        boolean wet = !Float.isNaN(water);
        matrix(cam, aspect, mirror, wet ? water : 0).get(out);
        float f = flicker(seconds);
        put(out, 16, cam.ex(), cam.ey(), cam.ez(), (float) (seconds % 3600));
        put(out, 20, light[0], light[1], light[2], .014f);                                       // never quite black
        put(out, 24, light[3], light[4], light[5], 0);
        put(out, 28, 2.6f * f, 1.22f * f, .44f * f, 1.25f * (.6f + .4f * f));
        put(out, 32, light[6], light[7], light[8], haze);
        put(out, 36, cam.focus(), cam.blur(), aspect, 0);
        put(out, 40, wet ? water : -1000, 0, topDown ? -1 : 1, topDown ? 1 : 0);
        put(out, 44, mirror ? 1 : 0, wet ? 1 : 0, 0, 0);
        return out;
    }

    /**
     * The KrovexLobbyFires block: which fires are not as bright as in the baked light. All zeros (then the shader skips it) while
     * every level is 1. In a place with more fires than fit: the changed ones and what else burns closest to them.
     */
    static float[] fires(List<Fire> fires, float[] level) {
        float[] out = new float[FIRES];
        int n = Math.min(fires.size(), level.length);
        int[] changed = IntStream.range(0, n).filter(i -> Math.abs(level[i] - 1) > .002f).toArray();
        if (changed.length == 0) return out;
        int[] told = IntStream.range(0, n).toArray();
        if (n > MOST_FIRES) {
            told = IntStream.range(0, n).boxed().sorted(Comparator.comparingDouble(i -> {
                Fire f = fires.get(i);
                double near = Double.MAX_VALUE;
                for (int c : changed) {
                    Fire o = fires.get(c);
                    near = Math.min(near, (f.x() - o.x()) * (f.x() - o.x()) + (f.y() - o.y()) * (f.y() - o.y()) + (f.z() - o.z()) * (f.z() - o.z()));
                }
                return near;
            })).limit(MOST_FIRES).mapToInt(Integer::intValue).toArray();
        }
        out[0] = (told.length + 3) / 4;
        out[1] = told.length < n ? 1 : 0;
        for (int i = 0; i < MOST_FIRES; i++) {
            int group = i / 4, at = i % 4, m = 28 + group * 16 + at;
            Fire f = i < told.length ? fires.get(told[i]) : new Fire(0, -10000, 0, 0);
            out[4 + i] = i < told.length ? Math.clamp(level[told[i]], 0f, 8f) : 1;
            out[m] = f.x();
            out[m + 4] = f.y();
            out[m + 8] = f.z();
            out[m + 12] = f.strength();
        }
        return out;
    }

    static void put(float[] a, int at, float x, float y, float z, float w) {
        a[at] = x;
        a[at + 1] = y;
        a[at + 2] = z;
        a[at + 3] = w;
    }

    // ------------------------------------------------------------------ the sky behind

    /**
     * The axes for core/sky_view.vsh. The PLAY camera ({@code home}) looks at the part of the sky with its moon, galaxy or sun
     * (azimuth .6, where the other title screens look too), and sees more of it than of the blocks: the sky is drawn with a
     * wider angle around the same horizon.
     */
    static float[] sky(LobbyCam cam, LobbyCam home, float aspect) {
        double turn = .6 - Math.atan2(home.tz() - home.ez(), home.tx() - home.ex());
        double wide = Math.clamp(.74 / Math.tan(Math.toRadians(home.fov()) / 2), 1, 2.4);
        double dx = cam.tx() - cam.ex(), dy = cam.ty() - cam.ey(), dz = cam.tz() - cam.ez(), flat = Math.max(1e-4, Math.sqrt(dx * dx + dz * dz));
        double yaw = Math.atan2(dz, dx) + turn, pitch = Math.atan(dy / flat * wide);
        double half = Math.tan(Math.toRadians(cam.fov()) / 2) * wide;
        Vector3f ahead = new Vector3f((float) (Math.cos(pitch) * Math.cos(yaw)), (float) Math.sin(pitch), (float) (Math.cos(pitch) * Math.sin(yaw)));
        Vector3f side = new Vector3f((float) -Math.sin(yaw), 0, (float) Math.cos(yaw)), up = new Vector3f(side).cross(ahead);
        side.mul((float) (half * aspect));
        up.mul((float) half);
        ahead.sub(side.x * cam.shiftX(), side.y * cam.shiftX(), side.z * cam.shiftX()).sub(up.x * cam.shiftY(), up.y * cam.shiftY(), up.z * cam.shiftY());
        return new float[] {ahead.x, ahead.y, ahead.z, 0, side.x, side.y, side.z, 0, up.x, up.y, up.z, 0};
    }

    // ------------------------------------------------------------------ sizes

    /** Width and height of every picture for a window of {@code w} x {@code h}; {@code quality} 1 = best, smaller = for slow computers. */
    record Sizes(int w, int h, int sceneW, int sceneH, int skyW, int skyH, int halfW, int halfH, int pageW, int pageH) {
        /** The same with a small scene picture, for when a page covers everything. */
        Sizes behindPage() { return new Sizes(w, h, halfW, halfH, skyW, skyH, halfW, halfH, pageW, pageH); }
    }

    static Sizes sizes(int w, int h, float quality) {
        double k = Math.min(1.5 * quality, Math.sqrt(MOST_PIXELS / ((double) w * h))), s = Math.min(1, Math.min(2560.0 / w, 1440.0 / h)) * Math.min(1, .4 + .6 * quality);
        return new Sizes(w, h, at(w, k), at(h, k), at(w, s), at(h, s), at(w, .5), at(h, .5), at(w, 240.0 / h), 240);
    }

    private static int at(int n, double k) { return Math.max(16, (int) Math.round(n * k)); }

    // ------------------------------------------------------------------ the passes after the blocks

    /** The passes that work on whole pictures; each has a KrovexLobbyPost block. */
    enum Pass { SKY, DOWN, BLUR, PAGE_COPY, PAGE_ACROSS, PAGE_DOWN, FINISH }

    /**
     * The KrovexLobbyPost block of a pass. {@code page} = how much of the even blur, {@code pageLight} = how bright that is,
     * {@code bright} = the whole picture, {@code blurred} = the BLUR pass ran, {@code skyShown} = how far a new sky has faded in.
     */
    static float[] post(Pass pass, Sizes s, LobbyCam cam, float page, float pageLight, float bright, boolean blurred, float skyShown, float[] light, boolean topDown) {
        float[] o = new float[POST];
        put(o, 8, topDown ? -1 : 1, topDown ? 1 : 0, 1, 1);
        switch (pass) {
            case SKY -> {
                for (int c = 0; c < 3; c++) o[c] = (float) Math.pow(Math.clamp(light[6 + c], 0, 1), 1 / 2.2);
                put(o, 4, skyShown, .5f + .5f * Math.min(1, cam.blur()) * .55f, 0, 0);             // stars and moons stay clearer than hills
            }
            case DOWN -> put(o, 0, 1f / s.sceneW * .75f, 1f / s.sceneH * .75f, 0, 0);
            case BLUR -> put(o, 0, .0165f * s.h / s.w, .0165f, 0, 0);
            case PAGE_COPY -> put(o, 0, .25f / s.pageW, .25f / s.pageH, 0, 0);
            case PAGE_ACROSS -> { put(o, 0, 1.6f / s.pageW, 0, 0, 0); o[4] = 1; }
            case PAGE_DOWN -> { put(o, 0, 0, 1.6f / s.pageH, 0, 0); o[4] = 1; }
            case FINISH -> {
                put(o, 0, 1f / s.sceneW, 1f / s.sceneH, 1f / s.halfW, 1f / s.halfH);
                put(o, 4, page, bright, blurred ? 1 : 0, pageLight);
            }
        }
        return o;
    }
}
