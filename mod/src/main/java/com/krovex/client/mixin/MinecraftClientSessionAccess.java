package com.krovex.client.mixin;

import com.mojang.authlib.minecraft.UserApiService;
import com.mojang.authlib.yggdrasil.ProfileResult;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.SocialInteractionsManager;
import net.minecraft.client.realms.RealmsPeriodicCheckers;
import net.minecraft.client.session.ProfileKeys;
import net.minecraft.client.session.Session;
import net.minecraft.client.session.report.AbuseReportContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.concurrent.CompletableFuture;

/**
 * What the game sets up once from the account it was started with. The in-game account switch (KxAccountSwitch) puts
 * new ones in, built the same way the game builds them at start-up.
 */
@Mixin(MinecraftClient.class)
public interface MinecraftClientSessionAccess {
    @Mutable @Accessor("session") void krovex$setSession(Session session);
    @Mutable @Accessor("userApiService") void krovex$setUserApi(UserApiService api);
    @Mutable @Accessor("userPropertiesFuture") void krovex$setUserProperties(CompletableFuture<UserApiService.UserProperties> future);
    @Mutable @Accessor("gameProfileFuture") void krovex$setGameProfile(CompletableFuture<ProfileResult> future);
    @Mutable @Accessor("socialInteractionsManager") void krovex$setSocial(SocialInteractionsManager manager);
    @Mutable @Accessor("profileKeys") void krovex$setProfileKeys(ProfileKeys keys);
    @Mutable @Accessor("realmsPeriodicCheckers") void krovex$setRealmsCheckers(RealmsPeriodicCheckers checkers);
    @Accessor("abuseReportContext") void krovex$setAbuseReports(AbuseReportContext context);
    @Mutable @Accessor("telemetryManager") void krovex$setTelemetry(net.minecraft.client.session.telemetry.TelemetryManager manager);
    @Accessor("networkProxy") java.net.Proxy krovex$proxy();
}
