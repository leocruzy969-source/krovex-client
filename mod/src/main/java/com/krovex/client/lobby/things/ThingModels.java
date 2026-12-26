package com.krovex.client.lobby.things;

import com.krovex.client.lobby.FigureMesh;
import com.krovex.client.lobby.LobbyScene;
import com.krovex.client.lobby.PropMesh;

/**
 * The shapes of things, built from boxes with block pictures (1 = one block, front to +z, the foot in the middle) and lit like the
 * people around them. Everything goes into one {@link PropMesh} per frame; nothing here is kept or allocated. Render thread.
 */
final class ThingModels {
    /** Block pictures, in the order of the numbers below ({@link LobbyThings#TEXTURES}). */
    static final String[] TEXTURES = {
            "minecraft:entity/bell/bell_body", "spruce_planks", "snow", "dark_oak_planks", "stripped_spruce_log", "spruce_log", "stone_bricks", "jukebox_side", "jukebox_top",
            "minecraft:item/music_disc_cat", "white_concrete", "red_concrete", "gray_concrete", "black_concrete", "hay_block_side", "hay_block_top", "target_side", "lantern", "campfire_fire", "barrel_side", "light_blue_concrete", "yellow_concrete", "cherry_leaves", "pink_concrete_powder", "azalea_leaves", "moss_block", "gold_block",
            "stripped_oak_log"};
    private static final int BELL = 0, SPRUCE = 1, SNOW = 2, DARK = 3, PALE = 4, LOG = 5, STONE = 6, BOX = 7, BOX_TOP = 8, DISC = 9, WHITE = 10, RED = 11, GRAY = 12, BLACK = 13, HAY = 14, HAY_TOP = 15,
            TARGET = 16, LANTERN = 17, FLAME = 18, BARREL = 19, BLUE = 20, YELLOW = 21, PETALS = 22, PINK = 23, LEAVES = 24, MOSS = 25, GOLD = 26, OAK = 27;

    private static final float DEG = (float) (Math.PI / 180);
    /** The digits 0-9 and + as 3 x 5 dots, top row first. */
    private static final int[] DIGITS = {0b111101101101111, 0b010110010010111, 0b111001111100111, 0b111001111001111, 0b101101111001001, 0b111100111001111, 0b111100111101111, 0b111001001010010,
            0b111101111101111, 0b111101111001111, 0b000010111010000};

    private LobbyScene scene;
    private PropMesh out;
    /** Where the thing stands: rows of a 3 x 4 matrix, and the one kept by {@link #push}. */
    private final float[] m = new float[12], kept = new float[12], turned = new float[12];
    private float foot, sky, sun;
    /** Set for some parts and back: light of this part, warm light on top of it, and whether it glows by itself. */
    private float bright = 1, dim = 1, warm;
    private boolean glow;
    /** 255 = a whole surface; less = that much of it, as fine dots. */
    private int whole = 255;

    void begin(LobbyScene scene, PropMesh out) {
        this.scene = scene;
        this.out = out;
    }

    /** The next boxes belong to something at this place, lit by this much sky and sun; {@code lift} 0..1 = brighter, under the mouse. */
    void place(float x, float y, float z, float yaw, float scale, float sky, float sun, float lift) {
        float c = (float) Math.cos(yaw * DEG) * scale, s = (float) Math.sin(yaw * DEG) * scale;
        m[0] = c; m[1] = 0; m[2] = -s; m[3] = x;
        m[4] = 0; m[5] = scale; m[6] = 0; m[7] = y;
        m[8] = s; m[9] = 0; m[10] = c; m[11] = z;
        foot = y;
        this.sky = sky;
        this.sun = sun;
        bright = 1 + .30f * lift;
        dim = 1;
        warm = 0;
        glow = false;
    }

    private void push() { System.arraycopy(m, 0, kept, 0, 12); }
    private void pop() { System.arraycopy(kept, 0, m, 0, 12); }

    /** Turns everything after this around a point; axis 0 = x, 1 = y, 2 = z. */
    private void turn(int axis, float deg, float px, float py, float pz) {
        if (deg == 0) return;
        float c = (float) Math.cos(deg * DEG), s = (float) Math.sin(deg * DEG);
        int a = axis == 0 ? 1 : 0, b = axis == 2 ? 1 : 2;
        if (axis == 1) s = -s;
        for (int r = 0; r < 12; r += 4) {
            float u = m[r + a], v = m[r + b];
            float at = m[r] * px + m[r + 1] * py + m[r + 2] * pz + m[r + 3];
            turned[r] = m[r]; turned[r + 1] = m[r + 1]; turned[r + 2] = m[r + 2];
            turned[r + a] = u * c + v * s;
            turned[r + b] = v * c - u * s;
            turned[r + 3] = at - (turned[r] * px + turned[r + 1] * py + turned[r + 2] * pz);
        }
        System.arraycopy(turned, 0, m, 0, 12);
    }

    // ------------------------------------------------------------------ boxes

    /** {@code nx, ny, nz} = where the side looks (before the turn); the four corners' light is worked out here. */
    private int light(float x, float y, float z, float nx, float ny, float nz) {
        if (glow) return 0;
        float wx = m[0] * x + m[1] * y + m[2] * z + m[3], wy = m[4] * x + m[5] * y + m[6] * z + m[7], wz = m[8] * x + m[9] * y + m[10] * z + m[11];
        float dx = m[0] * nx + m[1] * ny + m[2] * nz, dy = m[4] * nx + m[5] * ny + m[6] * nz, dz = m[8] * nx + m[9] * ny + m[10] * nz, len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        dx /= len; dy /= len; dz /= len;
        float fire = warm;
        for (int i = 0; i < scene.fires.size(); i++) {      // the same light as on people (LobbyScene.light), without an array per corner
            LobbyScene.Fire f = scene.fires.get(i);
            float ax = f.x() - wx, ay = f.y() - wy, az = f.z() - wz, d2 = ax * ax + ay * ay + az * az;
            if (d2 > 120) continue;
            float face = (dx * ax + dy * ay + dz * az) / ((float) Math.sqrt(d2) + 1e-3f);
            fire += scene.fireLevel[i] * f.strength() * (.18f + .82f * Math.max(0, face)) * 2.2f / (1 + .55f * d2);
        }
        float low = dy > .7f ? 1 : .55f + .45f * Math.clamp((wy - foot) / .45f, 0f, 1f);     // darker where it meets the ground
        float up = sky * (.62f + .38f * dy * (dy > 0 ? 1 : .55f)) * low * dim, lit = sun * Math.max(0, dx * scene.sun.x + dy * scene.sun.y + dz * scene.sun.z) * dim;
        return FigureMesh.light(up * bright, lit * bright, Math.min(2, (fire * bright + bright - 1) * low * dim), whole);
    }

    private void corner(float x, float y, float z, float u, float v, int light) {
        out.corner(m[0] * x + m[1] * y + m[2] * z + m[3], m[4] * x + m[5] * y + m[6] * z + m[7], m[8] * x + m[9] * y + m[10] * z + m[11], u, v, light);
    }

    /** One side of a box: 0 south (+z), 1 north, 2 east (+x), 3 west, 4 up, 5 down; u, v = the part of the picture on it. */
    private void side(int side, float x0, float y0, float z0, float x1, float y1, float z1, int picture, float u0, float v0, float u1, float v1) {
        float nx = side == 2 ? 1 : side == 3 ? -1 : 0, ny = side == 4 ? 1 : side == 5 ? -1 : 0, nz = side == 0 ? 1 : side == 1 ? -1 : 0;
        out.quad(picture);
        for (int k = 0; k < 4; k++) {
            boolean right = k == 1 || k == 2, high = k > 1;
            float x = switch (side) { case 0, 4, 5 -> right ? x1 : x0; case 1 -> right ? x0 : x1; case 2 -> x1; default -> x0; };
            float y = switch (side) { case 4 -> y1; case 5 -> y0; default -> high ? y1 : y0; };
            float z = switch (side) { case 0 -> z1; case 1 -> z0; case 2 -> right ? z0 : z1; case 3 -> right ? z1 : z0; case 4 -> high ? z0 : z1; default -> high ? z1 : z0; };
            corner(x, y, z, right ? u1 : u0, high ? v0 : v1, light(x, y, z, nx, ny, nz));
        }
    }

    /** A box whose pictures keep 16 dots to a block; {@code top} = the picture above and below. The side below is left out. */
    private void box(float x0, float y0, float z0, float x1, float y1, float z1, int picture, int top) {
        float w = Math.min(1, x1 - x0), h = Math.min(1, y1 - y0), d = Math.min(1, z1 - z0), v = 1 - h;
        side(0, x0, y0, z0, x1, y1, z1, picture, 0, v, w, 1);
        side(1, x0, y0, z0, x1, y1, z1, picture, 0, v, w, 1);
        side(2, x0, y0, z0, x1, y1, z1, picture, 0, v, d, 1);
        side(3, x0, y0, z0, x1, y1, z1, picture, 0, v, d, 1);
        side(4, x0, y0, z0, x1, y1, z1, top, 0, 0, w, d);
        if (y0 > .3f) side(5, x0, y0, z0, x1, y1, z1, top, 0, 0, w, d);
    }

    private void box(float x0, float y0, float z0, float x1, float y1, float z1, int picture) { box(x0, y0, z0, x1, y1, z1, picture, picture); }

    /** A box standing on (x, y, z): half as wide as {@code r}. */
    private void post(float x, float y, float z, float r, float h, int picture, int top) { box(x - r, y, z - r, x + r, y + h, z + r, picture, top); }

    /** A box as in the game's own entity pictures (sides in a row, above them top and bottom); {@code u, v, w, h, d} in dots of a {@code size} wide picture. */
    private void skin(float x0, float y0, float z0, float dot, int u, int v, int w, int h, int d, float size, int picture) {
        float x1 = x0 + w * dot, y1 = y0 + h * dot, z1 = z0 + d * dot;
        side(3, x0, y0, z0, x1, y1, z1, picture, u / size, (v + d) / size, (u + d) / size, (v + d + h) / size);
        side(0, x0, y0, z0, x1, y1, z1, picture, (u + d) / size, (v + d) / size, (u + d + w) / size, (v + d + h) / size);
        side(2, x0, y0, z0, x1, y1, z1, picture, (u + d + w) / size, (v + d) / size, (u + 2 * d + w) / size, (v + d + h) / size);
        side(1, x0, y0, z0, x1, y1, z1, picture, (u + 2 * d + w) / size, (v + d) / size, (u + 2 * d + 2 * w) / size, (v + d + h) / size);
        side(4, x0, y0, z0, x1, y1, z1, picture, (u + d) / size, v / size, (u + d + w) / size, (v + d) / size);
        side(5, x0, y0, z0, x1, y1, z1, picture, (u + d + w) / size, v / size, (u + d + 2 * w) / size, (v + d) / size);
    }

    /** A flat upright picture in the middle of x, seen from both sides. */
    private void sheet(float x0, float y0, float x1, float y1, float z, int picture, float u0, float v0, float u1, float v1) { side(0, x0, y0, z, x1, y1, z, picture, u0, v0, u1, v1); }

    /** A leaning stripe on a pane that looks to +z. */
    private void stripe(float x, float w, float y0, float y1, float lean, float z, int picture) {
        out.quad(picture);
        for (int k = 0; k < 4; k++) {
            boolean right = k == 1 || k == 2, high = k > 1;
            float px = x + (right ? w : 0) + (high ? lean : 0), py = high ? y1 : y0;
            corner(px, py, z, right ? 1 : 0, high ? 0 : 1, light(px, py, z, 0, .4f, 1));
        }
    }

    // ------------------------------------------------------------------ on the ground and in the air

    /** A tight shadow around the foot of something {@code w x d} big: fine dots that the picture smooths. */
    void shadow(float w, float d, float strength) {
        float a = w / 2 - .03f, b = d / 2 - .03f, e = .09f;
        for (int i = -1; i < 2; i++) for (int j = -1; j < 2; j++) {
            float x0 = i < 0 ? -a - e : i == 0 ? -a : a, x1 = i < 0 ? -a : i == 0 ? a : a + e, z0 = j < 0 ? -b - e : j == 0 ? -b : b, z1 = j < 0 ? -b : j == 0 ? b : b + e;
            // the cut through a corner piece has to run from the middle outward, or it shows
            boolean other = i * j > 0;
            out.quad(BLACK);
            for (int k = 0; k < 4; k++) {
                int c = other ? k + 1 & 3 : k;
                float x = c == 1 || c == 2 ? x1 : x0, z = c < 2 ? z1 : z0;
                boolean in = Math.abs(x) <= a + .001f && Math.abs(z) <= b + .001f;
                corner(x, .014f, z, .5f, .5f, 128 + (in ? Math.round(127 * strength) : 0) << 24);
            }
        }
    }

    /** A small bright diamond that turns: "one can use this". */
    void pip(float size, float turn) {
        glow = true;
        for (int i = 0; i < 4; i++) {
            float a = turn + i * 1.5708f, b = a + 1.5708f, ax = (float) Math.cos(a) * size, az = (float) Math.sin(a) * size, bx = (float) Math.cos(b) * size, bz = (float) Math.sin(b) * size;
            for (int s = -1; s < 2; s += 2) {
                int picture = s > 0 ? WHITE : SNOW;
                out.quad(picture);
                corner(ax, 0, az, .5f, .5f, 0);
                corner(bx, 0, bz, .5f, .5f, 0);
                corner(0, size * 1.45f * s, 0, .5f, .5f, 0);
                corner(0, size * 1.45f * s, 0, .5f, .5f, 0);
            }
        }
        glow = false;
    }

    /** The corners of a box in light: this is what a click uses. {@code in} 0..1 = how far they are drawn. */
    void corners(float w, float h, float d, float in) {
        float t = .011f, a = w / 2, b = d / 2, l = Math.min(.17f, Math.min(h, Math.min(w, d)) * .3f) * in;
        glow = true;
        for (int i = 0; i < 8; i++) {
            float x = (i & 1) == 0 ? -a : a, y = (i & 2) == 0 ? 0 : h, z = (i & 4) == 0 ? -b : b;
            float x1 = x - Math.signum(x) * l, y1 = y == 0 ? l : h - l, z1 = z - Math.signum(z) * l;
            box(Math.min(x, x1) - t, y - t, z - t, Math.max(x, x1) + t, y + t, z + t, WHITE);
            box(x - t, Math.min(y, y1) - t, z - t, x + t, Math.max(y, y1) + t, z + t, WHITE);
            box(x - t, y - t, Math.min(z, z1) - t, x + t, y + t, Math.max(z, z1) + t, WHITE);
        }
        glow = false;
    }

    /** One of the balls you hold or throw; {@code what} 0 snow, 1 petals, 2 leaves. */
    void ball(float x, float y, float z, float r, int what) {
        int p = what == 0 ? SNOW : what == 1 ? PETALS : LEAVES;
        if (what > 0) box(x - r * .7f, y - r * .7f, z - r * .7f, x + r * .7f, y + r * .7f, z + r * .7f, what == 1 ? PINK : MOSS);
        box(x - r, y - r, z - r, x + r, y + r, z + r, p);
    }

    // ------------------------------------------------------------------ the things

    /** {@code swing} = degrees the bell hangs away from straight down. */
    void bell(float swing, float ring) {
        box(-.56f, 0, -.16f, -.38f, .12f, .16f, STONE);
        box(.38f, 0, -.16f, .56f, .12f, .16f, STONE);
        box(-.53f, .12f, -.06f, -.41f, 1.42f, .06f, PALE);
        box(.41f, .12f, -.06f, .53f, 1.42f, .06f, PALE);
        box(-.62f, 1.42f, -.09f, .62f, 1.54f, .09f, DARK);
        box(-.05f, 1.30f, -.05f, .05f, 1.42f, .05f, GRAY);
        push();
        turn(0, swing, 0, 1.36f, 0);
        warm = ring;
        float dot = .068f;
        skin(-3 * dot, .80f, -3 * dot, dot, 0, 0, 6, 7, 6, 32, BELL);
        skin(-4 * dot, .80f - 2 * dot, -4 * dot, dot, 0, 13, 8, 2, 8, 32, BELL);
        warm = 0;
        pop();
    }

    /** {@code playing} 0..1: the record comes out of the slot and bobs. */
    void jukebox(float playing, float beat) {
        box(-.45f, 0, -.45f, .45f, .9f, .45f, BOX, BOX_TOP);
        if (playing > .02f) sheet(-.24f, .9f - .26f + .20f * playing + .03f * beat, .24f, .9f + .22f + .20f * playing + .03f * beat, .002f, DISC, 0, 0, 1, 1);
    }

    /** {@code shine} 0..1 moves the light stripe across the glass. */
    void mirror(float shine) {
        for (int s = -1; s < 2; s += 2) {
            box(s * .43f - .06f, .07f, -.05f, s * .43f + .06f, 1.96f, .05f, DARK);
            box(s * .43f - .08f, 0, -.20f, s * .43f + .08f, .07f, .20f, DARK);
        }
        box(-.37f, .20f, -.045f, .37f, .30f, .045f, DARK);
        box(-.52f, 1.96f, -.07f, .52f, 2.06f, .07f, DARK);
        box(-.14f, 2.06f, -.05f, .14f, 2.13f, .05f, GOLD);
        sheet(-.37f, .30f, .37f, 1.96f, -.03f, SPRUCE, 0, 0, .74f, 1);
        // the glass shows the light of the sky: bright above, deep below
        out.quad(WHITE);
        for (int k = 0; k < 4; k++) {
            boolean right = k == 1 || k == 2, high = k > 1;
            corner(right ? .37f : -.37f, high ? 1.96f : .30f, .01f, .5f, .5f, FigureMesh.light(sky * (high ? .95f : .34f), sun * (high ? .10f : .02f), .03f, 255));
        }
        float x = -.30f + .22f * shine;
        dim = 1.5f;
        stripe(x, .13f, .62f, 1.30f, .28f, .014f, WHITE);
        stripe(x + .19f, .045f, .62f, 1.30f, .28f, .014f, WHITE);
        dim = 1;
    }

    /** {@code news} = how much is new; {@code pulse} 0..1 lifts the badge. */
    void board(int news, float pulse) {
        for (int s = -1; s < 2; s += 2) box(s * .70f - .07f, 0, -.07f, s * .70f + .07f, 1.78f, .07f, LOG);
        box(-.63f, .68f, -.04f, .63f, 1.62f, .04f, PALE);
        box(-.66f, .62f, -.055f, .66f, .69f, .055f, DARK);
        box(-.66f, 1.60f, -.055f, .66f, 1.67f, .055f, DARK);
        push();                                             // a small roof
        turn(0, 24, 0, 1.86f, 0);
        box(-.86f, 1.80f, 0, .86f, 1.86f, .26f, DARK);
        pop();
        push();
        turn(0, -24, 0, 1.86f, 0);
        box(-.86f, 1.80f, -.26f, .86f, 1.86f, 0, DARK);
        pop();
        paper(-.40f, 1.34f, .30f, .36f, 4, 3);
        paper(-.02f, 1.30f, .34f, .44f, -3, 4);
        paper(.37f, 1.38f, .26f, .28f, 5, 2);
        paper(-.36f, .92f, .34f, .24f, -4, 2);
        paper(.36f, .96f, .30f, .36f, -2, 3);
        if (news > 0) badge(news, .60f, 1.45f, pulse);
    }

    /** A pinned note: its middle, size, a little crooked, with grey lines of writing. */
    private void paper(float x, float y, float w, float h, float crooked, int lines) {
        push();
        turn(2, crooked, x, y + h / 2, 0);
        sheet(x - w / 2, y - h / 2, x + w / 2, y + h / 2, .046f, WHITE, .1f, .1f, .6f, .6f);
        for (int i = 0; i < lines; i++) {
            float ly = y + h / 2 - .09f - i * .065f;
            sheet(x - w / 2 + .045f, ly - .012f, x + w / 2 - (i == lines - 1 ? w * .45f : .045f), ly + .012f, .050f, GRAY, .1f, .1f, .3f, .2f);
        }
        sheet(x - .022f, y + h / 2 - .05f, x + .022f, y + h / 2 - .006f, .054f, RED, .1f, .1f, .2f, .2f);
        pop();
    }

    /** A red plate with a white number. */
    private void badge(int n, float x, float y, float pulse) {
        boolean plus = n > 9;
        float s = .17f + .02f * pulse, dot = s * .27f, wide = plus ? s * 1.75f : s;
        glow = true;
        sheet(x - wide, y - s * .8f, x + wide, y + s * .8f, .094f, RED, .1f, .1f, .6f, .6f);
        sheet(x - wide * .84f, y - s, x + wide * .84f, y + s, .095f, RED, .1f, .1f, .6f, .6f);
        for (int i = 0; i < (plus ? 2 : 1); i++) {
            int bits = DIGITS[i == 1 ? 10 : plus ? 9 : n];
            float left = x - 1.5f * dot + (plus ? (i == 0 ? -2 : 2) * dot : 0);
            for (int r = 0; r < 5; r++) for (int c = 0; c < 3; c++) if ((bits >> 14 - r * 3 - c & 1) != 0)
                sheet(left + c * dot, y + (1.5f - r) * dot, left + (c + 1) * dot, y + (2.5f - r) * dot, .101f, WHITE, .4f, .4f, .5f, .5f);
        }
        glow = false;
    }

    /** A signpost with two arrows. */
    void sign() {
        post(0, 0, 0, .17f, .10f, STONE, STONE);
        post(0, .10f, 0, .075f, 2.0f, LOG, LOG);
        post(0, 2.10f, 0, .11f, .07f, DARK, DARK);
        arrow(1.74f, 1, -8);
        arrow(1.28f, -1, 12);
    }

    private void arrow(float y, int to, float yaw) {
        push();
        turn(1, yaw, 0, y, 0);
        float a = Math.min(-.34f * to, .50f * to), b = Math.max(-.34f * to, .50f * to);
        box(a, y, .075f, b, y + .30f, .145f, SPRUCE);
        // the point: two steps, like a cut plank
        for (int i = 0; i < 3; i++) {
            float x0 = (.50f + i * .055f) * to, x1 = (.555f + i * .055f) * to, in = .05f + i * .05f;
            box(Math.min(x0, x1), y + in, .075f, Math.max(x0, x1), y + .30f - in, .145f, SPRUCE);
        }
        for (int i = 0; i < 3; i++) sheet(to > 0 ? -.22f + i * .20f : -.40f + i * .20f, y + .135f, to > 0 ? -.09f + i * .20f : -.27f + i * .20f, y + .165f, .148f, WHITE, .1f, .1f, .2f, .15f);
        pop();
    }

    /** {@code tilt} = degrees it leans, {@code push} = the way it was pushed (0 = to the back), {@code spin} = degrees around, {@code hurt} 0..1 = just hit. */
    void dummy(float tilt, float push, float spin, float hurt) {
        box(-.34f, 0, -.34f, .34f, .09f, .34f, STONE);
        push();
        turn(1, push, 0, 0, 0);
        turn(0, -tilt, 0, .09f, 0);
        turn(1, spin - push, 0, 0, 0);
        warm = .5f * hurt;
        post(0, .09f, 0, .07f, .55f, LOG, LOG);
        box(-.27f, .56f, -.18f, .27f, 1.24f, .18f, HAY, HAY_TOP);
        box(-.62f, 1.02f, -.06f, .62f, 1.14f, .06f, PALE);
        box(-.28f, .84f, -.19f, .28f, .90f, .19f, DARK);
        post(0, 1.24f, 0, .06f, .10f, LOG, LOG);
        box(-.22f, 1.32f, -.22f, .22f, 1.76f, .22f, HAY, HAY_TOP);
        side(0, -.20f, .60f, 0, .20f, 1.0f, .200f, TARGET, .0f, .0f, 1, 1);
        for (int s = -1; s < 2; s += 2) sheet(s * .10f - .035f, 1.52f, s * .10f + .035f, 1.61f, .224f, BLACK, .1f, .1f, .2f, .2f);
        if (hurt > .3f) {                                   // red for a moment, like everything one hits in the game
            whole = 128 + Math.round(75 * Math.min(1, hurt * 1.4f));
            box(-.28f, .55f, -.21f, .28f, 1.25f, .21f, RED);
            box(-.23f, 1.31f, -.23f, .23f, 1.77f, .23f, RED);
            whole = 255;
        }
        warm = 0;
        pop();
    }

    /** {@code left} = rockets in the crate, the last one may be on its way up (a part of 1). */
    void fireworks(float left) {
        // the rim is a little higher than the lid: level with it they would flicker
        box(-.45f, 0, -.30f, .45f, .46f, .30f, BARREL, BLACK);
        box(-.49f, .38f, -.34f, .49f, .48f, -.26f, DARK);
        box(-.49f, .38f, .26f, .49f, .48f, .34f, DARK);
        box(-.49f, .38f, -.26f, -.41f, .48f, .26f, DARK);
        box(.41f, .38f, -.26f, .49f, .48f, .26f, DARK);
        for (int i = 0; i < 5; i++) {
            float here = Math.clamp(left - i, 0f, 1f);
            if (here <= 0) continue;
            float x = -.28f + i * .14f, z = i % 2 == 0 ? .08f : -.09f, y = .20f + .22f * here + (i % 3) * .05f;
            push();
            turn(2, (2 - i) * 5f, x, .3f, z);
            int c = i % 3 == 0 ? RED : i % 3 == 1 ? BLUE : YELLOW;
            post(x, y, z, .012f, .3f, OAK, OAK);
            post(x, y + .20f, z, .055f, .11f, c, c);
            post(x, y + .31f, z, .056f, .05f, WHITE, WHITE);
            post(x, y + .36f, z, .055f, .11f, c, c);
            post(x, y + .47f, z, .032f, .06f, WHITE, WHITE);
            pop();
        }
    }

    /** A heap to take balls from; {@code full} 0..1 = how much is there; {@code what} as in {@link #ball}. */
    void pile(int what, float full) {
        if (what == 0) {
            box(-.60f, 0, -.44f, .60f, .13f, .44f, SNOW);
            box(-.46f, .13f, -.34f, .48f, .26f, .32f, SNOW);
            box(-.28f, .26f, -.22f, .30f, .37f, .20f, SNOW);
        } else {
            int in = what == 1 ? PINK : MOSS, over = what == 1 ? PETALS : LEAVES;
            box(-.56f, 0, -.40f, .56f, .12f, .40f, in);
            box(-.42f, .12f, -.30f, .44f, .25f, .28f, in);
            box(-.60f, 0, -.44f, .60f, .17f, .44f, over);
            box(-.46f, .12f, -.34f, .48f, .31f, .32f, over);
            box(-.26f, .30f, -.20f, .28f, .43f, .18f, over);
        }
        float top = what == 0 ? .37f : .42f;
        for (int i = 0; i < 3; i++) if (full * 3 > i + .5f) ball(-.13f + i * .15f, top + .085f, i == 1 ? .06f : -.05f, .085f, what);
    }

    /** {@code wide, deep} = its box, {@code high} = where one sits, {@code back} = how high the backrest goes (0 = none). */
    void bench(float wide, float high, float deep, float back) {
        float a = wide / 2, b = deep / 2;
        if (back > high + .2f) {
            for (int s = -1; s < 2; s += 2) box(s * (a - .2f) - .06f, high, -b, s * (a - .2f) + .06f, back - .04f, -b + .09f, PALE);
            box(-a, back - .24f, -b + .09f, a, back, -b + .17f, SPRUCE);
        }
        box(-a, high - .11f, -b, a, high, b, SPRUCE);
        for (int s = -1; s < 2; s += 2) box(s * (a - .2f) - .07f, 0, -b + .06f, s * (a - .2f) + .07f, high - .11f, b - .06f, PALE);
        box(-a + .2f, high * .35f, -.04f, a - .2f, high * .35f + .08f, .04f, PALE);
    }

    /** A lantern standing here, as in the game. */
    private void lantern(boolean lit) {
        float r = 3 / 16f, h = 7 / 16f;
        glow = lit;
        dim = lit ? 1 : .34f;
        for (int s = 0; s < 4; s++) side(s, -r, 0, -r, r, h, r, LANTERN, 0, 2 / 16f, 6 / 16f, 9 / 16f);
        side(4, -r, 0, -r, r, h, r, LANTERN, 0, 9 / 16f, 6 / 16f, 15 / 16f);
        side(5, -r, 0, -r, r, h, r, LANTERN, 0, 9 / 16f, 6 / 16f, 15 / 16f);
        r = 2 / 16f;
        for (int s = 0; s < 4; s++) side(s, -r, h, -r, r, h + 2 / 16f, r, LANTERN, 1 / 16f, 0, 5 / 16f, 2 / 16f);
        side(4, -r, h, -r, r, h + 2 / 16f, r, LANTERN, 1 / 16f, 10 / 16f, 5 / 16f, 14 / 16f);
        glow = false;
        dim = 1;
    }

    /** A lantern on a post of its own, {@code high} in all. */
    void lamp(boolean lit, float high) {
        float up = high - 9 / 16f;
        if (up > .25f) {
            post(0, 0, 0, .19f, .12f, STONE, STONE);
            post(0, .12f, 0, .08f, up - .18f, LOG, LOG);
            post(0, up - .06f, 0, .16f, .06f, DARK, DARK);
        } else up = 0;
        m[3] += m[1] * up;
        m[7] += m[5] * up;
        m[11] += m[9] * up;
        lantern(lit);
    }

    /** More flames over a fire that was stirred; {@code heat} 0..1. */
    void flames(float heat, double t) {
        glow = true;
        float h = .55f + .75f * heat + .06f * heat * (float) Math.sin(t * 13), r = .34f + .16f * heat;
        for (int i = 0; i < 2; i++) {
            push();
            turn(1, 45 + i * 90 + 22, 0, 0, 0);
            sheet(-r, .12f, r, .12f + h, 0, FLAME, 0, 0, 1, 1);
            pop();
        }
        glow = false;
    }
}
