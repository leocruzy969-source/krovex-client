package com.krovex.client.lobby;

import com.krovex.client.lobby.LobbyScene.Spot;
import java.util.Arrays;
import java.util.List;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * One person as quads: the game's player model (same boxes, same places in the skin) with its outer layer as real 3D pixels,
 * cape, wings, hat and pet, lit by the scene. Fills a {@link FigureMesh} every frame; the parts that never change (which
 * quads a skin needs) are worked out once per skin. Pure maths, no game classes.
 */
final class LobbyFigure {
    /** Pixels, straight ARGB. */
    record Picture(int[] argb, int w, int h) {}

    /** Bits of {@link #layers}: which outer layers show (Skin Customization). */
    static final int HAT = 1, JACKET = 2, RIGHT_SLEEVE = 4, LEFT_SLEEVE = 8, RIGHT_TROUSER = 16, LEFT_TROUSER = 32, ALL = 63;

    private static final int TEX = FigureMesh.TEX;
    private static final float UNIT = .9375f / 16, DEG = (float) Math.PI / 180;
    /** Big capes keep more detail: their outside goes here in the picture, 40 x 64 pixels. */
    private static final int BIG_X = 128, BIG_Y = 0, BIG_N = 12, BIG_W = 10 * BIG_N, BIG_H = 16 * BIG_N;
    /** Plain colours: tiles of 2 x 2 pixels from (64, 32), 32 in a row. */
    private static final int TILE_ROW = 32, TILES = 32 * 16;

    // sides of a box: -x, +x, top, bottom, front (-z), back (+z); axis A and B of each side
    private static final int[] AXIS = {0, 0, 1, 1, 2, 2}, A = {2, 2, 0, 0, 0, 0}, B = {1, 1, 2, 2, 1, 1};

    /** A box of the model: its part, corner and size in the part's space, its place in the skin, its layer bit (0 = the body itself), how much bigger the layer is flat / as 3D pixels. */
    private record Box(int part, float x, float y, float z, int w, int h, int d, int u, int v, int layer, float flat, float thick) {
        float lo(int axis) { return axis == 0 ? x : axis == 1 ? y : z; }
        int size(int axis) { return axis == 0 ? w : axis == 1 ? h : d; }

        /** The skin pixel of cell (a, b) of a side, as x | y &lt;&lt; 8. */
        int texel(int side, int a, int b) {
            int uu = switch (side) {
                case 0 -> u + d - 1 - a;
                case 1 -> u + d + w + a;
                case 2, 4 -> u + d + a;
                case 3 -> u + d + w + a;
                default -> u + 2 * d + 2 * w - 1 - a;
            };
            return uu | (side == 2 || side == 3 ? v + d - 1 - b : v + d + b) << 8;
        }
    }

    private static Box[] boxes(boolean slim) {
        int w = slim ? 3 : 4;
        float r = slim ? -2 : -3;
        return new Box[] {
                new Box(LobbyPose.HEAD, -4, -8, -4, 8, 8, 8, 0, 0, 0, 0, 0),
                new Box(LobbyPose.BODY, -4, 0, -2, 8, 12, 4, 16, 16, 0, 0, 0),
                new Box(LobbyPose.RIGHT_ARM, r, -2, -2, w, 12, 4, 40, 16, 0, 0, 0),
                new Box(LobbyPose.LEFT_ARM, -1, -2, -2, w, 12, 4, 32, 48, 0, 0, 0),
                new Box(LobbyPose.RIGHT_LEG, -2, 0, -2, 4, 12, 4, 0, 16, 0, 0, 0),
                new Box(LobbyPose.LEFT_LEG, -2, 0, -2, 4, 12, 4, 16, 48, 0, 0, 0),
                new Box(LobbyPose.HEAD, -4, -8, -4, 8, 8, 8, 32, 0, HAT, .5f, .7f),
                new Box(LobbyPose.BODY, -4, 0, -2, 8, 12, 4, 16, 32, JACKET, .25f, .42f),
                new Box(LobbyPose.RIGHT_ARM, r, -2, -2, w, 12, 4, 40, 32, RIGHT_SLEEVE, .25f, .4f),
                new Box(LobbyPose.LEFT_ARM, -1, -2, -2, w, 12, 4, 48, 48, LEFT_SLEEVE, .25f, .4f),
                new Box(LobbyPose.RIGHT_LEG, -2, 0, -2, 4, 12, 4, 0, 32, RIGHT_TROUSER, .25f, .38f),
                new Box(LobbyPose.LEFT_LEG, -2, 0, -2, 4, 12, 4, 0, 48, LEFT_TROUSER, .25f, .38f)};
    }

    private static final Box[] WIDE = boxes(false), SLIM = boxes(true);

    /** Quads that only depend on the skin: per corner x, y, z (pixels of the part), u, v, and where on its box it is (0..1 along A and B). */
    private static final class Shell {
        private float[] v = new float[7 * 4 * 128];
        private byte[] box = new byte[128], side = new byte[128];
        private int quads;

        void quad(int b, int s) {
            if (quads == box.length) {
                box = Arrays.copyOf(box, quads * 2);
                side = Arrays.copyOf(side, quads * 2);
                v = Arrays.copyOf(v, v.length * 2);
            }
            box[quads] = (byte) b;
            side[quads++] = (byte) s;
        }

        void corner(int k, float x, float y, float z, float u, float vv, float a, float b) {
            int i = (quads - 1) * 28 + k * 7;
            v[i] = x; v[i + 1] = y; v[i + 2] = z; v[i + 3] = u / TEX; v[i + 4] = vv / TEX; v[i + 5] = a; v[i + 6] = b;
        }
    }

    final FigureMesh mesh = new FigureMesh();
    /** The top of the head (with hat) and the middle of the face, in scene blocks; from the last {@link #build}. */
    final Vector3f top = new Vector3f(), face = new Vector3f();
    /** The middle of the pet; only right while {@link #hasPet()}. */
    final Vector3f petAt = new Vector3f(Float.NaN);

    private Picture skin, cape;
    private Box[] model = WIDE;
    private int layers = ALL, wings, sky, hat, pet;
    private boolean painted, bigCape;
    private Shell flat, solid;
    private final int[] tiles = new int[TILES];
    private int tileCount;
    private List<float[]> wingBoxes = List.of(), hatBoxes = List.of(), petBoxes = List.of();
    private float shapesAt = -1e9f, wingsAt = -1e9f;

    // ------------------------------------------------------------------ what they wear

    void skin(Picture p, boolean slim, int shown) {
        Box[] m = slim ? SLIM : WIDE;
        if (painted && p == skin && m == model && shown == layers) return;
        painted = true;
        skin = p;
        model = m;
        layers = shown;
        int[] px = p == null || p.w < 64 || p.w % 64 != 0 || p.h != p.w && p.h * 2 != p.w ? blank() : skin64(p);     // resource packs may hold any size
        for (int y = 0; y < 64; y++) System.arraycopy(px, y * 64, mesh.pixels, y * TEX, 64);
        mesh.pixelsVersion++;
        flat = solid = null;
    }

    boolean slim() { return model == SLIM; }

    /** Null = no cape. The same picture object = nothing changed. */
    void cape(Picture p) {
        if (p == cape) return;
        cape = p;
        if (p == null) return;
        bigCape = p.w > 64;
        boolean holes = com.krovex.client.features.Capes.seeThrough(p.argb, p.w, p.h);      // the Fire Cape: gaps between its flames
        for (int y = 0; y < 32; y++) for (int x = 0; x < 64; x++)
            mesh.pixels[y * TEX + 64 + x] = holes ? p.argb[y * 64 + x] : 0xFF000000 | area(p, x, y, x + 1, y + 1, 64);
        if (bigCape) for (int y = 0; y < BIG_H; y++) for (int x = 0; x < BIG_W; x++)
            mesh.pixels[(BIG_Y + y) * TEX + BIG_X + x] = 0xFF000000 | area(p, 1 + x / (float) BIG_N, 1 + y / (float) BIG_N, 1 + (x + 1) / (float) BIG_N, 1 + (y + 1) / (float) BIG_N, 64);
        mesh.pixelsVersion++;
    }

    /** Indices like in Outfits; {@code sky} = which sky the "Your sky" wings show. */
    void outfit(int wings, int sky, int hat, int pet) {
        if (wings == this.wings && sky == this.sky && hat == this.hat && pet == this.pet) return;
        this.wings = wings;
        this.sky = sky;
        this.hat = hat;
        this.pet = pet;
        tileCount = 0;                                       // old colours are not needed any more
        shapesAt = wingsAt = -1e9f;
    }

    /** A plain grey figure, until a skin is there. */
    private static int[] blank() {
        int[] px = new int[64 * 64];
        Arrays.fill(px, 0xFF8A8FA3);
        clear(px, 32, 0, 32, 16);
        clear(px, 0, 32, 64, 16);
        clear(px, 0, 48, 16, 16);
        clear(px, 48, 48, 16, 16);
        return px;
    }

    private static void clear(int[] px, int x, int y, int w, int h) {
        for (int j = y; j < y + h; j++) Arrays.fill(px, j * 64 + x, j * 64 + x + w, 0);
    }

    /**
     * Any skin as 64 x 64 pixels: old 64 x 32 ones get their left limbs from the right ones, HD ones are shrunk; the body is
     * never see-through, half see-through pixels of the outer layer (glasses) are mixed with what is under them.
     */
    static int[] skin64(Picture p) {
        boolean old = p.h * 2 == p.w;
        int[] px = new int[64 * 64];
        for (int y = 0; y < (old ? 32 : 64); y++) for (int x = 0; x < 64; x++)
            px[y * 64 + x] = p.w == 64 ? p.argb[y * 64 + x] : shrunk(p, x, y);
        if (old) {
            boolean solid = true;                            // old skins with a filled hat layer have no hat
            for (int y = 0; y < 16 && solid; y++) for (int x = 32; x < 64; x++) if (px[y * 64 + x] >>> 24 < 128) { solid = false; break; }
            if (solid) clear(px, 32, 0, 32, 16);
            for (int part = 0; part < 2; part++) {           // leg (0, 16) to (16, 48), arm (40, 16) to (32, 48), mirrored
                int from = part == 0 ? 0 : 40, to = part == 0 ? 16 : 32;
                flip(px, from + 4, 16, to + 4, 48, 4, 4);
                flip(px, from + 8, 16, to + 8, 48, 4, 4);
                flip(px, from, 20, to + 8, 52, 4, 12);
                flip(px, from + 4, 20, to + 4, 52, 4, 12);
                flip(px, from + 8, 20, to, 52, 4, 12);
                flip(px, from + 12, 20, to + 12, 52, 4, 12);
            }
        }
        for (int i = 0; i < 6; i++) {
            Box in = WIDE[i], out = WIDE[i + 6];
            int w = 2 * (in.w + in.d), h = in.h + in.d;
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                int a = (in.v + y) * 64 + in.u + x, b = (out.v + y) * 64 + out.u + x, alpha = px[b] >>> 24;
                px[a] |= 0xFF000000;
                px[b] = alpha < 26 ? 0 : alpha > 200 ? px[b] | 0xFF000000 : mix(px[a], px[b], alpha / 255f);
            }
        }
        return px;
    }

    private static void flip(int[] px, int x, int y, int tx, int ty, int w, int h) {
        for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) px[(ty + j) * 64 + tx + w - 1 - i] = px[(y + j) * 64 + x + i];
    }

    /** One of 64 columns of an HD skin: the average of its solid pixels, see-through when most of them are. */
    private static int shrunk(Picture p, int x, int y) {
        int k = Math.max(1, p.w / 64), n = 0, r = 0, g = 0, b = 0, a = 0;
        for (int j = 0; j < k; j++) for (int i = 0; i < k; i++) {
            int yy = y * k + j, c = yy >= p.h ? 0 : p.argb[yy * p.w + x * k + i];
            a += c >>> 24;
            if (c >>> 24 < 26) continue;
            n++;
            r += c >> 16 & 255;
            g += c >> 8 & 255;
            b += c & 255;
        }
        return n * 2 < k * k ? 0 : Math.max(26, a / (k * k)) << 24 | r / n << 16 | g / n << 8 | b / n;
    }

    /** The average colour of a rectangle, given in pixels of a picture that is {@code of} wide. */
    private static int area(Picture p, float x0, float y0, float x1, float y1, int of) {
        float k = p.w / (float) of;
        int ax = (int) (x0 * k), ay = (int) (y0 * k), bx = Math.max(ax + 1, Math.round(x1 * k)), by = Math.max(ay + 1, Math.round(y1 * k));
        int r = 0, g = 0, b = 0, n = 0, step = Math.max(1, (bx - ax) / 4);          // big pictures: 16 of the pixels are enough
        for (int y = ay; y < Math.min(by, p.h); y += step) for (int x = ax; x < Math.min(bx, p.w); x += step) {
            int c = p.argb[y * p.w + x];
            r += c >> 16 & 255;
            g += c >> 8 & 255;
            b += c & 255;
            n++;
        }
        return n == 0 ? 0 : r / n << 16 | g / n << 8 | b / n;
    }

    private static int mix(int a, int b, float t) {
        int r = Math.round((a >> 16 & 255) * (1 - t) + (b >> 16 & 255) * t), g = Math.round((a >> 8 & 255) * (1 - t) + (b >> 8 & 255) * t);
        return 0xFF000000 | r << 16 | g << 8 | Math.round((a & 255) * (1 - t) + (b & 255) * t);
    }

    /** The middle of the tile with this colour; a new one is painted when needed. */
    private int tile(int rgb) {
        for (int i = 0; i < tileCount; i++) if (tiles[i] == rgb) return i;
        if (tileCount == TILES) return TILES - 1;
        tiles[tileCount] = rgb;
        int x = 64 + tileCount % TILE_ROW * 2, y = 32 + tileCount / TILE_ROW * 2;
        for (int k = 0; k < 4; k++) mesh.pixels[(y + (k >> 1)) * TEX + x + (k & 1)] = 0xFF000000 | rgb;
        mesh.pixelsVersion++;
        return tileCount++;
    }

    // ------------------------------------------------------------------ the quads of a skin

    private boolean filled(Box b, int side, int a, int c) {
        int t = b.texel(side, a, c);
        return mesh.pixels[(t >> 8) * TEX + (t & 255)] >>> 24 >= 128;
    }

    private Shell shell(boolean solidLayer) {
        Shell s = new Shell();
        for (int i = 0; i < model.length; i++) {
            Box b = model[i];
            if (b.layer != 0 && (layers & b.layer) == 0) continue;
            float g = b.layer == 0 ? 0 : solidLayer ? b.thick : b.flat;
            for (int side = 0; side < 6; side++) {
                int na = b.size(A[side]), nb = b.size(B[side]);
                if (b.layer != 0) {                          // nothing painted on this side: no quad
                    boolean any = false;
                    for (int c = 0; c < nb && !any; c++) for (int a = 0; a < na; a++) if (filled(b, side, a, c)) { any = true; break; }
                    if (!any) continue;
                }
                s.quad(i, side);
                for (int k = 0; k < 4; k++) put(s, k, b, side, side, k == 1 || k == 2 ? na : 0, k > 1 ? nb : 0, g, g, 0, 0);
                if (b.layer != 0 && solidLayer) for (int dir = 0; dir < 4; dir++) walls(s, i, b, side, dir, na, nb, g);
            }
        }
        return s;
    }

    /** The visible sides of the raised pixels that face {@code dir} (0 = -a, 1 = +a, 2 = -b, 3 = +b), equal neighbours as one quad. */
    private void walls(Shell s, int box, Box b, int side, int dir, int na, int nb, float g) {
        boolean alongA = dir > 1, plus = (dir & 1) == 1;
        int lines = alongA ? nb : na, length = alongA ? na : nb;
        int axis = alongA ? B[side] : A[side], wall = axis * 2 + (plus ? 1 : 0);
        for (int line = 0; line < lines; line++) for (int i = 0, from = -1; i <= length; i++) {
            boolean open = false;
            if (i < length) {
                int a = alongA ? i : line, c = alongA ? line : i;
                if (filled(b, side, a, c)) {
                    int next = line + (plus ? 1 : -1);
                    if (next >= 0 && next < lines) open = !filled(b, side, alongA ? a : next, alongA ? next : c);
                    else {                                   // round the corner of the box: its pixel there closes the gap
                        int near = (side & 1) == 1 ? b.size(AXIS[side]) - 1 : 0, along = alongA ? a : c, alongAxis = alongA ? A[side] : B[side];
                        open = A[wall] == alongAxis ? !filled(b, wall, along, near) : !filled(b, wall, near, along);
                    }
                }
            }
            if (open && from < 0) from = i;
            if (open || from < 0) continue;
            s.quad(box, wall);
            int edge = line + (plus ? 1 : 0);
            for (int k = 0; k < 4; k++) {
                int at = k == 1 || k == 2 ? i : from;
                put(s, k, b, side, wall, alongA ? at : edge, alongA ? edge : at, g, k > 1 ? g : 0, alongA ? 2 : 1, line);
            }
            from = -1;
        }
    }

    /**
     * One corner: cell edge (a, c) of {@code side}, {@code out} above the body; {@code lit} = the side its light comes from.
     * {@code fixed} = 1 / 2: the picture is read in the middle of column / row {@code line} (a wall has the colour of its own pixel).
     */
    private static void put(Shell s, int k, Box b, int side, int lit, int a, int c, float g, float out, int fixed, int line) {
        int ax = A[side], bx = B[side], nx = AXIS[side], na = b.size(ax), nb = b.size(bx);
        float[] p = new float[3];
        p[ax] = b.lo(ax) - g + a / (float) na * (na + 2 * g);
        p[bx] = b.lo(bx) - g + c / (float) nb * (nb + 2 * g);
        p[nx] = (side & 1) == 0 ? b.lo(nx) - out : b.lo(nx) + b.size(nx) + out;
        // a hair inside, so that the edge never shows the neighbour's pixel
        float ta = fixed == 1 ? line + .5f : k == 1 || k == 2 ? a - .02f : a + .02f;
        float tb = fixed == 2 ? line + .5f : (fixed == 1 ? k == 1 || k == 2 : k > 1) ? c - .02f : c + .02f;
        // the picture runs with or against the axis
        int zero = b.texel(side, 0, 0), one = b.texel(side, 1, 1);
        float u = (one & 255) > (zero & 255) ? (zero & 255) + ta : (zero & 255) + 1 - ta;
        float v = one >> 8 > zero >> 8 ? (zero >> 8) + tb : (zero >> 8) + 1 - tb;
        s.corner(k, p[0], p[1], p[2], u, v, Math.clamp((p[A[lit]] - b.lo(A[lit])) / b.size(A[lit]), 0f, 1f),
                Math.clamp((p[B[lit]] - b.lo(B[lit])) / b.size(B[lit]), 0f, 1f));
    }

    // ------------------------------------------------------------------ one frame

    private final Matrix4f root = new Matrix4f(), m = new Matrix4f(), body = new Matrix4f(), head = new Matrix4f();
    private final Matrix4f[] parts = new Matrix4f[6];
    /** Light at the four corners of every side of the six body boxes (the outer layer uses the same): sky, sun, fire as stored bytes. */
    private final float[] glow = new float[6 * 6 * 4 * 3];
    private final Vector3f t = new Vector3f(), n = new Vector3f();
    private LobbyScene scene;
    private Spot spot;
    /** Which way the pet looks (degrees), how fast it flies, and the time it was last moved. */
    private float petYaw, petSpeed, petTime = -1;

    { for (int i = 0; i < 6; i++) parts[i] = new Matrix4f(); }

    /**
     * @param x,y,z the ground under them (or the top of the seat), yaw like the game
     * @param age   seconds, for everything that moves by itself
     * @param near  true = the outer layer as 3D pixels
     */
    void build(LobbyScene scene, Spot spot, float x, float y, float z, float yaw, LobbyPose pose, float age, float walk, boolean near) {
        this.scene = scene;
        this.spot = spot;
        mesh.clear();
        if (!painted) skin(null, false, ALL);
        root.translation(x, y, z).rotateY((180 - yaw) * DEG).scale(-UNIT, -UNIT, UNIT).translate(0, -24, 0);
        for (int i = 0; i < 6; i++) parts[i].set(root).translate(pose.at[i]).rotate(pose.turn[i]).scale(1, pose.length[i], 1);
        body.set(parts[LobbyPose.BODY]);
        head.set(parts[LobbyPose.HEAD]);

        Shell s = near ? solid : flat;
        if (s == null) {
            s = shell(near);
            if (near) solid = s; else flat = s;
        }
        for (int i = 0; i < 6; i++) light(i);
        for (int q = 0; q < s.quads; q++) {
            Matrix4f p = parts[model[s.box[q]].part];
            int g = (s.box[q] % 6 * 6 + s.side[q]) * 12;
            for (int k = 0; k < 4; k++) {
                int i = q * 28 + k * 7;
                p.transformPosition(s.v[i], s.v[i + 1], s.v[i + 2], t);
                mesh.vertex(t.x, t.y, t.z, s.v[i + 3], s.v[i + 4], glow(g, s.v[i + 5], s.v[i + 6]));
            }
        }
        if (cape != null) cape(pose, age);
        worn(age, walk, yaw);
        float high = hat == 1 ? 16 : hat == 4 ? 13 : hat == 2 ? 12 : (layers & HAT) != 0 ? 8.7f : 8;
        head.transformPosition(0, -high, 0, top);
        head.transformPosition(0, -4, 0, face);
    }

    /** The light on the six sides of box i, worked out at their corners. */
    private void light(int i) {
        Box b = model[i];
        Matrix4f p = parts[b.part];
        for (int side = 0; side < 6; side++) {
            int ax = AXIS[side], sign = (side & 1) == 0 ? -1 : 1;
            p.transformDirection(ax == 0 ? sign : 0, ax == 1 ? sign : 0, ax == 2 ? sign : 0, n).normalize();
            for (int k = 0; k < 4; k++) {
                float fa = k == 1 || k == 3 ? 1 : 0, fb = k > 1 ? 1 : 0;
                float px = b.x, py = b.y, pz = b.z;
                if (A[side] == 0) px += fa * b.w; else pz += fa * b.d;
                if (B[side] == 1) py += fb * b.h; else pz += fb * b.d;
                if (sign > 0) { if (ax == 0) px += b.w; else if (ax == 1) py += b.h; else pz += b.d; }
                p.transformPosition(px, py, pz, t);
                float[] l = scene.light(spot, t.x, t.y, t.z, n.x, n.y, n.z);
                float shade = shade(b.part, side, B[side] == 1 && fb == 0, B[side] == 1 && fb == 1);
                int g = ((i * 6 + side) * 4 + k) * 3;
                glow[g] = 255 * root(l[0] * shade);
                glow[g + 1] = 255 * root(l[1] * (shade < .7f ? shade * .5f : shade));
                glow[g + 2] = 255 * root(l[2] / 2 * (.35f + .65f * shade));
            }
        }
    }

    /** The body's own soft shadow: between the arms and the body, between the legs, under the chin, near the ground. */
    private static float shade(int part, int side, boolean upper, boolean lower) {
        return switch (part) {
            case LobbyPose.HEAD -> side == 3 ? .5f : 1;
            case LobbyPose.BODY -> side == 2 ? .5f : side < 2 ? .6f : side == 4 && upper ? .86f : 1;
            case LobbyPose.RIGHT_ARM -> side == 1 ? .58f : side == 3 ? .85f : 1;
            case LobbyPose.LEFT_ARM -> side == 0 ? .58f : side == 3 ? .85f : 1;
            case LobbyPose.RIGHT_LEG -> side == 1 ? .5f : lower ? .8f : upper ? .92f : 1;
            default -> side == 0 ? .5f : lower ? .8f : upper ? .92f : 1;
        };
    }

    private static float root(float v) { return (float) Math.sqrt(Math.clamp(v, 0f, 1f)); }

    private int glow(int g, float a, float b) {
        float w0 = (1 - a) * (1 - b), w1 = a * (1 - b), w2 = (1 - a) * b, w3 = a * b;
        int c = 0xFF000000;
        for (int i = 0; i < 3; i++) c |= (int) (glow[g + i] * w0 + glow[g + 3 + i] * w1 + glow[g + 6 + i] * w2 + glow[g + 9 + i] * w3 + .5f) << i * 8;
        return c;
    }

    /** The scene's light on a surface at (px, py, pz) of a matrix, turned to (nx, ny, nz) there. */
    private int light(Matrix4f p, float px, float py, float pz, float nx, float ny, float nz, float shade) {
        p.transformPosition(px, py, pz, t);
        p.transformDirection(nx, ny, nz, n).normalize();
        float[] l = scene.light(spot, t.x, t.y, t.z, n.x, n.y, n.z);
        return FigureMesh.light(l[0] * shade, l[1] * shade, l[2] * shade, 255);
    }

    private void vertex(Matrix4f p, float x, float y, float z, float u, float v, int light) {
        p.transformPosition(x, y, z, t);
        mesh.vertex(t.x, t.y, t.z, u / TEX, v / TEX, light);
    }

    /** The cape hangs from the neck and ripples (like the wavy cape in the game: 16 rows, here 8). */
    private void cape(LobbyPose pose, float age) {
        m.set(body).translate(0, 0, 2.05f).rotateX(pose.capeOut);
        final int rows = 8;
        float y0 = 0, z0 = 0;
        int out0 = 0, in0 = 0;
        for (int i = 0; i <= rows; i++) {
            float y = i * 16f / rows, z = pose.capeWave * (float) Math.pow(y / 16, 1.2) * (float) Math.sin(age * 3.4f - y * .42f);
            float slope = pose.capeWave * .42f * (y / 16) * (float) Math.cos(age * 3.4f - y * .42f);
            int out = light(m, 0, y, 1 + z, 0, slope, 1, 1), in = light(m, 0, y, z, 0, -slope, -1, .6f);
            if (i > 0) {
                float a = y0 + 1, b = y + 1;
                // outside: x +5 is the picture's column 1
                if (bigCape) side(5, -5, y0, y, 1 + z0, 1 + z, BIG_X + .05f, BIG_X + BIG_W - .05f, BIG_Y + y0 * BIG_N + .05f, BIG_Y + y * BIG_N - .05f, out0, out);
                else side(5, -5, y0, y, 1 + z0, 1 + z, 65.02f, 74.98f, a, b, out0, out);
                side(-5, 5, y0, y, z0, z, 76.02f, 85.98f, a, b, in0, in);
                for (int e = -5; e <= 5; e += 10) {
                    int l = light(m, e, (y0 + y) / 2, .5f, e, 0, 0, .9f);
                    float u = e < 0 ? 75.5f : 64.5f;
                    vertex(m, e, y0, z0, u, a, l);
                    vertex(m, e, y0, 1 + z0, u, a, l);
                    vertex(m, e, y, 1 + z, u, b, l);
                    vertex(m, e, y, z, u, b, l);
                }
            }
            y0 = y;
            z0 = z;
            out0 = out;
            in0 = in;
        }
        int l = light(m, 0, 16, .5f, 0, 1, 0, 1), top = light(m, 0, 0, .5f, 0, -1, 0, 1);
        for (int e = 0; e < 2; e++) {
            float y = e * 16, z = e * z0, u = e == 0 ? 65 : 75;
            int c = e == 0 ? top : l;
            vertex(m, -5, y, z, u, .1f, c);
            vertex(m, 5, y, z, u + 10, .1f, c);
            vertex(m, 5, y, 1 + z, u + 10, .9f, c);
            vertex(m, -5, y, 1 + z, u, .9f, c);
        }
    }

    private void side(float xa, float xb, float y0, float y1, float z0, float z1, float ua, float ub, float va, float vb, int l0, int l1) {
        vertex(m, xa, y0, z0, ua, va, l0);
        vertex(m, xb, y0, z0, ub, va, l0);
        vertex(m, xb, y1, z1, ub, vb, l1);
        vertex(m, xa, y1, z1, ua, vb, l1);
    }

    boolean hasPet() { return !petBoxes.isEmpty(); }

    /** Wings, hat and pet, placed like {@code Outfits.render} does; the pet floats beside its owner instead of sitting on them. */
    private void worn(float age, float walk, float yaw) {
        float ticks = age * 20;
        if (Math.abs(ticks - shapesAt) > .6f) {              // about 30 times a second is enough for a tail
            shapesAt = ticks;
            if (tileCount > TILES * 3 / 4) {                 // a travelling theme colour uses more and more: start again
                tileCount = 0;
                wingsAt = -1e9f;
            }
            if (Math.abs(ticks - wingsAt) > 3) {             // wings only change their colour
                wingsAt = ticks;
                wingBoxes = coloured(LobbyShapes.wing(wings, sky));
                for (int i = 0; i < wingBoxes.size(); i++) {      // feathers overlap: neighbours never on the same plane
                    float[] b = wingBoxes.get(i);
                    b[2] -= .03f * (i % 3);
                    b[5] += .03f * (i % 3);
                }
            }
            hatBoxes = coloured(LobbyShapes.hat(hat, ticks));
            petBoxes = coloured(LobbyShapes.pet(pet, ticks));
        }
        if (!hatBoxes.isEmpty()) {
            if (hat == 3) boxes(m.set(head).scale(1.08f, 1, 1.08f), hatBoxes, false, -10);   // the bandana goes over the hair
            else boxes(head, hatBoxes, hat == 4, -10);
        }
        if (!wingBoxes.isEmpty()) {
            float flap = (float) Math.sin(ticks * (.1f + .08f * walk)) * (9 + 4 * walk);
            for (int side = -1; side <= 1; side += 2) {
                m.set(body).translate(side * 1.5f, 2.5f, cape == null ? 2.3f : 3.4f).scale(side, 1, 1)
                        .rotateY(-(28 + flap) * DEG).rotateZ(-12 * DEG);
                boxes(m, wingBoxes, false, 5);
            }
        }
        if (petBoxes.isEmpty()) return;
        // its place is beside the shoulder; it flies there with a little delay, and looks where it is going
        root.transformPosition(14 + walk, 2.5f - 1.5f * walk, -1 + 6 * walk, t);
        float dt = Math.clamp(age - petTime, 0f, .1f);
        petTime = age;
        if (dt == 0 || Float.isNaN(petAt.x) || petAt.distanceSquared(t) > 36) {      // time stands still, or a new place
            petAt.set(t);
            petYaw = yaw;
            petSpeed = 0;
        }
        float k = 1 - (float) Math.exp(-dt * 5.5f), dx = (t.x - petAt.x) * k, dz = (t.z - petAt.z) * k, fast = dt == 0 ? 0 : (float) Math.hypot(dx, dz) / dt;
        petAt.add(dx, (t.y - petAt.y) * k, dz);
        petSpeed += (fast - petSpeed) * (1 - (float) Math.exp(-dt * 8));
        float ahead = Math.clamp((petSpeed - .6f) / 1.2f, 0f, 1f), to = dt > 0 && ahead > 0 ? (float) Math.atan2(-dx, dz) / DEG : yaw;
        float look = yaw + LobbyWalk.wrap(to - yaw) * ahead;
        petYaw += LobbyWalk.wrap(look - petYaw) * (1 - (float) Math.exp(-dt * 7));
        float bob = (float) Math.sin(age * 1.7f) * 1.1f * UNIT, sway = (float) Math.sin(age * .8f + pet) * 14;
        m.translation(petAt.x, petAt.y - bob, petAt.z).rotateY((180 - petYaw) * DEG).scale(-UNIT, -UNIT, UNIT)
                .rotateY(sway * DEG).rotateX(ahead * 9 * DEG).rotateZ((float) Math.sin(age * 1.3f) * 4 * DEG).scale(1.02f);
        boxes(m, petBoxes, pet == 4, -3);
    }

    /** Swaps the colour of each box for the tile that holds it. */
    private List<float[]> coloured(List<float[]> list) {
        for (float[] b : list) b[6] = tile(Float.floatToRawIntBits(b[6]) & 0xFFFFFF);
        return list;
    }

    private final int[] sides = new int[6];

    /** Coloured boxes; {@code middle} = the height the light is taken at. */
    private void boxes(Matrix4f p, List<float[]> list, boolean glows, float middle) {
        for (int s = 0; s < 6; s++) {
            int sign = (s & 1) == 0 ? -1 : 1, ax = AXIS[s];
            sides[s] = glows ? FigureMesh.light(1, 1, 1, 0)
                    : light(p, 0, middle, 0, ax == 0 ? sign : 0, ax == 1 ? sign : 0, ax == 2 ? sign : 0, 1);
        }
        for (int i = 0; i < list.size(); i++) {
            float[] b = list.get(i);
            int tile = (int) b[6];
            float u = 65 + tile % TILE_ROW * 2, v = 33 + tile / TILE_ROW * 2;
            for (int s = 0; s < 6; s++) for (int k = 0; k < 4; k++) {
                float a = k == 1 || k == 2 ? 1 : 0, c = k > 1 ? 1 : 0;
                float x = AXIS[s] == 0 ? s & 1 : a, y = AXIS[s] == 1 ? s & 1 : c, z = AXIS[s] == 2 ? s & 1 : A[s] == 2 ? a : c;
                vertex(p, b[0] + (b[3] - b[0]) * x, b[1] + (b[4] - b[1]) * y, b[2] + (b[5] - b[2]) * z, u, v, sides[s]);
            }
        }
    }
}
