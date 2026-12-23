package com.krovex.launcher.launch;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

public final class LaunchSession {
    private Thread preparation;
    private volatile Process game;
    private volatile boolean stopping;
    /** How long a game may take to save and close by itself before the player may end it (a big modpack needs over 10 s). */
    static final long FORCE_AFTER_NANOS = TimeUnit.SECONDS.toNanos(40);
    private volatile long stopAskedNanos;

    public boolean isStopping() { return stopping; }

    synchronized void begin() throws InterruptedException {
        if (stopping) throw new InterruptedException();
        preparation = Thread.currentThread();
    }

    synchronized Process start(ProcessBuilder command) throws IOException, InterruptedException {
        if (stopping) throw new InterruptedException();
        // Outside the launcher's job object, so closing the launcher never closes the game; old way if that fails.
        Process detached = DetachedProcess.start(command);
        game = detached != null ? detached : command.start();
        preparation = null;
        return game;
    }

    public void stop() {
        Process launched;
        synchronized (this) {
            if (stopping) return;
            stopAskedNanos = System.nanoTime();
            stopping = true;
            if (preparation != null) preparation.interrupt();
            launched = game;
        }
        if (launched != null) Thread.startVirtualThread(() -> closeGame(launched));
    }

    /** True when the game was asked to close a while ago and is still running (frozen). Never waits, so the UI may ask often. */
    public boolean canForceStop() {
        Process launched = game;
        return stopping && launched != null && System.nanoTime() - stopAskedNanos >= FORCE_AFTER_NANOS && launched.isAlive();
    }

    /** Ends this session's own game process at once, without saving. Only after {@link #canForceStop()}. */
    public void forceStop() {
        if (!canForceStop()) return;
        stopAskedNanos = System.nanoTime();        // if even this does not work, it can be tried again later
        try {
            game.destroyForcibly();
        } catch (RuntimeException ignored) {
            // still running: the button comes back
        }
    }

    private static void closeGame(Process game) {
        if (!game.isAlive()) return;
        if (System.getProperty("os.name", "").startsWith("Windows")) {
            try {
                String shell = Path.of(System.getenv("SystemRoot"), "System32", "WindowsPowerShell", "v1.0",
                        "powershell.exe").toString();
                // Ask the game window to close so Minecraft can run its normal save-and-exit path.
                String command = "$p = Get-Process -Id " + game.pid() + " -ErrorAction SilentlyContinue; "
                        + "if ($p -and $p.CloseMainWindow()) { exit 0 }; exit 1";
                boolean noWindow = false;
                for (int attempt = 0; attempt < 3 && game.isAlive(); attempt++) {
                    Process closeRequest = new ProcessBuilder(shell, "-NoProfile", "-NonInteractive",
                            "-WindowStyle", "Hidden", "-Command", command).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                            .redirectError(ProcessBuilder.Redirect.DISCARD).start();
                    // three slow answers still end before Force stop is offered (FORCE_AFTER_NANOS)
                    if (!closeRequest.waitFor(12, TimeUnit.SECONDS)) closeRequest.destroy();
                    else if (closeRequest.exitValue() == 0) return;
                    else noWindow = true;
                    Thread.sleep(500);
                }
                if (!noWindow) return;             // no answer in time: the game may be fine, Force stop asks the player first
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
            } catch (IOException ignored) {
                // Fall back to terminating a process with no accessible main window.
            }
        }
        if (game.isAlive()) game.destroy();
    }
}
