package com.krovex.client.mixin;

import com.krovex.client.proxy.ProxyRoute;
import com.krovex.client.proxy.ProxyStore;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.netty.bootstrap.Bootstrap;
import io.netty.channel.ChannelFuture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import java.net.InetSocketAddress;
import java.net.SocketAddress;

/**
 * Proxy manager: the FastServerPings mod replaces the server list's ping with its own connection, opened in
 * FastPing.ping(String, int, Consumer). That one passes {@link KrovexProxyMixin} by, so every server in the list would
 * see the player's own address while the proxy is on. Optional: @Pseudo + require = 0, nothing happens without that mod.
 */
@Pseudo
@Mixin(targets = "net.vansen.fastserverpings.pipeline.FastPing", remap = false)
abstract class KrovexFastPingsProxyMixin {
    @WrapOperation(method = "ping(Ljava/lang/String;ILjava/util/function/Consumer;)Ljava/util/concurrent/CompletableFuture;",
            at = @At(value = "INVOKE", target = "Lio/netty/bootstrap/Bootstrap;connect(Ljava/net/SocketAddress;)Lio/netty/channel/ChannelFuture;"),
            remap = false, require = 0)
    private static ChannelFuture krovexProxy(Bootstrap bootstrap, SocketAddress address, Operation<ChannelFuture> original) {
        if (!ProxyStore.isOn() || !(address instanceof InetSocketAddress server)) return original.call(bootstrap, address);
        // that mod hands over the name only; looking it up here is fine, this is one of its own ping threads
        var found = new InetSocketAddress(server.getHostString(), server.getPort());
        return ProxyRoute.connect(bootstrap, found.getAddress(), found.getPort(), () -> original.call(bootstrap, address));
    }
}
