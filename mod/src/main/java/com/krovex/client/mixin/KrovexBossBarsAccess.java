package com.krovex.client.mixin;

import net.minecraft.client.gui.hud.BossBarHud;
import net.minecraft.client.gui.hud.ClientBossBar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;
import java.util.UUID;

/** A private boss bar HUD of the settings preview gets its sample bar. field_2060 = bossBars. */
@Mixin(BossBarHud.class)
public interface KrovexBossBarsAccess {
    @Accessor(value = "field_2060", remap = false)
    Map<UUID, ClientBossBar> krovex$bars();
}
