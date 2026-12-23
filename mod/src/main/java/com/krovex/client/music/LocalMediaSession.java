package com.krovex.client.music;

import com.krovex.client.KrovexConfigPaths;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;

/**
 * Reads what the chosen music app ({@link MusicApp}) is playing straight from Windows' media session (the same
 * source as the volume flyout), so there is nothing to sign in to. A small hidden PowerShell script
 * ({@code krovex-media-session.ps1}) prints one line a second; this class parses it into a
 * {@link SpotifyTrack} and extrapolates the playback position between lines so lyrics stay in sync.
 *
 * Windows only; on anything else (or if PowerShell is missing) it simply never reports a track.
 * Play/pause/next are sent through the same session, so they work for free accounts too. A change of the chosen app
 * reaches the running script within a second.
 */
public final class LocalMediaSession {
    private static final LocalMediaSession INSTANCE = new LocalMediaSession();
    private static final long STALE_AFTER_MS = 5_000, RESTART_DELAY_MS = 20_000;

    private record Snapshot(SpotifyTrack track, long capturedNanos, String coverToken, String source, MusicApp app) {}

    /** The song now; null when there is none or it still is from the app chosen before. */
    private Snapshot now() {
        Snapshot s = snapshot;
        return s == null || s.app() != MusicApp.current() ? null : s;
    }

    private volatile Snapshot snapshot;
    private volatile Process process;
    private volatile MusicApp followed = MusicApp.SPOTIFY;
    private volatile long lastStartAttempt;
    private volatile long firstCall;
    private volatile Path script;
    private final java.util.concurrent.atomic.AtomicBoolean starting = new java.util.concurrent.atomic.AtomicBoolean();
    private boolean hookInstalled;

    private LocalMediaSession() {}

    public static LocalMediaSession get() { return INSTANCE; }

    private static boolean windows() { return System.getProperty("os.name", "").toLowerCase().contains("win"); }

    /**
     * Starts the background reader if it isn't running (cheap to call every tick). Spawning PowerShell can take
     * seconds on a busy machine, so it never happens on the game thread, and not while the world is still loading:
     * the first start waits a few seconds after the first call.
     */
    public void ensureRunning() {
        if (!windows()) return;
        follow(MusicApp.current());
        Process current = process;
        if (current != null && current.isAlive()) return;
        long now = System.currentTimeMillis();
        if (firstCall == 0) firstCall = now;
        if (now - firstCall < 12_000) return;
        if (now - lastStartAttempt < RESTART_DELAY_MS) return;
        if (!starting.compareAndSet(false, true)) return;
        lastStartAttempt = now;
        Thread starter = new Thread(this::spawn, "krovex-media-start");
        starter.setDaemon(true);
        starter.start();
    }

    /** Another app was chosen: forget the old one's song at once and tell the script. */
    private void follow(MusicApp app) {
        if (app == followed) return;
        followed = app;
        snapshot = null;
        expectedPlaying = null;
        seekToMs = -1;
        Process running = process;
        if (running != null && running.isAlive()) send("app " + app.sources);     // a script not started yet gets it as it starts
    }

    private void spawn() {
        try {
            MusicApp app = followed;
            Path file = scriptFile();
            Process started = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden",
                    "-ExecutionPolicy", "Bypass", "-File", file.toString(), "-App", app.sources, "-CoverPath", coverFile().toString())
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            process = started;
            if (app != followed) send("app " + followed.sources);         // changed while it was starting
            Thread reader = new Thread(() -> read(started), "krovex-media-session");
            reader.setDaemon(true);
            reader.start();
            synchronized (this) {
                if (!hookInstalled) {
                    hookInstalled = true;
                    Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                        Process p = process;
                        if (p != null) p.destroyForcibly();
                    }, "krovex-media-stop"));
                }
            }
        } catch (IOException | RuntimeException e) {
            process = null; // PowerShell unavailable: auto-detect just stays off
        } finally {
            starting.set(false);
        }
    }
    private Path scriptFile() throws IOException {
        if (script != null && Files.exists(script)) return script;
        Path target = KrovexConfigPaths.configDir().resolve("media-session.ps1");
        Files.createDirectories(target.getParent());
        try (InputStream in = LocalMediaSession.class.getResourceAsStream("/krovex-media-session.ps1")) {
            if (in == null) throw new IOException("media session script missing from the mod jar");
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
        }
        script = target;
        return target;
    }

    private void read(Process started) {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(started.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null) {
                if (!line.isEmpty() && line.charAt(0) == '﻿') line = line.substring(1);
                snapshot = parse(line);
            }
        } catch (IOException ignored) {
            // process ended; ensureRunning() restarts it after a delay
        }
    }

    private Snapshot parse(String line) {
        String[] parts = line.split("\t", 7);
        if (parts.length < 7) return null; // "none": the app isn't running or has nothing loaded
        MusicApp app = followed;
        if (!app.owns(parts[4])) return null;                       // still from the app chosen before
        try {
            boolean playing = "1".equals(parts[0]);
            long position = Long.parseLong(parts[1]), duration = Long.parseLong(parts[2]);
            SongTitle song = SongTitle.of(parts[6], parts[5], parts[4]);
            return new Snapshot(new SpotifyTrack(song.title(), song.artist(), null, playing, Math.max(0, position), Math.max(0, duration)),
                    System.nanoTime(), parts[3], parts[4], app);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private volatile long lastCommandMs;
    private volatile Boolean expectedPlaying;
    private volatile long expectedAtMs;

    /**
     * Play when paused, pause when playing -- sent as an explicit command (not a blind toggle), ignored if pressed again
     * within a moment, and the expected state is shown right away so a slow update from the app can't flip it back.
     */
    public void togglePlayback() {
        long now = System.currentTimeMillis();
        if (now - lastCommandMs < 450) return;
        lastCommandMs = now;
        boolean playing = current().map(SpotifyTrack::isPlaying).orElse(false);
        expectedPlaying = !playing;
        expectedAtMs = now;
        send(playing ? "pause" : "play");
    }

    /** Next / previous song, with the same double-press guard. */
    public void skip(String command) {
        long now = System.currentTimeMillis();
        if (now - lastCommandMs < 350) return;
        lastCommandMs = now;
        send(command);
    }

    private volatile long seekToMs = -1, seekAtMs;

    /** Jump to {@code ms} in the current song; the new position shows right away until the app reports it. */
    public void seek(long ms) {
        long now = System.currentTimeMillis();
        seekToMs = Math.max(0, ms);
        seekAtMs = now;
        send("seek " + seekToMs);
    }

    /** The track the app is playing (or has paused), with the position brought up to date. */
    public Optional<SpotifyTrack> current() {
        Snapshot s = now();
        if (s == null) return Optional.empty();
        long ageMs = (System.nanoTime() - s.capturedNanos()) / 1_000_000;
        if (ageMs > STALE_AFTER_MS) return Optional.empty();
        SpotifyTrack t = s.track();
        long sinceSeek = System.currentTimeMillis() - seekAtMs;
        if (seekToMs >= 0 && sinceSeek < 2500) {
            // until a snapshot taken after the jump arrives, show the position we jumped to
            long at = seekToMs + (t.isPlaying() ? sinceSeek : 0);
            if (t.durationMs() > 0) at = Math.min(at, t.durationMs());
            boolean fresh = Math.abs(t.progressMs() + (t.isPlaying() ? ageMs : 0) - at) < 1500;   // the app already reports the jump
            if (!fresh) return Optional.of(new SpotifyTrack(t.title(), t.artist(), t.albumArtUrl(), t.isPlaying(), at, t.durationMs()));
        }
        Boolean expected = expectedPlaying;
        if (expected != null && System.currentTimeMillis() - expectedAtMs < 1800 && expected != t.isPlaying()) {
            t = new SpotifyTrack(t.title(), t.artist(), t.albumArtUrl(), expected, t.progressMs(), t.durationMs());
        }
        if (!t.isPlaying()) return Optional.of(t);
        if (t.durationMs() <= 0) return Optional.of(t);                  // this app does not say where the song is
        long position = Math.min(t.progressMs() + ageMs, t.durationMs());
        return Optional.of(new SpotifyTrack(t.title(), t.artist(), t.albumArtUrl(), true, position, t.durationMs()));
    }

    /** Changes whenever the cover image of the current song was (re)written to {@link #coverFile()}; empty = it has none, null = no song. */
    public String coverToken() {
        Snapshot s = now();
        return s == null ? null : s.coverToken();
    }

    /** The id of the app that plays the current song, "" = no song. */
    String source() {
        Snapshot s = now();
        return s == null ? "" : s.source();
    }

    public static Path coverFile() { return KrovexConfigPaths.configDir().resolve("cover.png"); }

    public boolean available() { return current().isPresent(); }

    /** "play", "pause", "next", "previous", "seek <ms>" or "app <pattern>", sent to the script (off the calling thread). */
    public void send(String command) {
        if (!windows()) return;
        Thread.ofVirtual().start(() -> {
            // the running reader takes commands on stdin: no new PowerShell (each new one can flash a console window)
            Process running = process;
            if (running != null && running.isAlive()) {
                try {
                    synchronized (this) {
                        var in = running.getOutputStream();
                        in.write((command + '\n').getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                        in.flush();
                    }
                    return;
                } catch (IOException ignored) {
                    // fall back to a one-off PowerShell below
                }
            }
            try {
                new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden",
                        "-ExecutionPolicy", "Bypass", "-File", scriptFile().toString(), "-Command", command, "-App", followed.sources)
                        .redirectError(ProcessBuilder.Redirect.DISCARD).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .start().waitFor();
            } catch (IOException | InterruptedException ignored) {
                // best effort
            }
        });
    }
}
