package com.krovex.client.features;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.OtherClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.SkinTextures;

import java.util.UUID;

/**
 * The player model the settings previews act on: your skin and gear, standing in front of you. It exists only on your
 * screen (never sent to any server), is not solid and shows no name, and is removed when the preview closes.
 */
public final class PreviewActor extends OtherClientPlayerEntity {
    PreviewActor(ClientWorld world, ClientPlayerEntity me) {
        super(world, new GameProfile(UUID.randomUUID(), me.getGameProfile().name()));
        getDataTracker().set(PLAYER_MODE_CUSTOMIZATION_ID, me.getDataTracker().get(PLAYER_MODE_CUSTOMIZATION_ID));
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            var stack = me.getEquippedStack(slot);
            if (!stack.isEmpty()) equipStack(slot, stack.copy());
        }
        setNoGravity(true);
    }

    @Override
    public SkinTextures getSkin() {
        var me = MinecraftClient.getInstance().player;
        return me == null ? super.getSkin() : me.getSkin();
    }

    @Override public boolean shouldRenderName() { return false; }
    @Override public void pushAwayFrom(Entity entity) { }
    @Override public boolean isPushable() { return false; }
    @Override public boolean canHit() { return false; }
}
