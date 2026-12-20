package com.krovex.client.features;

import com.krovex.client.gui.kx.screens.KxHost;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.world.LevelLoadingScreen;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientChunkLoadProgress;
import net.minecraft.util.math.BlockPos;
import org.slf4j.LoggerFactory;

/**
 * Backup for a world loading screen that never closes. Vanilla's steps after joining: Start (waits for the server's
 * "initial chunks coming" message, NO time limit) -> LoadChunks (the chunk you stand in is drawn, or 30 s after the join)
 * -> Wait (done: the player is let go and the screen closes). Until Wait the player does not tick at all, so closing the
 * screen earlier only shows a world you cannot move in. This therefore acts only when the player is already let go but the
 * screen stayed, or after vanilla's own 30 s. The steps only move while the game is not paused, so paused ticks do not count.
 */
public final class LoadGuard {
    private LoadGuard() {}

    private static final int REPORT_TICKS = 200;                       // 10 s: one log line, nothing else
    private static final int READY_TICKS = 40;                         // let go, but the screen is still there 2 s later
    private static final int LIMIT_TICKS = 620;                        // 31 s: just after vanilla's own limit, never before it
    private static final int CLOSE_TICKS = LIMIT_TICKS + 60;           // vanilla did not move on even after the push

    private static ClientPlayerEntity joining;                         // every join, respawn and dimension change makes a new one
    private static int open, waited, ready;

    public static void tick(MinecraftClient client) {
        ClientPlayNetworkHandler handler = client.getNetworkHandler();
        if (!(client.currentScreen instanceof LevelLoadingScreen screen) || client.world == null || client.player == null
                || handler == null) {
            joining = null;
            return;
        }
        if (joining != client.player) { joining = client.player; open = waited = ready = 0; }

        if (++open == REPORT_TICKS) log(client, handler, screen, "World is still loading after 10 s, waiting");
        if (handler.isLoaded()) {                                      // vanilla is done, the player can move
            if (++ready >= READY_TICKS) close(client, handler, screen, "World is ready but the loading screen stayed open, closing it");
            return;
        }
        ready = 0;
        if (client.isPaused()) return;
        waited++;
        if (waited == LIMIT_TICKS) {
            log(client, handler, screen, "World did not finish loading in 30 s, letting the player in");
            ClientChunkLoadProgress progress = progress(handler, screen);
            // Start -> LoadChunks, whose time limit is over: vanilla itself lets the player go and closes the screen next tick
            if (progress != null) progress.initialChunksComing();
        } else if (waited >= CLOSE_TICKS) {
            close(client, handler, screen, "Loading screen is still open, closing it");
        }
    }

    private static void close(MinecraftClient client, ClientPlayNetworkHandler handler, LevelLoadingScreen screen, String what) {
        log(client, handler, screen, what);
        joining = null;
        client.setScreen(null);
    }

    /** The progress object that lets the player go (the network handler's), or the screen's when that one is gone. */
    private static ClientChunkLoadProgress progress(ClientPlayNetworkHandler handler, LevelLoadingScreen screen) {
        ClientChunkLoadProgress progress = KxHost.field(handler, ClientChunkLoadProgress.class);
        return progress != null ? progress : KxHost.field(screen, ClientChunkLoadProgress.class);
    }

    private static void log(MinecraftClient client, ClientPlayNetworkHandler handler, LevelLoadingScreen screen, String what) {
        BlockPos pos = client.player.getBlockPos();
        String drawn;
        try {
            drawn = String.valueOf(client.worldRenderer.isRenderingReady(pos));
        } catch (RuntimeException e) { drawn = "unknown"; }
        LoggerFactory.getLogger("krovex-client").warn(
                "{} (step {}, player let go {}, paused {}, overlay {}, focused {}, at {}, chunk loaded {}, chunk drawn {})",
                what, step(progress(handler, screen)), handler.isLoaded(), client.isPaused(),
                client.getOverlay() == null ? "none" : client.getOverlay().getClass().getName(), client.isWindowFocused(),
                pos.toShortString(), client.world.getChunkManager().isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4), drawn);
    }

    /** Vanilla's current step, found by type (the step classes are not public). */
    private static String step(ClientChunkLoadProgress progress) {
        if (progress == null) return "no progress object";
        for (var f : ClientChunkLoadProgress.class.getDeclaredFields()) {
            if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
            try {
                f.setAccessible(true);
                Object v = f.get(progress);
                String name = v == null ? "" : v.getClass().getName();
                if (!name.startsWith(ClientChunkLoadProgress.class.getName() + "$")) continue;
                if (name.endsWith("class_11657")) return "Start";
                if (name.endsWith("class_11656")) return "LoadChunks";
                if (name.endsWith("class_11654")) return "Wait";
                return name;
            } catch (ReflectiveOperationException | RuntimeException ignored) { }
        }
        return "not started";
    }
}
