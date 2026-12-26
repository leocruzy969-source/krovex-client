package com.krovex.client.mixin;

import net.minecraft.server.integrated.IntegratedServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** IntegratedServer.lanPort: -1 = the world is not open (Minecraft itself never closes one again, Host World does). */
@Mixin(IntegratedServer.class)
public interface IntegratedServerAccess {
    @Accessor(value = "field_5522", remap = false)
    void krovex$lanPort(int port);
}
