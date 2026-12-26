package com.krovex.client.features.world;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;

/**
 * The guest's side of Host World: listens on 127.0.0.1 for exactly one connection (Minecraft's own) and passes its bytes to the
 * friend's game through the relay. Plain Java, no Minecraft classes.
 */
public final class GuestTunnel implements AutoCloseable {
    private static final int WAIT_FOR_GAME = 60_000;            // ms until Minecraft must have connected

    private final Object lock = new Object();
    private WorldLine line;
    private WorldPipe pipe;
    private ServerSocket door;
    private int port;
    private String hostName;                                    // null = not let in yet
    private boolean over, closedHere;
    private int code;

    /** Blocks (call it off the game thread) until the relay said ok; throws WorldException with a plain English message. */
    public static GuestTunnel open(String base, String token, String hostUuid) throws WorldException {
        String host = WorldLine.bare(hostUuid);
        if (!host.matches("[0-9a-f]{32}")) throw new WorldException("This friend's world can't be found.");
        GuestTunnel t = new GuestTunnel();
        WorldLine l;
        try {
            l = WorldLine.connect(base, "/join/" + host, token, false, t.new Ear());
        } catch (WorldLine.Refused r) {
            throw new WorldException(WorldLine.words(r));
        }
        t.begin(l);
        return t;
    }

    private GuestTunnel() {}

    private void begin(WorldLine l) throws WorldException {
        synchronized (lock) {
            line = l;
            // from here on bytes from the host are kept until Minecraft has connected
            pipe = new WorldPipe(l, 0, this::gameLeft);
            lock.notifyAll();
            long until = System.nanoTime() + 15_000_000_000L;
            try {
                for (long w; hostName == null && !over && (w = until - System.nanoTime()) > 0; ) lock.wait(w / 1_000_000L + 1);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            if (hostName != null && !over) {
                try {
                    door = new ServerSocket(0, 1, InetAddress.getByAddress(new byte[] { 127, 0, 0, 1 }));
                    door.setSoTimeout(WAIT_FOR_GAME);
                    port = door.getLocalPort();
                    WorldLine.thread("door", this::waitForGame).start();
                    return;
                } catch (IOException e) {
                    close();
                    throw new WorldException("Krovex could not open a connection on this computer.");
                }
            }
        }
        String why = over ? endWords(code) : "Your friend's world did not answer.";
        close();
        throw new WorldException(why);
    }

    private void waitForGame() {
        try (ServerSocket d = door) {
            Socket s = d.accept();
            pipe.start(s);
        } catch (IOException e) {
            close();
        }
    }

    private void gameLeft() {
        synchronized (lock) {
            closedHere = true;
        }
        line.finish();
    }

    public int port() {
        return port;
    }

    /** The host's player name. */
    public String hostName() {
        return hostName;
    }

    public boolean alive() {
        synchronized (lock) {
            return !over && !closedHere && pipe.open();
        }
    }

    /** Why the relay ended this tunnel, a plain sentence; "" while it is alive or when it was closed on this computer. */
    public String endReason() {
        synchronized (lock) {
            return over && !closedHere && code != 1000 ? endWords(code) : "";
        }
    }

    /** Returns at once. */
    @Override
    public void close() {
        ServerSocket d;
        synchronized (lock) {
            if (!over) closedHere = true;
            d = door;
        }
        if (d != null) {
            try {
                d.close();
            } catch (IOException e) {
                // closed is closed
            }
        }
        pipe.close();
        line.finish();
    }

    private static String endWords(int code) {
        return switch (code) {
            case WorldLine.NO_WORLD -> "Your friend's world is not open right now.";
            case WorldLine.NOT_INVITED -> "You are not invited to this world.";
            case WorldLine.FULL -> "Your friend's world is full.";
            case WorldLine.TRAFFIC -> "Your friend's world has used up its data for today. It works again tomorrow.";
            case WorldLine.REPLACED -> "You joined this world from another game.";
            default -> "The connection to your friend's world was lost.";
        };
    }

    /** For tests: messages sent so far. */
    int sent() {
        return line.sent();
    }

    private final class Ear implements WorldLine.Owner {
        @Override
        public void text(JsonObject m) {
            String t = m.has("t") ? m.get("t").getAsString() : "";
            if (t.equals("ok")) {
                synchronized (lock) {
                    hostName = m.has("host") ? m.get("host").getAsString() : "";
                    lock.notifyAll();
                }
            } else if (t.equals("ack")) {
                WorldPipe p = pipe();
                if (p != null) p.acked(m.get("n").getAsInt());
            }
        }

        @Override
        public void bytes(byte[] frame) {
            WorldPipe p = pipe();
            if (p != null) p.receive(frame);
        }

        @Override
        public void down(int c) {
            WorldPipe p;
            ServerSocket d;
            synchronized (lock) {
                over = true;
                code = c;
                p = pipe;
                d = door;
                lock.notifyAll();
            }
            // Minecraft gets everything the host sent before the end (the message on the "disconnected" screen, for one)
            if (p != null) p.finish();
            if (d != null) {
                try {
                    d.close();
                } catch (IOException e) {
                    // closed is closed
                }
            }
        }

        /** The first bytes can come a moment before begin() has made the pipe. */
        private WorldPipe pipe() {
            synchronized (lock) {
                try {
                    while (pipe == null && !over) lock.wait(1000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return pipe;
            }
        }
    }
}
