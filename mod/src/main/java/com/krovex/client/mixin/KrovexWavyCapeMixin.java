package com.krovex.client.mixin;

import com.krovex.client.features.Features;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.equipment.EquipmentModel;
import net.minecraft.client.render.entity.feature.CapeFeatureRenderer;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Wavy Krovex capes: a Krovex cape (texture in the krovex-client namespace) is drawn as a 16-row strip mesh that
 * ripples, placed exactly like the vanilla cape (same model, same swing angles), instead of vanilla's flat box.
 * The "Your sky" cape shows its sky through that mesh (SkyMesh). The Fire Cape is always
 * drawn here (vanilla draws capes solid, its holes would be dark), flat with "Wavy cape" off. Other capes, and other Krovex capes with
 * "Wavy cape" off, stay vanilla.
 * method_4177 = CapeFeatureRenderer.render(MatrixStack, OrderedRenderCommandQueue, int, PlayerEntityRenderState, float, float);
 * field_53206 = model (PlayerCapeModel); method_64257 = hasCustomModelForLayer.
 */
@Mixin(CapeFeatureRenderer.class)
abstract class KrovexWavyCapeMixin {
    @Shadow(remap = false) @Final private BipedEntityModel<PlayerEntityRenderState> field_53206;

    @Shadow(remap = false) private boolean method_64257(ItemStack stack, EquipmentModel.LayerType layerType) { return false; }

    @Inject(method = "method_4177", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexWavyCape(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, PlayerEntityRenderState state,
                                float limbAngle, float limbDistance, CallbackInfo ci) {
        if (state.invisible || !state.capeVisible || state.skinTextures == null || state.skinTextures.cape() == null) return;
        Identifier texture = state.skinTextures.cape().texturePath();
        if (!"krovex-client".equals(texture.getNamespace())) {
            // a normal (Minecraft / other) cape: hidden while Krovex wings are worn, the wings take its place
            if (com.krovex.client.features.Outfits.wearsWings(state)) ci.cancel();
            return;
        }
        boolean wavy = Features.flag("capes", "wavy", true), holes = com.krovex.client.features.Capes.seeThrough(texture);
        if (!wavy && !holes) return;
        if (method_64257(state.equippedChestStack, EquipmentModel.LayerType.WINGS)) return;   // vanilla draws nothing either
        ci.cancel();
        float strength = !wavy ? 0 : (float) Math.clamp(Features.value("capes", "wave", 1), 0, 2);
        matrices.push();
        if (method_64257(state.equippedChestStack, EquipmentModel.LayerType.HUMANOID)) matrices.translate(0.0F, -0.053125F, 0.06875F);
        BipedEntityModel<PlayerEntityRenderState> model = field_53206;
        model.setAngles(state);
        model.getRootPart().applyTransform(matrices);
        model.body.applyTransform(matrices);
        ModelPart cape = model.body.getChild("cape");
        cape.applyTransform(matrices);
        // more ripple while moving (the cape's lean angle grows with speed)
        float motion = Math.clamp(Math.abs(state.field_53537) / 40f + Math.abs(state.field_53536) / 40f, 0f, 1f);
        float wet = com.krovex.client.features.WetCape.wetness(state);   // 0 dry .. 1 soaked (off unless switched on)
        float amp = strength * (0.9f + 1.3f * motion) * (1 - .6f * wet);   // pixels at the bottom edge; a wet cape hangs heavier
        int tint = com.krovex.client.features.WetCape.tint(wet);
        float time = state.age;
        int ov = com.krovex.client.features.HitColour.overlay(OverlayTexture.DEFAULT_UV);
        float[] off = new float[17];                              // how far each row edge is pushed out
        for (int y = 0; y <= 16; y++) off[y] = amp * (float) Math.pow(y / 16f, 1.2) * (float) Math.sin(time * 0.32f - y * 0.42f);
        if (!com.krovex.client.features.SkyCloth.drawCape(matrices, queue, texture, off, ov, tint))
            queue.submitCustom(matrices, holes ? RenderLayers.entityCutoutNoCull(texture) : RenderLayers.entitySolid(texture), (entry, vc) -> draw(entry, vc, light, off, ov, tint));
        matrices.pop();
    }

    /** The cape box (x -5..5, y 0..16, z -1..0 in pixels; vanilla UV layout of a 64 x 32 cape) bent along z. */
    private static void draw(MatrixStack.Entry e, VertexConsumer vc, int light, float[] off, int ov, int tint) {
        final int rows = 16;
        float s = 1 / 16f;
        for (int i = 0; i < rows; i++) {
            float y0 = i * s, y1 = (i + 1) * s;
            float z0 = off[i] * s, z1 = off[i + 1] * s;
            float v0 = (1 + i) / 32f, v1 = (2 + i) / 32f;
            // slope of this row for the normals (z changes along y)
            float dz = (off[i + 1] - off[i]);
            float len = (float) Math.sqrt(1 + dz * dz);
            float ny = dz / len, nz = 1 / len;
            // outside face (north, region 1..11): minX -> u 1
            quad(vc, e, light, ov, tint, 5 * s, y0, -s + z0, 11 / 64f, v0, -5 * s, y0, -s + z0, 1 / 64f, v0,
                    -5 * s, y1, -s + z1, 1 / 64f, v1, 5 * s, y1, -s + z1, 11 / 64f, v1, 0, ny, -nz);
            // inside face (south, region 12..22): maxX -> u 12
            quad(vc, e, light, ov, tint, -5 * s, y0, z0, 22 / 64f, v0, 5 * s, y0, z0, 12 / 64f, v0,
                    5 * s, y1, z1, 12 / 64f, v1, -5 * s, y1, z1, 22 / 64f, v1, 0, -ny, nz);
            // edges (west 0..1 / east 11..12)
            quad(vc, e, light, ov, tint, -5 * s, y0, -s + z0, 1 / 64f, v0, -5 * s, y0, z0, 0, v0,
                    -5 * s, y1, z1, 0, v1, -5 * s, y1, -s + z1, 1 / 64f, v1, -1, 0, 0);
            quad(vc, e, light, ov, tint, 5 * s, y0, z0, 12 / 64f, v0, 5 * s, y0, -s + z0, 11 / 64f, v0,
                    5 * s, y1, -s + z1, 11 / 64f, v1, 5 * s, y1, z1, 12 / 64f, v1, 1, 0, 0);
        }
        // bottom edge (region 11..21, 0..1)
        float zb = off[rows] * s, yb = 16 * s;
        quad(vc, e, light, ov, tint, 5 * s, yb, -s + zb, 21 / 64f, 1 / 32f, -5 * s, yb, -s + zb, 11 / 64f, 1 / 32f,
                -5 * s, yb, zb, 11 / 64f, 0, 5 * s, yb, zb, 21 / 64f, 0, 0, 1, 0);
    }

    private static void quad(VertexConsumer vc, MatrixStack.Entry e, int light, int ov, int tint,
                             float x1, float y1, float z1, float u1, float v1, float x2, float y2, float z2, float u2, float v2,
                             float x3, float y3, float z3, float u3, float v3, float x4, float y4, float z4, float u4, float v4,
                             float nx, float ny, float nz) {
        vertex(vc, e, light, ov, tint, x1, y1, z1, u1, v1, nx, ny, nz);
        vertex(vc, e, light, ov, tint, x2, y2, z2, u2, v2, nx, ny, nz);
        vertex(vc, e, light, ov, tint, x3, y3, z3, u3, v3, nx, ny, nz);
        vertex(vc, e, light, ov, tint, x4, y4, z4, u4, v4, nx, ny, nz);
    }

    private static void vertex(VertexConsumer vc, MatrixStack.Entry e, int light, int ov, int tint, float x, float y, float z, float u, float v,
                               float nx, float ny, float nz) {
        vc.vertex(e, x, y, z).color(tint).texture(u, v).overlay(ov).light(light).normal(e, nx, ny, nz);
    }
}
