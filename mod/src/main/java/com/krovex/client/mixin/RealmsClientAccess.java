package com.krovex.client.mixin;

import net.minecraft.client.realms.RealmsClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Realms keeps one client made from the account the game started with; the account switch clears it. */
@Mixin(RealmsClient.class)
public interface RealmsClientAccess {
    @Accessor("instance") static void krovex$setInstance(RealmsClient client) { throw new AssertionError(); }
}
