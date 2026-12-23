package com.krovex.client.features;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.state.OutlineRenderState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.debug.gizmo.GizmoDrawing;

/**
 * Block Outline: the lines around the block you look at. Krovex draws them itself, with the same kind of line and the same
 * shape as Minecraft's own outline. Only recolouring Minecraft's outline (KrovexBlockOutlineMixin) was not enough: outline
 * mods such as Custom Block Highlight (part of the OneClient pack) tell Minecraft to leave its outline out and draw another
 * one, so in game nothing of this module was left to see. The preview always drew its own lines and looked right.
 */
public final class BlockOutline {
    private BlockOutline() {}

    public static final String ID = "block-outline";

    private static boolean wanted, drawn;

    /** A new frame of the world begins. renderBlockOutline = Minecraft wants an outline in it (HUD shown, not in Adventure ...). */
    public static void begin(boolean renderBlockOutline) {
        wanted = renderBlockOutline;
        drawn = false;
    }

    /** Adds the lines to this frame. Only from DebugRenderer.render: that is where Minecraft collects lines in the world. */
    public static void collect() {
        if (!wanted || !Features.blockOutline()) return;
        OutlineRenderState block = MinecraftClient.getInstance().gameRenderer.getEntityRenderStates().outlineRenderState;
        if (block == null || block.shape() == null || block.shape().isEmpty()) return;
        lines(block.shape(), block.pos());
        drawn = true;
    }

    /** True when this frame has a Krovex outline: other outline mods leave theirs out then (KrovexCustomHighlightMixin). */
    public static boolean drawn() { return drawn; }

    /** The edges of a block's shape at its place in the world. */
    public static void lines(VoxelShape shape, BlockPos at) {
        int colour = 0xFF000000 | Features.blockOutlineColour();
        float width = Features.blockOutlineWidth() * Math.max(1f, MinecraftClient.getInstance().getWindow().getFramebufferWidth() / 1920f);
        Vec3d corner = Vec3d.of(at);
        shape.forEachEdge((x1, y1, z1, x2, y2, z2) ->
                GizmoDrawing.line(corner.add(x1, y1, z1), corner.add(x2, y2, z2), colour, width));
    }
}
