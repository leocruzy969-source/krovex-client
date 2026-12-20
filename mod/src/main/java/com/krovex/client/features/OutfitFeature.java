package com.krovex.client.features;

import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.equipment.EquipmentModel;
import net.minecraft.client.render.entity.equipment.EquipmentModelLoader;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.component.DataComponentTypes;

/**
 * Krovex wings, hats and shoulder pets as a layer of their own on every player. They used to ride on Minecraft's cape
 * layer, but cape mods (WaveyCapes) take that one off the player, and everything on it went with it.
 */
public final class OutfitFeature extends FeatureRenderer<PlayerEntityRenderState, PlayerEntityModel> {
    private final PlayerEntityModel pose;                    // only for the pose: never drawn, so nothing else is disturbed
    private final EquipmentModelLoader equipment;

    private OutfitFeature(FeatureRendererContext<PlayerEntityRenderState, PlayerEntityModel> player, EntityRendererFactory.Context context) {
        super(player);
        pose = new PlayerEntityModel(context.getPart(EntityModelLayers.PLAYER), false);
        equipment = context.getEquipmentModelLoader();
    }

    public static void register() {
        LivingEntityFeatureRendererRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (renderer instanceof PlayerEntityRenderer<?> player) helper.register(new OutfitFeature(player, context));
        });
    }

    @Override
    public void render(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, PlayerEntityRenderState state, float limbAngle, float limbDistance) {
        // the menu figure's are normally drawn already (Outfits.renderFigure)
        if (Outfits.figureDrawn(state)) return;
        try { Outfits.render(matrices, queue, light, state, pose, elytra(state)); } catch (RuntimeException ignored) { }
    }

    /** The chest item has wings of its own (an elytra): no Krovex wings then. */
    private boolean elytra(PlayerEntityRenderState state) {
        if (state.equippedChestStack == null) return false;
        var worn = state.equippedChestStack.get(DataComponentTypes.EQUIPPABLE);
        return worn != null && worn.assetId().isPresent()
                && !equipment.get(worn.assetId().get()).getLayers(EquipmentModel.LayerType.WINGS).isEmpty();
    }
}
