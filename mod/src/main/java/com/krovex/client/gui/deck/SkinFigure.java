package com.krovex.client.gui.deck;

import com.krovex.client.gui.deck.LobbyCloset.Cloth;
import com.krovex.client.gui.deck.LobbyCloset.Look;
import com.krovex.client.gui.deck.LobbyFigures.Box;
import com.krovex.client.gui.deck.LobbyPics.Px;

import java.util.ArrayList;
import java.util.List;

/**
 * A player that can be turned smoothly, for deck windows: the boxes of {@link LobbyFigures}, drawn as flat pieces cut out of one
 * small picture. No entity rendering of the game is used, so other mods cannot make it disappear and it needs no world.
 * The picture is only made again when something changes; a frame costs well under a tenth of a millisecond.
 */
final class SkinFigure {
    private static final int SIZE = 512;
    /** Looked at from a little above. */
    private static final float PITCH = 9;

    /** One side of a box: its corners and its place in the picture. */
    private record Face(Box box, int axis, boolean high, float u0, float v0, float u1, float v1) {}
    /** A box, or a body part with its outer layer ({@code near} = the outer layer). */
    private record Part(Box far, Box near, List<Face> faces) {}
    /** Parts that are in front of or behind the rest together (a wing, the pet), and the space they take. */
    private record Group(Box bounds, List<Part> parts) {}

    private String key;
    private List<Group> groups = List.of();
    private int faces;
    private int[] picture;
    private float[] quads = new float[0];

    /**
     * Draws the player with the soles at ({@code cx}, {@code feet}); a skin pixel is {@code unit} design px, so the figure is 32 units
     * tall (a hat more). {@code yaw} 0 = facing you. False = nothing to draw yet.
     */
    boolean draw(LobbyCloset c, Cloth skin, boolean slim, Look look, float yaw, float cx, float feet, float unit) { return draw(c, skin, slim, look, null, yaw, cx, feet, unit); }

    /** {@code minecraft} = the cape of the Minecraft account, seen as in the game: under no Krovex cape and no wings. May be null. */
    boolean draw(LobbyCloset c, Cloth skin, boolean slim, Look look, Cloth minecraft, float yaw, float cx, float feet, float unit) {
        if (skin == null) return false;
        if (key != null && !DeckGfx.has("figure|" + key, SIZE, SIZE)) key = null;           // its picture is gone: made again
        dress(c, skin, slim, look, look.cape() < 0 && look.wings() == 0 ? minecraft : null);
        double[] a = LobbyFigures.axes(yaw, PITCH);
        if (quads.length < faces * 16) quads = new float[faces * 16];
        int n = 0;
        float ground = (float) (24 * a[4]);
        for (int g : order(groups.stream().map(Group::bounds).toList(), a)) for (int i : order(groups.get(g).parts.stream().map(Part::near).toList(), a)) {
            Part p = groups.get(g).parts.get(i);
            // the far side of the outer layer shows through its holes, then the part itself, then the near side
            for (int pass = p.far == p.near ? 1 : 0; pass < 3; pass++) for (Face f : p.faces) {
                boolean facing = a[6 + f.axis] > 0 != f.high;
                if (pass == 0 ? f.box != p.near || facing : pass == 1 ? f.box != p.far || !facing : p.far == p.near || f.box != p.near || !facing) continue;
                n = quad(f, a, cx, feet - ground * unit, unit, n);
            }
        }
        DeckGfx.imageQuads("figure|" + key, SIZE, SIZE, quads, n, (w, h) -> picture);
        picture = null;                                                // the graphics card has it
        return true;
    }

    private int quad(Face f, double[] a, float cx, float cy, float unit, int n) {
        Box b = f.box;
        for (int i = 0; i < 4; i++) {
            float s = i == 1 || i == 2 ? 1 : 0, t = i > 1 ? 1 : 0;                                   // round the four corners
            float x = f.axis == 0 ? f.high ? b.x1() : b.x0() : b.x0() + (b.x1() - b.x0()) * s;
            float y = f.axis == 1 ? f.high ? b.y1() : b.y0() : b.y0() + (b.y1() - b.y0()) * t;
            float z = f.axis == 2 ? f.high ? b.z1() : b.z0() : b.z0() + (b.z1() - b.z0()) * (f.axis == 0 ? s : t);
            int o = n * 16 + i * 4;
            quads[o] = cx + (float) (x * a[0] + y * a[1] + z * a[2]) * unit;
            quads[o + 1] = cy + (float) (x * a[3] + y * a[4] + z * a[5]) * unit;
            quads[o + 2] = f.u0 + (f.u1 - f.u0) * s;
            quads[o + 3] = f.v0 + (f.v1 - f.v0) * t;
        }
        return n + 1;
    }

    // ------------------------------------------------------------------ what it is made of

    private void dress(LobbyCloset c, Cloth skin, boolean slim, Look l, Cloth minecraft) {
        boolean skyCape = LobbyThumbs.skyCape(l.cape()), skies = skyCape || LobbyThumbs.skyWings(l.wings());
        Cloth cape = l.cape() < 0 ? minecraft : skyCape ? null : c.cape(l.cape(), l.colour());
        String before = skin.key() + slim + "|" + (cape == null ? "" : cape.key()), after = "|" + l.wings() + "|" + l.hat() + "|" + l.pet() + "|" + (LobbyThumbs.themed(l) ? c.accent() : 0);
        if ((before + (skies ? l.sky() + skyCape : "") + after).equals(key)) return;
        Px sky = skies ? LobbyThumbs.skyPixels(l.sky()) : null;
        if (skies && sky == null && key != null) return;               // the figure stays as it was until the sky is read
        String now = before + (sky == null ? "" : l.sky() + skyCape) + after;
        if (now.equals(key)) return;
        key = now;
        int[] cloth = cape != null ? cape.argb() : skyCape && sky != null ? LobbyThumbs.skyCloth(sky) : null;
        // the "Your sky" wings wait for their picture
        var wearing = new LobbyFigures.Wearing(skin.argb(), slim, cloth, LobbyThumbs.skyWings(l.wings()) && sky == null ? 0 : l.wings(), l.hat(), l.pet(), sky);
        List<Box> boxes = new ArrayList<>();
        int[] at = LobbyFigures.boxes(boxes, wearing);
        int middle = (at[0] + at[1]) / 2;                              // where the other wing starts
        Px through = LobbyFigures.skyWings(wearing) ? sky : null;
        picture = new int[SIZE * SIZE];
        shelfX = shelfY = shelfH = 0;
        groups = new ArrayList<>();
        faces = 0;
        for (int i = 0; i < boxes.size(); i++) {
            Box far = boxes.get(i), near = i < 12 ? boxes.get(++i) : far;                               // the six body parts come in twos
            boolean joins = i > at[0] && i < at[1] && i != middle || i > at[2];
            List<Face> sides = new ArrayList<>();
            sides(sides, far, i >= at[0] && i < at[1] ? through : null);
            if (near != far) sides(sides, near, null);
            faces += sides.size();
            Group last = joins ? groups.removeLast() : new Group(near, new ArrayList<>());
            last.parts.add(new Part(far, near, sides));
            groups.add(new Group(around(last.bounds, near), last.parts));
        }
    }

    private static Box around(Box a, Box b) {
        return new Box(Math.min(a.x0(), b.x0()), Math.min(a.y0(), b.y0()), Math.min(a.z0(), b.z0()), Math.max(a.x1(), b.x1()), Math.max(a.y1(), b.y1()), Math.max(a.z1(), b.z1()),
                0, null, 0, 0, 0, 0, 0, false);
    }

    private int shelfX, shelfY, shelfH;

    private void sides(List<Face> out, Box b, Px sky) {
        for (int axis = 0; axis < 3; axis++) for (int side = 0; side < 2; side++) {
            boolean high = side == 1;
            int w = b.tex() == null ? sky == null ? 1 : 6 : axis == 0 ? b.d() : b.w(), h = b.tex() == null ? sky == null ? 1 : 6 : axis == 1 ? b.d() : b.h();
            if (b.cape()) { int k = LobbyFigures.fine(b.tex()); w *= k; h *= k; }
            if (shelfX + w > SIZE) { shelfX = 0; shelfY += shelfH; shelfH = 0; }
            if (shelfY + h > SIZE) return;
            double look = high ? -1 : 1;                                                               // from outside onto this side
            for (int v = 0; v < h; v++) for (int u = 0; u < w; u++) {
                double s = (u + .5) / w, t = (v + .5) / h;
                double x = axis == 0 ? high ? b.x1() : b.x0() : b.x0() + (b.x1() - b.x0()) * s, y = axis == 1 ? high ? b.y1() : b.y0() : b.y0() + (b.y1() - b.y0()) * t;
                double z = axis == 2 ? high ? b.z1() : b.z0() : b.z0() + (b.z1() - b.z0()) * (axis == 0 ? s : t);
                int c = LobbyFigures.hit(b, axis, x, y, z, look, look, look);
                if (sky != null) c = LobbyFigures.shade(0xFF000000 | at(sky, x, y), axis == 2 ? 1.45 : .95);
                picture[(shelfY + v) * SIZE + shelfX + u] = c >>> 24 < 40 ? 0 : c | 0xFF000000;
            }
            // a hair inside, so a rounding error never picks the neighbour's pixel
            out.add(new Face(b, axis, high, (shelfX + .01f) / SIZE, (shelfY + .01f) / SIZE, (shelfX + w - .01f) / SIZE, (shelfY + h - .01f) / SIZE));
            shelfX += w;
            shelfH = Math.max(shelfH, h);
        }
    }

    /** The sky behind a point of the wings, stretched over both of them. */
    private static int at(Px sky, double x, double y) {
        int u = Math.clamp((int) ((x + 20) / 40 * sky.w()), 0, sky.w() - 1), v = Math.clamp((int) ((y + 12) / 40 * sky.h()), 0, sky.h() - 1);
        return sky.argb()[v * sky.w() + u] & 0xFFFFFF;
    }

    // ------------------------------------------------------------------ back to front

    /**
     * Which box comes first: of two boxes that cover each other on screen, with a gap (or the smallest overlap) between them along
     * an axis, the one farther along the view is behind.
     */
    private static int[] order(List<Box> boxes, double[] a) {
        int n = boxes.size();
        int[] waits = new int[n], out = new int[n];
        boolean[][] before = new boolean[n][n];
        float[][] shadow = new float[n][];
        for (int i = 0; i < n; i++) shadow[i] = shadow(boxes.get(i), a);
        for (int i = 0; i < n; i++) for (int j = i + 1; j < n; j++) {
            float[] p = shadow[i], q = shadow[j];
            if (p[1] <= q[0] || q[1] <= p[0] || p[3] <= q[2] || q[3] <= p[2]) continue;
            boolean first = behind(boxes.get(i), boxes.get(j), a);
            before[first ? i : j][first ? j : i] = true;
            waits[first ? j : i]++;
        }
        boolean[] done = new boolean[n];
        for (int k = 0; k < n; k++) {
            int best = -1;
            for (int i = 0; i < n; i++) {                              // boxes can overlap in a ring: then the farthest goes first
                if (done[i]) continue;
                boolean free = waits[i] == 0, bestFree = best >= 0 && waits[best] == 0;
                if (best < 0 || free && !bestFree || free == bestFree && depth(boxes.get(i), a) > depth(boxes.get(best), a)) best = i;
            }
            done[best] = true;
            out[k] = best;
            for (int i = 0; i < n; i++) if (before[best][i]) waits[i]--;
        }
        return out;
    }

    private static boolean behind(Box p, Box q, double[] a) {
        double best = -1.2;
        Boolean first = null;
        double[][] gaps = {{q.x0() - p.x1(), p.x0() - q.x1()}, {q.y0() - p.y1(), p.y0() - q.y1()}, {q.z0() - p.z1(), p.z0() - q.z1()}};
        for (int i = 0; i < 3; i++) for (int s = 0; s < 2; s++) if (gaps[i][s] > best) {
            best = gaps[i][s];
            // s 0: p has the smaller numbers. In the same plane (a spot on a wing) the thicker one sticks out on both sides
            first = Math.abs(gaps[i][0] - gaps[i][1]) < .01 ? thick(p, i) < thick(q, i) : s == 0 != a[6 + i] > 0;
        }
        // one inside the other: a hat is higher than the head, and it is seen from above
        return first != null ? first : depth(p, a) > depth(q, a);
    }

    private static float thick(Box b, int axis) { return axis == 0 ? b.x1() - b.x0() : axis == 1 ? b.y1() - b.y0() : b.z1() - b.z0(); }

    /** Its bounds on screen: left, right, top, bottom. */
    private static float[] shadow(Box b, double[] a) {
        double x = ((b.x0() + b.x1()) * a[0] + (b.z0() + b.z1()) * a[2]) / 2, y = ((b.x0() + b.x1()) * a[3] + (b.y0() + b.y1()) * a[4] + (b.z0() + b.z1()) * a[5]) / 2;
        double w = ((b.x1() - b.x0()) * Math.abs(a[0]) + (b.z1() - b.z0()) * Math.abs(a[2])) / 2;
        double h = ((b.x1() - b.x0()) * Math.abs(a[3]) + (b.y1() - b.y0()) * Math.abs(a[4]) + (b.z1() - b.z0()) * Math.abs(a[5])) / 2;
        return new float[] {(float) (x - w), (float) (x + w), (float) (y - h), (float) (y + h)};
    }

    private static double depth(Box b, double[] a) { return (b.x0() + b.x1()) * a[6] + (b.y0() + b.y1()) * a[7] + (b.z0() + b.z1()) * a[8]; }
}
