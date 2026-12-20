package com.krovex.client.mixin;

import net.minecraft.client.network.PlayerListEntry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Sample players in the Tab list preview get a ping. method_2970 = setLatency. */
@Mixin(PlayerListEntry.class)
public interface KrovexLatencyAccess {
    @Invoker(value = "method_2970", remap = false)
    void krovex$latency(int ms);
}
