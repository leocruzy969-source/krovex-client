package com.krovex.client.mixin;

import com.krovex.client.features.BlockOverlay;
import com.krovex.client.features.CombatVisuals;
import com.krovex.client.features.Features;
import com.krovex.client.features.Stage;
import net.minecraft.client.render.DrawStyle;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.debug.gizmo.GizmoDrawing;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.hud.debug.DebugHudEntries;
import net.minecraft.client.render.Frustum;
import net.minecraft.client.render.debug.DebugRenderer;
import net.minecraft.client.render.debug.EntityHitboxDebugRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Coloured Hitboxes, part 1: while the module is on and F3+B is off, vanilla's own hitbox renderer is run too.
 * method_23099 = DebugRenderer.render(Frustum, double, double, double, float), called every frame from WorldRenderer
 * inside the gizmo scope.
 *
 * The Block Outline and Block Overlay previews draw their own lines / fill here too: vanilla's target outline is left
 * out in Adventure or with the HUD hidden, and outline mods replace it, which left the preview block bare.
 */
@Mixin(DebugRenderer.class)
abstract class KrovexHitboxMixin {
    @Unique private EntityHitboxDebugRenderer krovexHitboxes;

    @Inject(method = "method_23099", at = @At("TAIL"), remap = false, require = 0)
    private void krovexHitboxes(Frustum frustum, double x, double y, double z, float tickProgress, CallbackInfo ci) {
        krovexPreviewBlock();
        if (!CombatVisuals.hitboxes()) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.debugHudEntryList.isEntryVisible(DebugHudEntries.ENTITY_HITBOXES) || mc.getNetworkHandler() == null) return;
        if (krovexHitboxes == null) krovexHitboxes = new EntityHitboxDebugRenderer(mc);
        krovexHitboxes.render(x, y, z, mc.getNetworkHandler().getDebugDataStore(), frustum, tickProgress);
    }

    @Unique
    private void krovexPreviewBlock() {
        MinecraftClient mc = MinecraftClient.getInstance();
        boolean fill = BlockOverlay.ID.equals(Stage.id());
        if (!fill && !"block-outline".equals(Stage.id()) || mc.world == null) return;
        var target = Stage.target();
        if (target == null) return;
        BlockPos at = target.getBlockPos();
        var shape = mc.world.getBlockState(at).getOutlineShape(mc.world, at);
        if (shape.isEmpty()) return;
        if (fill) {
            if (BlockOverlay.on()) shape.forEachBox((x1, y1, z1, x2, y2, z2) -> GizmoDrawing.box(
                    new net.minecraft.util.math.Box(x1, y1, z1, x2, y2, z2).offset(at).expand(.003), DrawStyle.filled(BlockOverlay.colour())));
            return;
        }
        float scale = Math.max(1f, mc.getWindow().getFramebufferWidth() / 1920f);       // the same width as in game
        GizmoDrawing.box(shape.getBoundingBox().offset(at).expand(.003),
                DrawStyle.stroked(0xFF000000 | Features.blockOutlineColour(), Features.blockOutlineWidth() * scale));
    }
}
