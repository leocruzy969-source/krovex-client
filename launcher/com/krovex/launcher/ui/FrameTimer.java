package com.krovex.launcher.ui;

import java.awt.GraphicsEnvironment;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

/**
 * A drop-in for {@link javax.swing.Timer} that fires once per screen frame for every animation in the launcher.
 *
 * Why: Swing's own Timer waits with a 15.6 ms Windows clock, so a 15 or 16 ms timer runs at about 50 ticks a second and
 * every few ticks waits a whole extra frame (measured 2026-12-12: Timer(15) p90 = 30 ms). That is the stutter in
 * scrolling and hover fades. Thread.sleep on JDK 21 is precise (7 ms sleeps land at 7.2-8.3 ms), so one clock thread
 * sleeps one frame (the monitor's refresh rate, at most 144 a second) and asks the Swing thread to run every running
 * FrameTimer once. Nothing runs while no animation is active.
 *
 * Animations must move by TIME, not by tick: use {@link #ease(double)} (fraction to move toward a target this frame)
 * or measure elapsed nanoseconds, so a slow frame never makes anything slower or jumpier.
 */
public final class FrameTimer extends Timer {
    private static final CopyOnWriteArrayList<FrameTimer> ACTIVE = new CopyOnWriteArrayList<>();
    private static final Object LOCK = new Object();
    private static final AtomicBoolean QUEUED = new AtomicBoolean();
    private static final long PERIOD_NANOS = periodNanos();
    private static boolean wanted;
    private static Thread clock;
    private static long lastFrame;
    private static double frameSeconds = PERIOD_NANOS / 1e9;

    private volatile boolean running;

    public FrameTimer(ActionListener listener) {
        super(0, listener);
        setRepeats(true);
    }

    /** Seconds since the previous frame (the frame being run now), at most 1/20 s. */
    public static double frameSeconds() { return frameSeconds; }

    /**
     * How far (0..1) a value should move toward its target in this frame for an exponential ease with time constant
     * {@code tau} seconds: after tau it has covered 63 %, after 3 tau 95 %, at any frame rate.
     */
    public static float ease(double tau) {
        return (float) (1 - Math.exp(-frameSeconds / Math.max(1e-4, tau)));
    }

    @Override public void start() {
        if (running) return;
        running = true;
        ACTIVE.addIfAbsent(this);
        synchronized (LOCK) {
            wanted = true;
            if (clock == null) {
                clock = new Thread(FrameTimer::loop, "Krovex frame clock");
                clock.setDaemon(true);
                clock.start();
            }
            LOCK.notifyAll();
        }
    }

    @Override public void stop() {
        running = false;
        ACTIVE.remove(this);
    }

    @Override public void restart() {
        stop();
        start();
    }

    @Override public boolean isRunning() { return running; }

    private static long periodNanos() {
        int hz = 60;
        try {
            if (!GraphicsEnvironment.isHeadless()) {
                int refresh = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice().getDisplayMode()
                        .getRefreshRate();
                if (refresh > 0) hz = refresh;
            }
        } catch (RuntimeException ignored) {
            // unknown refresh rate: 60 frames a second
        }
        hz = Math.max(60, Math.min(144, hz));
        return 1_000_000_000L / hz;
    }

    private static void loop() {
        while (true) {
            try {
                synchronized (LOCK) {
                    while (!wanted) LOCK.wait();
                }
                long sleep = PERIOD_NANOS - 300_000;           // Thread.sleep tends to oversleep by about 0.3-0.7 ms
                Thread.sleep(sleep / 1_000_000, (int) (sleep % 1_000_000));
            } catch (InterruptedException stop) {
                return;
            }
            // one frame at a time: if the Swing thread is still busy with the last one, skip instead of piling up
            if (QUEUED.compareAndSet(false, true)) SwingUtilities.invokeLater(FrameTimer::frame);
        }
    }

    private static void frame() {
        QUEUED.set(false);
        long now = System.nanoTime();
        frameSeconds = lastFrame == 0 ? PERIOD_NANOS / 1e9 : Math.min(.05, Math.max(.001, (now - lastFrame) / 1e9));
        lastFrame = now;
        for (FrameTimer timer : ACTIVE) {
            if (!timer.running) continue;
            try {
                timer.fireActionPerformed(new ActionEvent(timer, ActionEvent.ACTION_PERFORMED, null,
                        System.currentTimeMillis(), 0));
            } catch (RuntimeException error) {
                timer.stop();                                  // a broken animation stops instead of failing every frame
                error.printStackTrace();
            }
        }
        if (ACTIVE.isEmpty()) {
            synchronized (LOCK) {
                if (ACTIVE.isEmpty()) {
                    wanted = false;
                    lastFrame = 0;
                }
            }
        }
    }
}
