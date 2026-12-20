package com.krovex.launcher.ui;

import java.awt.Color;
import java.awt.Rectangle;
import java.awt.Window;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Array;
import java.util.Optional;

/**
 * The Windows side of the launcher's themed title bar, without any extra library.
 *
 * The window keeps its normal Windows frame (so Windows still does moving, Aero Snap, edge resizing, the maximize /
 * minimize animations and the window shadow, see "Native window frame instead of the custom one"), but the white
 * caption strip is taken off: the window's message handler is chained, and on WM_NCCALCSIZE the client area is
 * stretched back up over the caption. The launcher then paints its own themed bar there, and WM_NCHITTEST tells
 * Windows which parts of that bar are "caption" (drag, double-click, snap, system menu) and where the top resize edge
 * is. Everything else (the buttons, the account pill) stays a normal Swing click. Same technique as Windows Terminal,
 * VS Code and FlatLaf.
 *
 * Native calls go through the Foreign Function API. On the launcher's Java 21 that API is still marked preview, so it
 * is reached by reflection: nothing here is compiled against it, and when it is missing or anything fails,
 * {@link #supported()} is false and the launcher keeps the plain Windows title bar (with DWM dark mode / caption
 * colour where Windows has them). Every call from Windows into Java is wrapped so an error can never escape into the
 * native message loop. -Dkrovex.systemTitleBar=true turns all of it off.
 */
final class NativeFrame {
    private NativeFrame() {}

    private static final int GWLP_WNDPROC = -4;
    private static final int WM_NCCALCSIZE = 0x0083, WM_NCHITTEST = 0x0084;
    private static final long HTCLIENT = 1, HTCAPTION = 2, HTTOP = 12, HTTOPLEFT = 13, HTTOPRIGHT = 14;
    private static final int SM_CYSIZEFRAME = 33, SM_CXPADDEDBORDER = 92;
    private static final int SWP_FRAMECHANGED = 0x20, SWP_NOMOVE = 0x2, SWP_NOSIZE = 0x1, SWP_NOZORDER = 0x4, SWP_NOACTIVATE = 0x10;
    private static final int DWMWA_DARK_OLD = 19, DWMWA_DARK = 20, DWMWA_BORDER_COLOR = 34, DWMWA_CAPTION_COLOR = 35, DWMWA_TEXT_COLOR = 36;

    private static volatile boolean loaded, ok;
    private static int build;
    private static Object global;                  // Arena.global()
    private static MethodHandle getInt, setInt, setByte;
    private static MethodHandle findWindowEx, windowThreadPid, setWindowLongPtr, callWindowProc, getWindowRect, isZoomed,
            setWindowPos, dpiForWindow, metricsForDpi, dwmSetAttribute, currentPid;
    private static long rectEdt, intEdt, rectWnd, frameClass, dialogClass;   // scratch memory: one set for the event thread, one for the window thread
    private static long procAddress;

    // one hooked window (the launcher's main window)
    private static volatile long hwnd, previous;
    /** Caption area and the holes in it (buttons, pill), in window units relative to the window's top-left: x, y, w, h, ... */
    private static volatile int[] caption = new int[0];

    /** Windows 10 1607 or later with the Foreign Function API available. */
    static boolean supported() {
        load();
        return ok;
    }

    /** Windows build number (19045 = Windows 10 22H2, 22000+ = Windows 11); 0 when unknown. */
    static int build() {
        load();
        return build;
    }

    // what the taskbar identity needs on top (linked on first use, so a problem there never costs the title bar)
    private interface Library { Object open(String name) throws Throwable; }
    private interface AtAddress { MethodHandle handle(long address, Object result, Object... args) throws Throwable; }
    private static Linked linker;
    private static Library libraries;
    private static AtAddress atAddress;
    private static java.util.function.LongUnaryOperator memory;
    private static MethodHandle getLong, setLong;
    private static Object cLong, cInt;

    private interface Linked { MethodHandle handle(Object library, String name, Object result, Object... args) throws Throwable; }

    private static synchronized void load() {
        if (loaded) return;
        loaded = true;
        if (!System.getProperty("os.name", "").startsWith("Windows") || Boolean.getBoolean("krovex.systemTitleBar")) return;
        try {
            Class<?> linkerC = Class.forName("java.lang.foreign.Linker"), arenaC = Class.forName("java.lang.foreign.Arena"),
                    lookupC = Class.forName("java.lang.foreign.SymbolLookup"), segmentC = Class.forName("java.lang.foreign.MemorySegment"),
                    layoutC = Class.forName("java.lang.foreign.MemoryLayout"), valueC = Class.forName("java.lang.foreign.ValueLayout"),
                    allocatorC = Class.forName("java.lang.foreign.SegmentAllocator"),
                    descriptorC = Class.forName("java.lang.foreign.FunctionDescriptor"), optionC = Class.forName("java.lang.foreign.Linker$Option");
            Object linker = linkerC.getMethod("nativeLinker").invoke(null);
            global = arenaC.getMethod("global").invoke(null);
            Object jLong = valueC.getField("JAVA_LONG").get(null), jInt = valueC.getField("JAVA_INT").get(null),
                    jByte = valueC.getField("JAVA_BYTE").get(null);
            Object everything = segmentC.getMethod("reinterpret", long.class).invoke(segmentC.getField("NULL").get(null), Long.MAX_VALUE);
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            Class<?> ofInt = Class.forName("java.lang.foreign.ValueLayout$OfInt"), ofByte = Class.forName("java.lang.foreign.ValueLayout$OfByte");
            getInt = MethodHandles.insertArguments(lookup.findVirtual(segmentC, "get", MethodType.methodType(int.class, ofInt, long.class)), 0, everything, jInt);
            setInt = MethodHandles.insertArguments(lookup.findVirtual(segmentC, "set", MethodType.methodType(void.class, ofInt, long.class, int.class)), 0, everything, jInt);
            setByte = MethodHandles.insertArguments(lookup.findVirtual(segmentC, "set", MethodType.methodType(void.class, ofByte, long.class, byte.class)), 0, everything, jByte);
            var allocate = allocatorC.getMethod("allocate", long.class, long.class);
            var address = segmentC.getMethod("address");
            java.util.function.LongUnaryOperator alloc = size -> {
                try { return (long) address.invoke(allocate.invoke(global, size, 8L)); }
                catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
            };
            rectEdt = alloc.applyAsLong(16);
            intEdt = alloc.applyAsLong(8);
            rectWnd = alloc.applyAsLong(16);
            for (String name : new String[] {"SunAwtFrame", "SunAwtDialog"}) {
                long at = alloc.applyAsLong((name.length() + 1) * 2L);
                for (int i = 0; i <= name.length(); i++) {
                    char c = i < name.length() ? name.charAt(i) : 0;
                    setByte.invokeExact(at + i * 2L, (byte) c);
                    setByte.invokeExact(at + i * 2L + 1, (byte) (c >> 8));
                }
                if (name.endsWith("Frame")) frameClass = at; else dialogClass = at;
            }

            var libraryLookup = lookupC.getMethod("libraryLookup", String.class, arenaC);
            var find = lookupC.getMethod("find", String.class);
            Object user32 = libraryLookup.invoke(null, "user32", global), dwm = libraryLookup.invoke(null, "dwmapi", global),
                    kernel32 = libraryLookup.invoke(null, "kernel32", global), ntdll = libraryLookup.invoke(null, "ntdll", global);
            var of = descriptorC.getMethod("of", layoutC, layoutC.arrayType());
            var downcall = linkerC.getMethod("downcallHandle", segmentC, descriptorC, optionC.arrayType());
            Object noOptions = Array.newInstance(optionC, 0);
            Linked link = (library, symbolName, result, args) -> {
                Object layouts = Array.newInstance(layoutC, args.length);
                for (int i = 0; i < args.length; i++) Array.set(layouts, i, args[i]);
                Object symbol = ((Optional<?>) find.invoke(library, symbolName)).orElseThrow(() -> new IllegalStateException(symbolName));
                return (MethodHandle) downcall.invoke(linker, symbol, of.invoke(null, result, layouts), noOptions);
            };
            NativeFrame.linker = link;
            libraries = name -> libraryLookup.invoke(null, name, global);
            var ofAddress = segmentC.getMethod("ofAddress", long.class);
            atAddress = (at, result, args) -> {
                Object layouts = Array.newInstance(layoutC, args.length);
                for (int i = 0; i < args.length; i++) Array.set(layouts, i, args[i]);
                return (MethodHandle) downcall.invoke(linker, ofAddress.invoke(null, at), of.invoke(null, result, layouts), noOptions);
            };
            memory = alloc;
            cLong = jLong;
            cInt = jInt;
            Class<?> ofLong = Class.forName("java.lang.foreign.ValueLayout$OfLong");
            getLong = MethodHandles.insertArguments(lookup.findVirtual(segmentC, "get", MethodType.methodType(long.class, ofLong, long.class)), 0, everything, jLong);
            setLong = MethodHandles.insertArguments(lookup.findVirtual(segmentC, "set", MethodType.methodType(void.class, ofLong, long.class, long.class)), 0, everything, jLong);
            findWindowEx = link.handle(user32, "FindWindowExW", jLong, jLong, jLong, jLong, jLong);
            windowThreadPid = link.handle(user32, "GetWindowThreadProcessId", jInt, jLong, jLong);
            setWindowLongPtr = link.handle(user32, "SetWindowLongPtrW", jLong, jLong, jInt, jLong);
            callWindowProc = link.handle(user32, "CallWindowProcW", jLong, jLong, jLong, jInt, jLong, jLong);
            getWindowRect = link.handle(user32, "GetWindowRect", jInt, jLong, jLong);
            isZoomed = link.handle(user32, "IsZoomed", jInt, jLong);
            setWindowPos = link.handle(user32, "SetWindowPos", jInt, jLong, jLong, jInt, jInt, jInt, jInt, jInt);
            dpiForWindow = link.handle(user32, "GetDpiForWindow", jInt, jLong);
            metricsForDpi = link.handle(user32, "GetSystemMetricsForDpi", jInt, jInt, jInt);
            dwmSetAttribute = link.handle(dwm, "DwmSetWindowAttribute", jInt, jLong, jInt, jLong, jInt);
            currentPid = link.handle(kernel32, "GetCurrentProcessId", jInt);
            MethodHandle version = link.handle(ntdll, "RtlGetVersion", jInt, jLong);
            long info = alloc.applyAsLong(284);
            setInt.invokeExact(info, 284);
            if ((int) version.invokeExact(info) == 0) build = (int) getInt.invokeExact(info + 12);

            // the window message handler Windows will call: (hwnd, msg, wParam, lParam) -> result
            MethodHandle target = MethodHandles.lookup().findStatic(NativeFrame.class, "windowProc",
                    MethodType.methodType(long.class, long.class, int.class, long.class, long.class));
            Object layouts = Array.newInstance(layoutC, 4);
            Array.set(layouts, 0, jLong);
            Array.set(layouts, 1, jInt);
            Array.set(layouts, 2, jLong);
            Array.set(layouts, 3, jLong);
            Object stub = linkerC.getMethod("upcallStub", MethodHandle.class, descriptorC, arenaC, optionC.arrayType())
                    .invoke(linker, target, of.invoke(null, jLong, layouts), global, noOptions);
            procAddress = (long) address.invoke(stub);
            ok = build >= 14393;                       // GetDpiForWindow / GetSystemMetricsForDpi: Windows 10 1607
        } catch (Throwable error) {
            ok = false;
            System.err.println("Krovex: themed title bar unavailable, using the Windows one (" + error + ")");
        }
    }

    // ------------------------------------------------------------------ hooking the window

    /** The native handle of {@code window} (a top-level frame or dialog of this process), or 0. Needs a displayable window. */
    private static long handleOf(Window window) throws Throwable {
        int pid = (int) currentPid.invokeExact();
        Rectangle b = window.getBounds();
        long cls = window instanceof java.awt.Dialog ? dialogClass : frameClass;
        long found = 0, after = 0;
        for (int guard = 0; guard < 512; guard++) {
            after = (long) findWindowEx.invokeExact(0L, after, cls, 0L);
            if (after == 0) break;
            setInt.invokeExact(intEdt, 0);
            int thread = (int) windowThreadPid.invokeExact(after, intEdt);
            if ((int) getInt.invokeExact(intEdt) != pid) continue;
            if (found == 0) found = after;
            // several frames in this process: the one whose width matches
            if ((int) getWindowRect.invokeExact(after, rectEdt) != 0) {
                int w = (int) getInt.invokeExact(rectEdt + 8) - (int) getInt.invokeExact(rectEdt);
                if (Math.abs(w - b.width * scale(after)) < 3) return after;
            }
        }
        return found;
    }

    private static double scale(long window) throws Throwable {
        int dpi = (int) dpiForWindow.invokeExact(window);
        return dpi <= 0 ? 1.0 : dpi / 96.0;
    }

    /**
     * Takes the Windows caption off {@code window} (already displayable: right after addNotify, before it shows).
     * Returns false when it could not; the window is then untouched.
     */
    static boolean themeCaption(Window window) {
        if (!supported() || hwnd != 0) return false;
        try {
            long handle = handleOf(window);
            if (handle == 0) return false;
            hwnd = handle;
            previous = (long) setWindowLongPtr.invokeExact(handle, GWLP_WNDPROC, procAddress);
            if (previous == 0) { hwnd = 0; return false; }
            int done = (int) setWindowPos.invokeExact(handle, 0L, 0, 0, 0, 0,
                    SWP_FRAMECHANGED | SWP_NOMOVE | SWP_NOSIZE | SWP_NOZORDER | SWP_NOACTIVATE);
            return true;
        } catch (Throwable error) {
            System.err.println("Krovex: could not theme the title bar: " + error);
            return false;
        }
    }

    /** True once {@link #themeCaption} took the caption off. */
    static boolean captionThemed() { return hwnd != 0 && previous != 0; }

    /** The caption area and its holes (window units, from the window's top-left corner). Event thread. */
    static void setCaption(Rectangle bar, java.util.List<Rectangle> holes) {
        int[] next = new int[4 + holes.size() * 4];
        next[0] = bar.x; next[1] = bar.y; next[2] = bar.width; next[3] = bar.height;
        for (int i = 0; i < holes.size(); i++) {
            Rectangle h = holes.get(i);
            next[4 + i * 4] = h.x; next[5 + i * 4] = h.y; next[6 + i * 4] = h.width; next[7 + i * 4] = h.height;
        }
        caption = next;
    }

    // ------------------------------------------------------------------ DWM colours (frame line, the Windows caption)

    /**
     * Dark mode for the window frame, and on Windows 11 the frame line (and, for a window that still has the Windows
     * caption, the caption and its text) in the theme's colours. Event thread; does nothing where Windows has no such
     * setting.
     */
    static void colours(Window window, Color caption, Color text, Color border, boolean dark) {
        if (!supported() || window == null || !window.isDisplayable()
                || !(window instanceof java.awt.Frame || window instanceof java.awt.Dialog)) return;
        try {
            long handle = captionThemed() && window instanceof java.awt.Frame ? hwnd : handleOf(window);
            if (window instanceof java.awt.Frame f && f.isUndecorated() || window instanceof java.awt.Dialog d && d.isUndecorated()) return;
            if (handle == 0) return;
            if (build >= 17763) attribute(handle, build >= 18985 ? DWMWA_DARK : DWMWA_DARK_OLD, dark ? 1 : 0);
            if (build >= 22000) {
                attribute(handle, DWMWA_CAPTION_COLOR, colorref(caption));
                attribute(handle, DWMWA_TEXT_COLOR, colorref(text));
                attribute(handle, DWMWA_BORDER_COLOR, colorref(border));
            } else if (build >= 17763 && handle != hwnd) {
                // Windows 10 repaints a caption in dark mode only when its frame changes
                int done = (int) setWindowPos.invokeExact(handle, 0L, 0, 0, 0, 0,
                        SWP_FRAMECHANGED | SWP_NOMOVE | SWP_NOSIZE | SWP_NOZORDER | SWP_NOACTIVATE);
            }
        } catch (Throwable error) {
            // colours are a nicety: never fail because of them
        }
    }

    private static void attribute(long handle, int attribute, int value) throws Throwable {
        setInt.invokeExact(intEdt, value);
        int result = (int) dwmSetAttribute.invokeExact(handle, attribute, intEdt, 4);
    }

    private static int colorref(Color c) { return c.getBlue() << 16 | c.getGreen() << 8 | c.getRed(); }

    // ------------------------------------------------------------------ taskbar identity

    /**
     * Gives the window its own taskbar identity (AppUserModel properties): Windows then shows the window's icon instead of
     * the exe's, and a pin made from it gets {@code icon}, {@code command} and {@code name}. Event thread.
     */
    static boolean identity(Window window, String id, String icon, String command, String name) {
        if (!supported()) return false;
        try {
            long handle = handleOf(window);
            if (handle == 0) return false;
            MethodHandle storeFor = linker.handle(libraries.open("shell32"), "SHGetPropertyStoreForWindow", cInt, cLong, cLong, cLong);
            long iid = guid(0x886d8eeb, 0x8cf2, 0x4446, 0x8d02cdba1dbdcf99L), out = memory.applyAsLong(8);
            setLong.invokeExact(out, 0L);
            if ((int) storeFor.invokeExact(handle, iid, out) != 0) return false;
            long store = (long) getLong.invokeExact(out), table = (long) getLong.invokeExact(store);      // IPropertyStore
            MethodHandle set = atAddress.handle((long) getLong.invokeExact(table + 6 * 8), cInt, cLong, cLong, cLong),
                    commit = atAddress.handle((long) getLong.invokeExact(table + 7 * 8), cInt, cLong),
                    release = atAddress.handle((long) getLong.invokeExact(table + 2 * 8), cInt, cLong);
            long key = memory.applyAsLong(24), value = memory.applyAsLong(24);
            long format = guid(0x9F4C2855, 0x9F79, 0x4B39, 0xA8D0E1D42DE1D5F3L);
            setLong.invokeExact(key, (long) getLong.invokeExact(format));
            setLong.invokeExact(key + 8, (long) getLong.invokeExact(format + 8));
            boolean fine = true;
            int[] fields = {5, 3, 2, 4};                          // ID, RelaunchIconResource, RelaunchCommand, RelaunchDisplayNameResource
            String[] texts = {id, icon, command, name};
            for (int i = 0; i < fields.length; i++) {
                setInt.invokeExact(key + 16, fields[i]);
                setLong.invokeExact(value, 31L);                  // PROPVARIANT: VT_LPWSTR
                setLong.invokeExact(value + 8, wide(texts[i]));
                setLong.invokeExact(value + 16, 0L);
                fine &= (int) set.invokeExact(store, key, value) == 0;
            }
            fine &= (int) commit.invokeExact(store) == 0;
            int left = (int) release.invokeExact(store);
            return fine;
        } catch (Throwable error) {
            System.err.println("Krovex: no own taskbar identity: " + error);
            return false;
        }
    }

    /**
     * Tells Windows that these files (an icon, shortcuts, taskbar pins) look different now, so they are drawn again. The
     * files are not touched. Both halves are needed: Windows first has to drop the pictures it remembers (a moment later
     * they are gone), then each pin has to be named or the taskbar keeps its old one. Waits 2 s: not for the event thread.
     */
    static void iconsChanged(java.util.List<java.nio.file.Path> files) {
        if (!supported()) return;
        try {
            MethodHandle notify = linker.handle(libraries.open("shell32"), "SHChangeNotify", cInt, cInt, cInt, cLong, cLong);
            int dropped = (int) notify.invokeExact(0x8000, 0x1003, -1L, -1L);           // SHCNE_UPDATEIMAGE, all pictures
            dropped = (int) notify.invokeExact(0x08000000, 0x1000, 0L, 0L);             // SHCNE_ASSOCCHANGED, SHCNF_FLUSH
            Thread.sleep(2000);
            for (var file : files) {
                int done = (int) notify.invokeExact(0x2000, 0x1005, wide(file.toString()), 0L);      // SHCNE_UPDATEITEM, SHCNF_PATHW | SHCNF_FLUSH
            }
        } catch (Throwable ignored) { }                                      // they refresh at the next sign-in
    }

    private static long guid(int a, int b, int c, long d) throws Throwable {
        long at = memory.applyAsLong(16);
        setInt.invokeExact(at, a);
        setInt.invokeExact(at + 4, c << 16 | b);
        setLong.invokeExact(at + 8, Long.reverseBytes(d));
        return at;
    }

    private static long wide(String text) throws Throwable {
        long at = memory.applyAsLong((text.length() + 1) * 2L);
        for (int i = 0; i <= text.length(); i++) {
            char c = i < text.length() ? text.charAt(i) : 0;
            setByte.invokeExact(at + i * 2L, (byte) c);
            setByte.invokeExact(at + i * 2L + 1, (byte) (c >> 8));
        }
        return at;
    }

    // ------------------------------------------------------------------ the window message handler (window thread)

    /** Called by Windows on the AWT window thread. Must never throw, never wait for the event thread. */
    private static long windowProc(long window, int message, long wParam, long lParam) {
        try {
            if (window == hwnd) {
                if (message == WM_NCCALCSIZE && wParam != 0) return calcSize(window, message, wParam, lParam);
                if (message == WM_NCHITTEST) {
                    long result = (long) callWindowProc.invokeExact(previous, window, message, wParam, lParam);
                    return result == HTCLIENT ? hitTest(window, lParam) : result;
                }
            }
            return (long) callWindowProc.invokeExact(previous, window, message, wParam, lParam);
        } catch (Throwable error) {
            try {
                return (long) callWindowProc.invokeExact(previous, window, message, wParam, lParam);
            } catch (Throwable ignored) {
                return 0;
            }
        }
    }

    /** Lets Windows work out the frame, then gives the caption strip back to the client area. */
    private static long calcSize(long window, int message, long wParam, long lParam) throws Throwable {
        int top = (int) getInt.invokeExact(lParam + 4);           // NCCALCSIZE_PARAMS.rgrc[0].top before the frame is taken off
        long result = (long) callWindowProc.invokeExact(previous, window, message, wParam, lParam);
        if (result != 0) return result;
        // a maximized window hangs its resize edge over the screen edge: keep the bar on the screen
        setInt.invokeExact(lParam + 4, (int) isZoomed.invokeExact(window) != 0 ? top + resizeEdge(window) : top);
        return result;
    }

    /** Height of the (partly invisible) resize edge at the window's DPI. */
    private static int resizeEdge(long window) throws Throwable {
        int dpi = (int) dpiForWindow.invokeExact(window);
        if (dpi <= 0) dpi = 96;
        return (int) metricsForDpi.invokeExact(SM_CYSIZEFRAME, dpi) + (int) metricsForDpi.invokeExact(SM_CXPADDEDBORDER, dpi);
    }

    private static long hitTest(long window, long lParam) throws Throwable {
        int x = (short) (lParam & 0xFFFF), y = (short) (lParam >> 16 & 0xFFFF);
        if ((int) getWindowRect.invokeExact(window, rectWnd) == 0) return HTCLIENT;
        int left = (int) getInt.invokeExact(rectWnd), top = (int) getInt.invokeExact(rectWnd + 4),
                right = (int) getInt.invokeExact(rectWnd + 8);
        boolean maximized = (int) isZoomed.invokeExact(window) != 0;
        if (!maximized) {
            // the top resize edge (Windows' own is inside the caption it no longer draws)
            int edge = Math.max(4, resizeEdge(window) - 2);
            if (y < top + edge) return x < left + edge * 3 ? HTTOPLEFT : x >= right - edge * 3 ? HTTOPRIGHT : HTTOP;
        }
        double s = scale(window);
        int wx = (int) Math.floor((x - left) / s), wy = (int) Math.floor((y - top) / s);
        int[] c = caption;
        if (c.length < 4 || !inside(c, 0, wx, wy)) return HTCLIENT;
        for (int i = 4; i + 3 < c.length; i += 4) if (inside(c, i, wx, wy)) return HTCLIENT;
        return HTCAPTION;
    }

    private static boolean inside(int[] r, int i, int x, int y) {
        return x >= r[i] && y >= r[i + 1] && x < r[i] + r[i + 2] && y < r[i + 1] + r[i + 3];
    }
}
