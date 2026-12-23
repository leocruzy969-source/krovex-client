package com.krovex.client.mixin;

import com.krovex.client.features.BlockOutline;
import com.krovex.client.features.BlockOverlay;
import com.krovex.client.features.CombatVisuals;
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
 * Block Outline adds its lines here too, in game and in the preview. The previews of Block Outline and Block Overlay also
 * show in Adventure or with the HUD hidden, where Minecraft wants no outline.
 */
@Mixin(DebugRenderer.class)
abstract class KrovexHitboxMixin {
    @Unique private EntityHitboxDebugRenderer krovexHitboxes;

    @Inject(method = "method_23099", at = @At("TAIL"), remap = false, require = 0)
    private void krovexHitboxes(Frustum frustum, double x, double y, double z, float tickProgress, CallbackInfo ci) {
        BlockOutline.collect();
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
        if (!fill && (!BlockOutline.ID.equals(Stage.id()) || BlockOutline.drawn()) || mc.world == null) return;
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
        BlockOutline.lines(shape, at);
    }
}
