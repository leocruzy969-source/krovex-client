package com.krovex.client.proxy;

import com.krovex.client.proxy.ProxyStore.Proxy;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;

/**
 * The Test button: reaches the proxy on a background thread and, for SOCKS5, checks that it accepts the login. It
 * connects to nothing beyond the proxy. SOCKS4 and HTTP only say whether the proxy answers: their login is checked when
 * a server is joined.
 */
public final class ProxyTest {
    private ProxyTest() {}

    private static final int TIMEOUT_MS = 6000;

    /** A finished test: {@code ok} and a short line for the screen. */
    public record Outcome(boolean ok, String text) {}

    public static CompletableFuture<Outcome> run(Proxy proxy) {
        CompletableFuture<Outcome> result = new CompletableFuture<>();
        Thread t = new Thread(() -> result.complete(test(proxy)), "Krovex proxy test");
        t.setDaemon(true);
        t.start();
        return result;
    }

    private static Outcome test(Proxy proxy) {
        long start = System.nanoTime();
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(proxy.host(), proxy.port()), TIMEOUT_MS);
            s.setSoTimeout(TIMEOUT_MS);
            if (!ProxyProtocol.testsLogin(proxy.type())) {
                return new Outcome(true, "Reachable in " + ms(start) + " ms. The login is checked when you join");
            }
            ProxyProtocol talk = new ProxyProtocol(proxy, new InetSocketAddress("0.0.0.0", 0), true);
            OutputStream out = s.getOutputStream();
            InputStream in = s.getInputStream();
            out.write(talk.first());
            out.flush();
            byte[] got = new byte[0];
            byte[] chunk = new byte[512];
            while (true) {
                int n = in.read(chunk);
                if (n < 0) return new Outcome(false, "The proxy closed the connection");
                got = Arrays.copyOf(got, got.length + n);
                System.arraycopy(chunk, 0, got, got.length - n, n);
                ProxyProtocol.Result r;
                while ((r = talk.next(got)) != null) {
                    if (r.error() != null) return new Outcome(false, r.error());
                    got = Arrays.copyOfRange(got, r.used(), got.length);
                    if (r.done()) return new Outcome(true, (proxy.login() ? "Works, login accepted" : "Works") + " in " + ms(start) + " ms");
                    if (r.send() != null) { out.write(r.send()); out.flush(); }
                }
            }
        } catch (UnknownHostException e) {
            return new Outcome(false, "Cannot find " + proxy.host());
        } catch (SocketTimeoutException e) {
            return new Outcome(false, "No answer in " + TIMEOUT_MS / 1000 + " seconds");
        } catch (ConnectException e) {
            return new Outcome(false, "Nothing answers on " + proxy.address());
        } catch (IOException | RuntimeException e) {
            return new Outcome(false, "Could not reach the proxy (" + e.getClass().getSimpleName() + ")");
        }
    }

    private static long ms(long start) { return (System.nanoTime() - start) / 1_000_000; }
}
