package com.krovex.client.proxy;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import io.netty.util.ReferenceCountUtil;
import io.netty.util.concurrent.ScheduledFuture;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.concurrent.TimeUnit;

/**
 * First in the pipeline of a connection that goes through a proxy: the TCP connection is to the proxy, and this handler
 * talks the proxy into connecting to the server ({@link ProxyProtocol}). Until that is done, the game does not hear that
 * the connection is up (channelActive is held back), so it sends nothing: ClientConnection keeps its packets queued while
 * it has no channel. Anything written anyway is held and sent after. Then the handler steps out of the way.
 * <p>
 * When the proxy refuses, the game is told the connection is up and at once that it failed, with a message a player can
 * read; the game then shows its "Failed to connect" screen. It never falls back to connecting directly.
 */
final class ProxyHandler extends ChannelDuplexHandler {
    private static final int TIMEOUT_SECONDS = 15;

    private final ProxyProtocol protocol;
    private final ArrayDeque<Object[]> held = new ArrayDeque<>();
    private ByteBuf in;
    private boolean done, flushLater;
    private ScheduledFuture<?> timer;

    ProxyHandler(ProxyProtocol protocol) { this.protocol = protocol; }

    @Override
    public void channelActive(ChannelHandlerContext ctx) {
        String cannot = protocol.cannot();
        if (cannot != null) { fail(ctx, cannot); return; }
        timer = ctx.executor().schedule(() -> fail(ctx, "The proxy did not answer in " + TIMEOUT_SECONDS + " seconds"), TIMEOUT_SECONDS, TimeUnit.SECONDS);
        ctx.writeAndFlush(Unpooled.wrappedBuffer(protocol.first())).addListener(f -> {
            if (!f.isSuccess()) ctx.executor().execute(() -> fail(ctx, "Lost the connection to the proxy"));
        });
    }

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object msg) {
        if (done) { ctx.fireChannelRead(msg); return; }
        if (!(msg instanceof ByteBuf bytes)) { ReferenceCountUtil.release(msg); return; }
        if (in == null) in = ctx.alloc().buffer();
        in.writeBytes(bytes);
        bytes.release();
        while (!done && in.isReadable()) {
            byte[] seen = new byte[in.readableBytes()];
            in.getBytes(in.readerIndex(), seen);
            ProxyProtocol.Result r = protocol.next(seen);
            if (r == null) return;                               // wait for more
            if (r.error() != null) { fail(ctx, r.error()); return; }
            in.skipBytes(r.used());
            if (r.send() != null) ctx.writeAndFlush(Unpooled.wrappedBuffer(r.send()));
            if (r.done()) connected(ctx);
        }
    }

    /** The proxy connected us to the server: tell the game, pass on what came after, send what was held, step out. */
    private void connected(ChannelHandlerContext ctx) {
        done = true;
        if (timer != null) timer.cancel(false);
        ByteBuf rest = in;
        in = null;
        ctx.fireChannelActive();
        if (rest != null && rest.isReadable()) ctx.fireChannelRead(rest);
        else if (rest != null) rest.release();
        while (!held.isEmpty()) {
            Object[] w = held.poll();
            ctx.write(w[0], (ChannelPromise) w[1]);
        }
        if (flushLater) ctx.flush();
        if (ctx.pipeline().context(this) != null) ctx.pipeline().remove(this);
    }

    private void fail(ChannelHandlerContext ctx, String message) {
        if (done) return;
        done = true;
        if (timer != null) timer.cancel(false);
        if (in != null) { in.release(); in = null; }
        IOException problem = new IOException("Proxy: " + message);
        while (!held.isEmpty()) {
            Object[] w = held.poll();
            ReferenceCountUtil.release(w[0]);
            ((ChannelPromise) w[1]).tryFailure(problem);
        }
        ctx.fireChannelActive();                                 // the game needs its channel to show the failure
        ctx.fireExceptionCaught(problem);
        ctx.close();
    }

    @Override
    public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) {
        if (done) ctx.write(msg, promise);
        else held.add(new Object[] {msg, promise});
    }

    @Override
    public void flush(ChannelHandlerContext ctx) {
        if (done) ctx.flush();
        else flushLater = true;
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) throws Exception {
        if (!done) fail(ctx, "The proxy closed the connection");
        super.channelInactive(ctx);
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        if (!done) fail(ctx, "Lost the connection to the proxy (" + cause.getClass().getSimpleName() + ")");
        else ctx.fireExceptionCaught(cause);
    }

    @Override
    public void handlerRemoved(ChannelHandlerContext ctx) {
        if (in != null) { in.release(); in = null; }
    }
}
