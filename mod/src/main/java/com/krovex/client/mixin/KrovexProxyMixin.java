package com.krovex.client.mixin;

import com.krovex.client.proxy.ProxyRoute;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.netty.bootstrap.Bootstrap;
import io.netty.channel.ChannelFuture;
import net.minecraft.network.ClientConnection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.net.InetAddress;

/**
 * Proxy manager: every server connection (joining and the server list's pings) is opened by the static
 * ClientConnection.connect(InetSocketAddress, NetworkingBackend, ClientConnection) = class_2535.method_52271, whose one
 * Bootstrap.connect(InetAddress, int) call is wrapped here. With the proxy off it is called as it is. Required: if this
 * did not apply, the Proxy screen would say "on" while the game connected directly. Checked with javap on 1.21.11.
 */
@Mixin(ClientConnection.class)
abstract class KrovexProxyMixin {
    @WrapOperation(method = "method_52271(Ljava/net/InetSocketAddress;Lnet/minecraft/class_12239;Lnet/minecraft/class_2535;)Lio/netty/channel/ChannelFuture;",
            at = @At(value = "INVOKE", target = "Lio/netty/bootstrap/Bootstrap;connect(Ljava/net/InetAddress;I)Lio/netty/channel/ChannelFuture;"),
            remap = false, require = 1)
    private static ChannelFuture krovexProxy(Bootstrap bootstrap, InetAddress address, int port, Operation<ChannelFuture> original) {
        return ProxyRoute.connect(bootstrap, address, port, () -> original.call(bootstrap, address, port));
    }
}
