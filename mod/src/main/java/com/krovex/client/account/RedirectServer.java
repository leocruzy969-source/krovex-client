package com.krovex.client.account;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Waits on this PC (127.0.0.1, a random port) for the browser to come back from Microsoft's sign-in page. Plain
 * sockets: some game runtimes have no com.sun.net.httpserver. Only {@code GET /callback} counts; one answer, then done.
 */
final class RedirectServer implements AutoCloseable {
    private static final int MAX_HEAD = 32 * 1024;

    private final ServerSocket socket;
    private final String state;
    private final CompletableFuture<Map<String, String>> answer = new CompletableFuture<>();

    RedirectServer(String state) throws IOException {
        this.state = state;
        this.socket = new ServerSocket(0, 8, InetAddress.getByAddress(new byte[] {127, 0, 0, 1}));
        daemon("Krovex sign-in", this::accept);
    }

    String uri() { return "http://localhost:" + socket.getLocalPort() + "/callback"; }

    /** The answer's parameters; its state is already checked. */
    Map<String, String> await(long timeout, TimeUnit unit) throws AccountException {
        try {
            return answer.get(timeout, unit);
        } catch (TimeoutException e) {
            throw new AccountException("The sign-in took too long. Try again.");
        } catch (ExecutionException e) {
            if (e.getCause() instanceof AccountException a) throw a;
            throw new AccountException("The sign-in did not finish. Try again.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AccountException("Sign-in cancelled.");
        }
    }

    void cancel() {
        answer.completeExceptionally(new AccountException("Sign-in cancelled."));
        close();
    }

    @Override public void close() {
        try { socket.close(); } catch (IOException ignored) { }
    }

    private void accept() {
        while (!socket.isClosed()) {
            try {
                Socket s = socket.accept();
                daemon("Krovex sign-in answer", () -> serve(s));      // browsers also open idle connections: never wait for one
            } catch (IOException e) {
                answer.completeExceptionally(new AccountException("The sign-in did not finish. Try again."));
                return;
            }
        }
    }

    private void serve(Socket s) {
        try (s) {
            s.setSoTimeout(5000);
            String[] line = head(s.getInputStream()).split("\r?\n", 2)[0].split(" ");
            if (line.length < 2) return;
            int q = line[1].indexOf('?');
            String path = q < 0 ? line[1] : line[1].substring(0, q);
            if (!line[0].equals("GET") || !path.equals("/callback")) { reply(s, 404, "Not found", ""); return; }
            Map<String, String> p = query(q < 0 ? "" : line[1].substring(q + 1));
            boolean ours = state.equals(p.get("state"));
            try {
                if (!ours) reply(s, 400, "Sign-in failed", "The answer did not match this sign-in. Try again in Minecraft.");
                else if (p.containsKey("error")) reply(s, 200, "Not signed in", "You can close this page and try again in Minecraft.");
                else reply(s, 200, "Account selected", "Go back to Minecraft to finish.");
            } finally {                                              // also when the browser did not wait for the page
                if (ours) answer.complete(p);
                else answer.completeExceptionally(new AccountException("The answer did not match this sign-in. Try again."));
            }
        } catch (IOException | RuntimeException ignored) {
            // a broken request is not the answer: keep waiting
        }
    }

    /** The request line and headers (read fully, so closing does not cut off the page). */
    private static String head(InputStream raw) throws IOException {
        InputStream in = new BufferedInputStream(raw);
        StringBuilder b = new StringBuilder();
        for (int ch; (ch = in.read()) >= 0; ) {
            if (ch == '\r') continue;
            b.append((char) ch);
            if (ch == '\n' && b.length() >= 2 && b.charAt(b.length() - 2) == '\n') break;
            if (b.length() > MAX_HEAD) throw new IOException("too long");
        }
        return b.toString();
    }

    private static Map<String, String> query(String q) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String pair : q.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0) out.put(URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8), URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8));
        }
        return out;
    }

    private static void reply(Socket s, int status, String title, String text) throws IOException {
        byte[] page = ("<!doctype html><html><head><meta charset=utf-8><title>Krovex Client</title></head>"
                + "<body style='font-family:sans-serif;background:#121014;color:#f5f3f7;text-align:center;padding-top:80px'><h2>"
                + title + "</h2><p>" + text + "</p></body></html>").getBytes(StandardCharsets.UTF_8);
        String head = "HTTP/1.1 " + status + (status == 200 ? " OK" : " No") + "\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: " + page.length
                + "\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n\r\n";
        var out = s.getOutputStream();
        out.write(head.getBytes(StandardCharsets.US_ASCII));
        out.write(page);
        out.flush();
    }

    private static void daemon(String name, Runnable r) {
        Thread t = new Thread(r, name);
        t.setDaemon(true);
        t.start();
    }
}
