package com.krovex.client.proxy;

import com.krovex.client.proxy.ProxyStore.Proxy;
import io.netty.bootstrap.Bootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelInitializer;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.function.Supplier;

/**
 * Where the game's server connections go (KrovexProxyMixin calls this from ClientConnection.connect, for joining and for
 * the server list's pings). Proxy off: straight to the server, as always. Proxy on: to the proxy, with
 * {@link ProxyHandler} first in the pipeline. Worlds on this PC and the home network (LAN) always connect directly: a proxy
 * on the internet cannot reach them.
 */
public final class ProxyRoute {
    private ProxyRoute() {}

    public static ChannelFuture connect(Bootstrap bootstrap, InetAddress address, int port, Supplier<ChannelFuture> direct) {
        Proxy proxy = ProxyStore.active();
        if (proxy == null || address == null || local(address)) return direct.get();
        InetSocketAddress target = new InetSocketAddress(address, port);
        ChannelHandler game = bootstrap.config().handler();
        bootstrap.handler(new ChannelInitializer<Channel>() {
            @Override protected void initChannel(Channel channel) {
                channel.pipeline().addLast("krovex-proxy", new ProxyHandler(new ProxyProtocol(proxy, target, false)));
                if (game != null) channel.pipeline().addLast(game);     // the game's own initializer adds its handlers after ours
            }
        });
        return bootstrap.connect(new InetSocketAddress(proxy.host(), proxy.port()));
    }

    static boolean local(InetAddress a) {
        return a.isLoopbackAddress() || a.isAnyLocalAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress();
    }
}
