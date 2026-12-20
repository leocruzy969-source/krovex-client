package com.krovex.client.mixin;

import com.krovex.client.proxy.ProxyRoute;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.netty.bootstrap.Bootstrap;
import io.netty.channel.ChannelFuture;
import net.minecraft.client.network.MultiplayerServerListPinger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.net.InetAddress;

/**
 * Proxy manager: the server list's old-style ping (used when a server does not answer the normal one) opens its own
 * connection in MultiplayerServerListPinger.ping(InetSocketAddress, ServerAddress, ServerInfo, NetworkingBackend) =
 * class_644.method_3001. Without this it would skip the proxy and show the server the player's own address. Required,
 * like {@link KrovexProxyMixin}. Checked with javap on 1.21.11.
 */
@Mixin(MultiplayerServerListPinger.class)
abstract class KrovexProxyPingMixin {
    @WrapOperation(method = "method_3001(Ljava/net/InetSocketAddress;Lnet/minecraft/class_639;Lnet/minecraft/class_642;Lnet/minecraft/class_12239;)V",
            at = @At(value = "INVOKE", target = "Lio/netty/bootstrap/Bootstrap;connect(Ljava/net/InetAddress;I)Lio/netty/channel/ChannelFuture;"),
            remap = false, require = 1)
    private ChannelFuture krovexProxy(Bootstrap bootstrap, InetAddress address, int port, Operation<ChannelFuture> original) {
        return ProxyRoute.connect(bootstrap, address, port, () -> original.call(bootstrap, address, port));
    }
}
