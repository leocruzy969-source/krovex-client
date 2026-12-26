package com.krovex.launcher.ui;

import java.util.List;

/**
 * Krovex cosmetics for the launcher's turning figures: cape pictures and the boxes that make wings, hats and pets.
 * COPIED from the game (mod features/Capes paint + helpers, Outfits wing / hat, Pets shapes) by a script: when a
 * cosmetic changes in the game, copy it here again. The "Your sky" cape and wings are in SkyArt. Boxes are in the game's model pixels (y down, -z = face).
 */
final class OutfitArt {
    private OutfitArt() {}

    /** The theme accent stand-in (the launcher has no game theme): Krovex purple. */
    static final int ACCENT = 0x8A4FFF;
    public static final int FIRST_ANIMATED = 19;
    public static final int FIRST_SHADER = 22;
    static final String[] CAPE_KEYS = {"purple", "theme", "midnight", "aurora", "ember", "mono",
            "sunset", "ocean", "forest", "galaxy", "stripes", "gold", "custom",
            "nightfall", "sakura", "obsidian", "arctic", "neon", "royal",
            "starfall", "flow", "pulse", "plasma", "lavalamp", "voltage",
            "fire", "cat"};                                    // in the game these two come after "sky" (one number higher)
    static final String[] WING_KEYS = {null, "angel", "dragon", "theme", "butterfly"};
    static final String[] HAT_KEYS = {null, "tophat", "crown", "bandana", "halo"};
    static final String[] PET_KEYS = {"none", "slime", "cat", "bird", "ghost", "robot", "minik", "dragon", "bee", "fox", "penguin", "duck"};

    /** {@link #index} of the "Your sky" wings is this plus the number of their sky. */
    private static final int SKY_WINGS = 100;

    static int index(String[] keys, String key) {
        if (key == null) return -1;
        if (keys == WING_KEYS && SkyArt.of(key) >= 0) return SKY_WINGS + SkyArt.of(key);
        for (int i = 0; i < keys.length; i++) if (key.equals(keys[i])) return i;
        return -1;
    }

    private static final int FIRE_FRAMES = 32, FIRE_FPS = 16, CAT_FINE = 8;
    private static int[] fire, cat;

    /** How many times as fine as 64 x 32 a sheet from {@link #cape} is. */
    static int fine(int[] sheet) { return sheet == null ? 1 : Math.max(1, (int) Math.round(Math.sqrt(sheet.length / 2048.0))); }

    /** The picture /assets/krovex-cape-{@code name}.png as pixels; null when it is not there or has another size. */
    private static int[] picture(String name, int w, int h) {
        try (java.io.InputStream in = OutfitArt.class.getResourceAsStream("/assets/krovex-cape-" + name + ".png")) {
            java.awt.image.BufferedImage p = in == null ? null : javax.imageio.ImageIO.read(in);
            return p == null || p.getWidth() != w || p.getHeight() != h ? null : p.getRGB(0, 0, w, h, null, 0, w);
        } catch (java.io.IOException e) {
            return null;
        }
    }

    /** The Fire Cape at a moment: see-through between the flames, on both sides alike (like Capes.fire in the game). */
    private static int[] fire(float time) {
        if (fire == null) fire = picture("fire", FIRE_FRAMES * 10, 16);
        if (fire == null) return null;
        int frame = Math.floorMod(Math.round(time * FIRE_FPS), FIRE_FRAMES);
        int[] img = new int[64 * 32];
        for (int y = 0; y < 16; y++) for (int x = 0; x < 10; x++) {
            int c = fire[y * FIRE_FRAMES * 10 + frame * 10 + x], at = (1 + y) * 64;
            if (c >>> 24 < 128) continue;
            c |= 0xFF000000;
            img[at + 1 + x] = c;
            img[at + 21 - x] = 0xFF000000 | mix(c & 0xFFFFFF, 0, .25f);
            if (x == 0) img[at] = c;
            if (x == 9) img[at + 11] = c;
            if (y == 0) img[1 + x] = c;
        }
        return img;
    }

    /** The Cat Cape, CAT_FINE times as fine as the others (like Capes.cat in the game). */
    private static int[] cat() {
        if (cat != null) return cat;
        int k = CAT_FINE, w = 10 * k, h = 16 * k, all = 64 * k;
        int[] face = picture("cat", w, h);
        if (face == null) return null;
        int[] img = new int[all * 32 * k];
        for (int y = 0; y < 32 * k; y++) for (int x = 0; x < all; x++) img[y * all + x] = 0xFF000000 | cloth(x, y);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            img[(k + y) * all + k + x] = 0xFF000000 | face[y * w + x];
            img[(k + y) * all + 12 * k + x] = 0xFF000000 | mix(cloth(x, y), 0, .22f);
        }
        return cat = img;
    }

    private static int cloth(int x, int y) { return Math.floorMod(x + y, 14) < 2 ? 0xEFD3CF : 0xE3BEBA; }

    /**
     * A 64 x 32 cape sheet (ARGB), or that {@link #fine} times as fine, for a cape key ("custom-rrggbb" and "sky-name" too);
     * {@code time} in seconds; null = unknown key. Not to be written to.
     */
    static int[] cape(String key, float time) {
        if ("fire".equals(key)) return fire(time);
        if ("cat".equals(key)) return cat();
        if (SkyArt.of(key) >= 0) return SkyArt.cape(SkyArt.of(key), 1);
        int style, accent = ACCENT;
        if (key != null && key.matches("custom-[0-9a-f]{6}")) { style = 12; accent = Integer.parseInt(key.substring(7), 16); }
        else style = index(CAPE_KEYS, key);
        if (style < 0) return null;
        int[] img = new int[64 * 32];
        paint(img, style, accent, time);
        return img;
    }

    static boolean animated(String key) { return index(CAPE_KEYS, key) >= FIRST_ANIMATED; }

    /** Pet boxes and how the pet sits: {bob, yaw, squash, roll} in pixels / degrees. */
    static float[] pet(int pet, float age, List<float[]> boxes) {
        float bob = 0, yaw = (float) Math.sin(age * .045f + pet) * 12, squash = 0, roll = 0;
        switch (pet) {
            case 1 -> { slime(boxes); squash = (float) Math.sin(age * .16f) * .07f; yaw *= .4f; }
            case 2 -> cat(boxes, age);
            case 3 -> bird(boxes, age);
            case 4 -> { ghost(boxes, age); bob = 1.6f + (float) Math.sin(age * .09f) * .7f;  }
            case 5 -> robot(boxes, age);
            case 6 -> { miniK(boxes); bob = 1.2f + (float) Math.sin(age * .1f) * .5f; yaw = (float) Math.sin(age * .05f) * 28; }
            case 7 -> dragon(boxes, age);
            case 8 -> { bee(boxes, age); bob = 2.2f + (float) Math.sin(age * .13f) * .8f; }
            case 9 -> fox(boxes, age);
            case 11 -> { duck(boxes, age); roll = (float) Math.sin(age * .12f) * 4; yaw *= .8f; }
            default -> { penguin(boxes, age); roll = (float) Math.sin(age * .14f) * 6; yaw *= .5f; }
        }
        return new float[] {bob, yaw, squash, roll};
    }

    private static final String[] K = {
            "..........",
            "..........",
            "..##...##.",
            "..##..##..",
            "..##.##...",
            "..####....",
            "..###.....",
            "..####....",
            "..##.##...",
            "..##..##..",
            "..##...##.",
            "..........",
            "..........",
            "..........",
            "..........",
            ".........."};

    private static void paint(int[] img, int style, int accent, float time) {
        int top, bottom, mark;
        switch (style) {
            case 1 -> { top = mix(accent, 0xFFFFFF, .15f); bottom = mix(accent, 0x000000, .55f); mark = 0xFFFFFF; }
            case 2 -> { top = 0x1A2350; bottom = 0x05060F; mark = 0xC9D6FF; }
            case 3 -> { top = 0x1BD6A0; bottom = 0x24145A; mark = 0xE8FFF6; }
            case 4 -> { top = 0xFFB347; bottom = 0x8A1410; mark = 0xFFF1D6; }
            case 5 -> { top = 0xE6E6E6; bottom = 0x2A2A2A; mark = 0x111111; }
            case 6 -> { top = 0xFF9A3D; bottom = 0xE0407F; mark = 0xFFF6E6; }                  // sunset
            case 7 -> { top = 0x2EC4B6; bottom = 0x0B2A6B; mark = 0xE6FFFB; }                  // ocean
            case 8 -> { top = 0x6FCF5A; bottom = 0x0F3D1E; mark = 0xF2FFE8; }                  // forest
            case 9 -> { top = 0x2A0F4F; bottom = 0x05030F; mark = 0xFFFFFF; }                  // galaxy
            case 10 -> { top = 0x8A4FFF; bottom = 0x6D34E0; mark = 0xFFFFFF; }                 // stripes
            case 11 -> { top = 0xFFE27A; bottom = 0xC8920F; mark = 0x5A3A00; }                 // gold
            case 12 -> {                                                                       // custom: accent = the colour
                int lum = (((accent >> 16) & 255) * 299 + ((accent >> 8) & 255) * 587 + (accent & 255) * 114) / 1000;
                top = mix(accent, 0xFFFFFF, .18f);
                bottom = mix(accent, 0x000000, .5f);
                mark = lum > 170 ? 0x111111 : 0xFFFFFF;
            }
            case 13 -> { top = 0x171A2C; bottom = 0x0B0D16; mark = 0xC4B5FD; }                 // nightfall
            case 14 -> { top = 0xFF9EC4; bottom = 0x5A1A3A; mark = 0xFFF0F6; }                 // sakura
            case 15 -> { top = 0x0E0E10; bottom = 0x1E0E0E; mark = 0xFF3B30; }                 // obsidian
            case 16 -> { top = 0xEEF9FF; bottom = 0x74C6FF; mark = 0x0E1722; }                 // arctic
            case 17 -> { top = 0x140A1C; bottom = 0x060208; mark = 0xFF3DDB; }                 // neon
            case 18 -> { top = 0x1E3A8A; bottom = 0x0A1433; mark = 0xFFC53D; }                 // royal
            case 19 -> { top = 0x0B1236; bottom = 0x1C0B36; mark = 0xFFD98A; }                 // starfall
            case 20 -> { top = 0xFF4FD8; bottom = 0x3D1A8A; mark = 0xFFFFFF; }                 // flow (the gradient is replaced)
            case 21 -> {                                                                       // pulse: the K glows
                float p = .5f + .5f * (float) Math.sin(time * 2 * Math.PI * .7);
                top = mix(0x24104F, 0x3A1A78, p);
                bottom = 0x0A0618;
                mark = mix(0xB98CFF, 0xFFFFFF, p);
            }
            case 22 -> { top = 0x6A1BD6; bottom = 0x1A0638; mark = 0xFFFFFF; }                 // plasma (pattern replaces it)
            case 23 -> { top = 0x2A0612; bottom = 0x4A0C0A; mark = 0xFFF1D6; }                 // lava lamp
            case 24 -> { top = 0x0A1030; bottom = 0x02040E; mark = 0xE6FDFF; }                 // voltage
            default -> { top = 0xC4B5FD; bottom = 0x4C1D95; mark = 0xFFFFFF; }
        }
        float pulse = .5f + .5f * (float) Math.sin(time * 2 * Math.PI * .7);
        java.util.Random rnd = new java.util.Random(style * 31L + 7);
        for (int y = 0; y < 32; y++) for (int x = 0; x < 64; x++) {
            float t = Math.min(1f, Math.max(0f, (y - 1) / 16f));
            int c = mix(top, bottom, t);
            if (style == 2 && rnd.nextInt(14) == 0) c = mix(c, 0xFFFFFF, .7f);                 // stars
            if (style == 3) c = mix(c, 0x7CFFCB, (float) Math.max(0, Math.sin((x + y * .6) * .7)) * .25f);
            if (style == 6) c = mix(c, 0xFFE08A, (float) Math.max(0, 1 - Math.abs(y - 5) / 2.5) * .35f);   // sun band
            if (style == 7) c = mix(c, 0xB8FFF4, (float) Math.max(0, Math.sin(y * 1.25 + Math.sin(x * .9) * 1.2)) * .22f);
            if (style == 8) {                                                                  // leaves
                int r = rnd.nextInt(6);
                if (r == 0) c = mix(c, 0xB6F09A, .35f);
                else if (r == 1) c = mix(c, 0x0A2A14, .35f);
            }
            if (style == 9) {                                                                  // nebula + stars
                c = mix(c, 0xB44CFF, (float) Math.max(0, Math.sin(x * .55 + y * .35)) * .3f);
                int r = rnd.nextInt(12);
                if (r == 0) c = mix(c, 0xFFFFFF, .85f);
                else if (r == 1) c = mix(c, 0xFF9BE8, .45f);
            }
            if (style == 10 && Math.floorMod(x + y, 6) < 3) c = mix(0x241353, 0x12082E, t);    // diagonal bands
            if (style == 11) c = mix(c, 0xFFF6C8, (float) Math.max(0, Math.sin((x - y) * .8)) * .3f);       // sheen
            if (style == 13) {                                                                 // violet glow line + sparse stars
                c = mix(c, 0xA78BFA, (float) Math.max(0, 1 - Math.abs(y - 13) / 2.5) * .4f);
                if (rnd.nextInt(22) == 0) c = mix(c, 0xDFE4F5, .5f);
            }
            if (style == 14) {                                                                 // petals
                int r = rnd.nextInt(9);
                if (r == 0) c = mix(c, 0xFFD6E8, .55f);
                else if (r == 1) c = mix(c, 0x8C2E4A, .3f);
            }
            if (style == 15) {                                                                 // red glow from below + slash
                c = mix(c, 0xFF3B30, t * t * .45f);
                if (x >= 1 && x <= 10 && y >= 1 && y <= 16 && Math.abs((x - y * 0.6) - 3) < 0.8) c = mix(c, 0x8C1A14, .55f);   // dark slash, under the K
            }
            if (style == 16) {                                                                 // frost sheen + specks
                c = mix(c, 0xFFFFFF, (float) Math.max(0, Math.sin((x + y) * .9)) * .25f);
                if (rnd.nextInt(10) == 0) c = mix(c, 0xA8E6FF, .4f);
            }
            if (style == 17 && y % 3 == 0) c = mix(c, 0xFF3DDB, .22f);                         // scanlines
            if (style == 18) c = mix(c, 0x3B5BC8, (float) Math.max(0, Math.sin((x - y) * .8)) * .15f);     // sheen
            if (style == 19) c = starfall(c, x, y, time, rnd.nextInt(16));
            if (style == 20) {                                                                 // colours flowing diagonally
                float hue = (float) (x * .035 + y * .045 - time * .18);
                c = hsv(hue - (float) Math.floor(hue), .72f, .97f - .38f * t);
                c = mix(c, 0xFFFFFF, (float) Math.max(0, Math.sin((x + y) * .5 - time * 3.2)) * .12f);
            }
            if (style == 21) {                                                                 // light from behind the K
                float dx = (x - 5.5f) / 6f, dy = (y - 8f) / 9f;
                c = mix(c, 0x8A4FFF, Math.max(0, 1 - (float) Math.sqrt(dx * dx + dy * dy)) * (.12f + .3f * pulse));
            }
            if (style >= FIRST_SHADER) c = shader(style, x, y, time);
            img[(y) * 64 + (x)] = 0xFF000000 | c;
        }
        // The outside face (what players behind you see) is the 10 x 16 region at (1,1), read upright from behind; it
        // gets a thin light hem and the K. The inside face (12,1) faces your back: plain and a little darker, no K
        // (a K there showed mirrored / upside down whenever the cape flipped up).
        for (int y = 1; y <= 16; y++) for (int x = 12; x < 22; x++) img[(y) * 64 + (x)] = 0xFF000000 | mix(img[(y) * 64 + (x)] & 0xFFFFFF, 0, .25f);
        for (int i = 0; i < 10; i++) img[(16) * 64 + (1 + i)] = 0xFF000000 | mix(bottom, mark, .35f);
        int trim = style == 11 ? 0xFF7A5200 : style == 17 ? 0xFF8A1F78 : style == 18 ? 0xFF9C7A22 : 0;   // dimmer than the K so it stands out
        if (trim != 0) {                                                                       // trim round the face (gold / neon / royal)
            for (int i = 0; i < 10; i++) { img[(1) * 64 + (1 + i)] = trim; img[(16) * 64 + (1 + i)] = trim; }
            for (int y = 1; y <= 16; y++) { img[(y) * 64 + (1)] = trim; img[(y) * 64 + (10)] = trim; }
        }
        if (style == 21) {                                                                     // Pulse: a glow round the K
            for (int y = 0; y < 16; y++) for (int x = 0; x < 10; x++) {
                if (K[y].charAt(x) == '#') continue;
                int near = 9;
                for (int ky = Math.max(0, y - 2); ky <= Math.min(15, y + 2); ky++)
                    for (int kx = Math.max(0, x - 2); kx <= Math.min(9, x + 2); kx++)
                        if (K[ky].charAt(kx) == '#') near = Math.min(near, Math.max(Math.abs(kx - x), Math.abs(ky - y)));
                if (near > 2 || y + 2 > 16) continue;
                float k = near == 1 ? .22f + .5f * pulse : .08f + .24f * pulse;
                int px = 1 + x, py = 2 + y;
                img[(py) * 64 + (px)] = 0xFF000000 | mix(img[(py) * 64 + (px)] & 0xFFFFFF, 0xB78CFF, k);
            }
        }
        if (style >= FIRST_SHADER) {                                                           // shader capes: a dark rim keeps the K readable
            for (int y = 0; y < 16; y++) for (int x = 0; x < 10; x++) {
                if (K[y].charAt(x) == '#' || y + 2 > 16) continue;
                boolean near = false;
                for (int ky = Math.max(0, y - 1); ky <= Math.min(15, y + 1) && !near; ky++)
                    for (int kx = Math.max(0, x - 1); kx <= Math.min(9, x + 1); kx++)
                        if (K[ky].charAt(kx) == '#') { near = true; break; }
                if (!near) continue;
                int px = 1 + x, py = 2 + y;
                img[(py) * 64 + (px)] = 0xFF000000 | mix(img[(py) * 64 + (px)] & 0xFFFFFF, style == 23 ? 0x1E0306 : 0x000000, .55f);
            }
        }
        for (int y = 0; y < 16; y++) for (int x = 0; x < 10; x++)
            if (K[y].charAt(x) == '#') img[(1 + y + 1) * 64 + (1 + x)] = 0xFF000000 | mark;
    }

    private static int mix(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return r << 16 | g << 8 | bl;
    }
    private static int starfall(int c, int x, int y, float time, int r) {
        if (r == 0) c = mix(c, 0xC9D6FF, .2f + .25f * (float) (.5 + .5 * Math.sin(time * 3 + x * 1.7 + y)));
        int fy = Math.floorMod(y - 1, 16);
        for (int layer = 0; layer < 2; layer++) {
            int h = x * 374761393 + layer * 668265263 + 12345;
            h = (h ^ (h >>> 13)) * 1274126177;
            h ^= h >>> 16;
            if (Math.floorMod(h, layer == 0 ? 2 : 3) != 0) continue;           // half / a third of the columns
            float speed = layer == 0 ? 2.2f + (h >>> 8 & 7) * .15f : 4.5f + (h >>> 12 & 7) * .3f;
            float head = ((h >>> 4 & 15) + time * speed) % 16f;
            float d = head - fy;
            if (d < 0) d += 16;                                               // how far above the head this pixel is
            float v = d < 1 ? 1 : Math.max(0, 1 - (d - 1) / (layer == 0 ? 1.8f : 3.2f)) * .55f;
            if (v > 0) c = mix(c, layer == 0 ? 0xBFD0FF : 0xFFFFFF, v * (layer == 0 ? .6f : .95f));
        }
        return c;
    }
    static int shader(int style, int x, int y, float time) {
        double lx = x >= 12 && x < 23 ? x - 11 : x;                     // inside face: same pattern as the outside one
        double ly = y;
        double t = time;
        switch (style) {
            case 22 -> {                                                   // Plasma: interfering waves, violet to pink to cyan
                double u = lx / 5.0, v = ly / 5.0;
                double cx = 1.1 + Math.sin(t * .53) * 1.2, cy = 1.7 + Math.cos(t * .41) * 1.6;
                double a = Math.sin(u * 1.4 + t * 1.15) + Math.sin(v * 1.2 - t * .9)
                        + Math.sin((u + v) * 1.05 + t * .7)
                        + Math.sin(Math.sqrt((u - cx) * (u - cx) + (v - cy) * (v - cy)) * 2.6 - t * 1.7);
                double n = a * .125 + .5;                                  // 0..1
                double ph = n * 1.6 + t * .07;                             // the palette drifts slowly too
                ph -= Math.floor(ph);
                int c = ramp(ph, new int[] {0x1A0638, 0x5B16C9, 0xD62AD0, 0xFF5FA8, 0x3DD8FF, 0x2A3BD9, 0x1A0638});
                double glow = smooth(.78, 1.0, n);                         // hot crests
                return mix(c, 0xFFF2FF, (float) (glow * .55));
            }
            case 23 -> {                                                   // Lava Lamp: blobs rising through dark red wax
                double f = 0;
                for (int i = 0; i < 6; i++) {
                    double speed = 1.3 + i * .37;
                    double bx = 5.5 + Math.sin(t * (.35 + i * .07) + i * 2.1) * (2.4 + (i & 1));
                    double rise = (t * speed + i * 4.7) % 24.0;
                    double by = 19 - rise;                                 // from below the hem to above the top
                    double r = 1.6 + (i % 3) * .42 + Math.sin(t * .9 + i) * .2;
                    double dx = lx - bx, dy = (ly - by) * .85;
                    f += r * r / (dx * dx + dy * dy + .3);
                }
                double h = Math.clamp((ly - 1) / 16.0, 0, 1);
                int bg = mix(0x22040E, 0x4A0B08, (float) h);
                bg = mix(bg, 0xA8200E, (float) (smooth(.25, 1.05, f) * .6));      // glow round the blobs
                double body = smooth(1.0, 1.4, f);                         // soft blob edge
                int blob = mix(0xFF5A14, 0xFFD25A, (float) Math.clamp((f - 1.1) / 2.2, 0, 1));
                blob = mix(blob, 0xFFF4C8, (float) smooth(3.0, 6.0, f));   // white-hot cores
                return mix(bg, blob, (float) body);
            }
            default -> {                                                   // Voltage: neon wave lines rising, a pulse sweeping down
                double h = Math.clamp((ly - 1) / 16.0, 0, 1);
                int c = mix(0x0A1238, 0x03050F, (float) h);
                double pulseY = (t * 8.0) % 26.0 - 4.0;
                double band = Math.exp(-(ly - pulseY) * (ly - pulseY) / 5.0);
                c = mix(c, 0x1A36C8, (float) (band * .35));
                double scroll = t * 2.2;                                   // the lines drift up the cape
                int[] hues = {0x3DE7FF, 0x4F6BFF, 0xC85CFF};
                for (int k = -1; k < 6; k++) {
                    double base = k * 4.0 + 2.0 - (scroll % 4.0);
                    int line = Math.floorMod(k + (int) Math.floor(scroll / 4.0), 3);
                    double y0 = base + Math.sin(lx * .85 - t * 4.6 + line * 2.1) * 1.1
                            + Math.sin(lx * 1.9 + t * 7.3 + line) * .3;
                    double d = Math.abs(ly - y0);
                    double amp = .75 + .25 * Math.sin(t * 9.0 + line * 1.7) + band * .4;
                    c = add(c, hues[line], (Math.exp(-d * 1.2) * .35 + Math.exp(-d * d * 2.2) * 1.15) * amp);
                }
                return c;
            }
        }
    }
    private static int add(int c, int light, double k) {
        int r = (int) Math.min(255, ((c >> 16) & 255) + ((light >> 16) & 255) * k);
        int g = (int) Math.min(255, ((c >> 8) & 255) + ((light >> 8) & 255) * k);
        int b = (int) Math.min(255, (c & 255) + (light & 255) * k);
        return r << 16 | g << 8 | b;
    }
    private static double smooth(double a, double b, double x) {
        double k = Math.clamp((x - a) / (b - a), 0, 1);
        return k * k * (3 - 2 * k);
    }
    private static int ramp(double p, int[] stops) {
        double s = Math.clamp(p, 0, 1) * (stops.length - 1);
        int i = Math.min(stops.length - 2, (int) s);
        double k = s - i;
        k = k * k * (3 - 2 * k);
        return mix(stops[i], stops[i + 1], (float) k);
    }
    private static int hsv(float h, float s, float v) {
        float r = Math.abs(h * 6 - 3) - 1, g = 2 - Math.abs(h * 6 - 2), b = 2 - Math.abs(h * 6 - 4);
        r = v * (1 - s + s * Math.clamp(r, 0, 1));
        g = v * (1 - s + s * Math.clamp(g, 0, 1));
        b = v * (1 - s + s * Math.clamp(b, 0, 1));
        return Math.round(r * 255) << 16 | Math.round(g * 255) << 8 | Math.round(b * 255);
    }

    static void box(List<float[]> out, float x0, float y0, float z0, float x1, float y1, float z1, int rgb) {
        out.add(new float[] {x0, y0, z0, x1, y1, z1, Float.intBitsToFloat(0xFF000000 | rgb)});
    }

    static void wing(int style, List<float[]> b) {
        if (style >= SKY_WINGS) { SkyArt.wing(style - SKY_WINGS, b); return; }
        int accent = ACCENT;
        switch (style) {
            case 2 -> {          // dragon: dark bones with purple membrane panels
                int bone = 0x1B1024, skin = 0x4A1F6E, edge = 0x7C3AED;
                box(b, 0, -.5f, 0, 13, 1, .9f, bone);
                for (int k = 0; k < 4; k++) {
                    float x0 = 1 + k * 3.2f, len = 11 - k * 1.6f;
                    box(b, x0, 1, .3f, x0 + 3.2f, 1 + len, .6f, k % 2 == 0 ? skin : mix(skin, 0, .2f));
                    box(b, x0 + 3f, 0, .2f, x0 + 3.5f, 1 + len + .8f, .7f, bone);
                    box(b, x0, 1 + len - .5f, .25f, x0 + 3.2f, 1 + len, .65f, edge);
                }
                box(b, 13, -1.5f, .1f, 14.2f, .5f, .8f, bone);          // claw
            }
            case 4 -> {          // butterfly: an upper and a lower lobe with spots
                int main = 0x7C3AED, light = 0xC4B5FD, dot = 0xFFE15A, rim = 0x1A0B3D;
                box(b, 0, -9, .3f, 10, 1, .6f, main);
                box(b, 1, -8, .25f, 9, 0, .65f, light);
                box(b, 3, -6, .2f, 5, -4, .7f, dot);
                box(b, 6.5f, -4, .2f, 8, -2.5f, .7f, dot);
                box(b, 9.6f, -9, .2f, 10.4f, 1, .7f, rim);
                box(b, 0, 1, .3f, 7, 8, .6f, main);
                box(b, .8f, 1.8f, .25f, 6.2f, 7.2f, .65f, light);
                box(b, 3, 4, .2f, 4.5f, 5.5f, .7f, dot);
            }
            default -> {         // angel (1) and theme colour (3): bone and layered feathers
                int top = style == 3 ? mix(accent, 0xFFFFFF, .15f) : 0xFFFFFF;
                int deep = style == 3 ? mix(accent, 0x000000, .35f) : 0xDDE3F0;
                box(b, 0, -.5f, 0, 14, 1.6f, 1, top);
                float[] len = {7, 9.5f, 11, 11.5f, 10.5f, 8.5f};
                for (int k = 0; k < len.length; k++) {
                    float x0 = .4f + k * 2.3f;
                    box(b, x0, 1, .15f, x0 + 2.7f, 1 + len[k], .85f, k % 2 == 0 ? top : deep);
                }
                box(b, 13.2f, -1.2f, .1f, 15.5f, 3.5f, .9f, deep);      // tip
            }
        }
    }

    static void hat(int style, float age, boolean helmet, List<float[]> b) {
        float lift = helmet ? -1.2f : 0;                    // sit on top of a helmet
        switch (style) {
            case 1 -> {          // top hat
                box(b, -5.2f, -8.7f + lift, -5.2f, 5.2f, -8f + lift, 5.2f, 0x141414);
                box(b, -3.6f, -10.2f + lift, -3.6f, 3.6f, -8.7f + lift, 3.6f, 0x7F1D1D);
                box(b, -3.5f, -15.5f + lift, -3.5f, 3.5f, -10.2f + lift, 3.5f, 0x1A1A1A);
            }
            case 2 -> {          // crown: gold ring with points and gems
                int gold = 0xF5C542, dark = 0xC9971C;
                float y0 = -10.2f + lift, y1 = -8f + lift, r = 4.4f, t = .7f;
                box(b, -r, y0, -r, r, y1, -r + t, gold);
                box(b, -r, y0, r - t, r, y1, r, gold);
                box(b, -r, y0, -r, -r + t, y1, r, dark);
                box(b, r - t, y0, -r, r, y1, r, dark);
                float[] at = {-r, 0, r};
                for (float px : at) for (float pz : at) {
                    if (px == 0 && pz == 0) continue;
                    if (px != -r && px != r && pz != -r && pz != r) continue;
                    float cx = Math.clamp(px, -r + .35f, r - .35f), cz = Math.clamp(pz, -r + .35f, r - .35f);
                    box(b, cx - .5f, y0 - 1.8f, cz - .5f, cx + .5f, y0, cz + .5f, gold);
                }
                box(b, -.8f, y0 + .5f, -r - .15f, .8f, y1 - .5f, -r + .2f, 0xE0245E);
                box(b, -.8f, y0 + .5f, r - .2f, .8f, y1 - .5f, r + .15f, 0x2563EB);
            }
            case 3 -> {          // bandana: forehead band and a knot with two tails at the back
                int red = 0xC81E3A, dark = 0x8E1428;
                box(b, -4.45f, -7.6f + lift, -4.45f, 4.45f, -5.9f + lift, 4.45f, red);
                box(b, -1.2f, -7.4f + lift, 4.45f, 1.2f, -5.6f + lift, 5.4f, dark);
                box(b, -1.3f, -5.6f + lift, 4.6f, -.2f, -2.4f + lift, 5.2f, red);
                box(b, .3f, -5.6f + lift, 4.6f, 1.4f, -3f + lift, 5.2f, red);
            }
            default -> {         // halo: a ring of small boxes that bobs and turns
                float y = -11.5f + lift + (float) Math.sin(age * .08f) * .4f;
                int n = 14;
                float rr = 4.6f, spin = age * .03f;
                for (int i = 0; i < n; i++) {
                    double a = spin + i * Math.PI * 2 / n;
                    float cx = (float) Math.cos(a) * rr, cz = (float) Math.sin(a) * rr;
                    box(b, cx - .75f, y - .45f, cz - .75f, cx + .75f, y + .45f, cz + .75f, i % 2 == 0 ? 0xFFE98A : 0xFFD44A);
                }
            }
        }
    }

    private static void b(List<float[]> out, float x0, float y0, float z0, float x1, float y1, float z1, int rgb) {
        box(out, Math.min(x0, x1), Math.min(y0, y1), Math.min(z0, z1), Math.max(x0, x1), Math.max(y0, y1), Math.max(z0, z1), rgb);
    }

    private static void slime(List<float[]> o) {
        int green = 0x6FCF5B, lightG = 0x93E57E, dark = 0x1E3A1A;
        b(o, -3, -5, -3, 3, 0, 3, green);
        b(o, -2.4f, -5.35f, -2.4f, 2.4f, -5, 2.4f, lightG);
        b(o, -2.1f, -3.7f, -3.2f, -.9f, -2.5f, -3, dark);
        b(o, .9f, -3.7f, -3.2f, 2.1f, -2.5f, -3, dark);
        b(o, -.7f, -1.7f, -3.2f, .7f, -1.2f, -3, dark);
    }

    private static void cat(List<float[]> o, float age) {
        int fur = 0xE8943A, pale = 0xFFF1DC, dark = 0xB86A1E, eye = 0x3FBF5A, nose = 0xF29BB0;
        b(o, -1.8f, -3.6f, -1.4f, 1.8f, 0, 2.6f, fur);                   // body, sitting
        b(o, -1.1f, -2.6f, -1.6f, 1.1f, 0, -1.4f, pale);                  // chest
        b(o, -2.3f, -7.1f, -3, 2.3f, -3.6f, .7f, fur);                    // head
        b(o, -2.3f, -8.3f, -1.6f, -1, -7.1f, -.5f, dark);                 // ears
        b(o, 1, -8.3f, -1.6f, 2.3f, -7.1f, -.5f, dark);
        b(o, -1.7f, -6, -3.15f, -.8f, -5.1f, -3, eye);
        b(o, .8f, -6, -3.15f, 1.7f, -5.1f, -3, eye);
        b(o, -1, -4.9f, -3.3f, 1, -3.8f, -3, pale);                       // muzzle
        b(o, -.35f, -4.9f, -3.45f, .35f, -4.4f, -3.3f, nose);
        float sway = (float) Math.sin(age * .12f);                        // tail: three pieces that sway
        for (int k = 0; k < 3; k++) {
            float x = sway * k * .55f;
            b(o, x - .5f, -1.2f - k * 1.3f, 2.6f + k * .5f, x + .5f, .1f - k * 1.3f, 3.6f + k * .5f, k == 2 ? dark : fur);
        }
    }

    private static void bird(List<float[]> o, float age) {
        int blue = 0x3BA7F0, deep = 0x1F6FC2, belly = 0xDDF1FF, beak = 0xF7A531, dark = 0x10202E;
        b(o, -1.7f, -4, -2, 1.7f, -.7f, 2, blue);                         // body
        b(o, -1.1f, -3.2f, -2.2f, 1.1f, -.9f, -2, belly);
        b(o, -1.5f, -6.4f, -2.7f, 1.5f, -4, .1f, blue);                   // head
        b(o, -.5f, -5.3f, -3.8f, .5f, -4.6f, -2.7f, beak);
        b(o, -1.65f, -5.8f, -1.9f, -1.5f, -5.1f, -1.2f, dark);            // eyes on the sides
        b(o, 1.5f, -5.8f, -1.9f, 1.65f, -5.1f, -1.2f, dark);
        float flap = Math.max(0, (float) Math.sin(age * .07f) - .75f) * 4;   // mostly folded, a quick flutter now and then
        float lift = flap * (.5f + .5f * (float) Math.sin(age * 1.6f)) * 1.6f;
        b(o, -2.3f - lift * .5f, -3.7f - lift, -1.4f, -1.7f, -1.3f - lift, 1.6f, deep);
        b(o, 1.7f, -3.7f - lift, -1.4f, 2.3f + lift * .5f, -1.3f - lift, 1.6f, deep);
        b(o, -.9f, -1.8f, 2, .9f, -1.2f, 3.8f, deep);                     // tail
        b(o, -.9f, -.7f, -.4f, -.4f, 0, .1f, beak);                       // feet
        b(o, .4f, -.7f, -.4f, .9f, 0, .1f, beak);
    }

    private static void ghost(List<float[]> o, float age) {
        int white = 0xF4F6FF, shade = 0xCDD3EE, dark = 0x1B1B2E;
        b(o, -2.3f, -6.2f, -2.3f, 2.3f, -1.2f, 2.3f, white);
        b(o, -1.9f, -6.6f, -1.9f, 1.9f, -6.2f, 1.9f, white);
        int step = (int) (age * .12f) & 1;                                // the ragged hem flickers
        for (int i = 0; i < 4; i++) {
            float x0 = -2.3f + i * 1.15f;
            float len = ((i + step) & 1) == 0 ? 1.1f : .5f;
            b(o, x0, -1.2f, -2.3f, x0 + 1.15f, -1.2f + len, 2.3f, ((i + step) & 1) == 0 ? white : shade);
        }
        b(o, -1.5f, -4.9f, -2.45f, -.6f, -3.6f, -2.3f, dark);
        b(o, .6f, -4.9f, -2.45f, 1.5f, -3.6f, -2.3f, dark);
        b(o, -.5f, -3, -2.45f, .5f, -2.3f, -2.3f, dark);
    }

    private static void robot(List<float[]> o, float age) {
        int body = 0x8E97A8, head = 0xC3CAD6, visor = 0x10202E, eye = 0x38E1FF, bolt = 0x5B6474;
        b(o, -2, -3.2f, -1.6f, 2, 0, 1.6f, body);
        b(o, -.9f, -2.4f, -1.75f, .9f, -1, -1.6f, bolt);                  // chest plate
        b(o, -2.8f, -2.9f, -.6f, -2, -.8f, .6f, bolt);                    // arms
        b(o, 2, -2.9f, -.6f, 2.8f, -.8f, .6f, bolt);
        b(o, -2.5f, -6.8f, -2.2f, 2.5f, -3.4f, 2.2f, head);
        b(o, -2, -6, -2.35f, 2, -4.4f, -2.2f, visor);
        boolean blink = ((int) age) % 70 < 3;
        if (!blink) {
            b(o, -1.5f, -5.7f, -2.45f, -.6f, -4.8f, -2.35f, eye);
            b(o, .6f, -5.7f, -2.45f, 1.5f, -4.8f, -2.35f, eye);
        }
        b(o, -.25f, -8.3f, -.25f, .25f, -6.8f, .25f, bolt);               // antenna with a blinking lamp
        b(o, -.6f, -9.3f, -.6f, .6f, -8.3f, .6f, ((int) (age / 12)) % 2 == 0 ? 0xFF4A4A : 0x7A1F1F);
    }

    private static void dragon(List<float[]> o, float age) {
        int green = 0x3FAE6A, deep = 0x2A7F52, belly = 0xE8D58A, horn = 0xF2EBD0, eye = 0xFFD23A, dark = 0x14261B;
        b(o, -1.7f, -3.4f, -1.6f, 1.7f, 0, 2.4f, green);                  // body
        b(o, -1.1f, -2.6f, -1.8f, 1.1f, 0, -1.6f, belly);
        b(o, -1.5f, -6.4f, -3.4f, 1.5f, -3.4f, -.4f, green);              // head
        b(o, -1.1f, -5, -4.8f, 1.1f, -3.7f, -3.4f, deep);                 // snout
        b(o, -.9f, -4.9f, -4.9f, -.5f, -4.5f, -4.8f, dark);               // nostrils
        b(o, .5f, -4.9f, -4.9f, .9f, -4.5f, -4.8f, dark);
        b(o, -1.6f, -5.8f, -3, -1.5f, -5, -2.2f, eye);                    // eyes on the sides
        b(o, 1.5f, -5.8f, -3, 1.6f, -5, -2.2f, eye);
        b(o, -1.3f, -7.8f, -1.2f, -.7f, -6.4f, -.6f, horn);               // horns
        b(o, .7f, -7.8f, -1.2f, 1.3f, -6.4f, -.6f, horn);
        for (int k = 0; k < 3; k++)                                       // back spikes
            b(o, -.3f, -4.2f, -.6f + k * 1.1f, .3f, -3.4f, k * 1.1f, deep);
        float flap = (float) Math.sin(age * .18f) * 1.2f;                 // wings: slow beats
        b(o, -5.2f, -5.2f - flap, .2f, -1.7f, -2.6f, .7f, deep);
        b(o, 1.7f, -5.2f - flap, .2f, 5.2f, -2.6f, .7f, deep);
        b(o, -5.2f, -5.6f - flap, .1f, -4.6f, -2.2f - flap * .5f, .8f, dark);
        b(o, 4.6f, -5.6f - flap, .1f, 5.2f, -2.2f - flap * .5f, .8f, dark);
        float sway = (float) Math.sin(age * .1f);                         // tail: three pieces, the tip is a spade
        for (int k = 0; k < 3; k++) {
            float x = sway * k * .5f;
            b(o, x - .6f + k * .1f, -1.6f, 2.4f + k * 1.2f, x + .6f - k * .1f, -.4f, 3.6f + k * 1.2f, k == 2 ? deep : green);
        }
    }

    private static void bee(List<float[]> o, float age) {
        int yellow = 0xF7C531, black = 0x2A1F10, wing = 0xEAF6FF, eye = 0x0E0A06;
        for (int k = 0; k < 5; k++)                                       // striped body, front to back
            b(o, -2, -4, -2.5f + k, 2, -1, -1.5f + k, k % 2 == 0 ? yellow : black);
        b(o, -1.8f, -3.9f, -3.5f, 1.8f, -1.2f, -2.5f, yellow);            // face
        b(o, -1.5f, -3.4f, -3.65f, -.7f, -2.4f, -3.5f, eye);
        b(o, .7f, -3.4f, -3.65f, 1.5f, -2.4f, -3.5f, eye);
        b(o, -1, -5.2f, -3.6f, -.7f, -3.9f, -3.3f, black);                // feelers
        b(o, .7f, -5.2f, -3.6f, 1, -3.9f, -3.3f, black);
        b(o, -.3f, -2.8f, 2.5f, .3f, -2.2f, 3.4f, black);                 // sting
        float beat = (float) Math.sin(age * 2.6f) * 1.3f;                 // wings: fast beats
        b(o, -4.4f, -4.9f - beat, -1.2f, -1, -4.5f, 1.2f, wing);
        b(o, 1, -4.9f - beat, -1.2f, 4.4f, -4.5f, 1.2f, wing);
    }

    private static void fox(List<float[]> o, float age) {
        int fur = 0xE2762B, white = 0xFFF7EC, dark = 0x2B1A12, deep = 0xB5551A;
        b(o, -1.8f, -3.4f, -1.4f, 1.8f, 0, 2.6f, fur);                    // body, sitting
        b(o, -1.2f, -2.8f, -1.6f, 1.2f, 0, -1.4f, white);                 // chest
        b(o, -2.3f, -6.8f, -2.8f, 2.3f, -3.4f, .6f, fur);                 // head
        b(o, -2.3f, -4.6f, -2.95f, -1, -3.4f, -2.8f, white);              // cheeks
        b(o, 1, -4.6f, -2.95f, 2.3f, -3.4f, -2.8f, white);
        b(o, -1, -4.9f, -4.4f, 1, -3.6f, -2.8f, white);                   // snout
        b(o, -.4f, -4.9f, -4.6f, .4f, -4.4f, -4.4f, dark);                // nose
        b(o, -1.7f, -5.9f, -2.95f, -.9f, -5.1f, -2.8f, dark);             // eyes
        b(o, .9f, -5.9f, -2.95f, 1.7f, -5.1f, -2.8f, dark);
        b(o, -2.3f, -8, -1.4f, -.9f, -6.8f, -.4f, fur);                   // ears with dark tips
        b(o, .9f, -8, -1.4f, 2.3f, -6.8f, -.4f, fur);
        b(o, -2, -8.8f, -1.3f, -1.2f, -8, -.5f, dark);
        b(o, 1.2f, -8.8f, -1.3f, 2, -8, -.5f, dark);
        float sway = (float) Math.sin(age * .09f);                        // bushy tail, white tip
        for (int k = 0; k < 3; k++) {
            float x = sway * k * .6f, r = k == 1 ? 1.1f : .85f;
            b(o, x - r, -2.2f - k * .9f, 2.6f + k * 1.3f, x + r, -.1f - k * .9f, 3.9f + k * 1.3f, k == 2 ? white : k == 1 ? fur : deep);
        }
    }

    private static void penguin(List<float[]> o, float age) {
        int dark = 0x1D2733, white = 0xF6F8FC, orange = 0xF59B23, eye = 0x0B0F14;
        b(o, -2, -5.2f, -1.6f, 2, -.4f, 1.8f, dark);                      // body
        b(o, -1.4f, -4.6f, -1.8f, 1.4f, -.6f, -1.6f, white);              // belly
        b(o, -1.8f, -7.9f, -1.7f, 1.8f, -5.2f, 1.7f, dark);               // head
        b(o, -1.4f, -7, -1.85f, -.3f, -5.6f, -1.7f, white);               // face patches
        b(o, .3f, -7, -1.85f, 1.4f, -5.6f, -1.7f, white);
        b(o, -1, -6.7f, -1.95f, -.6f, -6.2f, -1.85f, eye);
        b(o, .6f, -6.7f, -1.95f, 1, -6.2f, -1.85f, eye);
        b(o, -.5f, -6.1f, -2.7f, .5f, -5.5f, -1.7f, orange);              // beak
        float flip = Math.max(0, (float) Math.sin(age * .14f)) * .9f;     // flippers lift a little as it rocks
        b(o, -2.6f - flip, -4.8f, -.7f, -2, -1.6f - flip, .9f, dark);
        b(o, 2, -4.8f, -.7f, 2.6f + flip, -1.6f - flip, .9f, dark);
        b(o, -1.6f, -.4f, -2.2f, -.4f, 0, .4f, orange);                   // feet
        b(o, .4f, -.4f, -2.2f, 1.6f, 0, .4f, orange);
    }

    private static void duck(List<float[]> o, float age) {
        int yellow = 0xFFD23A, light = 0xFFE88A, deep = 0xF0B322, orange = 0xF58A1F, dark = 0xD96E10, eye = 0x14100A;
        b(o, -2.1f, -3.6f, -2, 2.1f, -.6f, 2.4f, yellow);                 // body
        b(o, -1.7f, -3.2f, -2.4f, 1.7f, -.8f, -2, light);                 // chest
        b(o, -1.3f, -4.2f, 2, 1.3f, -2.4f, 3.2f, yellow);                 // tail, turned up
        b(o, -.8f, -4.8f, 2.7f, .8f, -3.6f, 3.6f, deep);
        float nod = (float) Math.sin(age * .12f) * .2f;                   // the head nods as it waddles
        float y = -3.6f + nod;
        b(o, -1.7f, y - 3.4f, -2.7f, 1.7f, y, .6f, yellow);               // head
        b(o, -1.3f, y - 3.7f, -2.3f, 1.3f, y - 3.4f, .2f, light);
        b(o, -.3f, y - 4.5f, -1, .3f, y - 3.7f, -.4f, deep);              // a tuft
        b(o, -1.85f, y - 2.6f, -2.1f, -1.7f, y - 1.7f, -1.2f, eye);       // eyes on the sides
        b(o, 1.7f, y - 2.6f, -2.1f, 1.85f, y - 1.7f, -1.2f, eye);
        float quack = Math.sin(age * .05f) > .9 ? Math.max(0, (float) Math.sin(age * 1.1f)) * .6f : 0;   // now and then
        b(o, -1.1f, y - 1.7f, -4.4f, 1.1f, y - 1.1f, -2.7f, orange);      // a flat, wide bill
        b(o, -.9f, y - 1.1f + quack, -4.1f, .9f, y - .75f + quack, -2.7f, dark);
        float flap = Math.max(0, (float) Math.sin(age * .06f) - .8f) * 5; // the wings flutter now and then
        float lift = flap * (.5f + .5f * (float) Math.sin(age * 1.4f)) * 1.3f;
        b(o, -2.7f - lift * .5f, -3.2f - lift, -1.2f, -2.1f, -1.3f - lift, 1.8f, deep);
        b(o, 2.1f, -3.2f - lift, -1.2f, 2.7f + lift * .5f, -1.3f - lift, 1.8f, deep);
        b(o, -1.6f, -.6f, -1.8f, -.4f, 0, .2f, orange);                   // feet
        b(o, .4f, -.6f, -1.8f, 1.6f, 0, .2f, orange);
    }

    /** The Krovex K as a little floating letter in the theme colour. */
    private static void miniK(List<float[]> o) {
        int main = ACCENT;
        int deep = mix(main, 0x000000, .3f), pale = mix(main, 0xFFFFFF, .35f);
        float z0 = -.8f, z1 = .8f;
        b(o, -2.4f, -7, z0, -1, 0, z1, main);                             // the stem
        b(o, -2.4f, -7, z0 - .1f, -1.9f, 0, z0, pale);
        for (int k = 0; k < 3; k++) {                                     // upper and lower arm, in steps
            float x0 = -1 + k * 1.1f;
            b(o, x0, -4.6f - k * 1.2f, z0, x0 + 1.3f, -3.2f - k * 1.2f, z1, k == 2 ? pale : main);
            b(o, x0, -3.8f + k * 1.2f, z0, x0 + 1.3f, -2.4f + k * 1.2f, z1, k == 2 ? deep : main);
        }
    }
}
