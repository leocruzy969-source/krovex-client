package com.krovex.client.mixin;

import io.netty.channel.ChannelFuture;
import java.util.List;
import net.minecraft.server.ServerNetworkIo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The ports a server listens on, so Host World can check and close the one it opened. */
@Mixin(ServerNetworkIo.class)
public interface ServerNetworkIoAccess {
    @Accessor(value = "field_14106", remap = false)
    List<ChannelFuture> krovex$channels();
}
