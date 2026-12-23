package com.krovex.client.gui.kx;

import com.krovex.client.gui.KrovexFontRegistry;
import com.krovex.client.gui.kx.KxPaint.Gradient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The immediate-mode toolkit every purple glass screen is drawn with. Layout is written in DESIGN units (the px of the
 * .dc.html design files); {@link #u} converts to screen pixels, so the same code is crisp at any window size and GUI
 * scale, and "Menu size" (80-130%) scales everything. One frame = {@link #begin} ... widgets ... {@link #end}.
 *
 * Input: the screen forwards mouse/keyboard events here; widgets claim a press when it lands on them and fire on
 * release over the same widget (so a drag that leaves the window still releases cleanly). Overlays (dialogs, search
 * results, dropdowns) register occluding rectangles so widgets underneath ignore clicks inside them.
 */
public final class Kx {
    private Kx() {}

    // ------------------------------------------------------------------ frame state

    public static DrawContext c;
    /** Screen pixels per design unit, and the design-space size of the window. */
    public static float u = 1f, W = 1280f, H = 720f;
    private static float guiScale = 2f;
    public static float mx = -1, my = -1;            // mouse in design units
    private static long frameNanos, lastFrame;
    public static float dt;                         // seconds since the last frame (clamped)

    private static final Map<String, float[]> FADES = new HashMap<>();
    private static String hot, active, focus, lastHot;
    private static boolean pressPending, releasePending;
    private static float pressX, pressY, releaseX, releaseY;
    private static int pressButton;
    private static float wheel;
    private static final List<int[]> KEYS = new ArrayList<>();       // {keyCode, modifiers}
    private static final StringBuilder TYPED = new StringBuilder();
    private static final List<float[]> OCCLUDERS = new ArrayList<>(), NEXT_OCCLUDERS = new ArrayList<>();
    private static boolean modalLayer;               // true while drawing the topmost modal (only it gets input)
    private static boolean modalOpen;
    private static final List<Runnable> OVERLAYS = new ArrayList<>();
    private static String tooltip;
    private static float tipX, tipY;
    private static boolean tipBeside;
    public static boolean rightClick;                // the press being handled is a right click

    /** Start a frame: {@code layoutHeight} is the design height the window maps to (720 for the 1280x720 designs). */
    private static String lastThemeState;

    /**
     * Saved drawing state of the frames below the current one. Frames can NEST: e.g. Singleplayer with no worlds opens
     * Create World, which renders a loading screen right away (setScreenAndRender) while our title screen is still
     * inside ui(). Every begin* saves the state it replaces and every end* restores it, so the outer frame keeps
     * drawing on (and finally pops) its own DrawContext.
     */
    private static final java.util.ArrayDeque<Object[]> FRAMES = new java.util.ArrayDeque<>();

    private static void saveFrame() {
        if (FRAMES.size() > 64) FRAMES.clear();                    // never grows without bound if an end was skipped
        FRAMES.push(new Object[] {c, new float[] {u, W, H, guiScale, alpha}});
    }

    private static void restoreFrame() {
        Object[] f = FRAMES.poll();
        // the outermost frame keeps its own values afterwards: clicks arrive between frames and hit-test with the
        // units of the screen drawn last (restoring the stale pre-frame values broke every corner switch in-game)
        if (f == null || FRAMES.isEmpty()) return;
        c = (DrawContext) f[0];
        float[] v = (float[]) f[1];
        u = v[0]; W = v[1]; H = v[2]; guiScale = v[3]; alpha = v[4];
    }

    public static void begin(DrawContext ctx, int mouseX, int mouseY, float layoutHeight) {
        saveFrame();
        c = ctx;
        var mc = MinecraftClient.getInstance();
        guiScale = (float) mc.getWindow().getScaleFactor();
        int fw = mc.getWindow().getFramebufferWidth(), fh = mc.getWindow().getFramebufferHeight();
        float scale = KxPrefs.get().menuScale / 100f;
        u = Math.max(.35f, fh / layoutHeight * scale);
        W = fw / u;
        H = fh / u;
        mx = mouseX * guiScale / u;
        my = mouseY * guiScale / u;
        // events arrive between frames: convert them with THIS frame's scale (the window may have just been resized)
        if (pressPending) { pressX = (float) (pressGX * guiScale / u); pressY = (float) (pressGY * guiScale / u); }
        if (releasePending) { releaseX = (float) (releaseGX * guiScale / u); releaseY = (float) (releaseGY * guiScale / u); }
        long now = System.nanoTime();
        dt = lastFrame == 0 ? 0f : Math.min(.1f, (now - lastFrame) / 1e9f);
        lastFrame = now;
        frameNanos = now;
        // theme switched (not the RGB wave, which steps on its own): rebuild every cached shape so no picture of the old
        // theme can survive anywhere (a screen must never show a mix of two themes)
        KxPrefs tp = KxPrefs.get();
        String themeNow = tp.theme + "/" + tp.hue + "/" + tp.base + "/" + tp.accentSat + "/" + tp.accentBright + "/" + tp.highContrast + "/" + tp.reduceBlur + "/" + KxTheme.bubbly();
        if (!themeNow.equals(lastThemeState)) {
            if (lastThemeState != null) KxPaint.clearAll();
            lastThemeState = themeNow;
        }
        lastHot = hot;
        hot = null;
        tooltip = null;
        OCCLUDERS.clear();
        OCCLUDERS.addAll(NEXT_OCCLUDERS);
        NEXT_OCCLUDERS.clear();
        OVERLAYS.clear();
        modalLayer = false;
        modalOpen = false;
        KxPaint.nextFrame();
        Perf.begin();
        c.getMatrices().pushMatrix();
        c.getMatrices().scale(1f / guiScale, 1f / guiScale);        // everything below is in SCREEN pixels
    }

    /** Ends the frame: overlays, tooltip, toast; consumes the input that nobody claimed. */
    public static void end() {
        for (Runnable r : new ArrayList<>(OVERLAYS)) r.run();
        drawToast();
        if (tooltip != null) drawTooltip();
        c.getMatrices().popMatrix();
        restoreFrame();
        if (releasePending) { active = null; releasePending = false; }
        pressPending = false;
        wheel = 0;
        KEYS.clear();
        TYPED.setLength(0);
        rightClick = false;
        Perf.end();
    }


    /**
     * Draw with the toolkit outside any Krovex screen (HUD, other screens' afterRender): sets the drawing context and
     * units for {@code layoutHeight} but leaves all input / focus / occluder state alone. Widgets that take input
     * ({@link #clicked}, {@link #pill}, {@link #fade}) must not be used between this and {@link #endOverlay}.
     */
    public static void beginOverlay(DrawContext ctx, float layoutHeight) {
        saveFrame();
        c = ctx;
        var mc = MinecraftClient.getInstance();
        guiScale = (float) mc.getWindow().getScaleFactor();
        int fw = mc.getWindow().getFramebufferWidth(), fh = mc.getWindow().getFramebufferHeight();
        u = Math.max(.35f, fh / layoutHeight * KxPrefs.get().menuScale / 100f);
        W = fw / u;
        H = fh / u;
        alpha = 1f;
        c.getMatrices().pushMatrix();
        c.getMatrices().scale(1f / guiScale, 1f / guiScale);
    }

    /**
     * Like {@link #beginOverlay}, but with an exact unit: {@code unit} screen pixels per design pixel (the HUD maps its
     * design px to half a GUI px times the module scale). The current matrix may already be translated (module position).
     */
    public static void beginHud(DrawContext ctx, float unit) {
        saveFrame();
        c = ctx;
        var mc = MinecraftClient.getInstance();
        guiScale = (float) mc.getWindow().getScaleFactor();
        u = Math.max(.05f, unit);
        W = mc.getWindow().getFramebufferWidth() / u;
        H = mc.getWindow().getFramebufferHeight() / u;
        alpha = 1f;
        c.getMatrices().pushMatrix();
        c.getMatrices().scale(1f / guiScale, 1f / guiScale);
    }

    /** Screen pixels per GUI pixel of this frame. */
    public static float guiScaleNow() { return guiScale; }

    public static void endOverlay() {
        c.getMatrices().popMatrix();
        restoreFrame();
    }

    public static long now() { return frameNanos; }
    public static float time() { return (frameNanos % 3_600_000_000_000L) / 1e9f; }

    /** Draws {@code r} after everything else this frame (dropdowns, results lists). */
    public static void overlay(Runnable r) { OVERLAYS.add(r); }

    /** Marks a rectangle that covers what is below it, so clicks inside never reach widgets underneath (next frame on). */
    public static void occlude(float x, float y, float w, float h) { NEXT_OCCLUDERS.add(new float[] {x, y, w, h}); }

    /** Everything drawn until {@link #endModal} is a modal: while one is open, nothing else gets input. */
    public static void beginModal() { modalLayer = true; modalOpen = true; }
    public static void endModal() { modalLayer = false; }
    /** Call at the start of a frame when a modal will be drawn this frame. */
    public static void modalComing() { modalOpen = true; }

    // ------------------------------------------------------------------ input from the screen

    private static double pressGX, pressGY, releaseGX, releaseGY;

    public static void mousePressed(double x, double y, int button) {
        pressPending = true;
        pressGX = x;
        pressGY = y;
        pressX = (float) (x * guiScale / u);
        pressY = (float) (y * guiScale / u);
        pressButton = button;
        rightClick = button == 1;
        if (focus != null) focusCandidate = true;
    }
    private static boolean focusCandidate;

    public static void mouseReleased(double x, double y, int button) {
        releasePending = true;
        releaseGX = x;
        releaseGY = y;
        releaseX = (float) (x * guiScale / u);
        releaseY = (float) (y * guiScale / u);
    }

    public static void scrolled(double amount) { wheel += (float) amount; }
    public static void key(int keyCode, int modifiers) { KEYS.add(new int[] {keyCode, modifiers}); }
    public static void typed(String s) { TYPED.append(s); }
    public static boolean hasFocus() { return focus != null; }
    public static boolean focused(String id) { return id.equals(focus); }
    public static void clearFocus() { focus = null; }
    /** Puts the typing focus on the field with this id (it takes the keys from its next frame on). */
    public static void setFocus(String id) { focus = id; }
    /** True when this frame holds a press that no widget claimed so far (screens use it for "click outside"). */
    public static boolean pressedOutside() { return pressPending && active == null; }
    public static boolean pressPending() { return pressPending; }
    public static float pressX() { return pressX; }
    public static float pressY() { return pressY; }

    /** Pops the next key press of this frame matching {@code keyCode}, if any. */
    public static boolean consumeKey(int keyCode) {
        for (int i = 0; i < KEYS.size(); i++) if (KEYS.get(i)[0] == keyCode) { KEYS.remove(i); return true; }
        return false;
    }

    public static List<int[]> keys() { return KEYS; }

    private static boolean ignoreOcclusion;

    /** {@link #clicked} for a widget that is itself drawn in an overlay (it ignores occluders, not modals). */
    public static boolean clickedTop(String id, float x, float y, float w, float h) {
        ignoreOcclusion = true;
        try { return clicked(id, x, y, w, h); } finally { ignoreOcclusion = false; }
    }

    private static boolean blocked(float x, float y) {
        if (modalOpen && !modalLayer) return true;
        if (ignoreOcclusion) return false;
        for (float[] r : OCCLUDERS) if (x >= r[0] && y >= r[1] && x < r[0] + r[2] && y < r[1] + r[3]) return true;
        return false;
    }

    static boolean inside(float x, float y, float w, float h, float px, float py) {
        return px >= x && py >= y && px < x + w && py < y + h;
    }

    /** Hover test that honours modals and occluders; also tracks the hot widget. */
    public static boolean hover(String id, float x, float y, float w, float h) {
        if (clipStack.size() > 0) {
            float[] cl = clipStack.get(clipStack.size() - 1);
            if (!inside(cl[0], cl[1], cl[2], cl[3], mx, my)) return false;
        }
        boolean in = inside(x, y, w, h, mx, my) && !blocked(mx, my);
        if (in) hot = id;
        return in;
    }

    /**
     * The button behaviour: returns true when a press that started on this rectangle is released on it.
     * Left button only unless {@code anyButton}.
     */
    public static boolean clicked(String id, float x, float y, float w, float h) {
        boolean over = hover(id, x, y, w, h);
        if (pressPending && pressButton == 0 && active == null && inside(x, y, w, h, pressX, pressY) && !blocked(pressX, pressY) && clipOk(pressX, pressY)) {
            active = id;
            pressPending = false;
            pressedId = id;
            pressedButton = pressButton;
        }
        if (releasePending && id.equals(active)) {
            active = null;
            releasePending = false;
            boolean hit = inside(x, y, w, h, releaseX, releaseY);
            if (hit) lastClickButton = pressedButton;
            return hit;
        }
        return false;
    }
    /** A right click (pressed) on this rectangle: the design's onContextMenu. Consumes the press. */
    public static boolean rightClickOn(String id, float x, float y, float w, float h) {
        if (pressPending && pressButton == 1 && inside(x, y, w, h, pressX, pressY) && !blocked(pressX, pressY) && clipOk(pressX, pressY)) {
            pressPending = false;
            return true;
        }
        return false;
    }

    private static String pressedId;
    private static int pressedButton, lastClickButton;
    /** The mouse button (0 left, 1 right) of the click {@link #clicked} just reported. */
    public static int clickButton() { return lastClickButton; }

    private static boolean clipOk(float x, float y) {
        if (clipStack.isEmpty()) return true;
        float[] cl = clipStack.get(clipStack.size() - 1);
        return inside(cl[0], cl[1], cl[2], cl[3], x, y);
    }

    /** True while the press that started on {@code id} is still held (drags). */
    public static boolean dragging(String id) { return id.equals(active); }
    public static boolean isActive(String id) { return id.equals(active); }

    /** Did the press that started on {@code id} end this frame, wherever the pointer is now? Takes the release, so it is no click. */
    public static boolean released(String id) {
        if (!releasePending || !id.equals(active)) return false;
        active = null;
        releasePending = false;
        return true;
    }
    /** Where the button was let go (this frame's release). */
    public static float releaseX() { return releaseX; }
    public static float releaseY() { return releaseY; }

    /** Forgets the press that is held: letting go later does nothing (a drag was put back, or its screen closed). */
    public static void forgetPress() {
        active = null;
        pressPending = false;
    }

    /** Is the left button down now, asked from the window? For a release that never arrives (a loading screen took it). */
    public static boolean leftDown() {
        return GLFW.glfwGetMouseButton(MinecraftClient.getInstance().getWindow().getHandle(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
    }

    /** Wheel movement over this rectangle this frame (consumed). */
    public static float wheel(String id, float x, float y, float w, float h) {
        if (wheel == 0 || !inside(x, y, w, h, mx, my) || blocked(mx, my)) return 0;
        float v = wheel;
        wheel = 0;
        return v;
    }

    // ------------------------------------------------------------------ animation helpers

    /** A 0..1 value easing toward on/off (hover fades): about .15 s each way. */
    public static float fade(String id, boolean on, float seconds) {
        float[] f = FADES.computeIfAbsent(id, k -> new float[] {on ? 1 : 0});
        if (reduced()) { f[0] = on ? 1 : 0; return f[0]; }
        float step = dt / Math.max(.01f, seconds);
        f[0] = on ? Math.min(1, f[0] + step) : Math.max(0, f[0] - step);
        return f[0];
    }

    /** A value easing toward {@code target} (knob positions, sliders). */
    public static float approach(String id, float target, float seconds) {
        float[] f = FADES.computeIfAbsent(id, k -> new float[] {target});
        if (reduced() || seconds <= 0) { f[0] = target; return target; }
        float k = 1 - (float) Math.exp(-dt / (seconds / 3));
        f[0] += (target - f[0]) * k;
        if (Math.abs(target - f[0]) < .001f) f[0] = target;
        return f[0];
    }

    public static void forget(String prefix) { FADES.keySet().removeIf(k -> k.startsWith(prefix)); }

    public static boolean reduced() { return KxPrefs.get().reduceAnimations; }

    /** cubic-bezier(.2,.8,.2,1) -- the design's ease for every entrance. */
    public static float ease(float t) {
        t = Math.clamp(t, 0f, 1f);
        // solve x(s) = t for the bezier with P1(.2,.8) P2(.2,1)
        double s = t;
        for (int i = 0; i < 6; i++) {
            double x = 3 * (1 - s) * (1 - s) * s * .2 + 3 * (1 - s) * s * s * .2 + s * s * s - t;
            double dx = 3 * (1 - s) * (1 - s) * .2 + 6 * (1 - s) * s * (.2 - .2) + 3 * s * s * (1 - .2);
            if (Math.abs(dx) < 1e-6) break;
            s = Math.clamp(s - x / dx, 0, 1);
        }
        return (float) (3 * (1 - s) * (1 - s) * s * .8 + 3 * (1 - s) * s * s * 1 + s * s * s);
    }

    public static float easeOut(float t) { t = Math.clamp(t, 0f, 1f); return 1 - (1 - t) * (1 - t) * (1 - t); }
    public static float easeIn(float t) { t = Math.clamp(t, 0f, 1f); return t * t * t; }
    public static float easeInOut(float t) { t = Math.clamp(t, 0f, 1f); return t < .5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }

    private static final List<Float> ALPHA = new ArrayList<>();
    private static float alpha = 1f;

    /** Multiplies every colour drawn until {@link #popAlpha} by {@code a}. */
    public static void pushAlpha(float a) { ALPHA.add(alpha); alpha *= Math.clamp(a, 0f, 1f); }
    public static void popAlpha() { alpha = ALPHA.isEmpty() ? 1f : ALPHA.remove(ALPHA.size() - 1); }
    public static float alpha() { return alpha; }

    /**
     * The design's entrance ("kin": from opacity 0, 12px lower, scale .97; "pop": scale .94) for an element whose
     * animation started {@code sinceSeconds} ago (after its delay). Blur-in cannot be done per element in Minecraft's
     * GUI renderer, so it is approximated by the fade (logged in DECISIONS.md). Must be closed with {@link #endEnter}.
     */
    public static void enter(float sinceSeconds, float duration, float rise, float fromScale, float cx, float cy) {
        float t = reduced() ? 1f : ease(sinceSeconds / duration);
        pushAlpha(t);
        var m = c.getMatrices();
        m.pushMatrix();
        float s = fromScale + (1 - fromScale) * t;
        m.translate(px(cx), px(cy + rise * (1 - t)));
        m.scale(s, s);
        m.translate(-px(cx), -px(cy));
    }

    public static void endEnter() { c.getMatrices().popMatrix(); popAlpha(); }

    // ------------------------------------------------------------------ units

    public static float px(float designUnits) { return designUnits * u; }

    /** Applies the global alpha to a colour. */
    public static int a(int argb) {
        if (alpha >= .999f) return argb;
        return Math.round((argb >>> 24) * alpha) << 24 | argb & 0xFFFFFF;
    }

    // ------------------------------------------------------------------ theme colours

    private static final float[][] HUE_MATS = new float[120][];
    private static volatile float[] rotateCache = {1, 0, 0, 0, 1, 0, 0, 0, 1, Float.NaN};

    // ---- Menu theme: a BASE + an ACCENT -------------------------------------------------------
    // A menu look is two choices (Theme page). The BASE colours the surfaces: panels, cards, glass tint and text
    // contrast. The ACCENT colours what is highlighted: switches, active tabs, buttons and glows. Every screen is
    // still drawn in the purple base design and recoloured by col(): the accent is the design's purples hue-rotated
    // (CSS hue-rotate, so inlined purple literals in untouched classes still recolour), then desaturated / brightened;
    // the base decides what the dark colours (strongest channel below 0xB4) and the pale text become.
    //
    // KxPrefs.theme is a PRESET name (a fixed base + accent, the table below) or Custom (the player's own mix:
    // KxPrefs.base, hue, accentSat, accentBright). The 13 menu themes of 0.1.251 are presets with exactly the colours
    // they had (Purple Glass = Glass + Violet, Ocean = Glass + hue 291, Midnight = OLED Black + hue 318, Nightfall =
    // Nightfall + Violet, Monochrome = Graphite + Silver ...), so saved names load and look the same. A saved name
    // must never be renamed. Hues are multiples of 3 because hue() rounds to 3 degrees.

    /** How a base treats the dark colours: accent-tinted glass, the website's navy, true black, or a fixed tone. */
    public static final int GLASS = 0, NIGHT = 1, OLED = 2, GREY = 3, TINT = 4;
    private static final String[] BASE_IDS = {"glass", "nightfall", "oled", "graphite", "slate", "navy", "warm", "forest", "wine"};
    private static final String[] BASE_NAMES = {"Glass", "Nightfall", "OLED Black", "Graphite", "Slate", "Midnight Blue", "Warm", "Forest", "Wine"};
    private static final String[] BASE_DESCRIPTIONS = {
        "Glass tinted by your accent", "Deep navy, like the website", "True black glass", "Neutral greys",
        "Cool blue-grey", "Deep rich blue", "Dark coffee brown", "Deep woodland green", "Dark burgundy"
    };
    private static final int[] BASE_KIND = {GLASS, NIGHT, OLED, GREY, TINT, TINT, TINT, TINT, TINT};
    /** Tone (RGB) a GREY / TINT base gives its surfaces, and how much of the design's brightness they keep. */
    private static final int[] BASE_TONE = {0, 0, 0, 0x808080, 0x64748B, 0x1E3A8A, 0x8A6A50, 0x3E7A52, 0x8C2E4A};
    private static final float[] BASE_KEEP = {1, 1, 1, 1, 1.2f, 1.15f, 1.1f, 1.1f, 1f};

    // Accent palette (Theme page): hue rotation of the purple design and saturation in percent. Resulting accents
    // (#7C3AED -> ...): Indigo #4B48F2, Blue #0C5DE0, Ocean #0072B0, Mint #008074, Emerald #00863B, Gold #8F5300,
    // Sunset #BF4100, Crimson #ED2C2E, Rose #EA2487, Magenta #BD2ACB, Silver = greyscale.
    private static final String[] ACCENT_NAMES = {"Violet", "Indigo", "Blue", "Ocean", "Mint", "Emerald", "Gold", "Sunset", "Crimson", "Rose", "Magenta", "Silver"};
    private static final int[] ACCENT_HUES = {0, 342, 318, 291, 267, 246, 144, 123, 90, 57, 27, 0};
    private static final int[] ACCENT_SATS = {100, 100, 100, 100, 100, 100, 100, 100, 100, 100, 100, 0};

    /** Preview backdrops of the Theme page cards (ThemePreviews): a day, sunset or night picture of the game. */
    public static final int SCENE_DAY = 0, SCENE_SUNSET = 1, SCENE_NIGHT = 2;

    /** A resolved menu look: base row, accent hue rotation (degrees), saturation and brightness (percent). */
    public record Look(int base, int hue, int sat, int bright) {
        public int kind() { return BASE_KIND[base]; }
        /** A short key of the look (cache keys). */
        public String key() { return base + ":" + hue + ":" + sat + ":" + bright; }
        /** Same base and the same accent. */
        public boolean same(Look o) { return o != null && base == o.base && Math.floorMod(hue - o.hue, 360) == 0 && sat == o.sat && bright == o.bright; }
    }

    private record Preset(String name, Look look, String description, int scene) {}

    private static Preset preset(String name, int base, int hue, int sat, String description, int scene) {
        return new Preset(name, new Look(base, hue, sat, 100), description, scene);
    }

    // The single source of truth for every menu theme (KxPrefs.theme). Kx.hue/black, DeckTheme, Features.themeAccent,
    // KxPrefs.validTheme and the Theme page all read it. Index order is the card order on the Theme page.
    // Base rows: 0 Glass, 1 Nightfall, 2 OLED Black, 3 Graphite, 4 Slate, 5 Midnight Blue, 6 Warm, 7 Forest, 8 Wine.
    private static final Preset[] PRESETS = {
        preset(KxPrefs.PURPLE, 0, 0, 100, "Classic purple glass", SCENE_DAY),
        preset(KxPrefs.NIGHTFALL, 1, 0, 100, "Deep navy with soft violet", SCENE_NIGHT),
        preset("Aurora", 1, 267, 100, "Navy with northern-light teal", SCENE_NIGHT),
        preset("Twilight", 1, 57, 100, "Navy with a rose glow", SCENE_SUNSET),
        preset(KxPrefs.OCEAN, 0, 291, 100, "Cool cyan glass", SCENE_DAY),
        preset(KxPrefs.EMERALD, 0, 246, 100, "Deep green glass", SCENE_DAY),
        preset(KxPrefs.MINT, 0, 267, 100, "Fresh teal glass", SCENE_DAY),
        preset(KxPrefs.SUNSET, 0, 123, 100, "Warm orange glass", SCENE_SUNSET),
        preset(KxPrefs.GOLD, 0, 144, 100, "Rich amber glass", SCENE_SUNSET),
        preset(KxPrefs.CRIMSON, 0, 90, 100, "Bold red glass", SCENE_SUNSET),
        preset(KxPrefs.ROSE, 0, 57, 100, "Soft pink glass", SCENE_SUNSET),
        preset(KxPrefs.MIDNIGHT, 2, 318, 100, "Black glass with blue accents", SCENE_NIGHT),
        preset(KxPrefs.OBSIDIAN_RED, 2, 96, 100, "Black glass with red accents", SCENE_NIGHT),
        preset(KxPrefs.BLACK, 2, 0, 100, "Black glass with purple accents", SCENE_NIGHT),
        preset("Stealth", 2, 0, 0, "True black and silver", SCENE_NIGHT),
        preset("Neon", 2, 27, 100, "Black with neon magenta", SCENE_NIGHT),
        preset(KxPrefs.MONO, 3, 0, 0, "Greyscale look", SCENE_DAY),
        preset("Carbon", 3, 90, 100, "Graphite with a red edge", SCENE_NIGHT),
        preset("Arctic", 4, 291, 100, "Cool slate with icy blue", SCENE_DAY),
        preset("Storm", 4, 342, 100, "Slate grey with indigo", SCENE_DAY),
        preset("Royal", 5, 144, 100, "Midnight blue and gold", SCENE_NIGHT),
        preset("Deep Sea", 5, 267, 100, "Deep blue with teal", SCENE_DAY),
        preset("Ember", 6, 123, 100, "Dark warmth with orange embers", SCENE_SUNSET),
        preset("Espresso", 6, 144, 100, "Coffee brown and gold", SCENE_SUNSET),
        preset("Evergreen", 7, 246, 100, "Deep forest green", SCENE_DAY),
        preset("Moss", 7, 144, 100, "Forest with golden light", SCENE_SUNSET),
        preset("Sakura", 8, 57, 100, "Dark wine with cherry pink", SCENE_SUNSET),
        // Custom stays last: the player's own base + accent (not a card in the presets grid)
        preset(KxPrefs.CUSTOM, 0, 0, 100, "Your own base and accent", SCENE_DAY)
    };
    private static final java.util.Map<String, Integer> PRESET_INDEX = new java.util.HashMap<>();
    static { for (int i = 0; i < PRESETS.length; i++) PRESET_INDEX.put(PRESETS[i].name(), i); }

    /** Number of menu themes (presets + Custom) in the table. */
    public static int themeCount() { return PRESETS.length; }

    /** Saved name (KxPrefs.theme value) of table row i, in Theme page card order. */
    public static String themeName(int i) { return PRESETS[i].name(); }

    /** Short card description of table row i. */
    public static String themeDescription(int i) { return PRESETS[i].description(); }

    /** The base + accent of table row i (Custom: the default Glass + Violet; use {@link #look()} for the live one). */
    public static Look themeLook(int i) { return PRESETS[i].look(); }

    /** The preview backdrop of table row i (SCENE_DAY / SCENE_SUNSET / SCENE_NIGHT). */
    public static int themeScene(int i) { return PRESETS[i].scene(); }

    /** Row of a saved theme name in the table, or -1 if it is not a known theme. */
    public static int themeIndex(String theme) {
        if (theme == null) return -1;
        Integer i = PRESET_INDEX.get(theme);
        return i == null ? -1 : i;
    }

    /** The preset with exactly this base + accent, or Custom when none has it. */
    public static String presetFor(Look l) {
        for (int i = 0; i < PRESETS.length - 1; i++) if (PRESETS[i].look().same(l)) return PRESETS[i].name();
        return KxPrefs.CUSTOM;
    }

    /** Fixed accent hue of a theme (0 for Purple Glass, Black, Monochrome, Custom and unknown names). */
    public static int themeBaseHue(String theme) {
        int i = themeIndex(theme);
        return i < 0 ? 0 : PRESETS[i].look().hue();
    }

    /** Accent hue a theme applies: the user's hue for Custom, otherwise the theme's fixed hue. */
    public static int themeHue(String theme, int customHue) {
        return KxPrefs.CUSTOM.equals(theme) ? customHue : themeBaseHue(theme);
    }

    /** True for themes on dark non-glass surfaces (Nightfall, the OLED Black and tinted bases). */
    public static boolean themeBlack(String theme) {
        int i = themeIndex(theme);
        return i >= 0 && dark(KxPrefs.CUSTOM.equals(theme) ? look().kind() : PRESETS[i].look().kind());
    }

    private static boolean dark(int kind) { return kind == NIGHT || kind == OLED || kind == TINT; }

    // ---- bases and accents (Theme page rows)

    public static int baseCount() { return BASE_IDS.length; }
    public static String baseId(int i) { return BASE_IDS[i]; }
    public static String baseName(int i) { return BASE_NAMES[i]; }
    public static String baseDescription(int i) { return BASE_DESCRIPTIONS[i]; }

    /** Row of a saved base id, or -1. */
    public static int baseIndex(String id) {
        for (int i = 0; i < BASE_IDS.length; i++) if (BASE_IDS[i].equals(id)) return i;
        return -1;
    }

    public static int accentCount() { return ACCENT_NAMES.length; }
    public static String accentName(int i) { return ACCENT_NAMES[i]; }
    public static int accentHue(int i) { return ACCENT_HUES[i]; }
    public static int accentSat(int i) { return ACCENT_SATS[i]; }

    /** The palette accent a look uses (same hue and saturation, full brightness), or -1 for a custom colour. */
    public static int accentIndex(Look l) {
        for (int i = 0; i < ACCENT_NAMES.length; i++) {
            if (l.bright() != 100) return -1;
            if (ACCENT_SATS[i] == 0 ? l.sat() == 0 : l.sat() == ACCENT_SATS[i] && Math.floorMod(l.hue() - ACCENT_HUES[i], 360) == 0) return i;
        }
        return -1;
    }

    /** The colour that stands for a look's accent (swatches, the HUD): the design's mid violet after the accent. */
    public static int accentSwatch(Look l) {
        return accentMap(0xFF8B5CF6, l.hue(), l.sat(), l.bright());
    }

    /** The surface colour that stands for a base under an accent (base tiles): the design's panel purple after both. */
    public static int baseSwatch(Look l) {
        return colFor(l, 0xFF2A1460);
    }

    /**
     * A picked colour (0xRRGGBB) as an accent {hue, sat, bright}: the hue rotation whose violet lands nearest the picked
     * hue, the picked saturation relative to that violet's, and its brightness relative to the violet's (50..180%).
     */
    public static int[] accentFromRgb(int rgb) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
        float[] t = java.awt.Color.RGBtoHSB(r, g, b, null);
        if (t[1] < .08f || t[2] < .06f) return new int[] {0, 0, 100};
        int best = 0;
        float bestD = 9;
        for (int h = 0; h < 360; h += 3) {
            int a = rotate(ACC, h);
            float ah = java.awt.Color.RGBtoHSB(a >> 16 & 255, a >> 8 & 255, a & 255, null)[0];
            float d = Math.abs(ah - t[0]);
            d = Math.min(d, 1 - d);
            if (d < bestD) { bestD = d; best = h; }
        }
        int a = rotate(ACC, best);
        float[] ah = java.awt.Color.RGBtoHSB(a >> 16 & 255, a >> 8 & 255, a & 255, null);
        int sat = Math.clamp(Math.round(t[1] / Math.max(.05f, ah[1]) * 100), 0, 100);
        double ly = .2126 * r + .7152 * g + .0722 * b;
        int s = accentMap(ACC, best, sat, 100);
        double ay = .2126 * (s >> 16 & 255) + .7152 * (s >> 8 & 255) + .0722 * (s & 255);
        int bright = Math.clamp((int) Math.round(ly / Math.max(1, ay) * 100), 50, 180);
        return new int[] {best, sat, bright};
    }

    // ---- the active look

    private static Object lookPrefs, lookTheme, lookBase;
    private static int lookHue = Integer.MIN_VALUE, lookSat, lookBright;
    private static Look look = PRESETS[0].look();

    /** The base + accent in use now (the preset's, or the player's own mix for Custom). Cheap: cached until prefs change. */
    public static Look look() {
        KxPrefs p = KxPrefs.get();
        if (p != lookPrefs || p.theme != lookTheme || p.base != lookBase || p.hue != lookHue || p.accentSat != lookSat || p.accentBright != lookBright) {
            lookPrefs = p;
            lookTheme = p.theme;
            lookBase = p.base;
            lookHue = p.hue;
            lookSat = p.accentSat;
            lookBright = p.accentBright;
            look = lookOf(p.theme, p.base, p.hue, p.accentSat, p.accentBright);
        }
        return look;
    }

    /** The look a saved theme name stands for; Custom takes the base id, hue, saturation and brightness given. */
    public static Look lookOf(String theme, String base, int hue, int sat, int bright) {
        int i = themeIndex(theme);
        if (i >= 0 && !KxPrefs.CUSTOM.equals(theme)) return PRESETS[i].look();
        return new Look(Math.max(0, baseIndex(base)), Math.floorMod(hue, 360), Math.clamp(sat, 0, 100), Math.clamp(bright, 50, 180));
    }

    /** The accent hue rotation in degrees for this frame (the look's accent, or the RGB wave). */
    public static float hue() {
        float h = look().hue();
        if (KxTheme.rainbow()) h = (float) ((now() / 1e9 % (9.0 / KxTheme.rainbowSpeed())) / (9.0 / KxTheme.rainbowSpeed()) * 360.0);
        return Math.round(h / 3f) * 3f;      // 120 steps per lap so cached shapes are reused
    }

    /** The accent is Silver (greyscale), e.g. Monochrome. */
    public static boolean mono() { return look().sat() == 0; }

    /** Dark non-glass surfaces (Nightfall, OLED Black, Slate, Warm ...): fills go dark, accents keep their colour. */
    public static boolean black() { return dark(look().kind()); }

    /** The base drawn this frame: the RGB wave turns Nightfall's navy into black glass (as before). */
    private static int kindNow(Look l) {
        int k = l.kind();
        return k == NIGHT && KxTheme.rainbow() ? OLED : k;
    }

    /**
     * Black theme colour step: the darker a colour is (strongest channel below ~0xA8), the more it is pulled to a
     * near-black with only a hint of its own hue; accents (strongest channel 0xB4 and up) and whites are untouched.
     */
    public static int blacken(int argb) { return blacken(argb, look().kind() == NIGHT); }

    private static int blacken(int argb, boolean navy) {
        int r = argb >> 16 & 255, g = argb >> 8 & 255, b = argb & 255;
        int mx = Math.max(r, Math.max(g, b));
        if (mx >= 0xB4) return argb;
        float t = mx <= 0x78 ? 1f : (0xB4 - mx) / (float) (0xB4 - 0x78);     // 1 = fully blackened
        float y = .2126f * r + .7152f * g + .0722f * b;
        float k = .42f;                                                     // keep 42% of the brightness
        float nr = (y + (r - y) * .30f) * k, ng = (y + (g - y) * .30f) * k, nb = (y + (b - y) * .30f) * k + 2;
        if (navy) { ng += 2; nb += 10; }                                    // Nightfall: navy instead of neutral black
        int or = Math.clamp(Math.round(r + (nr - r) * t), 0, 255);
        int og = Math.clamp(Math.round(g + (ng - g) * t), 0, 255);
        int ob = Math.clamp(Math.round(b + (nb - b) * t), 0, 255);
        return argb & 0xFF000000 | or << 16 | og << 8 | ob;
    }

    /** {@link #blacken} of {@code mapped}, deciding how dark it goes from the design colour {@code argb} it came from. */
    private static int blackenAs(int argb, int mapped) {
        int mx = Math.max(argb >> 16 & 255, Math.max(argb >> 8 & 255, argb & 255));
        if (mx >= 0xB4) return mapped;
        float t = mx <= 0x78 ? 1f : (0xB4 - mx) / (float) (0xB4 - 0x78);     // 1 = fully blackened
        int r = mapped >> 16 & 255, g = mapped >> 8 & 255, b = mapped & 255;
        float y = .2126f * r + .7152f * g + .0722f * b, k = .42f;
        float nr = (y + (r - y) * .30f) * k, ng = (y + (g - y) * .30f) * k, nb = (y + (b - y) * .30f) * k + 2;
        int or = Math.clamp(Math.round(r + (nr - r) * t), 0, 255);
        int og = Math.clamp(Math.round(g + (ng - g) * t), 0, 255);
        int ob = Math.clamp(Math.round(b + (nb - b) * t), 0, 255);
        return mapped & 0xFF000000 | or << 16 | og << 8 | ob;
    }

    /**
     * Interface colour after the theme (base + accent, or the RGB wave). Pictures of the game world (sky previews,
     * skins, Color Grading preview, textures) never go through here.
     */
    public static int col(int argb) {
        Look l = look();
        return colour(argb, l, hue(), kindNow(l));
    }

    /** {@link #col} for any look (Theme page previews of looks that are not active). Never the RGB wave. */
    public static int colFor(Look l, int argb) {
        return colour(argb, l, Math.round(l.hue() / 3f) * 3f, l.kind());
    }

    private static int colour(int argb, Look l, float h, int kind) {
        if (warningRed(argb)) return argb;                  // red always means "careful": a theme never turns it blue or purple
        return switch (kind) {
            case GLASS -> accentMap(argb, h, l.sat(), l.bright());
            // a Silver accent greys the design's violets below the "accent" line: judge them by their own colour
            case OLED -> l.sat() == 0 ? blackenAs(argb, accentMap(argb, h, 0, 100)) : blacken(accentMap(argb, h, l.sat(), l.bright()), false);
            case NIGHT -> nightfall(argb, false, l, h);
            default -> tinted(argb, l, h);
        };
        // no fade here: cached pictures must not change with the fade (applied as a draw tint instead)
    }

    /** A clear red (hue within about 10 degrees of pure red): Reset / Delete buttons, errors, "Not connected". */
    private static boolean warningRed(int argb) {
        int r = argb >> 16 & 255, g = argb >> 8 & 255, b = argb & 255, mn = Math.min(g, b);
        return r > g && r > b && Math.abs(g - b) * 6 <= r - mn && (r - mn) * 10 >= r * 3;
    }

    /**
     * Only the accent part of the theme (hue rotation, saturation, brightness) for this frame: for violets that a
     * dark base keeps as they are (Nightfall's switches and sliders) and must still follow the accent.
     */
    public static int accentOnly(int argb) {
        Look l = look();
        return accentMap(argb, hue(), l.sat(), l.bright());
    }

    /** The accent transform: hue-rotate by {@code h} (CSS hue-rotate), then saturation and brightness in percent. */
    public static int accentMap(int argb, float h, int sat, int bright) {
        int r = argb >> 16 & 255, g = argb >> 8 & 255, b = argb & 255;
        if (sat <= 0) {                                                      // Silver: plain greyscale (Monochrome)
            int y = (int) Math.round(.2126 * r + .7152 * g + .0722 * b);
            return argb & 0xFF000000 | y << 16 | y << 8 | y;
        }
        if (h != 0) {
            float[] m = hueMatrix(h);
            int nr = Math.clamp(Math.round(m[0] * r + m[1] * g + m[2] * b), 0, 255);
            int ng = Math.clamp(Math.round(m[3] * r + m[4] * g + m[5] * b), 0, 255);
            int nb = Math.clamp(Math.round(m[6] * r + m[7] * g + m[8] * b), 0, 255);
            r = nr; g = ng; b = nb;
        }
        if (sat < 100) {
            double y = .2126 * r + .7152 * g + .0722 * b, s = sat / 100.0;
            r = Math.clamp(Math.round(y + (r - y) * s), 0, 255);
            g = Math.clamp(Math.round(y + (g - y) * s), 0, 255);
            b = Math.clamp(Math.round(y + (b - y) * s), 0, 255);
        }
        if (bright != 100) {
            int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
            if (mx > 0) {
                // only coloured parts change brightness: whites and greys (text, glass) stay as they are
                double f = 1 + (bright / 100.0 - 1) * (mx - mn) / mx;
                r = Math.clamp(Math.round(r * f), 0, 255);
                g = Math.clamp(Math.round(g * f), 0, 255);
                b = Math.clamp(Math.round(b * f), 0, 255);
            }
        }
        return argb & 0xFF000000 | r << 16 | g << 8 | b;
    }

    /** Hue-rotate matrix for a multiple of 3 degrees (cached; any other angle is rounded to one). */
    private static float[] hueMatrix(float deg) {
        int i = Math.floorMod(Math.round(deg / 3f), 120);
        float[] m = HUE_MATS[i];
        if (m == null) HUE_MATS[i] = m = hueRotate(i * 3);
        return m;
    }

    /**
     * Graphite and the tinted bases: dark colours become the base's tone (keeping the design's brightness), pale
     * low-saturation text takes a faint hint of the tone, everything bright and coloured is the accent.
     */
    private static int tinted(int argb, Look l, float h) {
        int r = argb >> 16 & 255, g = argb >> 8 & 255, b = argb & 255;
        int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
        double y = .2126 * r + .7152 * g + .0722 * b;
        float t = mx <= 0x78 ? 1f : mx >= 0xB4 ? 0f : (0xB4 - mx) / (float) (0xB4 - 0x78);    // 1 = all surface
        boolean grey = l.kind() == GREY;
        int tone = BASE_TONE[l.base()];
        if (t == 0f) {
            if ((mx - mn) / (float) mx < .25f && y >= .55 * 255) return argb & 0xFF000000 | toneText(y, tone, grey);
            return accentMap(argb, h, l.sat(), l.bright());
        }
        int s = toneSurface(y * BASE_KEEP[l.base()], tone, grey);
        if (t >= 1f) return argb & 0xFF000000 | s;
        int a = accentMap(argb, h, l.sat(), l.bright());
        int or = Math.round((a >> 16 & 255) + ((s >> 16 & 255) - (a >> 16 & 255)) * t);
        int og = Math.round((a >> 8 & 255) + ((s >> 8 & 255) - (a >> 8 & 255)) * t);
        int ob = Math.round((a & 255) + ((s & 255) - (a & 255)) * t);
        return argb & 0xFF000000 | or << 16 | og << 8 | ob;
    }

    /** A surface of brightness {@code lum} (0..255) in the base's tone (RGB). */
    private static int toneSurface(double lum, int tone, boolean grey) {
        if (grey) { int v = (int) Math.clamp(Math.round(lum), 0, 255); return v << 16 | v << 8 | v; }
        int tr = tone >> 16 & 255, tg = tone >> 8 & 255, tb = tone & 255;
        double lt = .2126 * tr + .7152 * tg + .0722 * tb, f = lum / lt;
        return (int) Math.clamp(Math.round(tr * f), 0, 255) << 16 | (int) Math.clamp(Math.round(tg * f), 0, 255) << 8
                | (int) Math.clamp(Math.round(tb * f), 0, 255);
    }

    /** Pale text of brightness {@code lum} with a faint hint of the base's tone (RGB). */
    private static int toneText(double lum, int tone, boolean grey) {
        if (grey) { int v = (int) Math.clamp(Math.round(lum), 0, 255); return v << 16 | v << 8 | v; }
        int tr = tone >> 16 & 255, tg = tone >> 8 & 255, tb = tone & 255;
        double lt = .2126 * tr + .7152 * tg + .0722 * tb;
        double k = .14 * Math.clamp((255 - lum) / 48, 0, 1);              // pure white text stays white
        return (int) Math.clamp(Math.round(lum * (1 + k * (tr / lt - 1))), 0, 255) << 16
                | (int) Math.clamp(Math.round(lum * (1 + k * (tg / lt - 1))), 0, 255) << 8
                | (int) Math.clamp(Math.round(lum * (1 + k * (tb / lt - 1))), 0, 255);
    }

    /** Nightfall is showing (the RGB wave takes over the colours, so not while it runs). */
    public static boolean night() {
        return look().kind() == NIGHT && !KxTheme.rainbow();
    }

    /**
     * Nightfall (the website's colours): the base design's purples become navy and slate, so no screen keeps the purple
     * look. The accent stays only on light accents (outlines, dots, bars); pale lavender text becomes blue-grey.
     * {@code inFill}: the colour is a stop of a purple fill, where the light stops have to turn slate as well.
     */
    private static int nightfall(int argb, boolean inFill, Look l, float h) {
        if (!purple(argb)) return blacken(argb, true);
        int r = argb >> 16 & 255, g = argb >> 8 & 255, b = argb & 255;
        int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
        float lum = (.2126f * r + .7152f * g + .0722f * b) / 255f;
        boolean violet = java.awt.Color.RGBtoHSB(r, g, b, null)[0] * 360f < 280f;
        if (violet && lum >= .58f) {
            if (inFill) return argb & 0xFF000000 | 0x434968;
            if ((mx - mn) / (float) mx >= .25f) return accentMap(argb, h, l.sat(), l.bright());
            int y = Math.round(lum * 255);
            return argb & 0xFF000000 | Math.max(0, y - 6) << 16 | Math.max(0, y - 2) << 8 | Math.min(255, y + 12);
        }
        float v = mx / 255f;
        int nr = Math.round(0x0A + (0x2E - 0x0A) * v), ng = Math.round(0x0C + (0x32 - 0x0C) * v), nb = Math.round(0x15 + (0x48 - 0x15) * v);
        return argb & 0xFF000000 | nr << 16 | ng << 8 | nb;
    }

    /** True for the design's violets, magentas and pinks. */
    private static boolean purple(int argb) {
        int r = argb >> 16 & 255, g = argb >> 8 & 255, b = argb & 255;
        int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
        if (mx == 0 || (mx - mn) / (float) mx < .12f) return false;
        float h = java.awt.Color.RGBtoHSB(r, g, b, null)[0] * 360f;
        return h >= 235f && h <= 345f;
    }

    /** Gradient stops after the theme. Under Nightfall a purple fill turns slate as a whole (no lavender top edge). */
    private static int[] stopsFor(int[] colors) {
        int[] cs = new int[colors.length];
        boolean fill = false;
        if (night()) {
            for (int c : colors) {
                if ((c >>> 24) >= 0x60 && purple(c)
                        && (.2126f * (c >> 16 & 255) + .7152f * (c >> 8 & 255) + .0722f * (c & 255)) / 255f < .58f) fill = true;
            }
        }
        Look l = look();
        float h = hue();
        for (int i = 0; i < cs.length; i++) cs[i] = fill ? nightfall(colors[i], true, l, h) : col(colors[i]);
        return cs;
    }

    /** The theme colour transform without the global alpha (for colours baked into cached rasters). */
    public static int themed(int argb) {
        float a = alpha;
        alpha = 1f;
        try { return col(argb); } finally { alpha = a; }
    }

    /** A short key describing the current theme transform (cache keys of rasters with baked theme colours). */
    public static String themeKey() {
        Look l = look();
        return kindNow(l) + ":" + l.base() + ":" + l.sat() + ":" + l.bright() + ":" + hue();
    }

    /** Raw colour (no theme), with only the global alpha applied: for pictures of the game. */
    public static int raw(int argb) { return a(argb); }

    /** A colour hue-rotated by {@code deg} (for swatches that show a theme other than the current one). */
    public static int rotate(int argb, float deg) {
        if (deg == 0) return argb;
        // One-entry cache: HUD accents (Features.themeAccent) rotate by the same angle every call.
        // Slot 9 holds the angle so a single reference read is enough to validate the matrix.
        float[] m = rotateCache;
        if (m[9] != deg) {
            m = java.util.Arrays.copyOf(hueRotate(deg), 10);
            m[9] = deg;
            rotateCache = m;
        }
        int r = argb >> 16 & 255, g = argb >> 8 & 255, b = argb & 255;
        int nr = Math.clamp(Math.round(m[0] * r + m[1] * g + m[2] * b), 0, 255);
        int ng = Math.clamp(Math.round(m[3] * r + m[4] * g + m[5] * b), 0, 255);
        int nb = Math.clamp(Math.round(m[6] * r + m[7] * g + m[8] * b), 0, 255);
        return argb & 0xFF000000 | nr << 16 | ng << 8 | nb;
    }

    /** The CSS filter hue-rotate() matrix. */
    static float[] hueRotate(float deg) {
        double a = Math.toRadians(deg), cos = Math.cos(a), sin = Math.sin(a);
        return new float[] {
                (float) (.213 + cos * .787 - sin * .213), (float) (.715 - cos * .715 - sin * .715), (float) (.072 - cos * .072 + sin * .928),
                (float) (.213 - cos * .213 + sin * .143), (float) (.715 + cos * .285 + sin * .140), (float) (.072 - cos * .072 - sin * .283),
                (float) (.213 - cos * .213 - sin * .787), (float) (.715 - cos * .715 + sin * .715), (float) (.072 + cos * .928 + sin * .072)};
    }

    public static Gradient grad(double angle, int... colors) {
        return Gradient.of(angle, stopsFor(colors));
    }

    /** A gradient (e.g. a sky preset's colours) recoloured by the theme, for menu backdrops that follow Monochrome / Custom. */
    public static Gradient themedGrad(Gradient g) {
        return gradStops(g.angle(), g.colors(), g.stops());
    }

    public static Gradient gradStops(double angle, int[] colors, double[] stops) {
        return Gradient.stops(angle, stopsFor(colors), stops);
    }

    public static Gradient solid(int argb) { return Gradient.solid(col(argb)); }

    // ------------------------------------------------------------------ palette (from the design CSS)

    public static final int SUB = 0xFFD6CCF7, SUB2 = 0xFFC9BCF2, SUB3 = 0xFFCFC3F5, DEEP = 0xFF1A0B3D, INK = 0xFF3B0F8F;
    public static final int L1 = 0xFFC4B5FD, L2 = 0xFFA78BFA, ACC = 0xFF7C3AED, ACC2 = 0xFF6D28D9, ACC3 = 0xFF5B21B6, BG = 0xFF12072B;
    public static final int CHIP = 0xB81A0B3D, OFF_TRACK = 0x8C1A0B3D;

    /** "linear-gradient(145deg,#c4b5fd,#7c3aed)": the ON / selected fill. */
    public static Gradient on() { return grad(145, L1, ACC); }
    /** "linear-gradient(145deg,#a78bfa,#7c3aed)": the selected sidebar entry. */
    public static Gradient navOn() { return grad(145, L2, ACC); }

    /** A switch / checkbox that is on: Nightfall keeps these in the (light) accent, like the new menu. */
    public static Gradient switchOn() { return night() ? Gradient.of(180, accentOnly(0xFFA78BFA), accentOnly(0xFF8B5CF6)) : on(); }

    /** The sky-like backdrop of the title and joining screens; Nightfall is the website's near-black navy. */
    public static Gradient backdrop() {
        if (night()) return Gradient.stops(180, new int[] {0xFF07080E, 0xFF0C0E18, 0xFF171A2C}, new double[] {0, .55, 1});
        if (kindNow(look()) == TINT)      // tinted bases: their own dark tone at the top, the accent glowing low down
            return gradStops(180, new int[] {0xFF12072B, 0xFF1A0B3D, 0xFF3B0F8F, 0xFF7C3AED, 0xFFC4B5FD}, new double[] {0, .35, .62, .86, 1});
        return gradStops(180, new int[] {0xFF1A0B3D, 0xFF4C1D95, 0xFF7C3AED, 0xFFE879F9, 0xFFFBCFE8}, new double[] {0, .3, .55, .82, 1});
    }

    // ------------------------------------------------------------------ shapes

    public static void rect(float x, float y, float w, float h, float r, Gradient fill) {
        KxPaint.rrect(c, px(x), px(y), px(w), px(h), px(r), fill, null, 0, 0, 0, 0);
    }

    public static void rect(float x, float y, float w, float h, float r, int color) { rect(x, y, w, h, r, solid(color)); }

    public static void rectRaw(float x, float y, float w, float h, float r, int color) {
        KxPaint.rrect(c, px(x), px(y), px(w), px(h), px(r), Gradient.solid(color), null, 0, 0, 0, 0);
    }

    public static void rectRaw(float x, float y, float w, float h, float r, Gradient rawFill) {
        // the fade is applied as the draw tint (KxPaint.draw), so the cached picture stays the same while fading
        KxPaint.rrect(c, px(x), px(y), px(w), px(h), px(r), rawFill, null, 0, 0, 0, 0);
    }

    public static void box(float x, float y, float w, float h, float r, Gradient fill, float border, int borderColor) {
        if (flat() != null && KxPaint.softEdge(fill, px(border), col(borderColor))) {     // the new menu: a thin line, no inner glow
            rectRaw(x, y, w, h, r, fill);
            KxPaint.rrect(c, px(x), px(y), px(w), px(h), px(r), null, null, Math.max(1, px(1)), flat().line(), 0, 0);
            return;
        }
        KxPaint.rrect(c, px(x), px(y), px(w), px(h), px(r), fill, null, px(border), border > 0 ? col(borderColor) : 0, 0, 0);
    }

    public static void outline(float x, float y, float w, float h, float r, float border, int color) {
        KxPaint.rrect(c, px(x), px(y), px(w), px(h), px(r), null, null, px(border), col(color), 0, 0);
    }

    /**
     * "box-shadow: 0 dy blur color". A coloured glow (the violet around buttons, a selected row, a switch that is on) is
     * drawn fainter and wider than asked, so it reads as soft light and not as a bright ring; dark shadows are drawn as asked.
     */
    public static void shadow(float x, float y, float w, float h, float r, float dy, float blur, int color) {
        if (glowing(color)) {
            color = Math.round((color >>> 24) * GLOW_ALPHA) << 24 | color & 0xFFFFFF;
            blur *= GLOW_SPREAD;
        }
        KxPaint.shadow(c, px(x), px(y + dy), px(w), px(h), px(r), px(blur), col(color));
    }

    /** How much of a coloured glow's strength is kept, and how much wider it is blurred (see {@link #shadow}). */
    public static final float GLOW_ALPHA = .6f, GLOW_SPREAD = 1.35f;

    /** True for a coloured glow, false for a dark shadow (black or the near-black violet 0x0A021E). */
    public static boolean glowing(int argb) {
        return Math.max(argb >> 16 & 255, Math.max(argb >> 8 & 255, argb & 255)) >= 0x60;
    }

    /**
     * The new menu's card and main button colours (raw, already themed), set while it shows one of the classic pages, so
     * the cards on Home, Theme, Profile... look like the cards on Modules. Null = the classic glass.
     */
    public record DeckLook(Gradient card, int line, int inset, Gradient button, int buttonLine, int buttonText) {}

    private static DeckLook deckLook;
    private static boolean hosted;

    /** Called by the new menu around a classic page: {@code look} is null when the strong glass look is on. */
    public static void host(boolean on, DeckLook look) {
        hosted = on;
        deckLook = on ? look : null;
    }

    private static DeckLook flat() { return KxPrefs.get().highContrast ? null : deckLook; }

    /** The .glass class: frosted gradient, hairline border, inset highlights and a soft deep shadow. */
    public static void glass(float x, float y, float w, float h, float r) {
        glass(x, y, w, h, r, null);
    }

    /** .glass with its background replaced by {@code background} (inline style), as many design elements do. */
    public static void glass(float x, float y, float w, float h, float r, Gradient background) {
        KxPrefs p = KxPrefs.get();
        if (KxTheme.bubbly()) r = Math.min(Math.min(w, h) / 2, r * 1.35f);        // Bubbly: rounder, softer panels
        shadow(x, y, w, h, r, 18, 40, 0x730A021E);
        DeckLook flat = flat();
        if (flat != null) {
            rectRaw(x, y, w, h, r, background != null ? background : flat.card());
            // the line is its own shape: on a filled box a light border is drawn as a wide soft glow (KxPaint.softEdge)
            KxPaint.rrect(c, px(x), px(y), px(w), px(h), px(r), null, null, Math.max(1, px(1)), flat.line(), 0, 0);
            return;
        }
        Gradient fill;
        if (p.highContrast) fill = grad(160, 0xF51A0B3D, 0xFA0C0420);
        else if (background != null) fill = background;
        else if (p.reduceBlur) fill = grad(160, 0xF54E2E9C, 0xF728145C);
        else fill = gradStops(160, new int[] {0x29FFFFFF, 0x0DFFFFFF, 0x14A078FF}, new double[] {0, .45, 1});
        if (p.reduceBlur && background != null && !p.highContrast) fill = opaque(fill);
        int border = p.highContrast ? 0xFFFFFFFF : 0x33FFFFFF;
        KxPaint.rrect(c, px(x), px(y), px(w), px(h), px(r), fill, null, Math.max(1, px(1)), col(border), col(0x73FFFFFF), col(0x0FFFFFFF));
    }

    /** With Reduce blur on, glass backgrounds become (nearly) opaque so nothing behind shows through. */
    static Gradient opaque(Gradient g) {
        int[] cs = g.colors().clone();
        for (int i = 0; i < cs.length; i++) cs[i] = Math.max(cs[i] >>> 24, 0xF0) << 24 | cs[i] & 0xFFFFFF;
        return Gradient.stops(g.angle(), cs, g.stops());
    }

    /**
     * The .gloss highlight: the top of a rounded box fades from white .22 to clear. On a pill that is the top 48%; on a
     * big card the same 48% became a wide grey band over the whole upper half (the title cards looked lit from above by
     * a grey lamp), so the highlight reaches at most ~40 design px down and gets fainter as the box gets taller.
     */
    public static void gloss(float x, float y, float w, float h, float r) {
        if (h > 64 && flat() != null) return;                // the new menu's cards have no shine, only its buttons
        float reach = Math.min(.48f, 40f / Math.max(1f, h));
        int a = h <= 64 ? 0x38 : Math.round(0x38 * Math.max(.45f, 64f / h));
        KxPaint.rrect(c, px(x), px(y), px(w), px(h), px(r),
                gradStops(180, new int[] {a << 24 | 0xFFFFFF, 0x00FFFFFF, 0x00FFFFFF}, new double[] {0, reach, 1}), null, 0, 0, 0, 0);
    }

    /** A soft blurred blob (the design's background circles with filter: blur()). */
    public static void blob(float cx, float cy, float diameter, float blur, int color) {
        float d = diameter + blur * 2.4f;
        KxPaint.glow(c, px(cx - d / 2), px(cy - d / 2), px(d), px(d), col(color));
    }

    public static void ring(float x, float y, float size, float stroke, double fraction, int color) {
        KxPaint.ring(c, px(x), px(y), px(size), px(stroke), fraction, col(color));
    }

    public static void icon(String path, float x, float y, float size, int color) {
        KxPaint.icon(c, path, px(x), px(y), px(size), 2f, col(color));
    }

    public static void icon(String path, float x, float y, float size, float stroke, int color) {
        KxPaint.icon(c, path, px(x), px(y), px(size), stroke, col(color));
    }

    // ------------------------------------------------------------------ clipping

    private static final List<float[]> clipStack = new ArrayList<>();

    public static void clip(float x, float y, float w, float h) {
        float[] r = {x, y, w, h};
        if (!clipStack.isEmpty()) {
            float[] p = clipStack.get(clipStack.size() - 1);
            float x0 = Math.max(x, p[0]), y0 = Math.max(y, p[1]);
            float x1 = Math.min(x + w, p[0] + p[2]), y1 = Math.min(y + h, p[1] + p[3]);
            r = new float[] {x0, y0, Math.max(0, x1 - x0), Math.max(0, y1 - y0)};
        }
        clipStack.add(r);
        // DrawContext's scissor is in GUI units, transformed by the current matrix: give it screen px through our matrix
        c.enableScissor((int) Math.floor(px(r[0])), (int) Math.floor(px(r[1])), (int) Math.ceil(px(r[0] + r[2])), (int) Math.ceil(px(r[1] + r[3])));
    }

    public static void unclip() {
        clipStack.remove(clipStack.size() - 1);
        c.disableScissor();
    }

    // ------------------------------------------------------------------ text

    public enum Font { BODY, HEAD }

    private static final Map<String, Integer> WIDTHS = new HashMap<>();

    /** Size used for small text (.sub, chips, pills, cards) when Larger text is on: +2 px like the design's bigtext. */
    public static float sz(float size) {
        return KxPrefs.get().largerText && size <= 14 ? size + 2 : size;
    }

    /**
     * The scale text is laid out at. The bundled fonts are rasterised at 2x their GUI size (oversample 2), so at GUI scale 2
     * one font texel is one screen pixel (sharp). At GUI scale 3 / 4 (e.g. "Auto" on a 1080p screen) picking the cut in GUI
     * pixels blew a small cut up 1.5-2x and the text looked blurry. Text therefore picks its cut and size as if the GUI
     * scale were at most 2, i.e. from real screen pixels, and is drawn at that scale: the same sharp result at any scale.
     */
    private static float fs() { return Math.min(guiScale, 2f); }

    static Text styled(String s, float size, int weight, Font font) {
        float gui = size * u / fs();
        boolean bold = weight >= 700;
        String family = font == Font.HEAD ? "Unbounded" : KrovexFontRegistry.activeFamily();
        return KrovexFontRegistry.sized(Text.literal(s), family, bold, gui);
    }

    /**
     * Text fit: the bundled fonts come in fixed cuts (7 px and up, bold 9 px and up). When the wanted size is smaller
     * than the cut that gets picked (small text at GUI scale 3 / 4, small windows), the text is scaled down to the size
     * the layout was made for instead of drawing larger and running out of its box. Never scales up.
     */
    static float shrink(String s, float size, int weight, Font font) {
        float gui = size * u / fs();
        String family = font == Font.HEAD ? "Unbounded" : KrovexFontRegistry.activeFamily();
        float cut = KrovexFontRegistry.cutPx(family, weight >= 700, gui, s);
        // Minecraft's font has one size: a line that is in it only for a letter this font lacks is drawn larger, or it would
        // be half as high as its neighbours. Whole screen pixels per font pixel, so it stays sharp.
        if (gui > 9f && cut == 9f && !KrovexFontRegistry.isVanilla() && KrovexFontRegistry.lacksLetter(family, s))
            return Math.max(1f, Math.round(gui / 9f * fs()) / fs());
        return cut > gui * 1.12f ? gui / cut : 1f;     // near sizes use the cut as it is: scaling a pixel font a little drops thin letters
    }

    /** Lifts such an enlarged line (its baseline is 7 font px down) to the baseline of the bundled cuts, 8 GUI px down. */
    private static float grown(float k) { return k > 1 ? (8 - 7 * k) * fs() : 0; }

    /** Width of {@code s} in design units. */
    public static float textW(String s, float size, int weight, Font font) {
        long t0 = System.nanoTime();
        var tr = MinecraftClient.getInstance().textRenderer;
        float w = tr.getWidth(styled(s, size, weight, font)) * fs() / u * shrink(s, size, weight, font);
        Perf.text += System.nanoTime() - t0;
        Perf.textCalls++;
        return w;
    }

    public static float textW(String s, float size, int weight) { return textW(s, size, weight, Font.BODY); }

    /** Draws text with its top-left at (x, y) in design units; {@code size} is the CSS font-size. */
    public static void text(String s, float x, float y, float size, int weight, int color, Font font) {
        if (s == null || s.isEmpty()) return;
        long perf0 = System.nanoTime();
        try { textBody(s, x, y, size, weight, color, font, false); } finally { Perf.text += System.nanoTime() - perf0; }
    }

    /**
     * Text whose line box [y, y + size] is placed exactly like CSS, at every window size and GUI scale (see
     * {@link #baselineFix}). For text centred in a small box (chips, pill buttons) where a few pixels show.
     */
    public static void textBox(String s, float x, float y, float size, int weight, int color) {
        if (s == null || s.isEmpty()) return;
        long perf0 = System.nanoTime();
        try { textBody(s, x, y, size, weight, color, Font.BODY, true); } finally { Perf.text += System.nanoTime() - perf0; }
    }

    /** {@link #textBox} centred on {@code cx}. */
    public static void textBoxC(String s, float cx, float y, float size, int weight, int color) {
        textBox(s, cx - textW(s, size, weight) / 2, y, size, weight, color);
    }

    private static void textBody(String s, float x, float y, float size, int weight, int color, Font font, boolean css) {
        var tr = MinecraftClient.getInstance().textRenderer;
        Text t = styled(s, size, weight, font);
        var m = c.getMatrices();
        m.pushMatrix();
        // back to GUI units for the font, at the exact sub-pixel position
        // CSS puts the glyphs of a line centred in its line box; Minecraft draws from the top of the glyph cell, whose
        // ascent fills about .14 em more than the CSS cap top: TEXT_NUDGE moves it so the two line up (tuned on screen).
        float k = shrink(s, size, weight, font);
        // a shrunk cut is also centred in the line box the layout expects
        float cellGui = KrovexFontRegistry.cutPx(font == Font.HEAD ? "Unbounded" : KrovexFontRegistry.activeFamily(), weight >= 700, size * u / fs(), s);
        float shrunk = k < 1 ? cellGui * fs() * (1 - k) * .15f : grown(k);
        float fix = css || hosted ? baselineFix(s, font, size, cellGui, k, shrunk) : 0;
        // pages inside the new menu: a line that would sit lower than its box (small windows) is lifted back into it
        m.translate(px(x), px(y) + px(size) * TEXT_NUDGE + shrunk + (css ? fix : Math.min(0, fix)));
        wholePixel(m, k);
        m.scale(fs() * k, fs() * k);
        c.drawText(tr, t, 0, 0, a(col(color)), false);
        m.popMatrix();
    }

    /** A line that sits on half a pixel loses the top row of its letters (nearest sampling): whole screen pixels when nothing is scaled. */
    private static void wholePixel(org.joml.Matrix3x2f m, float k) {
        if (k == 1 && Math.abs(m.m11 * guiScale - 1) < .001f) m.m21 = Math.round(m.m21 * guiScale) / guiScale;
    }

    /** Where a bundled TTF cut puts its baseline in the CSS model: the caps centred in the line box (cap height ~.74 em). */
    private static final float CSS_BASELINE = .87f;

    /**
     * Screen px that move a line of bundled-font text so its baseline sits where CSS would put it in the line box
     * [y, y + size]. Minecraft draws every TTF cut with its baseline a FIXED 8 GUI px below the text origin (ascent 7 +
     * the fonts' 1 px shift), whatever the cut's size, so small cuts sit low in their boxes and big cuts high, and the
     * error changes with the window size and GUI scale: chip and button labels sat 2-4 px low at 1080p, lower still in
     * small windows, and high at 1440p. Plain {@link #text} keeps the old placement (screens were laid out against it);
     * {@link #textBox}, chips, pills and the HUD use this. Minecraft's own pixel font is left alone.
     */
    private static float baselineFix(String s, Font font, float size, float cellGui, float k, float shrunk) {
        if (k > 1) return px(size) / 2 + (CSS_BASELINE - .5f) * cellGui * fs() * k - 8 * fs();
        if (KrovexFontRegistry.isVanilla() || !KrovexFontRegistry.coverable(font == Font.HEAD ? "Unbounded" : KrovexFontRegistry.activeFamily(), s)) return 0;
        float em = cellGui * fs() * k;                                    // the drawn em, screen px
        float now = shrunk + 8 * fs() * k;                                // where the baseline is now
        float css = px(size) / 2 + (CSS_BASELINE - .5f) * em;             // where CSS puts it
        return css - now;
    }

    /** Vertical correction (in em) between CSS text top and Minecraft's glyph cell top. */
    public static float TEXT_NUDGE = 0f;

    public static void text(String s, float x, float y, float size, int weight, int color) { text(s, x, y, size, weight, color, Font.BODY); }

    public static void textRaw(String s, float x, float y, float size, int weight, int color) { textRaw(s, x, y, size, weight, color, false); }

    /**
     * Text with a raw (un-themed) colour. {@code css}: the line box [y, y + size] is placed exactly like CSS (baseline
     * corrected both ways, see {@link #baselineFix}); the HUD uses this so its text is centred at every GUI scale.
     */
    public static void textRaw(String s, float x, float y, float size, int weight, int color, boolean css) {
        var tr = MinecraftClient.getInstance().textRenderer;
        Text t = styled(s, size, weight, Font.BODY);
        var m = c.getMatrices();
        m.pushMatrix();
        float k = shrink(s, size, weight, Font.BODY);
        float cellGui = KrovexFontRegistry.cutPx(KrovexFontRegistry.activeFamily(), weight >= 700, size * u / fs(), s);
        m.translate(px(x), px(y) + grown(k) + (css ? baselineFix(s, Font.BODY, size, cellGui, k, 0) : 0));
        wholePixel(m, k);
        m.scale(fs() * k, fs() * k);
        c.drawText(tr, t, 0, 0, raw(color), false);
        m.popMatrix();
    }

    public static void head(String s, float x, float y, float size, int weight, int color) { text(s, x, y, size, weight, color, Font.HEAD); }

    public static void textC(String s, float cx, float y, float size, int weight, int color, Font font) {
        text(s, cx - textW(s, size, weight, font) / 2, y, size, weight, color, font);
    }

    public static void textR(String s, float right, float y, float size, int weight, int color) {
        text(s, right - textW(s, size, weight), y, size, weight, color);
    }

    /**
     * Text that must stay inside {@code max} design units: first shrinks down to 80% of {@code size}, then cuts with "…"
     * and shows the full text as a tooltip on hover. {@code centred}: x is the centre. Returns the drawn width.
     */
    public static float textFit(String s, float x, float y, float max, float size, int weight, int color, boolean centred) {
        if (s == null || s.isEmpty()) return 0;
        float sz = size;
        while (textW(s, sz, weight) > max && sz > size * .8f) sz -= .5f;
        String shown = textW(s, sz, weight) > max ? fit(s, max, sz, weight) : s;
        float w = textW(shown, sz, weight), left = centred ? x - w / 2 : x;
        text(shown, left, y + (size - sz) / 2, sz, weight, color);
        if (!shown.equals(s) && hover("fit#" + s + x + y, left, y, w, size * 1.3f)) tip(s, left, y, false);
        return w;
    }

    /** Cuts {@code s} with an ellipsis so it fits {@code max} design units. */
    public static String fit(String s, float max, float size, int weight) {
        if (s == null) return "";
        if (textW(s, size, weight) <= max) return s;
        String e = "…";
        int lo = 0, hi = s.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            if (textW(s.substring(0, mid) + e, size, weight) <= max) lo = mid; else hi = mid - 1;
        }
        return s.substring(0, lo) + e;
    }

    /** Word-wraps {@code s} to lines no wider than {@code max}. */
    public static List<String> wrap(String s, float max, float size, int weight) {
        List<String> out = new ArrayList<>();
        if (s == null || s.isEmpty()) return out;
        for (String para : s.split("\n")) {
            StringBuilder line = new StringBuilder();
            for (String word : para.split(" ")) {
                String trial = line.isEmpty() ? word : line + " " + word;
                if (textW(trial, size, weight) > max && !line.isEmpty()) { out.add(line.toString()); line = new StringBuilder(word); }
                else line = new StringBuilder(trial);
            }
            out.add(line.toString());
        }
        return out;
    }

    /** Draws wrapped text; returns the height used. */
    public static float para(String s, float x, float y, float max, float size, int weight, int color, float lineHeight) {
        List<String> lines = wrap(s, max, size, weight);
        for (int i = 0; i < lines.size(); i++) text(lines.get(i), x, y + i * size * lineHeight, size, weight, color);
        return lines.size() * size * lineHeight;
    }

    // ------------------------------------------------------------------ sound

    /** The design's "blip": a soft click on clicks and toggles, when Click sounds is on. */
    public static void blip() {
        if (!KxPrefs.get().clickSounds) return;
        try {
            MinecraftClient.getInstance().getSoundManager().play(PositionedSoundInstance.ui(SoundEvents.UI_BUTTON_CLICK.value(), 1.6f, .25f));
        } catch (RuntimeException ignored) { }
    }

    // ------------------------------------------------------------------ widgets

    public enum Pill { GLASS, PRIMARY, WHITE, DARK, GHOST, SOFT }

    /** The label of a {@link Pill#WHITE} button whose text the caller draws itself. */
    public static void whiteLabel(String label, float cx, float y, float size) {
        DeckLook flat = flat();
        if (flat == null) textBoxC(label, cx, y, size, 800, INK);
        else textRaw(label, cx - textW(label, size, 700) / 2, y, size, 700, flat.buttonText(), true);
    }

    /** A pill button (.pill: 44 high, radius 22, 14px bold). Returns true when clicked. */
    public static boolean pill(String id, String label, float x, float y, float w, float h, Pill style) {
        return pill(id, label, x, y, w, h, style, h / 2, true);
    }

    public static boolean pill(String id, String label, float x, float y, float w, float h, Pill style, float radius, boolean enabled) {
        boolean over = enabled && hover(id, x, y, w, h);
        float hv = fade(id + "#h", over, .15f);
        boolean down = isActive(id) && over;
        var m = c.getMatrices();
        if (down) { m.pushMatrix(); m.translate(px(x + w / 2), px(y + h / 2)); m.scale(.97f, .97f); m.translate(-px(x + w / 2), -px(y + h / 2)); }
        if (!enabled) pushAlpha(.4f);
        int textColor = 0xFFFFFFFF;
        int weight = 700, mainText = 0;
        switch (style) {
            case GLASS -> glass(x, y, w, h, radius);
            case PRIMARY -> {
                if (night()) { rectRaw(x, y, w, h, radius, Gradient.of(180, 0xFFF4F6FB, 0xFFD8DDEC)); textColor = 0xFF0B0C15; }
                else { box(x, y, w, h, radius, on(), 0, 0); gloss(x, y, w, h, radius); }
            }
            case WHITE -> {
                DeckLook flat = flat();
                if (flat == null) { rect(x, y, w, h, radius, 0xFFFFFFFF); textColor = INK; weight = 800; }
                else {
                    rectRaw(x, y, w, h, radius, flat.button());
                    KxPaint.rrect(c, px(x), px(y), px(w), px(h), px(radius), null, null, Math.max(1, px(1)), flat.buttonLine(), 0, 0);
                    mainText = flat.buttonText();
                }
            }
            case DARK -> { rect(x, y, w, h, radius, DEEP); gloss(x, y, w, h, radius); }
            case GHOST -> box(x, y, w, h, radius, solid(0x24FFFFFF), 1, 0x80FFFFFF);
            case SOFT -> rect(x, y, w, h, radius, 0x1AFFFFFF);
        }
        if (hv > 0) rect(x, y, w, h, radius, (Math.round(hv * 0x2E) << 24) | 0xFFFFFF);    // brightness(1.2) on hover
        float ts = sz(14);
        // the dark ink on Nightfall's light button must not be themed again
        if (mainText != 0) textRaw(label, x + w / 2 - textW(label, ts, weight) / 2, y + (h - ts) / 2, ts, weight, mainText, true);
        else if (textColor == 0xFF0B0C15) textRaw(label, x + w / 2 - textW(label, ts, weight) / 2, y + (h - ts) / 2, ts, weight, textColor, true);
        else textBoxC(label, x + w / 2, y + (h - ts) / 2, ts, weight, textColor);
        if (!enabled) popAlpha();
        if (down) m.popMatrix();
        boolean hit = enabled && clicked(id, x, y, w, h);
        if (hit) blip();
        return hit;
    }

    /** A generic clickable area with a hover highlight drawn by the caller; returns true on click. */
    public static boolean area(String id, float x, float y, float w, float h) {
        boolean hit = clicked(id, x, y, w, h);
        if (hit) blip();
        return hit;
    }

    /**
     * The .tg switch: 56 x 44 hit box, 56 x 30 track (radius 15, 1px white .35 border, glow when on), 22px white knob
     * that slides 26px. Colour-blind friendly draws ON / OFF in the track. Returns the new value.
     */
    public static boolean toggle(String id, float x, float y, boolean on) {
        boolean clicked = clicked(id, x, y, 56, 44);
        hover(id, x, y, 56, 44);
        if (clicked) { on = !on; blip(); }
        float k = approach(id + "#k", on ? 1 : 0, .18f);
        float tx = x, ty = y + 7;
        boolean night = night();
        if (on && night) KxPaint.shadow(c, px(tx), px(ty), px(56), px(30), px(15), px(14), accentOnly(0x598B5CF6));
        else if (on) shadow(tx, ty, 56, 30, 15, 0, 14, 0xF2C4B5FD);
        Gradient fill = on ? switchOn() : solid(night ? 0xFF272B3D : OFF_TRACK);
        KxPaint.rrect(c, px(tx), px(ty), px(56), px(30), px(15), fill, null, px(1), col(0x59FFFFFF), col(0x66FFFFFF), 0);
        if (KxPrefs.get().colourBlind) {
            if (on) text("ON", tx + 8, ty + 10.5f, 9, 800, 0xFF2A0F66);
            else text("OFF", tx + 56 - 5 - textW("OFF", 9, 800), ty + 10.5f, 9, 800, 0xFFFFFFFF);
        }
        float kx = tx + 4 + 26 * k;
        shadow(kx, ty + 4, 22, 22, 11, 2, 6, 0x800A021E);
        rect(kx, ty + 4, 22, 22, 11, 0xFFFFFFFF);
        return on;
    }

    /** A small rounded label (.chip): 11px bold, 4/9 padding, radius 8. Returns its width. */
    public static float chip(String text, float x, float y) { return chip(text, x, y, CHIP, 11); }

    public static float chip(String text, float x, float y, int bg, float size) {
        float s = sz(size);
        float w = textW(text, s, 700) + 18, h = s + 8 + 2;
        box(x, y, w, h, 8, solid(bg), 1, 0x33FFFFFF);
        textBox(text, x + 9, y + 5, s, 700, 0xFFFFFFFF);
        return w;
    }

    public static float chipW(String text, float size) { return textW(text, sz(size), 700) + 18; }

    // ------------------------------------------------------------------ colour picker (hue bar + shade bar)

    public static final float PICKER_H = 52;
    private static final java.util.Map<String, Float> PICKER_HUE = new java.util.HashMap<>();

    /**
     * Drag-to-pick colour: a rainbow hue bar and, under it, a shade bar (dark -> full colour -> white) for that hue.
     * {@code rgb} is 0xRRGGBB; returns the (possibly new) 0xRRGGBB. Height {@link #PICKER_H}. Bars show true colours
     * (never themed). The hue of a grey is remembered per id so dragging the shade bar keeps it.
     */
    public static int colourPicker(String id, int rgb, float x, float y, float w) {
        float[] hsv = java.awt.Color.RGBtoHSB(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, null);
        float hue = hsv[1] > .02f && hsv[2] > .02f ? hsv[0] : PICKER_HUE.getOrDefault(id, hsv[0]);
        float shade = hsv[2] < .999f ? hsv[2] / 2f : 1f - hsv[1] / 2f;
        int out = rgb;
        String hid = id + "-hue", sid = id + "-shade";
        float bh = 22, sy = y + bh + 8;
        hover(hid, x, y, w, bh);
        hover(sid, x, sy, w, bh);
        // hue bar
        boolean hit = clicked(hid, x, y, w, bh);
        if (dragging(hid) || hit) {
            hue = Math.clamp(((hit ? releaseX : mx) - x) / Math.max(1, w), 0f, .999f);
            PICKER_HUE.put(id, hue);
            out = shadeRgb(hue, shade);
        }
        // shade bar
        hit = clicked(sid, x, sy, w, bh);
        if (dragging(sid) || hit) {
            shade = Math.clamp(((hit ? releaseX : mx) - x) / Math.max(1, w), 0f, 1f);
            PICKER_HUE.put(id, hue);
            out = shadeRgb(hue, shade);
        }
        int[] hues = new int[7];
        double[] stops = new double[7];
        for (int i = 0; i < 7; i++) { hues[i] = 0xFF000000 | java.awt.Color.HSBtoRGB(i / 6f, 1f, 1f); stops[i] = i / 6.0; }
        rectRaw(x, y, w, bh, bh / 2, Gradient.stops(90, hues, stops));
        int pure = 0xFF000000 | java.awt.Color.HSBtoRGB(hue, 1f, 1f);
        rectRaw(x, sy, w, bh, bh / 2, Gradient.stops(90, new int[] {0xFF000000, pure, 0xFFFFFFFF}, new double[] {0, .5, 1}));
        outline(x, y, w, bh, bh / 2, 1, 0x40FFFFFF);
        outline(x, sy, w, bh, bh / 2, 1, 0x40FFFFFF);
        pickerThumb(x + hue * w, y + bh / 2, pure);
        pickerThumb(x + shade * w, sy + bh / 2, 0xFF000000 | out);
        return out & 0xFFFFFF;
    }

    private static int shadeRgb(float hue, float shade) {
        float s = shade <= .5f ? 1f : (1f - shade) * 2f, v = shade <= .5f ? shade * 2f : 1f;
        return java.awt.Color.HSBtoRGB(hue, s, v) & 0xFFFFFF;
    }

    private static void pickerThumb(float cx, float cy, int fill) {
        shadow(cx - 9, cy - 9, 18, 18, 9, 1, 4, 0x660A021E);
        rectRaw(cx - 9, cy - 9, 18, 18, 9, Gradient.solid(0xFFFFFFFF));
        rectRaw(cx - 6, cy - 6, 12, 12, 6, Gradient.solid(fill));
    }
    /**
     * A range slider like the design's input[type=range] (accent #c4b5fd): rounded track, filled part, white thumb.
     * Dragging follows the mouse, clamps, and snaps to {@code step}. Returns the (possibly new) value.
     */
    public static float slider(String id, float x, float y, float w, float h, float min, float max, float step, float value) {
        boolean over = hover(id, x, y, w, h);
        boolean hit = clicked(id, x, y, w, h);          // a press and release in the same frame still moves the thumb
        if (dragging(id) || hit) {
            float t = Math.clamp(((hit ? releaseX : mx) - x - 8) / Math.max(1, w - 16), 0f, 1f);
            float v = min + t * (max - min);
            if (step > 0) v = Math.round((v - min) / step) * step + min;
            v = Math.clamp(v, min, max);
            if (v != value) value = v;
        }
        if (hit) blip();                                 // one click when the mouse is let go, like vanilla's sliders
        if (over) {
            float wv = wheel(id, x, y, w, h);
            if (wv != 0) value = Math.clamp(value + Math.signum(wv) * (step > 0 ? step : (max - min) / 50f), min, max);
        }
        float t = (value - min) / Math.max(1e-6f, max - min);
        float cy = y + h / 2;
        rect(x + 2, cy - 3, w - 4, 6, 3, 0x40FFFFFF);
        float fillW = 8 + (w - 16) * t;
        if (fillW > 2) {
            if (night()) rectRaw(x + 2, cy - 3, fillW, 6, 3, accentOnly(0xFFA78BFA));
            else rect(x + 2, cy - 3, fillW, 6, 3, L1);
        }
        float tx = x + 8 + (w - 16) * t - 8;
        float hv = fade(id + "#h", over || dragging(id), .12f);
        if (hv > 0) rect(tx - 3, cy - 11, 22, 22, 11, (Math.round(hv * 0x40) << 24) | 0xC4B5FD);
        shadow(tx, cy - 8, 16, 16, 8, 1, 4, 0x660A021E);
        rect(tx, cy - 8, 16, 16, 8, 0xFFFFFFFF);
        return value;
    }

    // ------------------------------------------------------------------ text field

    private static final Map<String, int[]> CARETS = new HashMap<>();

    /**
     * A one-line text field (the design's inputs are .glass boxes, 44 high, radius 22, 14px). Click to focus; type,
     * Backspace/Delete, arrows, Home/End, Ctrl+A/C/V/X; Enter or Escape unfocus. Returns the edited value.
     */
    public static String field(String id, String value, String placeholder, float x, float y, float w, float h, float radius, Gradient bg, int maxLen) {
        boolean focused = id.equals(focus), hide = masked;
        masked = false;
        if (clicked(id, x, y, w, h)) { focus = id; focused = true; }
        if (pressPending && focused && !inside(x, y, w, h, pressX, pressY)) { focus = null; focused = false; }
        if (bg == null) glass(x, y, w, h, radius); else box(x, y, w, h, radius, bg, 1, 0x33FFFFFF);
        if (focused) outline(x - 2, y - 2, w + 4, h + 4, radius + 2, 2, 0xCCC4B5FD);
        final int startLen = value.length();
        int[] caret = CARETS.computeIfAbsent(id, k -> new int[] {startLen, startLen});
        caret[0] = Math.min(caret[0], value.length());
        caret[1] = Math.min(caret[1], value.length());
        if (focused) {
            masked = hide;                                       // a hidden field never copies or cuts its text
            value = edit(id, value, caret, maxLen);
            masked = false;
            focused = id.equals(focus);
        }
        String real = value;
        if (hide) value = "\u2022".repeat(value.length());       // dots in place of the letters, same caret positions
        float ts = sz(14), pad = Math.min(18, radius);
        clip(x + pad - 2, y, w - 2 * pad + 4, h);
        float tw = textW(value.substring(0, Math.min(caret[0], value.length())), ts, 500);
        float scroll = Math.max(0, tw - (w - 2 * pad - 4));
        if (value.isEmpty() && !placeholder.isEmpty()) textBox(placeholder, x + pad, y + (h - ts) / 2, ts, 500, 0xA6FFFFFF);
        else {
            if (focused && caret[0] != caret[1]) {
                int a = Math.min(caret[0], caret[1]), b = Math.max(caret[0], caret[1]);
                float sx = x + pad - scroll + textW(value.substring(0, a), ts, 500);
                float ex = x + pad - scroll + textW(value.substring(0, b), ts, 500);
                rect(sx, y + (h - ts) / 2 - 2, ex - sx, ts + 4, 2, 0x807C3AED);
            }
            textBox(value, x + pad - scroll, y + (h - ts) / 2, ts, 500, 0xFFFFFFFF);   // same baseline as the caret at every GUI scale
        }
        if (focused && (reduced() || (now() / 500_000_000L) % 2 == 0)) rect(x + pad - scroll + tw, y + (h - ts) / 2 - 1, 1.5f, ts + 3, 0, 0xFFFFFFFF);
        unclip();
        return real;
    }

    private static boolean masked;

    /** {@link #field} that shows dots instead of the text (passwords) and never copies or cuts it. */
    public static String secret(String id, String value, String placeholder, float x, float y, float w, float h, float radius, Gradient bg, int maxLen) {
        masked = true;
        return field(id, value, placeholder, x, y, w, h, radius, bg, maxLen);
    }

    private static String edit(String id, String v, int[] caret, int maxLen) {
        var mc = MinecraftClient.getInstance();
        for (int i = 0; i < TYPED.length(); i++) {
            char ch = TYPED.charAt(i);
            if (ch < 32 || v.length() >= maxLen && caret[0] == caret[1]) continue;
            int a = Math.min(caret[0], caret[1]), b = Math.max(caret[0], caret[1]);
            v = v.substring(0, a) + ch + v.substring(b);
            caret[0] = caret[1] = a + 1;
        }
        TYPED.setLength(0);
        for (int[] k : new ArrayList<>(KEYS)) {
            boolean ctrl = (k[1] & 2) != 0, shift = (k[1] & 1) != 0;
            int a = Math.min(caret[0], caret[1]), b = Math.max(caret[0], caret[1]);
            switch (k[0]) {
                case 259 -> { if (a != b) { v = v.substring(0, a) + v.substring(b); caret[0] = caret[1] = a; } else if (a > 0) { v = v.substring(0, a - 1) + v.substring(a); caret[0] = caret[1] = a - 1; } }
                case 261 -> { if (a != b) { v = v.substring(0, a) + v.substring(b); caret[0] = caret[1] = a; } else if (a < v.length()) v = v.substring(0, a) + v.substring(a + 1); }
                case 263 -> { caret[0] = Math.max(0, caret[0] - 1); if (!shift) caret[1] = caret[0]; }
                case 262 -> { caret[0] = Math.min(v.length(), caret[0] + 1); if (!shift) caret[1] = caret[0]; }
                case 268 -> { caret[0] = 0; if (!shift) caret[1] = 0; }
                case 269 -> { caret[0] = v.length(); if (!shift) caret[1] = caret[0]; }
                case 257, 335, 256 -> { focus = null; }
                case 65 -> { if (ctrl) { caret[1] = 0; caret[0] = v.length(); } }
                case 67 -> { if (ctrl && a != b && !masked) mc.keyboard.setClipboard(v.substring(a, b)); }
                case 88 -> { if (ctrl && a != b && !masked) { mc.keyboard.setClipboard(v.substring(a, b)); v = v.substring(0, a) + v.substring(b); caret[0] = caret[1] = a; } }
                case 86 -> {
                    if (ctrl) {
                        String clip = mc.keyboard.getClipboard().replaceAll("[\\r\\n\\t]", "");
                        String nv = v.substring(0, a) + clip + v.substring(b);
                        if (nv.length() > maxLen) nv = nv.substring(0, maxLen);
                        v = nv;
                        caret[0] = caret[1] = Math.min(nv.length(), a + clip.length());
                    }
                }
                default -> { continue; }
            }
            KEYS.remove(k);
        }
        return v;
    }

    // ------------------------------------------------------------------ tooltip / toast / dialogs

    /** Shows a tooltip for the hovered element this frame (data-tip): above-left like the design, or beside for nav. */
    public static void tip(String text, float x, float y, boolean beside) {
        if (text == null || text.isEmpty()) return;
        tooltip = text;
        tipX = x;
        tipY = y;
        tipBeside = beside;
    }

    private static void drawTooltip() {
        float size = 12, maxW = 250;
        List<String> lines = wrap(tooltip, maxW - 24, size, 600);
        float tw = 0;
        for (String l : lines) tw = Math.max(tw, textW(l, size, 600));
        float w = tw + 24, h = lines.size() * size * 1.4f + 16;
        float x = tipX, y = tipBeside ? tipY - h / 2 : tipY - h - 8;
        x = Math.clamp(x, 4, Math.max(4, W - w - 4));       // a window smaller than the tooltip must not throw
        y = Math.clamp(y, 4, Math.max(4, H - h - 4));
        shadow(x, y, w, h, 12, 10, 24, 0x990A021E);
        box(x, y, w, h, 12, solid(DEEP), 1, 0x59FFFFFF);
        for (int i = 0; i < lines.size(); i++) text(lines.get(i), x + 12, y + 8 + i * size * 1.4f, size, 600, 0xFFFFFFFF);
    }

    private static String toastText;
    private static java.util.UUID toastFriend;
    private static boolean toastFailed;
    private static long toastAt;

    /** A toast at the bottom centre for 2.2 s (role="status"). */
    public static void toast(String text) { toast(text, null, false); }

    /** About one friend: with their head ({@code friend} = a uuid with or without dashes; anything else = no head). */
    public static void toast(String text, String friend) { toast(text, KxAccount.uuid(friend), false); }

    /** Something did not work: with a warning sign. */
    public static void toastFailed(String text) { toast(text, null, true); }
    /** Either of the two. */
    public static void toast(boolean worked, String text) { toast(text, null, !worked); }

    private static void toast(String text, java.util.UUID friend, boolean failed) {
        toastText = text;
        toastFriend = friend;
        toastFailed = failed;
        toastAt = System.nanoTime();
    }

    private static void drawToast() {
        if (toastText == null) return;
        float age = (System.nanoTime() - toastAt) / 1e9f;
        if (age > 2.2f) { toastText = null; return; }
        float t = reduced() ? 1 : Kx.easeOut(age / .3f);
        float ts = 14, tw = textW(toastText, ts, 700), w = tw + 62, h = 44;
        float x = (W - w) / 2, y = H - 26 - h;
        pushAlpha(t);
        var m = c.getMatrices();
        m.pushMatrix();
        float s = .96f + .04f * t;
        m.translate(px(W / 2), px(y + h / 2 + 16 * (1 - t)));
        m.scale(s, s);
        m.translate(-px(W / 2), -px(y + h / 2));
        glass(x, y, w, h, 18, grad(160, 0xF7401E8C, 0xFA1A0B3D));
        float iy = y + h / 2;
        if (toastFriend != null) KxAccount.head(toastFriend, x + 14, iy - 11, 22);
        else if (toastFailed) icon(com.krovex.client.gui.deck.KrovexToast.I_WARN, x + 15, iy - 10, 20, 0xFFF87171);
        else KxPaint.iconFilled(c, com.krovex.client.gui.deck.DeckMenuScreen.K_ICON, px(x + 17), px(iy - 8), px(16), 0xFFFFFFFF);
        textBox(toastText, x + 44, y + (h - ts) / 2, ts, 700, 0xFFFFFFFF);
        m.popMatrix();
        popAlpha();
    }

    /** The confirm dialog (Reset to default and friends). {@code onYes} runs when confirmed. */
    public record Confirm(String title, String what, String yes, Runnable onYes, boolean danger) {}

    private static Confirm confirm;
    private static long confirmAt;

    public static void confirm(String title, String what, String yes, Runnable onYes) {
        confirm = new Confirm(title, what, yes, onYes, false);
        confirmAt = System.nanoTime();
    }

    /** A destructive confirm (Delete profile, Reset stats): the yes button has red text like the design. */
    public static void confirmDanger(String title, String what, String yes, Runnable onYes) {
        confirm = new Confirm(title, what, yes, onYes, true);
        confirmAt = System.nanoTime();
    }

    /** The standard "Reset to default" question every reset in Krovex asks. */
    public static void confirmReset(String what, Runnable onYes) {
        confirm("Are you sure you would like to reset this to default?", what, "Yes, reset", onYes);
    }

    public static boolean confirmOpen() { return confirm != null; }

    /** White pill with red bold text (destructive yes). */
    public static boolean dangerPill(String id, String label, float x, float y, float w) {
        boolean over = hover(id, x, y, w, 44);
        rect(x, y, w, 44, 22, 0xFFFFFFFF);
        if (fade(id + "#h", over, .15f) > 0) rect(x, y, w, 44, 22, 0x1A991B1B);
        textBoxC(label, x + w / 2, y + (44 - sz(14)) / 2, sz(14), 800, 0xFF991B1B);   // same height as the Cancel pill beside it
        boolean hit = clicked(id, x, y, w, 44);
        if (hit) blip();
        return hit;
    }

    /** Draws the confirm dialog if one is open (screens call this last). Escape or Cancel closes it. */
    public static void drawConfirm() {
        if (confirm == null) return;
        beginModal();
        float age = (System.nanoTime() - confirmAt) / 1e9f;
        float t = reduced() ? 1 : ease(age / .45f);
        rectRaw(0, 0, W, H, 0, 0x99080218);
        float w = 460;
        List<String> lines = wrap(confirm.what(), w - 52, sz(14), 500);
        List<String> title = wrap(confirm.title(), w - 52, 19, 500);
        float h = 26 + title.size() * 25.6f + 14 + lines.size() * sz(14) * 1.5f + 14 + 6 + 44 + 26;
        float x = (W - w) / 2, y = (H - h) / 2;
        pushAlpha(t);
        var m = c.getMatrices();
        m.pushMatrix();
        float s = .94f + .06f * t;
        m.translate(px(W / 2), px(H / 2));
        m.scale(s, s);
        m.translate(-px(W / 2), -px(H / 2));
        glass(x, y, w, h, 28, grad(160, 0xF7401E8C, 0xFA1A0B3D));
        float ty = y + 26;
        for (String l : title) { head(l, x + 26, ty, 19, 500, 0xFFFFFFFF); ty += 25.6f; }
        ty += 14;
        for (String l : lines) { text(l, x + 26, ty, sz(14), 500, SUB); ty += sz(14) * 1.5f; }
        ty += 20;
        float bw = (w - 52 - 10) / 2;
        boolean no = pill("kx-confirm-no", "Cancel", x + 26, ty, bw, 44, Pill.GLASS);
        boolean yes = confirm.danger() ? dangerPill("kx-confirm-yes", confirm.yes(), x + 26 + bw + 10, ty, bw)
                : pill("kx-confirm-yes", confirm.yes(), x + 26 + bw + 10, ty, bw, 44, Pill.WHITE);
        m.popMatrix();
        popAlpha();
        if (consumeKey(256)) no = true;
        if (consumeKey(257) || consumeKey(335)) yes = true;
        if (pressPending && !inside(x, y, w, h, pressX, pressY)) { pressPending = false; no = true; }
        endModal();
        if (no) confirm = null;
        else if (yes) { Confirm cf = confirm; confirm = null; cf.onYes().run(); }
    }

    // ------------------------------------------------------------------ scroll areas

    private static final Map<String, float[]> SCROLL = new HashMap<>();

    /**
     * Starts a vertically scrolling, clipped area; returns the current offset (subtract it from content y).
     * Wheel scrolls it; a thin bar shows when the content is taller.
     */
    public static float beginScroll(String id, float x, float y, float w, float h, float contentH) {
        float[] s = SCROLL.computeIfAbsent(id, k -> new float[] {0, 0});
        float max = Math.max(0, contentH - h);
        float wv = wheel(id, x, y, w, h);
        if (wv != 0) s[1] = Math.clamp(s[1] - wv * 48, 0, max);
        s[1] = Math.clamp(s[1], 0, max);
        s[0] = approach(id + "#s", s[1], .12f);
        clip(x, y, w, h);
        if (max > 0) {
            float barH = Math.max(24, h * h / contentH);
            float barY = y + (h - barH) * (s[0] / max);
            rect(x + w - 5, barY, 3, barH, 1.5f, 0x66FFFFFF);
        }
        return s[0];
    }

    public static void endScroll() { unclip(); }

    public static void scrollTo(String id, float offset) {
        float[] s = SCROLL.computeIfAbsent(id, k -> new float[] {0, 0});
        s[1] = Math.max(0, offset);
    }

    /** Scrolls an area by {@code delta} (below 0 = up); {@link #beginScroll} keeps it inside its content. */
    public static void scrollBy(String id, float delta) {
        scrollTo(id, SCROLL.computeIfAbsent(id, k -> new float[] {0, 0})[1] + delta);
    }

    /** Scrolls an area of height {@code h} just far enough to show its content from {@code top} to {@code bottom}. */
    public static void scrollShow(String id, float top, float bottom, float h) {
        float now = SCROLL.computeIfAbsent(id, k -> new float[] {0, 0})[1];
        scrollTo(id, Math.max(bottom - h, Math.min(top, now)));
    }

    /** Consumer helper so screens can register simple callbacks inline. */
    public static <T> void with(T value, Consumer<T> run) { run.accept(value); }

    /** GUI scale of the window (screen px per GUI unit). */
    public static float guiScale() { return guiScale; }

    /** True if the mouse is over any part of this rectangle (no hot tracking, for decoration). */
    public static boolean over(float x, float y, float w, float h) { return inside(x, y, w, h, mx, my) && !blocked(mx, my); }

    public static String lastHot() { return lastHot; }

    /** Frame timing (test aid): logs Krovex UI frames slower than 20 ms with where the time went. */
    public static final class Perf {
        static long start, raster, text; static int rasters, textCalls, logged, keysLogged; static boolean logKeys = java.nio.file.Files.exists(com.krovex.client.KrovexConfigPaths.configDir().resolve("perf-test.flag"));
        static void begin() { start = System.nanoTime(); raster = text = 0; rasters = textCalls = 0; }
        static void end() {
            long total = System.nanoTime() - start;
            if (logKeys && total > 20_000_000L && logged < 300) {
                logged++;
                org.slf4j.LoggerFactory.getLogger("krovex-client").info("Krovex slow UI frame: {} ms (new pictures {} in {} ms, text {} calls {} ms) screen {}",
                        total / 1_000_000, rasters, raster / 1_000_000, textCalls, text / 1_000_000,
                        MinecraftClient.getInstance().currentScreen instanceof com.krovex.client.gui.kx.menu.KxMenuScreen m ? "menu/" + m.page()
                                : MinecraftClient.getInstance().currentScreen == null ? "-" : MinecraftClient.getInstance().currentScreen.getClass().getSimpleName());
            }
        }
    }
}
