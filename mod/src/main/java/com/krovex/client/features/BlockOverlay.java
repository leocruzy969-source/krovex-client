package com.krovex.client.features;

import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.state.OutlineRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;

/**
 * Block Overlay: fills the block you are looking at (the same shape vanilla outlines) with a see-through colour.
 * Drawn right before vanilla's outline lines, so Block Outline's line stays on top of it.
 */
public final class BlockOverlay {
    private BlockOverlay() {}

    public static final String ID = "block-overlay";
    /** The faces sit this far outside the block so they do not flicker against it. */
    private static final float GROW = .003f;

    public static boolean on() {
        return Features.on(ID);
    }

    /** ARGB fill colour from the settings. */
    public static int colour() {
        int rgb = CombatVisuals.hitboxColourAt(ID, (int) Math.round(Features.value(ID, "colour", 0))) & 0xFFFFFF;
        int a = (int) Math.round(Math.clamp(Features.value(ID, "opacity", .3), .05, .8) * 255);
        return a << 24 | rgb;
    }

    public static void draw(VertexConsumerProvider.Immediate immediate, MatrixStack matrices, OutlineRenderState outline, Vec3d camera) {
        VoxelShape shape = outline.shape();
        if (shape == null || shape.isEmpty()) return;
        BlockPos pos = outline.pos();
        float ox = (float) (pos.getX() - camera.x), oy = (float) (pos.getY() - camera.y), oz = (float) (pos.getZ() - camera.z);
        int colour = colour();
        RenderLayer layer = RenderLayers.debugQuads();
        VertexConsumer vc = immediate.getBuffer(layer);
        MatrixStack.Entry m = matrices.peek();
        shape.forEachBox((x1, y1, z1, x2, y2, z2) -> box(vc, m, colour,
                ox + (float) x1 - GROW, oy + (float) y1 - GROW, oz + (float) z1 - GROW,
                ox + (float) x2 + GROW, oy + (float) y2 + GROW, oz + (float) z2 + GROW));
        immediate.draw(layer);
    }

    /** One box in camera-relative coordinates (the camera is at 0,0,0): only the faces turned toward the camera. */
    private static void box(VertexConsumer vc, MatrixStack.Entry m, int c, float x1, float y1, float z1, float x2, float y2, float z2) {
        if (y1 > 0) quad(vc, m, c, x1, y1, z1, x2, y1, z1, x2, y1, z2, x1, y1, z2);
        if (y2 < 0) quad(vc, m, c, x1, y2, z2, x2, y2, z2, x2, y2, z1, x1, y2, z1);
        if (z1 > 0) quad(vc, m, c, x1, y2, z1, x2, y2, z1, x2, y1, z1, x1, y1, z1);
        if (z2 < 0) quad(vc, m, c, x1, y1, z2, x2, y1, z2, x2, y2, z2, x1, y2, z2);
        if (x1 > 0) quad(vc, m, c, x1, y1, z1, x1, y1, z2, x1, y2, z2, x1, y2, z1);
        if (x2 < 0) quad(vc, m, c, x2, y2, z1, x2, y2, z2, x2, y1, z2, x2, y1, z1);
    }

    private static void quad(VertexConsumer vc, MatrixStack.Entry m, int c,
                             float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz) {
        vc.vertex(m, ax, ay, az).color(c);
        vc.vertex(m, bx, by, bz).color(c);
        vc.vertex(m, cx, cy, cz).color(c);
        vc.vertex(m, dx, dy, dz).color(c);
    }
}
