package com.krovex.client.features.world;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * One WebSocket to the Krovex world relay, with its own sender thread. Bytes are collected for a moment before they are sent,
 * because the relay's free plan counts messages, not bytes: a burst of small packets becomes one message.
 */
final class WorldLine {
    /** Close codes of the relay (see world-server/src/index.js). LOST = no close at all, the line just broke. */
    static final int REPLACED = 4001, NOT_INVITED = 4403, NO_WORLD = 4404, TRAFFIC = 4408, FULL = 4409, LOST = 1006;
    /** Most bytes one side may have on the way without the other side having written them out. */
    static final int WINDOW = 1024 * 1024, ACK = 256 * 1024;
    static final int CHUNK = 64 * 1024;

    static final String FULL_OR_DOWN = "The Krovex world server is full for today or down. Try again later.";
    static final String OFFLINE_ACCOUNT = "You need a Microsoft account for this.";
    static final String SIGN_IN = "Krovex could not sign you in. Try again in a moment.";
    static final String NO_CONNECTION = "No connection to the Krovex world server.";

    private static final int MAX_FRAME = 240 * 1024, MAX_IN = 512 * 1024;
    private static final int BIG = 48 * 1024;                               // this much waiting goes out without collecting
    private static final long GATHER = 4_000_000L, HOLD = 40_000_000L;      // ns: wait for the rest of a burst; at most one message per 40 ms
    private static final long PING = Long.getLong("krovex.worldPing", 20_000L) * 1_000_000L;
    private static final long SEND_LIMIT = 30;                              // seconds one message may take
    private static final AtomicInteger NUMBER = new AtomicInteger();

    /** What a line tells its tunnel. All calls come one after the other. */
    interface Owner {
        void text(JsonObject message);
        void bytes(byte[] frame);
        void down(int code);          // once, last
    }

    /** The relay (or Cloudflare in front of it) said no before there was a line. status 0 = no answer at all. */
    static final class Refused extends Exception {
        private static final long serialVersionUID = 1L;
        final int status;
        final String why;
        Refused(int status, String why) {
            super(status + " " + why);
            this.status = status;
            this.why = why;
        }
    }

    private record Data(int id, byte[] bytes) {}

    private final Owner owner;
    private final boolean pieces;
    private final ExecutorService pool;
    private final HttpClient http;
    private WebSocket socket;

    private final Object lock = new Object();
    private final ArrayDeque<Object> queue = new ArrayDeque<>();
    private volatile int waiting;                 // bytes in the queue
    private long firstWaiting;                    // when the oldest of them came
    private volatile boolean finishing, over;
    private volatile long heard = System.nanoTime();
    private final AtomicInteger sent = new AtomicInteger();

    /** Connects (blocks). pieces = every frame names the guest its bytes belong to (the host's side). */
    static WorldLine connect(String base, String path, String token, boolean pieces, Owner owner) throws Refused {
        WorldLine line = new WorldLine(pieces, owner);
        try {
            line.socket = line.http.newWebSocketBuilder().header("Authorization", "Bearer " + token)
                    .connectTimeout(Duration.ofSeconds(10)).buildAsync(socketUri(base, path), line.new Ear()).get(15, TimeUnit.SECONDS);
        } catch (Exception e) {
            line.release();
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            for (Throwable t = e; t != null; t = t.getCause())
                if (t instanceof WebSocketHandshakeException h && h.getResponse() != null)
                    throw new Refused(h.getResponse().statusCode(), h.getResponse().headers().firstValue("x-krovex-error").orElse(""));
            throw new Refused(0, e.getClass().getSimpleName());
        }
        thread("send", line::send).start();
        return line;
    }

    private WorldLine(boolean pieces, Owner owner) {
        this.pieces = pieces;
        this.owner = owner;
        ThreadFactory names = run -> thread("line", run);
        this.pool = Executors.newCachedThreadPool(names);
        this.http = HttpClient.newBuilder().executor(pool).connectTimeout(Duration.ofSeconds(10)).build();
    }

    static Thread thread(String what, Runnable run) {
        Thread t = new Thread(run, "Krovex world " + what + " " + NUMBER.incrementAndGet());
        t.setDaemon(true);
        return t;
    }

    static URI uri(String base, String path) {
        return URI.create((base.endsWith("/") ? base.substring(0, base.length() - 1) : base) + path);
    }

    private static URI socketUri(String base, String path) {
        URI u = uri(base, path);
        return URI.create(("https".equalsIgnoreCase(u.getScheme()) ? "wss" : "ws") + u.toString().substring(u.getScheme().length()));
    }

    static String bare(String uuid) {
        return uuid == null ? "" : uuid.replace("-", "").toLowerCase(java.util.Locale.ROOT);
    }

    /** Messages sent so far (what the free plan counts). */
    int sent() {
        return sent.get();
    }

    /** The line is gone, with everything that was still to be sent. */
    boolean over() {
        return over;
    }

    void text(JsonObject message) {
        add(message.toString(), 0);
    }

    /** The array belongs to the line from here on. */
    void data(int id, byte[] bytes) {
        if (bytes.length > 0) add(new Data(id, bytes), bytes.length);
    }

    private void add(Object item, int size) {
        synchronized (lock) {
            if (over || finishing) return;
            if (size > 0 && waiting == 0) firstWaiting = System.nanoTime();
            queue.add(item);
            waiting += size;
            lock.notifyAll();
        }
    }

    /** Sends what is waiting, says goodbye and closes. Returns at once. */
    void finish() {
        synchronized (lock) {
            finishing = true;
            lock.notifyAll();
        }
    }

    // ---- sending ----

    private void send() {
        long lastData = System.nanoTime() - HOLD, lastPing = System.nanoTime();
        try {
            while (true) {
                Object head;
                synchronized (lock) {
                    while (queue.isEmpty() && !finishing && !over) {
                        long wait = PING - (System.nanoTime() - lastPing);
                        if (wait <= 0) break;
                        lock.wait(wait / 1_000_000L + 1);
                    }
                    if (over) return;
                    head = queue.peek();
                }
                long now = System.nanoTime();
                if (now - lastPing >= PING) {
                    if (now - heard > 2 * PING) {             // two pings without any answer
                        down(LOST);
                        return;
                    }
                    lastPing = now;
                    socket.sendText("p", true).get(SEND_LIMIT, TimeUnit.SECONDS);
                }
                if (head == null) {
                    if (!finishing) continue;
                    socket.sendClose(WebSocket.NORMAL_CLOSURE, "").get(3, TimeUnit.SECONDS);
                    synchronized (lock) {
                        long until = System.nanoTime() + 2_000_000_000L;
                        while (!over && System.nanoTime() < until) lock.wait(100);
                    }
                    down(WebSocket.NORMAL_CLOSURE);
                    return;
                }
                if (head instanceof String text) {
                    synchronized (lock) {
                        queue.poll();
                    }
                    sent.incrementAndGet();
                    socket.sendText(text, true).get(SEND_LIMIT, TimeUnit.SECONDS);
                    continue;
                }
                long due = Math.max(firstWaiting + GATHER, lastData + HOLD);
                while (waiting < BIG && !finishing && !over) {
                    long left = due - System.nanoTime();
                    if (left <= 0) break;
                    Thread.sleep(0, (int) Math.min(left, 999_999L));     // short sleeps are exact on Windows, timed waits are not
                }
                byte[] frame = nextFrame();
                lastData = System.nanoTime();
                sent.incrementAndGet();
                socket.sendBinary(ByteBuffer.wrap(frame), true).get(SEND_LIMIT, TimeUnit.SECONDS);
            }
        } catch (InterruptedException e) {
            down(LOST);
        } catch (Exception e) {
            // the Ear usually knows the real close code a moment later; give it that moment
            synchronized (lock) {
                long until = System.nanoTime() + 300_000_000L;
                try {
                    while (!over && System.nanoTime() < until) lock.wait(50);
                } catch (InterruptedException ignored) {
                    // down below
                }
            }
            down(LOST);
        }
    }

    /** Takes the bytes at the front of the queue, up to the next text message, and makes one frame of them. */
    private byte[] nextFrame() {
        Map<Integer, List<byte[]>> parts = new LinkedHashMap<>();
        int total = 0;
        synchronized (lock) {
            while (queue.peek() instanceof Data d && (total == 0 || total + d.bytes.length <= MAX_FRAME)) {
                queue.poll();
                parts.computeIfAbsent(d.id, k -> new ArrayList<>()).add(d.bytes);
                total += d.bytes.length;
            }
            waiting -= total;
            firstWaiting = System.nanoTime();
        }
        byte[] frame = new byte[total + (pieces ? 4 * parts.size() : 0)];
        int at = 0;
        for (Map.Entry<Integer, List<byte[]>> part : parts.entrySet()) {
            int start = at;
            if (pieces) at += 4;
            for (byte[] b : part.getValue()) {
                System.arraycopy(b, 0, frame, at, b.length);
                at += b.length;
            }
            if (pieces) {
                int n = at - start - 4;
                frame[start] = (byte) (int) part.getKey();
                frame[start + 1] = (byte) (n >> 16);
                frame[start + 2] = (byte) (n >> 8);
                frame[start + 3] = (byte) n;
            }
        }
        return frame;
    }

    // ---- hearing ----

    private final class Ear implements WebSocket.Listener {
        private final StringBuilder text = new StringBuilder();
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        @Override
        public CompletionStage<?> onText(WebSocket ws, CharSequence part, boolean last) {
            heard = System.nanoTime();
            text.append(part);
            if (text.length() > MAX_IN) return broken(ws);
            if (last) {
                String all = text.toString();
                text.setLength(0);
                if (all.startsWith("{")) {
                    try {
                        owner.text(JsonParser.parseString(all).getAsJsonObject());
                    } catch (RuntimeException e) {
                        return broken(ws);
                    }
                }
            }
            ws.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onBinary(WebSocket ws, ByteBuffer part, boolean last) {
            heard = System.nanoTime();
            byte[] b = new byte[part.remaining()];
            part.get(b);
            if (bytes.size() + b.length > MAX_IN) return broken(ws);
            if (!last || bytes.size() > 0) {
                bytes.writeBytes(b);
                b = last ? bytes.toByteArray() : null;
                if (last) bytes.reset();
            }
            if (b != null) {
                try {
                    owner.bytes(b);
                } catch (RuntimeException e) {
                    return broken(ws);
                }
            }
            ws.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket ws, int code, String reason) {
            down(code);
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public void onError(WebSocket ws, Throwable error) {
            down(LOST);
        }

        private CompletionStage<?> broken(WebSocket ws) {
            down(LOST);
            return null;
        }
    }

    private void down(int code) {
        synchronized (lock) {
            if (over) return;
            over = true;
            queue.clear();
            waiting = 0;
            lock.notifyAll();
        }
        try {
            owner.down(code);
        } finally {
            // not on this thread: it may be one of the pool's own
            thread("end", this::release).start();
        }
    }

    private void release() {
        WebSocket s = socket;
        if (s != null) s.abort();
        http.shutdownNow();
        pool.shutdown();
    }

    // ---- shared by the tunnels ----

    /** Plain words for a refusal before there was a line; "" when trying again may help. */
    static String finalWords(Refused r) {
        if (r.status == 401) return SIGN_IN;
        if (r.status == 403 && r.why.contains("offline")) return OFFLINE_ACCOUNT;
        return "";
    }

    static String words(Refused r) {
        String last = finalWords(r);
        if (!last.isEmpty()) return last;
        if (r.status == 403) return "You can only join worlds of friends who also added you.";
        if (r.status == 429 || r.status >= 500) return FULL_OR_DOWN;
        return r.status == 0 ? NO_CONNECTION : "The Krovex world server did not understand this. Update Krovex and try again.";
    }

    /** One normal request, for WorldInvite. */
    static HttpResponse<String> post(String base, String path, String token, String json) throws java.io.IOException, InterruptedException {
        ExecutorService pool = Executors.newCachedThreadPool(run -> thread("post", run));
        HttpClient http = HttpClient.newBuilder().executor(pool).connectTimeout(Duration.ofSeconds(8)).build();
        try {
            return http.send(HttpRequest.newBuilder(uri(base, path)).timeout(Duration.ofSeconds(12))
                    .header("Authorization", "Bearer " + token).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json)).build(), HttpResponse.BodyHandlers.ofString());
        } finally {
            http.shutdownNow();
            pool.shutdown();
        }
    }
}
