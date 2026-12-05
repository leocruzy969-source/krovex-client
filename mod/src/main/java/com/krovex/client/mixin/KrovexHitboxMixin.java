package com.krovex.client.mixin;

import com.krovex.client.features.CombatVisuals;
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
 */
@Mixin(DebugRenderer.class)
abstract class KrovexHitboxMixin {
    @Unique private EntityHitboxDebugRenderer krovexHitboxes;

    @Inject(method = "method_23099", at = @At("TAIL"), remap = false, require = 0)
    private void krovexHitboxes(Frustum frustum, double x, double y, double z, float tickProgress, CallbackInfo ci) {
        if (!CombatVisuals.hitboxes()) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.debugHudEntryList.isEntryVisible(DebugHudEntries.ENTITY_HITBOXES) || mc.getNetworkHandler() == null) return;
        if (krovexHitboxes == null) krovexHitboxes = new EntityHitboxDebugRenderer(mc);
        krovexHitboxes.render(x, y, z, mc.getNetworkHandler().getDebugDataStore(), frustum, tickProgress);
    }
}
