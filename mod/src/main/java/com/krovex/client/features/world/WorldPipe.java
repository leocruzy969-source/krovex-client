package com.krovex.client.features.world;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.util.ArrayDeque;
import java.util.Arrays;

/** One Minecraft connection on this computer on one side, the line to the relay on the other. */
final class WorldPipe {
    private static final int MAX_WAITING = 4 * WorldLine.WINDOW;      // more than an honest sender can have on the way

    private final WorldLine line;
    private final int id;                      // the guest's number at the host's side, 0 at the guest's
    private final Runnable ended;

    private final Object lock = new Object();
    private final ArrayDeque<byte[]> in = new ArrayDeque<>();
    private int inBytes, unacked;
    private boolean last, closed, told;
    private Socket socket;
    private Thread writer;

    /** ended: the connection on this computer is over (once, not after finish() or close()). */
    WorldPipe(WorldLine line, int id, Runnable ended) {
        this.line = line;
        this.id = id;
        this.ended = ended;
    }

    /** Bytes that came before the start are kept and written now. */
    void start(Socket s) throws IOException {
        s.setTcpNoDelay(true);
        InputStream from = s.getInputStream();
        OutputStream to = s.getOutputStream();
        synchronized (lock) {
            if (closed) {
                s.close();
                return;
            }
            socket = s;
            writer = WorldLine.thread("write", () -> write(to));
            writer.start();
        }
        WorldLine.thread("read", () -> read(from)).start();
    }

    private void read(InputStream from) {
        byte[] buffer = new byte[WorldLine.CHUNK];
        try {
            while (true) {
                synchronized (lock) {
                    while (unacked > WorldLine.WINDOW - WorldLine.CHUNK && !closed) lock.wait();
                    if (closed) return;
                }
                int n = from.read(buffer);
                if (n < 0) break;
                synchronized (lock) {
                    unacked += n;
                }
                line.data(id, Arrays.copyOf(buffer, n));
            }
        } catch (IOException | InterruptedException e) {
            // closed on one of the two sides
        }
        over();
    }

    private void write(OutputStream to) {
        int written = 0;
        try {
            while (true) {
                byte[] next;
                synchronized (lock) {
                    while (in.isEmpty() && !last && !closed) lock.wait();
                    if (closed) return;
                    next = in.poll();
                    if (next == null) break;           // finish() was called and everything is written
                    inBytes -= next.length;
                }
                to.write(next);
                written += next.length;
                if (written >= WorldLine.ACK) {
                    JsonObject ack = new JsonObject();
                    ack.addProperty("t", "ack");
                    if (id > 0) ack.addProperty("id", id);
                    ack.addProperty("n", written);
                    line.text(ack);
                    written = 0;
                }
            }
            close();
        } catch (IOException | InterruptedException e) {
            over();
        }
    }

    /** Bytes from the other player. */
    void receive(byte[] bytes) {
        synchronized (lock) {
            if (closed || last) return;
            in.add(bytes);
            inBytes += bytes.length;
            if (inBytes <= MAX_WAITING) {
                lock.notifyAll();
                return;
            }
        }
        over();                                        // somebody ignores the limits
    }

    /** The other side has written n bytes out. */
    void acked(int n) {
        synchronized (lock) {
            unacked = Math.max(0, unacked - Math.max(0, n));
            lock.notifyAll();
        }
    }

    /** The other player is gone: write out what is still here (at most 5 seconds), then close. */
    void finish() {
        Thread w;
        synchronized (lock) {
            if (closed || last) return;
            told = true;
            last = true;
            w = writer;
            lock.notifyAll();
        }
        if (w == null) {
            close();
            return;
        }
        WorldLine.thread("drain", () -> {
            try {
                w.join(5000);
            } catch (InterruptedException e) {
                // close now
            }
            close();
        }).start();
    }

    private void over() {
        synchronized (lock) {
            if (told) {
                if (!last) closeLocked();
                return;
            }
            told = true;
            closeLocked();
        }
        ended.run();
    }

    void close() {
        synchronized (lock) {
            told = true;
            closeLocked();
        }
    }

    private void closeLocked() {
        closed = true;
        in.clear();
        inBytes = 0;
        lock.notifyAll();
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException e) {
                // closed is closed
            }
        }
    }

    boolean open() {
        synchronized (lock) {
            return !closed && !last;
        }
    }
}
