package com.krovex.client.proxy;

import com.krovex.client.proxy.ProxyStore.Proxy;
import com.krovex.client.proxy.ProxyStore.Type;

import java.io.ByteArrayOutputStream;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;

/**
 * The opening talk with a proxy, as bytes in and bytes out, so the game's connection ({@link ProxyHandler}) and the Test
 * button ({@link ProxyTest}) share it. SOCKS5 (RFC 1928, login RFC 1929), SOCKS4 and HTTP CONNECT (RFC 9110).
 * <p>
 * {@link #first()} is sent as soon as the proxy is reached; then every time bytes arrive, {@link #next} looks at all bytes
 * not used yet and says: wait for more (null), send this, finished, or failed with a message a player can read.
 * With {@code loginOnly} a SOCKS5 talk stops once the proxy accepted the login (the Test button: nothing is connected).
 */
final class ProxyProtocol {
    record Result(int used, byte[] send, boolean done, String error) {
        static Result fail(String message) { return new Result(0, null, false, message); }
    }

    private final Proxy proxy;
    private final InetSocketAddress target;
    private final boolean loginOnly;
    private int stage;

    ProxyProtocol(Proxy proxy, InetSocketAddress target, boolean loginOnly) {
        this.proxy = proxy;
        this.target = target;
        this.loginOnly = loginOnly;
    }

    /** Why this proxy cannot reach the target at all (checked before anything is sent), or null. */
    String cannot() {
        if (proxy.type() == Type.SOCKS4 && !(target.getAddress() instanceof Inet4Address)) return "SOCKS4 only reaches IPv4 servers: use SOCKS5";
        return null;
    }

    /** What to send first. */
    byte[] first() {
        return switch (proxy.type()) {
            case SOCKS5 -> proxy.login() ? new byte[] {5, 2, 0, 2} : new byte[] {5, 1, 0};
            case SOCKS4 -> socks4();
            case HTTP -> connectRequest();
        };
    }

    /** Looks at the bytes received and not used yet. Null: not enough yet. */
    Result next(byte[] in) {
        return switch (proxy.type()) {
            case SOCKS5 -> socks5(in);
            case SOCKS4 -> socks4Reply(in);
            case HTTP -> httpReply(in);
        };
    }

    // ------------------------------------------------------------------ SOCKS5

    private Result socks5(byte[] in) {
        if (stage == 0) {                                            // which login the proxy picked
            if (in.length < 2) return null;
            if (in[0] != 5) return Result.fail("This is not a SOCKS5 proxy (try SOCKS4 or HTTP)");
            int method = in[1] & 0xFF;
            if (method == 0) return loginOnly ? new Result(2, null, true, null) : step(2, 2, connect5());
            if (method == 2 && proxy.login()) return step(2, 1, login5());
            if (method == 2) return Result.fail("The proxy needs a username and password");
            // 0xFF: none of the offered logins is good enough (RFC 1928). Offered none: it wants a username and password
            return Result.fail(proxy.login() ? "The proxy does not take a username and password login" : "The proxy needs a username and password");
        }
        if (stage == 1) {                                            // answer to the username and password
            if (in.length < 2) return null;
            if ((in[1] & 0xFF) != 0) return Result.fail("Wrong proxy username or password");
            return loginOnly ? new Result(2, null, true, null) : step(2, 2, connect5());
        }
        // answer to CONNECT: VER REP RSV ATYP BND.ADDR BND.PORT
        if (in.length < 2) return null;
        int rep = in[1] & 0xFF;
        if (rep != 0) return Result.fail(socks5Error(rep));
        if (in.length < 5) return null;
        int addr = switch (in[3]) {
            case 1 -> 4;
            case 4 -> 16;
            case 3 -> 1 + (in[4] & 0xFF);
            default -> -1;
        };
        if (addr < 0) return Result.fail("The proxy sent an answer Krovex does not understand");
        int length = 4 + addr + 2;
        if (in.length < length) return null;
        return new Result(length, null, true, null);
    }

    private Result step(int used, int nextStage, byte[] send) {
        stage = nextStage;
        return new Result(used, send, false, null);
    }

    private byte[] login5() {
        byte[] u = proxy.user().getBytes(StandardCharsets.UTF_8), p = proxy.pass().getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(1);
        out.write(Math.min(255, u.length));
        out.write(u, 0, Math.min(255, u.length));
        out.write(Math.min(255, p.length));
        out.write(p, 0, Math.min(255, p.length));
        return out.toByteArray();
    }

    private byte[] connect5() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(5);
        out.write(1);                                                // CONNECT
        out.write(0);
        byte[] ip = target.getAddress() == null ? null : target.getAddress().getAddress();
        if (ip != null) {
            out.write(target.getAddress() instanceof Inet6Address ? 4 : 1);
            out.write(ip, 0, ip.length);
        } else {                                                     // never happens for the game (it looks names up first)
            byte[] name = target.getHostString().getBytes(StandardCharsets.US_ASCII);
            out.write(3);
            out.write(Math.min(255, name.length));
            out.write(name, 0, Math.min(255, name.length));
        }
        out.write(target.getPort() >> 8 & 0xFF);
        out.write(target.getPort() & 0xFF);
        return out.toByteArray();
    }

    private static String socks5Error(int rep) {
        return switch (rep) {
            case 1 -> "The proxy had a problem (SOCKS error 1)";
            case 2 -> "The proxy does not allow this server";
            case 3 -> "The proxy cannot reach that network";
            case 4 -> "The proxy cannot reach the server";
            case 5 -> "The server refused the proxy's connection";
            case 6 -> "The proxy timed out reaching the server";
            case 7 -> "The proxy does not support this (SOCKS error 7)";
            case 8 -> "The proxy does not support this address type";
            default -> "The proxy refused (SOCKS error " + rep + ")";
        };
    }

    // ------------------------------------------------------------------ SOCKS4

    private byte[] socks4() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(4);
        out.write(1);
        out.write(target.getPort() >> 8 & 0xFF);
        out.write(target.getPort() & 0xFF);
        byte[] ip = target.getAddress() instanceof Inet4Address a ? a.getAddress() : new byte[4];
        out.write(ip, 0, 4);
        byte[] user = proxy.user().getBytes(StandardCharsets.UTF_8);
        out.write(user, 0, Math.min(255, user.length));
        out.write(0);
        return out.toByteArray();
    }

    private Result socks4Reply(byte[] in) {
        if (in.length < 8) return null;
        int code = in[1] & 0xFF;
        if (code == 0x5A) return new Result(8, null, true, null);
        return Result.fail(switch (code) {
            case 0x5B -> "The proxy refused the connection";
            case 0x5C, 0x5D -> "The proxy refused your user id";
            default -> "This is not a SOCKS4 proxy (try SOCKS5 or HTTP)";
        });
    }

    // ------------------------------------------------------------------ HTTP CONNECT

    private byte[] connectRequest() {
        String host = target.getAddress() != null ? target.getAddress().getHostAddress() : target.getHostString();
        String at = (host.indexOf(':') >= 0 ? "[" + host + "]" : host) + ":" + target.getPort();
        StringBuilder r = new StringBuilder();
        r.append("CONNECT ").append(at).append(" HTTP/1.1\r\n");
        r.append("Host: ").append(at).append("\r\n");
        if (proxy.login()) {
            String pair = proxy.user() + ":" + proxy.pass();
            r.append("Proxy-Authorization: Basic ").append(Base64.getEncoder().encodeToString(pair.getBytes(StandardCharsets.UTF_8))).append("\r\n");
        }
        r.append("\r\n");
        return r.toString().getBytes(StandardCharsets.ISO_8859_1);
    }

    private Result httpReply(byte[] in) {
        int end = -1;
        for (int i = 3; i < in.length; i++) {
            if (in[i - 3] == '\r' && in[i - 2] == '\n' && in[i - 1] == '\r' && in[i] == '\n') { end = i + 1; break; }
        }
        if (end < 0) return in.length > 16_384 ? Result.fail("The proxy sent an answer Krovex does not understand") : null;
        String head = new String(in, 0, end, StandardCharsets.ISO_8859_1);
        String line = head.substring(0, head.indexOf('\r'));
        String[] parts = line.split(" ", 3);
        if (parts.length < 2 || !parts[0].toUpperCase(Locale.ROOT).startsWith("HTTP/")) return Result.fail("This is not an HTTP proxy (try SOCKS5)");
        int code;
        try {
            code = Integer.parseInt(parts[1]);
        } catch (NumberFormatException e) {
            return Result.fail("The proxy sent an answer Krovex does not understand");
        }
        if (code / 100 == 2) return new Result(end, null, true, null);
        if (code == 407) return Result.fail(proxy.login() ? "Wrong proxy username or password" : "The proxy needs a username and password");
        if (code == 403 || code == 405) return Result.fail("The proxy does not allow game connections (HTTP " + code + ")");
        return Result.fail("The proxy refused (HTTP " + code + (parts.length > 2 ? " " + parts[2].strip() : "") + ")");
    }

    static boolean testsLogin(Type t) { return t == Type.SOCKS5; }
}
