package com.krovex.client.features;

import com.mojang.blaze3d.systems.ProjectionType;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.util.math.MatrixStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

/**
 * Cloth that is a window into a sky (the "Your sky" cape and wings). Every corner looks up its place in the sky picture
 * from where it is on the screen, not from where it is on the cloth, so the sky stands still behind it while the player
 * turns, and slides by a little when the camera moves around them. No shader of its own: ordinary entity quads with
 * worked-out texture places, so shader packs and other renderers treat it like any other cape.
 */
final class SkyMesh {
    private SkyMesh() {}

    private static final int BRIGHT = 0xF000F0;                 // the sky shines by itself, also at night
    private static final float PX = 1 / 16f;
    private static final float[][] K = SkyPaint.kSlices();

    /** The sky as a flat picture standing at the player, facing the camera. */
    static final class View {
        private final Matrix4f at;
        private final float ox, oy, oz, scale, pan;
        private final float rx, ry, rz, ux, uy, uz;            // right and up on the screen
        private final SkyCloth.Picture picture;
        private final SkyCloth.Cloth cloth;
        final float nx, ny, nz;                                 // a normal that is always fully lit

        /** {@code matrices} = the wearer's body, its origin between the shoulders. */
        View(MatrixStack matrices, SkyCloth.Picture picture) {
            at = new Matrix4f(matrices.peek().getPositionMatrix());
            Vector3f o = at.transformPosition(new Vector3f());
            ox = o.x; oy = o.y; oz = o.z;
            scale = Math.max(1e-4f, at.transformDirection(new Vector3f(0, 1, 0)).length());
            this.picture = picture;
            cloth = picture.cloth();
            boolean gui = RenderSystem.getProjectionType() == ProjectionType.ORTHOGRAPHIC;
            if (gui) {                                          // the figure in the inventory and menus: screen pixels, y down
                rx = 1; ry = 0; rz = 0; ux = 0; uy = -1; uz = 0; pan = 0;
                cloth.shownAt(scale);
            } else {
                var camera = MinecraftClient.getInstance().gameRenderer.getCamera();
                double yaw = Math.toRadians(camera.getYaw()), pitch = Math.toRadians(camera.getPitch());
                float sy = (float) Math.sin(yaw), cy = (float) Math.cos(yaw), sp = (float) Math.sin(pitch), cp = (float) Math.cos(pitch);
                rx = -cy; ry = 0; rz = -sy;
                ux = -sy * sp; uy = cp; uz = cy * sp;
                pan = sy * .11f;
                float away = Math.max(.4f, (float) Math.sqrt(ox * ox + oy * oy + oz * oz));
                cloth.shownAt(com.krovex.client.visuals.Puddles.lens() * MinecraftClient.getInstance().getWindow().getFramebufferHeight() / 2 * scale / away);
            }
            nx = 0; ny = gui ? -1 : 1; nz = 0;
        }

        /** Writes the corner ({@code x, y, z} in the space of {@code e}) with its place in the sky. */
        void vertex(VertexConsumer vc, MatrixStack.Entry e, Vector3f v, float x, float y, float z, int colour, int ov) {
            e.getPositionMatrix().transformPosition(x, y, z, v);
            float dx = v.x - ox, dy = v.y - oy, dz = v.z - oz;
            float right = (dx * rx + dy * ry + dz * rz) / scale, down = -(dx * ux + dy * uy + dz * uz) / scale;
            float u = .55f + pan + right * SkyCloth.ACROSS, w = .05f + down * SkyCloth.DOWN;      // place in the whole live picture
            cloth.shows(u, w);
            if (picture.live()) {                               // which holds only the part that is needed
                u = (u - picture.left()) / picture.width();
                w = (w - picture.top()) / picture.height();
            } else {
                u = .55f + pan + right * .425f;
                w = .05f + down * .68f;
            }
            w = Math.clamp(w, .004f, .996f);
            vc.vertex(e, x, y, z).color(colour).texture(Math.clamp(u, .004f, .996f), picture.flipped() ? 1 - w : w).overlay(ov).light(BRIGHT).normal(nx, ny, nz);
        }

        void plain(VertexConsumer vc, MatrixStack.Entry e, float x, float y, float z, int colour, int ov) {
            vc.vertex(e, x, y, z).color(colour).texture(.5f, .5f).overlay(ov).light(BRIGHT).normal(nx, ny, nz);
        }
    }

    /**
     * The rippling cape ({@code off} = how far each of the 17 row edges is pushed out, in pixels), {@code matrices} at the
     * cape's own joint. False while no sky picture is there yet.
     */
    static boolean cape(MatrixStack matrices, OrderedRenderCommandQueue queue, SkyCloth.Cloth cloth, float[] off, int ov, int tint) {
        SkyCloth.Picture picture = SkyCloth.sky(cloth);
        if (picture == null) return false;
        View view = new View(matrices, picture);
        queue.submitCustom(matrices, RenderLayers.entitySolid(picture.id()), (e, vc) -> capeSky(e, vc, view, off, ov, tint));
        queue.submitCustom(matrices, RenderLayers.entityCutoutNoCull(Outfits.white()), (e, vc) -> capeMarks(e, vc, view, off, ov,
                shade(tint, cloth.still.rim()), shade(tint, cloth.still.mark())));
        return true;
    }

    /** {@code tint} times {@code rgb}. */
    private static int shade(int tint, int rgb) {
        int r = (tint >> 16 & 255) * (rgb >> 16 & 255) / 255, g = (tint >> 8 & 255) * (rgb >> 8 & 255) / 255, b = (tint & 255) * (rgb & 255) / 255;
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    private static void capeSky(MatrixStack.Entry e, VertexConsumer vc, View view, float[] off, int ov, int tint) {
        Vector3f v = new Vector3f();
        float x0 = -5 * PX, x1 = 5 * PX;
        for (int i = 0; i < 16; i++) {
            float y0 = i * PX, y1 = (i + 1) * PX, z0 = off[i] * PX, z1 = off[i + 1] * PX;
            // the folds: rows leaning away from you are a little darker, so it still looks like cloth
            float lean = Math.clamp(off[i + 1] - off[i], -1f, 1f);
            int out = shade(tint, grey(1 - Math.max(0, lean) * .3f - Math.max(0, -lean) * .1f)), in = shade(tint, grey(.78f - Math.abs(lean) * .15f));
            int side = shade(tint, grey(.85f));
            quad(vc, e, view, v, out, ov, x1, y0, -PX + z0, x0, y0, -PX + z0, x0, y1, -PX + z1, x1, y1, -PX + z1);
            quad(vc, e, view, v, in, ov, x0, y0, z0, x1, y0, z0, x1, y1, z1, x0, y1, z1);
            quad(vc, e, view, v, side, ov, x0, y0, -PX + z0, x0, y0, z0, x0, y1, z1, x0, y1, -PX + z1);
            quad(vc, e, view, v, side, ov, x1, y0, z0, x1, y0, -PX + z0, x1, y1, -PX + z1, x1, y1, z1);
        }
        float yb = 16 * PX, zb = off[16] * PX;
        quad(vc, e, view, v, shade(tint, grey(.8f)), ov, x1, yb, -PX + zb, x0, yb, -PX + zb, x0, yb, zb, x1, yb, zb);
    }

    private static int grey(float k) {
        int g = Math.round(255 * Math.clamp(k, 0, 1));
        return g << 16 | g << 8 | g;
    }

    private static void quad(VertexConsumer vc, MatrixStack.Entry e, View view, Vector3f v, int colour, int ov, float ax, float ay, float az,
                             float bx, float by, float bz, float cx, float cy, float cz, float dx, float dy, float dz) {
        view.vertex(vc, e, v, ax, ay, az, colour, ov);
        view.vertex(vc, e, v, bx, by, bz, colour, ov);
        view.vertex(vc, e, v, cx, cy, cz, colour, ov);
        view.vertex(vc, e, v, dx, dy, dz, colour, ov);
    }

    /** The thin rim and the small K, just in front of the outside face. */
    private static void capeMarks(MatrixStack.Entry e, VertexConsumer vc, View view, float[] off, int ov, int rim, int mark) {
        float r = SkyPaint.RIM;
        for (int i = 0; i < 16; i++) {
            strip(vc, e, view, off, rim, ov, i, i + 1, 0, r, 0, r);
            strip(vc, e, view, off, rim, ov, i, i + 1, 10 - r, 10, 10 - r, 10);
        }
        strip(vc, e, view, off, rim, ov, 0, r, r, 10 - r, r, 10 - r);
        strip(vc, e, view, off, rim, ov, 16 - r, 16, r, 10 - r, r, 10 - r);
        for (float[] k : K) strip(vc, e, view, off, mark, ov, k[0], k[1], k[2], k[3], k[4], k[5]);
    }

    /** A flat piece on the outside face; x counts 0..10 from the left as somebody behind the player sees it. */
    private static void strip(VertexConsumer vc, MatrixStack.Entry e, View view, float[] off, int colour, int ov, float y0, float y1,
                              float left0, float right0, float left1, float right1) {
        float z0 = (at(off, y0) - 1.09f) * PX, z1 = (at(off, y1) - 1.09f) * PX;
        // seen from behind, the player's +x (model space) is on the right
        view.plain(vc, e, (right0 - 5) * PX, y0 * PX, z0, colour, ov);
        view.plain(vc, e, (left0 - 5) * PX, y0 * PX, z0, colour, ov);
        view.plain(vc, e, (left1 - 5) * PX, y1 * PX, z1, colour, ov);
        view.plain(vc, e, (right1 - 5) * PX, y1 * PX, z1, colour, ov);
    }

    private static float at(float[] off, float y) {
        int i = Math.clamp((int) y, 0, 15);
        return off[i] + (off[i + 1] - off[i]) * (y - i);
    }

    /**
     * One wing: {@code sky} boxes show the sky, {@code rims} are plain light. {@code view} is made once for both wings, with
     * the matrices at the body, so the sky runs on from one to the other.
     */
    static void wing(MatrixStack matrices, OrderedRenderCommandQueue queue, View view, SkyCloth.Picture picture, List<float[]> sky,
                     List<float[]> rims, int ov) {
        queue.submitCustom(matrices, RenderLayers.entityCutoutNoCull(picture.id()), (e, vc) -> {
            Vector3f v = new Vector3f();
            for (float[] b : sky) box(vc, e, view, v, b, ov);
        });
        queue.submitCustom(matrices, RenderLayers.entityCutoutNoCull(Outfits.white()), (e, vc) -> Outfits.emit(e, vc, BRIGHT, rims, ov));
    }

    private static void box(VertexConsumer vc, MatrixStack.Entry e, View view, Vector3f v, float[] b, int ov) {
        float x0 = b[0] * PX, y0 = b[1] * PX, z0 = b[2] * PX, x1 = b[3] * PX, y1 = b[4] * PX, z1 = b[5] * PX;
        int c = Float.floatToRawIntBits(b[6]);
        quad(vc, e, view, v, c, ov, x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0);
        quad(vc, e, view, v, c, ov, x1, y0, z1, x0, y0, z1, x0, y1, z1, x1, y1, z1);
        quad(vc, e, view, v, c, ov, x0, y0, z1, x0, y0, z0, x0, y1, z0, x0, y1, z1);
        quad(vc, e, view, v, c, ov, x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0);
        quad(vc, e, view, v, c, ov, x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0);
        quad(vc, e, view, v, c, ov, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1);
    }
}
