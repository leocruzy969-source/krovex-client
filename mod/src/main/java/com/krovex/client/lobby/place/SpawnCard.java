package com.krovex.client.lobby.place;

import com.krovex.client.lobby.LobbyCam;
import com.krovex.client.lobby.LobbyFiles;
import com.krovex.client.lobby.LobbyMesh;
import com.krovex.client.lobby.LobbyPictures;
import com.krovex.client.lobby.LobbyPlaces;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import javax.imageio.ImageIO;
import org.joml.Matrix4f;

/** Paints the small picture of a server place for the chooser, without the graphics card. Worker thread. */
final class SpawnCard {
    /** It is painted this many times bigger and then made small: smooth edges. */
    private static final int FINE = 2, LEVELS = 5;
    /** The light of the Clear Day sky, as LobbyLook works it out (linear). */
    private static final float[] SKY = {.23f, .36f, .68f}, SUN = {1.80f, 1.79f, 1.73f}, FIRE = {2.6f, 1.22f, .44f}, HAZE = {.38f, .62f, .88f};
    /** Where the horizon is in the picture of that sky, from the top. */
    private static final float HORIZON = .66f;
    private static final int CURVE = 4096;
    private static final float[] LINEAR = new float[256];
    /** From light (0..1) to a picture value, with the soft shoulder of core/lobby.fsh. */
    private static final int[] SHOWN = new int[CURVE * 2 + 1];
    static {
        for (int i = 0; i < 256; i++) LINEAR[i] = (float) Math.pow(i / 255.0, 2.2);
        for (int i = 0; i < SHOWN.length; i++) {
            double v = i / (double) CURVE;
            if (v > .4) v = .4 + .6 * (1 - Math.exp(-(v - .4) / .6));
            SHOWN[i] = (int) Math.round(255 * Math.pow(Math.min(1, v), 1 / 2.2));
        }
    }

    private final int w, h;
    private final int[] px;
    private final float[] depth;
    private final LobbyMesh mesh;
    private final float haze;
    /** Per picture and size: ARGB, tinted. */
    private final int[][][] tiles;
    /** Up to 5 points of one side of a block: x, y in the picture, 1 / distance, then u, v, sky, sun, fire times that. */
    private final float[][] point = new float[6][8], cut = new float[4][8];

    private SpawnCard(LobbyPlaces.Loaded place, LobbyFiles files, int w, int h) {
        this.w = w;
        this.h = h;
        px = new int[w * h];
        depth = new float[w * h];
        mesh = place.mesh();
        haze = place.scene().haze;
        tiles = new int[mesh.textures.length][][];
        for (int i = 0; i < tiles.length; i++) tiles[i] = tile(files, mesh.textures[i], mesh.tints[i]);
    }

    /** The place from its play camera under a calm day sky: {@code w * h} opaque ARGB pixels. */
    static int[] paint(LobbyPlaces.Loaded place, LobbyFiles files, int w, int h) {
        SpawnCard c = new SpawnCard(place, files, w * FINE, h * FINE);
        LobbyCam play = place.scene().play;
        // nobody stands there: the camera looks a little higher, over the empty ground
        LobbyCam cam = new LobbyCam(play.ex(), play.ey(), play.ez(), play.tx(), play.ty(), play.tz(), play.fov() + 6, 0, -.16f, play.focus(), 0);
        c.sky(cam);
        Matrix4f m = cam.matrix(w / (float) h);
        for (int pass = 0; pass < 2; pass++) for (int q = 0; q < c.mesh.quads; q++) {
            byte s = c.mesh.surface[q];
            if ((s == LobbyMesh.WATER || s == LobbyMesh.GLASS) == (pass == 1)) c.quad(m, q, s);
        }
        int[] out = new int[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int r = 0, g = 0, b = 0;
            for (int j = 0; j < FINE; j++) for (int i = 0; i < FINE; i++) {
                int v = c.px[(y * FINE + j) * c.w + x * FINE + i];
                r += v >> 16 & 255;
                g += v >> 8 & 255;
                b += v & 255;
            }
            int n = FINE * FINE;
            out[y * w + x] = 0xFF000000 | r / n << 16 | g / n << 8 | b / n;
        }
        return out;
    }

    // ------------------------------------------------------------------ pictures

    /** The first frame of a block picture and its smaller copies; the smaller ones of leaves stay as dense. */
    private static int[][] tile(LobbyFiles files, String name, int tint) {
        LobbyPictures.Raw raw = LobbyPictures.read(files, name);
        int side = raw == null ? 1 : Integer.highestOneBit(Math.clamp(Math.min(raw.w(), raw.h()), 1, 64)), from = raw == null ? 1 : Math.min(raw.w(), raw.h());
        int[][] out = new int[LEVELS][];
        out[0] = new int[side * side];
        for (int i = 0; i < out[0].length; i++) {
            int c = raw == null ? 0xFF7D7D7D : raw.argb()[(i / side * from / side) * raw.w() + i % side * from / side];
            out[0][i] = c & 0xFF000000 | (c >> 16 & 255) * (tint >> 16 & 255) / 255 << 16 | (c >> 8 & 255) * (tint >> 8 & 255) / 255 << 8 | (c & 255) * (tint & 255) / 255;
        }
        for (int l = 1; l < LEVELS; l++) {
            int big = Math.max(1, side >> l - 1), small = Math.max(1, big / 2);
            if (big == 1) { out[l] = out[l - 1]; continue; }
            out[l] = new int[small * small];
            for (int i = 0; i < out[l].length; i++) {
                int a = 0, r = 0, g = 0, b = 0;
                for (int k = 0; k < 4; k++) {
                    int c = out[l - 1][(i / small * 2 + k / 2) * big + i % small * 2 + k % 2], v = c >>> 24;
                    a += v;
                    r += (c >> 16 & 255) * v;
                    g += (c >> 8 & 255) * v;
                    b += (c & 255) * v;
                }
                int all = Math.max(1, a);
                out[l][i] = Math.min(255, a * 5 / 16) << 24 | r / all << 16 | g / all << 8 | b / all;
            }
        }
        return out;
    }

    /** Krovex's own picture of the Clear Day sky, laid behind the place with its horizon where the camera has it. */
    private void sky(LobbyCam cam) {
        BufferedImage img = null;
        try (InputStream in = SpawnCard.class.getResourceAsStream("/assets/krovex-client/textures/sky_preview/clear_day.png")) {
            if (in != null) img = ImageIO.read(in);
        } catch (IOException | RuntimeException ignored) { }                 // then only its colours
        double away = Math.max(.01, Math.hypot(cam.tx() - cam.ex(), cam.tz() - cam.ez()));
        // a point as high as the camera and far away: there is the horizon
        float[] at = cam.project(cam.ex() + (float) ((cam.tx() - cam.ex()) / away * 1000), cam.ey(), cam.ez() + (float) ((cam.tz() - cam.ez()) / away * 1000), w, h);
        // only the part above the horizon, without its sun: here the light comes from behind
        float scale = .72f;
        int ground = colour(HAZE[0], HAZE[1], HAZE[2]);
        if (img != null) {
            int r = 0, g = 0, b = 0, n = 0;
            for (int x = 0; x < img.getWidth(); x += 8, n++) { int c = img.getRGB(x, (int) (HORIZON * img.getHeight()) - 2); r += c >> 16 & 255; g += c >> 8 & 255; b += c & 255; }
            ground = r / n << 16 | g / n << 8 | b / n;
        }
        for (int y = 0; y < h; y++) {
            float v = HORIZON + (y - at[1]) / h * scale;
            for (int x = 0; x < w; x++) {
                int c;
                if (img == null || v >= HORIZON - .01f) c = ground;
                else c = smooth(img, .5f + (x / (float) w - .5f) * scale, Math.max(0, v));
                px[y * w + x] = c;
            }
        }
    }

    private static int smooth(BufferedImage img, float u, float v) {
        float x = Math.clamp(u * img.getWidth() - .5f, 0, img.getWidth() - 1.001f), y = Math.clamp(v * img.getHeight() - .5f, 0, img.getHeight() - 1.001f), kx = x - (int) x, ky = y - (int) y;
        int a = img.getRGB((int) x, (int) y), b = img.getRGB((int) x + 1, (int) y), c = img.getRGB((int) x, (int) y + 1), d = img.getRGB((int) x + 1, (int) y + 1), out = 0;
        for (int s = 0; s <= 16; s += 8) out |= Math.round(((a >> s & 255) * (1 - kx) + (b >> s & 255) * kx) * (1 - ky) + ((c >> s & 255) * (1 - kx) + (d >> s & 255) * kx) * ky) << s;
        return out;
    }

    private static int colour(float r, float g, float b) { return shown(r) << 16 | shown(g) << 8 | shown(b); }
    private static int shown(float v) { return SHOWN[Math.min(SHOWN.length - 1, (int) (v * CURVE))]; }

    // ------------------------------------------------------------------ blocks

    private void quad(Matrix4f m, int q, byte surface) {
        int c = q * 20, l = q * 12, n = 0;
        for (int k = 0; k < 4; k++, c += 5, l += 3) {
            float x = mesh.corners[c], y = mesh.corners[c + 1], z = mesh.corners[c + 2];
            float[] p = cut[k];
            p[0] = m.m00() * x + m.m10() * y + m.m20() * z + m.m30();
            p[1] = m.m01() * x + m.m11() * y + m.m21() * z + m.m31();
            p[2] = m.m03() * x + m.m13() * y + m.m23() * z + m.m33();
            p[3] = mesh.corners[c + 3];
            p[4] = mesh.corners[c + 4];
            for (int i = 0; i < 3; i++) { float v = (mesh.light[l + i] & 255) / 255f; p[5 + i] = v * v * (i == 2 ? 2 : 1); }
        }
        for (int side = 0; side < 4; side++) {
            boolean all = true;
            for (int k = 0; k < 4 && all; k++) all = side == 0 ? cut[k][0] < -cut[k][2] : side == 1 ? cut[k][0] > cut[k][2] : side == 2 ? cut[k][1] < -cut[k][2] : cut[k][1] > cut[k][2];
            if (all) return;
        }
        // cut off what is behind the camera, then to the picture
        for (int k = 0; k < 4; k++) {
            float[] a = cut[k], b = cut[(k + 1) % 4];
            if (a[2] >= .1f) put(point[n++], a, b, 0);
            if (a[2] >= .1f != b[2] >= .1f) put(point[n++], a, b, (.1f - a[2]) / (b[2] - a[2]));
        }
        for (int k = 2; k < n; k++) triangle(point[0], point[k - 1], point[k], mesh.texture[q], surface);
    }

    private void put(float[] to, float[] a, float[] b, float t) {
        float deep = a[2] + (b[2] - a[2]) * t, one = 1 / deep;
        to[0] = ((a[0] + (b[0] - a[0]) * t) * one * .5f + .5f) * w;
        to[1] = (.5f - (a[1] + (b[1] - a[1]) * t) * one * .5f) * h;
        to[2] = one;
        for (int i = 3; i < 8; i++) to[i] = (a[i] + (b[i] - a[i]) * t) * one;
    }

    private void triangle(float[] a, float[] b, float[] c, int texture, byte surface) {
        float area = (b[0] - a[0]) * (c[1] - a[1]) - (c[0] - a[0]) * (b[1] - a[1]);
        if (Math.abs(area) < 1e-4f) return;
        int x0 = Math.max(0, (int) Math.floor(Math.min(a[0], Math.min(b[0], c[0])))), x1 = Math.min(w - 1, (int) Math.ceil(Math.max(a[0], Math.max(b[0], c[0]))));
        int y0 = Math.max(0, (int) Math.floor(Math.min(a[1], Math.min(b[1], c[1])))), y1 = Math.min(h - 1, (int) Math.ceil(Math.max(a[1], Math.max(b[1], c[1]))));
        // the size of the block picture that fits: as many of its pixels as the triangle has
        float au = a[3] / a[2], av = a[4] / a[2], bu = b[3] / b[2], bv = b[4] / b[2], cu = c[3] / c[2], cv = c[4] / c[2];
        int[][] tile = tiles[texture];
        float pixels = Math.abs((bu - au) * (cv - av) - (cu - au) * (bv - av)) * tile[0].length / Math.abs(area);
        int level = Math.clamp(Math.round((float) (Math.log(Math.max(1e-6, pixels)) / Math.log(4)) + .45f), 0, LEVELS - 1);
        int[] from = tile[level];
        int side = (int) Math.sqrt(from.length);
        float k = 1 / area;
        for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) {
            float qx = x + .5f, qy = y + .5f;
            float e = ((c[0] - b[0]) * (qy - b[1]) - (c[1] - b[1]) * (qx - b[0])) * k, f = ((a[0] - c[0]) * (qy - c[1]) - (a[1] - c[1]) * (qx - c[0])) * k, g = 1 - e - f;
            if (e < 0 || f < 0 || g < 0) continue;
            float one = a[2] * e + b[2] * f + c[2] * g;
            int i = y * w + x;
            if (one <= depth[i]) continue;
            float deep = 1 / one;
            int u = Math.clamp((int) ((a[3] * e + b[3] * f + c[3] * g) * deep * side), 0, side - 1), v = Math.clamp((int) ((a[4] * e + b[4] * f + c[4] * g) * deep * side), 0, side - 1), t = from[v * side + u];
            boolean clear = surface == LobbyMesh.WATER || surface == LobbyMesh.GLASS;
            if (!clear && t >>> 24 < 128) continue;
            float sky = (a[5] * e + b[5] * f + c[5] * g) * deep, sun = (a[6] * e + b[6] * f + c[6] * g) * deep, fire = (a[7] * e + b[7] * f + c[7] * g) * deep, fog = (float) Math.exp(-haze * deep);
            float r = LINEAR[t >> 16 & 255], gr = LINEAR[t >> 8 & 255], bl = LINEAR[t & 255];
            if (surface == LobbyMesh.GLOW) { r *= 1.1f + r; gr *= 1.1f + gr; bl *= 1.1f + bl; }
            else {
                r *= SKY[0] * sky + SUN[0] * sun + FIRE[0] * fire + .014f;
                gr *= SKY[1] * sky + SUN[1] * sun + FIRE[1] * fire + .014f;
                bl *= SKY[2] * sky + SUN[2] * sun + FIRE[2] * fire + .014f;
            }
            int col = colour(HAZE[0] + (r - HAZE[0]) * fog, HAZE[1] + (gr - HAZE[1]) * fog, HAZE[2] + (bl - HAZE[2]) * fog);
            if (clear) {
                // water shows a good part of the sky, glass only its frame
                int behind = px[i], much = surface == LobbyMesh.WATER ? 170 : t >>> 24;
                if (surface == LobbyMesh.WATER) col = mix(colour(HAZE[0], HAZE[1], HAZE[2]), col, 150);
                px[i] = mix(col, behind, much);
                continue;
            }
            depth[i] = one;
            px[i] = col;
        }
    }

    /** {@code much} of 255 of the first colour, the rest of the second. */
    private static int mix(int a, int b, int much) {
        int out = 0;
        for (int s = 0; s <= 16; s += 8) out |= ((a >> s & 255) * much + (b >> s & 255) * (255 - much)) / 255 << s;
        return out;
    }
}
