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
    private static long showCursorFn, getCursorInfoFn;

    public static void tick(MinecraftClient mc) {
        if (mc.getWindow() == null) return;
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
        if (GLFW.glfwGetWindowAttrib(window, GLFW.GLFW_FOCUSED) == 0 || GLFW.glfwGetWindowAttrib(window, GLFW.GLFW_HOVERED) == 0) return null;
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
        int counter = JNI.invokeI(1, showCursorFn);
        for (int i = 0; counter < 0 && i < 16; i++) counter = JNI.invokeI(1, showCursorFn);
        GLFW.glfwSetCursor(window, 0L);                                  // the normal arrow; Minecraft sets its shapes again on hover
        return "Windows had the cursor hidden (show counter now " + counter + ")";
    }

    private static boolean user32() {
        if (!triedUser32) {
            triedUser32 = true;
            try {
                SharedLibrary lib = Library.loadNative(CursorGuard.class, "org.lwjgl", "user32");
                showCursorFn = lib.getFunctionAddress("ShowCursor");
                getCursorInfoFn = lib.getFunctionAddress("GetCursorInfo");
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
