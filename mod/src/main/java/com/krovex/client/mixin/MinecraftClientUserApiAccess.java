package com.krovex.client.mixin;

import com.mojang.authlib.minecraft.UserApiService;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * The game's own Mojang user API (it holds the sign-in). CapeSync asks it for the player key when the game has none
 * cached, so Krovex code never reads the access token itself.
 */
@Mixin(MinecraftClient.class)
public interface MinecraftClientUserApiAccess {
    @Accessor("userApiService")                     // remapped to field_26902 in the built jar; works in dev runs too
    UserApiService krovex$userApi();                 // userApiService
}
