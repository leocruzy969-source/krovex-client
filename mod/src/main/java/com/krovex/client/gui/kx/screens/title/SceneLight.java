package com.krovex.client.gui.kx.screens.title;

/**
 * Sky and light of the Scene title for one moment of the day and one kind of weather. The picture of the landscape
 * ({@link SceneTracer}) and the live sky behind it ({@link SceneRenderer}) both ask {@link #sky}, so far hills fade into
 * exactly the colour that is drawn behind them. Directions: x right, y up, z ahead.
 */
final class SceneLight {
    /** Zenith, horizon, haze and cloud colours (0xRRGGBB). */
    int zen, hor, cloud;
    /** The light that casts shadows (sun, or the moon at night) and where it comes from. */
    final float[] key = new float[3], amb = new float[3];
    final double[] dir = new double[3], sun = new double[3];
    /** Glow of the sky around the sun and its colour. */
    float glow, cloudA, stars, sunA, night, fog, e;
    int glowCol;

    // by sun height: zenith, horizon, sunlight, strength of it, sky light, strength of it, clouds
    private static final float[] KE = {-1f, -.28f, -.1f, .02f, .14f, .38f, 1f};
    private static final int[][] KC = {
            {0x0C1430, 0x2A3A60, 0x9DB0E0, 0x56648F, 0x2C3756},
            {0x0E1738, 0x304066, 0x9DB0E0, 0x586894, 0x323D60},
            {0x1F2C5C, 0x6E5F88, 0x9A94C8, 0x5A6296, 0x5C5684},
            {0x44609E, 0xF0A070, 0xFF9A52, 0x8C86B0, 0xF2A98C},
            {0x5A86C4, 0xF0CBA2, 0xFFC486, 0xAEB4CC, 0xFCDFC4},
            {0x5C92D4, 0xB4D0E8, 0xFFF0D8, 0xB4C8E2, 0xFFFFFF},
            {0x4F88D0, 0xB2CFE9, 0xFFF4E2, 0xB4C8E4, 0xFFFFFF}};
    /** The rows around sunrise (-.1, .02, .14) in the morning: cool blue above, peach and pale gold below, pink clouds. */
    private static final int[][] MORNING = {
            {0x2B4478, 0x9388B4, 0xA8A6D2, 0x6676A8, 0x7274A2},
            {0x6C98D2, 0xF6D2C4, 0xFFD2A6, 0xA0B2D8, 0xFFD2D6},
            {0x7CB4EA, 0xF4E6D6, 0xFFE4BA, 0xB6CAE6, 0xFFEAE6}};
    /** The same rows in the evening: violet above, burning orange and red below, rose clouds. */
    private static final int[][] EVENING = {
            {0x242460, 0x8E5078, 0x9C84BC, 0x5C5690, 0x644878},
            {0x3C4A90, 0xF08C5A, 0xFF8A44, 0x8678AA, 0xE08A86},
            {0x5068B0, 0xF8AE78, 0xFFA662, 0xA498BC, 0xFFB79C}};
    private static final float[] KKEY = {.72f, .66f, .18f, 1.9f, 2.7f, 3.1f, 3.3f}, KAMB = {1.15f, 1.10f, .78f, .60f, .72f, .80f, .84f},
            KCLOUD = {.55f, .55f, .62f, .85f, .9f, .9f, .9f}, KSTARS = {1, 1, .5f, 0, 0, 0, 0};

    /** Time of day 0..1 (0 midnight, .25 sunrise, .5 noon, .75 sunset) of the fixed choices; -1 for Cycle. */
    static float dayTime(String time) {
        return switch (time) {
            case "sunrise" -> .277f;
            case "day" -> .455f;
            case "night" -> .203f;
            case "cycle" -> -1;
            default -> .736f;                                       // sunset
        };
    }

    /** {@code east}: look toward the sunrise (the fixed Sunrise choice), else the sun goes down in view. */
    SceneLight(float dayT, boolean east, boolean fixedNight, String weather) {
        double th = (dayT - .25) * Math.PI * 2, az = Math.toRadians(east ? 7 : 26);       // not the same spot for sunrise and sunset
        double ax = Math.sin(az), az2 = Math.cos(az), c = Math.cos(th), s = Math.sin(th);
        if (!east) c = -c;
        // at noon the sun stands behind the left shoulder, so what you look at is lit
        double[] up = {-.42, .80, -.43};
        for (int i = 0; i < 3; i++) sun[i] = c * (i == 0 ? ax : i == 2 ? az2 : 0) + s * up[i];
        if (fixedNight) { sun[0] = -ax * .955; sun[1] = -.27; sun[2] = -az2 * .955; }
        double len = Math.sqrt(sun[0] * sun[0] + sun[1] * sun[1] + sun[2] * sun[2]);
        for (int i = 0; i < 3; i++) sun[i] /= len;
        e = fixedNight ? -.6f : (float) sun[1];
        int k = 0;
        while (k < KE.length - 2 && e > KE[k + 1]) k++;
        float f = Math.clamp((e - KE[k]) / (KE[k + 1] - KE[k]), 0f, 1f);
        f = f * f * (3 - 2 * f);
        boolean evening = !fixedNight && !east && dayT > .5f && dayT < 1;
        int[] lo = row(k, evening), hi = row(k + 1, evening);
        zen = mix(lo[0], hi[0], f);
        hor = mix(lo[1], hi[1], f);
        cloud = mix(lo[4], hi[4], f);
        cloudA = lerp(KCLOUD, k, f);
        stars = lerp(KSTARS, k, f);
        light(key, mix(lo[2], hi[2], f), lerp(KKEY, k, f));
        light(amb, mix(lo[3], hi[3], f), lerp(KAMB, k, f));
        night = Math.clamp((-e + .05f) / .3f, 0f, 1f);
        // under the horizon the moon (opposite the sun) takes over; around the change there is hardly any direct light
        double side = e < -.06 ? -1 : 1;
        for (int i = 0; i < 3; i++) dir[i] = sun[i] * side;
        if (dir[1] < .07) { dir[1] = .07; double l = Math.sqrt(dir[0] * dir[0] + dir[1] * dir[1] + dir[2] * dir[2]); for (int i = 0; i < 3; i++) dir[i] /= l; }
        float low = 1 - Math.min(1, Math.abs(e - .04f) / .30f);
        glow = (evening ? .80f : .50f) * low;
        glowCol = evening ? mix(0xFF7A34, 0xFFCB8A, Math.clamp(e / .25f, 0f, 1f)) : mix(0xFFC49A, 0xFFF2D6, Math.clamp(e / .25f, 0f, 1f));
        sunA = 1;
        fog = .0021f + (evening ? .0005f : .0015f) * low * (1 - night) + .0004f * night;       // mist in the morning, clear air in the evening
        if (!"clear".equals(weather)) {
            boolean rain = "rain".equals(weather);
            int grey = mix(rain ? 0x8793A0 : 0xC2CBD6, rain ? 0x171C28 : 0x2E3546, night);
            float amount = rain ? .80f : .70f;
            zen = mix(zen, mix(grey, 0x000000, rain ? .22f : .08f), amount);
            hor = mix(hor, grey, amount);
            cloud = mix(rain ? 0x98A1AC : 0xE4E9F0, rain ? 0x2A303E : 0x434B5E, night);
            cloudA = .95f;
            stars = 0;
            sunA = rain ? .1f : .25f;
            glow *= .25f;
            float[] flat = new float[3];
            light(flat, mix(grey, 0xFFFFFF, .25f), night > .5 ? .5f : rain ? 1.6f : 1.4f);
            for (int i = 0; i < 3; i++) { key[i] *= rain ? .10f : .22f; amb[i] = amb[i] * .35f + flat[i] * .65f * (1 - .55f * night); }
            fog = rain ? .0056f : .0040f;
        }
        float[] t = new float[3];
        toLinear(zen, t); zenL = t.clone();
        toLinear(hor, t); horL = t.clone();
        toLinear(glowCol, t); glowL = t.clone();
    }

    private static int[] row(int k, boolean evening) { return k >= 2 && k <= 4 ? (evening ? EVENING : MORNING)[k - 2] : KC[k]; }

    private final float[] zenL, horL, glowL;

    private static void light(float[] out, int rgb, float strength) {
        out[0] = SceneTextures.LIN[rgb >> 16 & 255] * strength;
        out[1] = SceneTextures.LIN[rgb >> 8 & 255] * strength;
        out[2] = SceneTextures.LIN[rgb & 255] * strength;
    }

    /** Light coming from the sky in a direction (unit vector), in the scene's own light units. */
    void sky(double x, double y, double z, float[] out) {
        double h = Math.clamp(y, 0, 1);
        float t = (float) (1 - Math.pow(1 - h, 3.4));
        float g = 0;
        if (glow > 0) {
            double d = Math.max(0, x * sun[0] + y * sun[1] + z * sun[2]);
            g = (float) (glow * (.38 * Math.pow(d, 6) + .55 * Math.pow(d, 46)) * Math.exp(-h * 3.2));
        }
        for (int i = 0; i < 3; i++) { float c = horL[i] + (zenL[i] - horL[i]) * t; out[i] = c + (glowL[i] - c) * g; }
    }

    // ------------------------------------------------------------------ colour

    private static final double CONTRAST = 1.2;

    /** Scene light to a display value 0..1: bright parts roll off softly, like on film. */
    static float display(float x) { return (float) Math.pow(1 - Math.exp(-1.12 * Math.pow(Math.max(0, x), CONTRAST)), 1 / 2.2); }

    /** The scene light that {@link #display} shows as this colour. */
    static void toLinear(int rgb, float[] out) {
        for (int i = 0; i < 3; i++) {
            double v = Math.pow((rgb >> (16 - 8 * i) & 255) / 255.0, 2.2);
            out[i] = (float) Math.pow(-Math.log(1 - Math.min(.985, v)) / 1.12, 1 / CONTRAST);
        }
    }

    static int rgb(float[] c) {
        return Math.round(display(c[0]) * 255) << 16 | Math.round(display(c[1]) * 255) << 8 | Math.round(display(c[2]) * 255);
    }

    private static float lerp(float[] a, int k, float f) { return a[k] + (a[k + 1] - a[k]) * f; }

    static int mix(int a, int b, float t) {
        t = Math.clamp(t, 0f, 1f);
        int r = Math.round((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t);
        int g = Math.round((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t);
        int bl = Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
        int al = Math.round((a >>> 24) + ((b >>> 24) - (a >>> 24)) * t);
        return al << 24 | r << 16 | g << 8 | bl;
    }
}
