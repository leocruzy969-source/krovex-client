package com.krovex.client.features;

import net.minecraft.client.MinecraftClient;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.system.JNI;
import org.lwjgl.system.Library;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.Platform;
import org.lwjgl.system.SharedLibrary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Keeps the mouse visible in menus. The user's mouse kept vanishing in fullscreen menus (and sometimes came back).
 * While a screen is open and the mouse is over the focused game window:
 * <ul>
 *   <li>a locked Minecraft mouse is unlocked and a hidden / disabled GLFW cursor mode is set back to normal;</li>
 *   <li>Windows itself is asked (GetCursorInfo) whether the cursor is showing. If it is not (an overlay such as Medal,
 *   Xbox Game Bar or Discord left the cursor's show counter below zero, or set an empty cursor), the counter is raised
 *   with ShowCursor and the arrow cursor is set again.</li>
 * </ul>
 * Every time it has to step in, what it found goes to latest.log ("Krovex cursor guard"), plus one line describing the
 * window each time fullscreen is entered. Never touches the cursor in game play (no screen open), where Minecraft hides
 * it on purpose.
 */
public final class CursorGuard {
    private CursorGuard() {}

    private static final Logger LOG = LoggerFactory.getLogger("Krovex cursor guard");
    private static int logged;
    private static boolean wasFullscreen;
    private static long lastFixNs;

    // user32 through LWJGL's dynamic calls (Windows only; resolved once, 0 = unavailable)
    private static boolean triedUser32;
    private static long showCursorFn, getCursorInfoFn, getCursorPosFn, setCursorPosFn, foregroundFn, windowRectFn;
    private static int fixesThisEpisode;

    // per-frame recorder: every change of the cursor's state while a menu is open goes to config/krovex-client/cursor-log.txt
    private static boolean registered;
    private static String lastState;
    private static long hiddenSinceNs;
    private static int recorded;
    private static java.io.Writer recorder;
    private static final long START_NS = System.nanoTime();

    public static void tick(MinecraftClient mc) {
        if (mc.getWindow() == null) return;
        if (!registered) {
            registered = true;
            net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AFTER_INIT.register((client, screen, w, h) ->
                    net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.afterRender(screen).register((sc, ctx, mx, my, delta) -> frame(client)));
        }
        long window = mc.getWindow().getHandle();
        boolean fullscreen = mc.getWindow().isFullscreen();
        if (fullscreen != wasFullscreen) {
            wasFullscreen = fullscreen;
            if (fullscreen) describeWindow(mc, window);
        }
        if (mc.currentScreen == null) return;
        String what = null;
        if (mc.mouse.isCursorLocked()) {
            mc.mouse.unlockCursor();
            what = "the mouse was locked";
        }
        int mode = GLFW.glfwGetInputMode(window, GLFW.GLFW_CURSOR);
        if (mode != GLFW.GLFW_CURSOR_NORMAL) {
            GLFW.glfwSetInputMode(window, GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_NORMAL);
            what = join(what, "the cursor mode was " + Integer.toHexString(mode));
        }
        String win = windowsCursor(window);
        if (win != null) what = join(what, win);
        if (what != null && logged < 30) {
            logged++;
            LOG.warn("Showed the mouse again on {} (fullscreen {}, borderless {}): {}", mc.currentScreen.getClass().getName(),
                    fullscreen, Borderless.active, what);
        }
    }

    private static String join(String a, String b) { return a == null ? b : a + ", " + b; }

    /** Asks Windows whether the cursor shows; fixes it when it does not. Returns what it did, or null. */
    private static String windowsCursor(long window) {
        if (Platform.get() != Platform.WINDOWS || !user32()) return null;
        if (GLFW.glfwGetWindowAttrib(window, GLFW.GLFW_FOCUSED) == 0 || !ownsPointer(window)) return null;
        long now = System.nanoTime();
        if (now - lastFixNs < 250_000_000L) return null;               // at most 4 checks a second
        int flags;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            long info = stack.ncalloc(8, 1, 24);                          // CURSORINFO: cbSize, flags, hCursor, ptScreenPos
            MemoryUtil.memPutInt(info, 24);
            if (JNI.invokePI(info, getCursorInfoFn) == 0) return null;
            flags = MemoryUtil.memGetInt(info + 4);
        }
        if ((flags & 1) != 0 || (flags & 2) != 0) return null;          // CURSOR_SHOWING, or suppressed by touch / pen input
        lastFixNs = now;
        return "Windows had the cursor hidden (" + reveal(window) + ")";
    }

    /**
     * Makes Windows draw the pointer again: raises the show counter, sets the arrow, and moves the pointer 1 px and
     * back. That last step also ends Windows' "hide pointer while typing", which only lifts when the mouse moves.
     */
    private static String reveal(long window) {
        int counter = JNI.invokeI(1, showCursorFn);
        for (int i = 0; counter < 0 && i < 16; i++) counter = JNI.invokeI(1, showCursorFn);
        if (counter > 0) counter = JNI.invokeI(0, showCursorFn);       // only lift it to 0 (visible), never stack it above
        GLFW.glfwSetCursor(window, 0L);                                  // the normal arrow; Minecraft sets its shapes again on hover
        boolean nudged = false;
        if (getCursorPosFn != 0 && setCursorPosFn != 0) {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                long pt = stack.ncalloc(4, 2, 4);
                if (JNI.invokePI(pt, getCursorPosFn) != 0) {
                    int x = MemoryUtil.memGetInt(pt), y = MemoryUtil.memGetInt(pt + 4);
                    JNI.invokeI(x + 1, y, setCursorPosFn);
                    JNI.invokeI(x, y, setCursorPosFn);
                    nudged = true;
                }
            }
        }
        return "show counter now " + counter + (nudged ? ", pointer nudged" : "");
    }

    /**
     * Every frame while a menu is open: records when the pointer stops / starts showing (with what Windows and GLFW say),
     * and if Windows keeps it hidden for more than 120 ms over the focused game window, shows it again.
     */
    private static void frame(MinecraftClient mc) {
        if (Platform.get() != Platform.WINDOWS || !user32() || mc.getWindow() == null) return;
        long window = mc.getWindow().getHandle();
        int flags; long handle;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            long info = stack.ncalloc(8, 1, 24);
            MemoryUtil.memPutInt(info, 24);
            if (JNI.invokePI(info, getCursorInfoFn) == 0) return;
            flags = MemoryUtil.memGetInt(info + 4);
            handle = MemoryUtil.memGetLong(info + 8);
        }
        boolean focused = GLFW.glfwGetWindowAttrib(window, GLFW.GLFW_FOCUSED) != 0;
        boolean hovered = GLFW.glfwGetWindowAttrib(window, GLFW.GLFW_HOVERED) != 0;
        int mode = GLFW.glfwGetInputMode(window, GLFW.GLFW_CURSOR);
        boolean showing = (flags & 1) != 0;
        boolean owns = ownsPointer(window);
        String state = "showing " + showing + ", game in front with pointer over it " + owns + (((flags & 2) != 0) ? " (touch)" : "") + ", cursor 0x" + Long.toHexString(handle)
                + ", glfw mode " + Integer.toHexString(mode) + ", focused " + focused + ", hovered " + hovered
                + ", fullscreen " + mc.getWindow().isFullscreen() + ", screen " + (mc.currentScreen == null ? "-" : mc.currentScreen.getClass().getSimpleName());
        long now = System.nanoTime();
        if (!state.equals(lastState)) {
            lastState = state;
            record(state);
        }
        if (showing || (flags & 2) != 0 || !focused || !owns) { hiddenSinceNs = 0; fixesThisEpisode = 0; return; }
        if (hiddenSinceNs == 0) { hiddenSinceNs = now; return; }
        if (now - hiddenSinceNs < 120_000_000L || now - lastFixNs < 250_000_000L || fixesThisEpisode >= 3) return;
        fixesThisEpisode++;
        lastFixNs = now;
        String did = reveal(window);
        record("  -> showed it again (" + did + ")");
        if (logged < 30) {
            logged++;
            LOG.warn("Showed the mouse again on {}: Windows kept it hidden ({})", mc.currentScreen == null ? "-" : mc.currentScreen.getClass().getName(), did);
        }
    }

    /** True only when the game window is the foreground window AND the pointer is over it (Windows' view, not GLFW's). */
    private static boolean ownsPointer(long window) {
        if (foregroundFn == 0 || windowRectFn == 0 || getCursorPosFn == 0) return false;
        long hwnd = org.lwjgl.glfw.GLFWNativeWin32.glfwGetWin32Window(window);
        if (hwnd == 0 || JNI.invokeP(foregroundFn) != hwnd) return false;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            long rect = stack.ncalloc(4, 4, 4), pt = stack.ncalloc(4, 2, 4);
            if (JNI.invokePPI(hwnd, rect, windowRectFn) == 0 || JNI.invokePI(pt, getCursorPosFn) == 0) return false;
            int x = MemoryUtil.memGetInt(pt), y = MemoryUtil.memGetInt(pt + 4);
            return x >= MemoryUtil.memGetInt(rect) && y >= MemoryUtil.memGetInt(rect + 4)
                    && x < MemoryUtil.memGetInt(rect + 8) && y < MemoryUtil.memGetInt(rect + 12);
        }
    }

    private static void record(String line) {
        if (recorded >= 3000) return;
        try {
            if (recorder == null) {
                java.nio.file.Path file = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("krovex-client").resolve("cursor-log.txt");
                java.nio.file.Files.createDirectories(file.getParent());
                recorder = java.nio.file.Files.newBufferedWriter(file, java.nio.charset.StandardCharsets.UTF_8);   // a new file every game start
                recorder.write("Krovex cursor log, started " + java.time.LocalDateTime.now() + System.lineSeparator());
            }
            recorded++;
            recorder.write(String.format("%9.3f s  %s%n", (System.nanoTime() - START_NS) / 1e9, line));
            recorder.flush();
        } catch (java.io.IOException e) {
            recorded = 3000;
        }
    }

    private static boolean user32() {
        if (!triedUser32) {
            triedUser32 = true;
            try {
                SharedLibrary lib = Library.loadNative(CursorGuard.class, "org.lwjgl", "user32");
                showCursorFn = lib.getFunctionAddress("ShowCursor");
                getCursorInfoFn = lib.getFunctionAddress("GetCursorInfo");
                getCursorPosFn = lib.getFunctionAddress("GetCursorPos");
                setCursorPosFn = lib.getFunctionAddress("SetCursorPos");
                foregroundFn = lib.getFunctionAddress("GetForegroundWindow");
                windowRectFn = lib.getFunctionAddress("GetWindowRect");
            } catch (Throwable t) {
                LOG.warn("Could not reach user32 for the cursor check: {}", t.toString());
            }
        }
        return showCursorFn != 0 && getCursorInfoFn != 0;
    }

    private static void describeWindow(MinecraftClient mc, long window) {
        try {
            int[] x = new int[1], y = new int[1], w = new int[1], h = new int[1];
            GLFW.glfwGetWindowPos(window, x, y);
            GLFW.glfwGetWindowSize(window, w, h);
            LOG.info("Fullscreen: borderless module {}, borderless active {}, exclusive monitor {}, decorated {}, window {},{} {}x{}",
                    Borderless.enabled(), Borderless.active, GLFW.glfwGetWindowMonitor(window) != 0,
                    GLFW.glfwGetWindowAttrib(window, GLFW.GLFW_DECORATED) != 0, x[0], y[0], w[0], h[0]);
        } catch (RuntimeException ignored) { }
    }
}
