package com.krovex.client.features;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;

import java.util.ArrayList;
import java.util.List;

/**
 * Custom Crosshair module. Every shape is turned into a pixel mask (true = lit) and drawn in real screen pixels, so it
 * is sharp at any GUI scale. Shapes: ten ready-made ones built from the Size / Thickness / Gap settings, or "Drawn": the
 * player's own 15 x 15 pixel drawing (made in {@code KxCrosshairEditor}), stored in the module values r0..r14 (one row
 * per number, bit x = column x), so profiles and share codes carry it. Vanilla still decides when a crosshair shows
 * (first person, spectator rules) and draws its attack indicator; only the crosshair picture itself is swapped.
 */
public final class Crosshair {
    private Crosshair() {}

    public static final String ID = "custom-crosshair";
    public static final String[] STYLES = {"Plus", "Plus + dot", "Dot", "Circle", "Circle + dot", "X", "T", "Arrow", "Square", "Brackets", "Drawn", "X + dot", "Corners", "Corners + dot"};
    public static final int DRAWN = 10;
    /** Saved as an index: never reorder. "Custom" (ModuleColour) is appended last. The default is White ({@link #DEFAULT_COLOUR}). */
    public static final String[] COLOURS = ModuleColour.withCustom("Theme", "White", "Red", "Green", "Cyan", "Yellow", "Pink", "Black");
    /** Index of White: the crosshair starts white, the theme colour is something the player picks. */
    public static final int DEFAULT_COLOUR = 1;
    private static final int[] RGB = {-1, 0xFFFFFF, 0xFF3B3B, 0x3BFF6E, 0x3BE8FF, 0xFFE03B, 0xFF6EC7, 0x000000};
    public static final int GRID = 15;

    /** A shape: a square mask of odd size {@code n}, centre pixel at (n/2, n/2). */
    public record Mask(int n, boolean[] on) {
        public boolean get(int x, int y) { return x >= 0 && y >= 0 && x < n && y < n && on[y * n + x]; }
    }

    private static String cacheKey;
    private static Mask cache;

    public static boolean on() { return Features.on(ID); }
    public static int style() { return (int) Math.clamp(Math.round(Features.value(ID, "style", 0)), 0, STYLES.length - 1); }

    /** The crosshair colour (opaque RGB, no alpha). */
    public static int colour() {
        int i = (int) Math.clamp(Math.round(Features.value(ID, "colour", DEFAULT_COLOUR)), 0, COLOURS.length - 1);
        if (ModuleColour.isCustom(COLOURS, i)) return ModuleColour.custom(ID);
        return RGB[i] < 0 ? Features.accent() & 0xFFFFFF : RGB[i];
    }

    // ------------------------------------------------------------------ the drawing grid (values r0..r14)

    public static boolean[] drawnGrid() { return drawnGrid(ID); }

    /**
     * The drawing of a crosshair module. Each of the two keeps its own; the indicator shows the custom crosshair's until
     * you draw one for it.
     */
    public static boolean[] drawnGrid(String module) {
        boolean[] g = new boolean[GRID * GRID];
        boolean any = false;
        for (int y = 0; y < GRID; y++) {
            long row = Math.round(Features.value(module, "r" + y, 0));
            for (int x = 0; x < GRID; x++) if ((row >> x & 1) != 0) { g[y * GRID + x] = true; any = true; }
        }
        if (!any && !ID.equals(module)) return drawnGrid(ID);
        if (!any) {                                  // nothing drawn yet: start from a small plus
            for (int i = 4; i <= 10; i++) { g[7 * GRID + i] = true; g[i * GRID + 7] = true; }
        }
        return g;
    }

    /** Size of one drawn square on screen, in real pixels. */
    public static int drawnPixel(String module) {
        double own = Features.value(module, "pixel", ID.equals(module) ? 2 : Features.value(ID, "pixel", 2));
        return (int) Math.clamp(Math.round(own), 1, 6);
    }

    public static void saveGrid(String module, boolean[] g) {
        var store = com.krovex.client.KrovexClientMod.moduleStateStore();
        var s = store.stateFor(module);
        for (int y = 0; y < GRID; y++) {
            long row = 0;
            for (int x = 0; x < GRID; x++) if (g[y * GRID + x]) row |= 1L << x;
            s.setValue("r" + y, row);
        }
        store.save();
        cacheKey = null;
        indKey = null;
    }

    // ------------------------------------------------------------------ Crosshair Indicator (module + the mod of that name)

    /** Krovex's own Crosshair Indicator module: another crosshair while you aim at a player you can hit. */
    public static final String INDICATOR = "crosshair-indicator";
    /** Mod id of the separate "Crosshair Indicator" mod, which draws four corners over the crosshair. */
    public static final String OTHER_MOD = "crosshairindicator";
    public static final String[] IND_SHAPES = {"Corners", "Corners + dot", "Circle", "Circle + dot", "X", "X + dot", "Plus", "Dot", "Square", "Brackets", "Drawn"};
    private static final int[] IND_STYLE = {12, 13, 3, 4, 5, 11, 0, 2, 8, 9, DRAWN};
    public static final String[] IND_COLOURS = ModuleColour.withCustom("Red", "Theme", "White", "Green", "Cyan", "Yellow", "Pink", "Black");
    private static final int[] IND_RGB = {0xFF3B3B, -1, 0xFFFFFF, 0x3BFF6E, 0x3BE8FF, 0xFFE03B, 0xFF6EC7, 0x000000};
    private static Boolean otherMod;
    private static String indKey;
    private static Mask indCache;

    public static boolean indicatorOn() { return Features.on(INDICATOR); }

    public static boolean otherIndicatorMod() {
        if (otherMod == null) otherMod = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded(OTHER_MOD);
        return otherMod;
    }

    /** True while the game's own crosshair target is a player (or, with {@code mobs}, any living thing). */
    public static boolean aiming(boolean mobs) {
        var target = MinecraftClient.getInstance().targetedEntity;
        if (target instanceof net.minecraft.entity.player.PlayerEntity) return true;
        return mobs && target instanceof net.minecraft.entity.LivingEntity;
    }

    // ---- other mods drawing into the crosshair (found by watching what is drawn while the game draws the crosshair)
    private static boolean inCrosshair, otherDrewNow, otherDrewLast;

    /** The game starts drawing the crosshair: open the watch window and keep last frame's answer. */
    public static void crosshairBegin() {
        otherDrewLast = otherDrewNow;
        otherDrewNow = false;
        inCrosshair = true;
    }

    public static void crosshairEnd() { inCrosshair = false; }

    public static boolean watching() { return inCrosshair; }

    /** A picture was drawn while the crosshair is being drawn: one that is neither the game's nor ours is another mod's. */
    public static void sawPicture(net.minecraft.util.Identifier id) {
        if (!inCrosshair || id == null) return;
        String ns = id.getNamespace();
        if (!"minecraft".equals(ns) && !"krovex-client".equals(ns)) otherDrewNow = true;
    }

    /** With the Krovex module on, the other mod's corner picture is not drawn (ours takes its place). */
    public static boolean hidesSprite(net.minecraft.util.Identifier id) {
        return id != null && OTHER_MOD.equals(id.getNamespace()) && indicatorOn();
    }

    private static int indicatorStyle() {
        return IND_STYLE[(int) Math.clamp(Math.round(Features.value(INDICATOR, "shape", 0)), 0, IND_STYLE.length - 1)];
    }

    public static int indicatorPixel() {
        return indicatorStyle() == DRAWN ? drawnPixel(INDICATOR) : 1;
    }

    public static int indicatorColour() {
        int i = (int) Math.clamp(Math.round(Features.value(INDICATOR, "colour", 0)), 0, IND_COLOURS.length - 1);
        if (ModuleColour.isCustom(IND_COLOURS, i)) return ModuleColour.custom(INDICATOR);
        return IND_RGB[i] < 0 ? Features.accent() & 0xFFFFFF : IND_RGB[i];
    }

    public static Mask indicatorMask() {
        int style = indicatorStyle();
        int size = (int) Math.round(Features.value(INDICATOR, "size", 6));
        int thick = (int) Math.round(Features.value(INDICATOR, "thickness", 2));
        int gap = (int) Math.round(Features.value(INDICATOR, "gap", 3));
        StringBuilder key = new StringBuilder().append(style).append('/').append(size).append('/').append(thick).append('/').append(gap);
        boolean[] drawn = style == DRAWN ? drawnGrid(INDICATOR) : null;
        if (drawn != null) key.append('/').append(java.util.Arrays.hashCode(drawn));
        String k = key.toString();
        if (!k.equals(indKey)) { indCache = build(style, size, thick, gap, drawn); indKey = k; }
        return indCache;
    }

    private static void drawCentred(DrawContext context, Mask mask, int pixel, int rgb, float opacity, boolean outline) {
        MinecraftClient mc = MinecraftClient.getInstance();
        float gs = (float) mc.getWindow().getScaleFactor();
        int fw = mc.getWindow().getFramebufferWidth(), fh = mc.getWindow().getFramebufferHeight();
        context.createNewRootLayer();
        var mx = context.getMatrices();
        mx.pushMatrix();
        mx.scale(1f / gs, 1f / gs);
        int ox = fw / 2 - (mask.n() / 2) * pixel - pixel / 2, oy = fh / 2 - (mask.n() / 2) * pixel - pixel / 2;
        paint(context, mask, ox, oy, pixel, rgb, opacity, outline);
        mx.popMatrix();
    }

    // ------------------------------------------------------------------ masks

    /** The mask for the current settings (cached until a setting changes). */
    public static Mask mask() {
        int style = style();
        int size = (int) Math.round(Features.value(ID, "size", 6));
        int thick = (int) Math.round(Features.value(ID, "thickness", 2));
        int gap = (int) Math.round(Features.value(ID, "gap", 3));
        StringBuilder key = new StringBuilder().append(style).append('/').append(size).append('/').append(thick).append('/').append(gap);
        if (style == DRAWN) for (int y = 0; y < GRID; y++) key.append('/').append(Math.round(Features.value(ID, "r" + y, 0)));
        String k = key.toString();
        if (!k.equals(cacheKey)) { cache = build(style, size, thick, gap, style == DRAWN ? drawnGrid() : null); cacheKey = k; }
        return cache;
    }

    /** Builds a shape's mask. size = arm length / radius in px, thick = line width, gap = empty space round the centre. */
    public static Mask build(int style, int size, int thick, int gap, boolean[] drawn) {
        if (style == DRAWN) return new Mask(GRID, drawn == null ? new boolean[GRID * GRID] : drawn.clone());
        size = Math.clamp(size, 1, 24);
        thick = Math.clamp(thick, 1, 8);
        gap = Math.clamp(gap, 0, 16);
        int ext = gap + size + thick + 2;
        int n = ext * 2 + 1, c = ext;
        boolean[] m = new boolean[n * n];
        int lo = -(thick - 1) / 2, hi = thick / 2;            // line across the centre: thick px wide
        switch (style) {
            case 0, 1 -> {                                      // plus (+ dot)
                for (int d = gap + 1; d <= gap + size; d++)
                    for (int t = lo; t <= hi; t++) {
                        set(m, n, c + d, c + t); set(m, n, c - d, c + t);
                        set(m, n, c + t, c + d); set(m, n, c + t, c - d);
                    }
                if (style == 1 || gap == 0) dot(m, n, c, thick);
            }
            case 2 -> dot(m, n, c, Math.max(2, thick + 1));
            case 3, 4 -> {                                      // circle (+ dot): ring of radius gap+size
                double r = gap + size * .6 + 1;
                for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
                    double dd = Math.hypot(x - c, y - c);
                    if (Math.abs(dd - r) <= thick / 2.0 + .25) m[y * n + x] = true;
                }
                if (style == 4) dot(m, n, c, Math.max(1, thick));
            }
            case 11 -> {                                        // X + dot (same as X, centre dot added below)
                xArms(m, n, c, gap, size, lo, hi);
                dot(m, n, c, Math.max(1, thick));
            }
            case 12, 13 -> {                                    // corners of a square frame (+ dot)
                int r = gap + Math.max(2, size / 2) + 1, arm = Math.max(2, size / 2 + 1);
                for (int d = 0; d < arm; d++) for (int t = 0; t < thick; t++) {
                    for (int sx = -1; sx <= 1; sx += 2) for (int sy = -1; sy <= 1; sy += 2) {
                        set(m, n, c + sx * (r - d), c + sy * (r + t));      // horizontal arm
                        set(m, n, c + sx * (r + t), c + sy * (r - d));      // vertical arm
                    }
                }
                for (int sx = -1; sx <= 1; sx += 2) for (int sy = -1; sy <= 1; sy += 2)
                    for (int a = 0; a < thick; a++) for (int b = 0; b < thick; b++) set(m, n, c + sx * (r + a), c + sy * (r + b));
                if (style == 13) dot(m, n, c, Math.max(1, thick));
            }
            case 5 -> {                                         // X
                for (int d = gap + 1; d <= gap + size; d++)
                    for (int t = lo; t <= hi; t++) {
                        set(m, n, c + d + t, c + d); set(m, n, c - d + t, c - d);
                        set(m, n, c + d + t, c - d); set(m, n, c - d + t, c + d);
                    }
            }
            case 6 -> {                                         // T: left, right and down arms
                for (int d = gap + 1; d <= gap + size; d++)
                    for (int t = lo; t <= hi; t++) { set(m, n, c + d, c + t); set(m, n, c - d, c + t); set(m, n, c + t, c + d); }
                dot(m, n, c, thick);
            }
            case 7 -> {                                         // arrow / chevron pointing up, under the centre
                for (int d = 0; d <= size; d++)
                    for (int t = 0; t < thick; t++) { set(m, n, c + d, c + gap + d + t); set(m, n, c - d, c + gap + d + t); }
            }
            case 8 -> {                                         // square outline
                int r = gap + Math.max(1, size / 2);
                for (int y = -r - hi; y <= r - lo; y++) for (int x = -r - hi; x <= r - lo; x++) {
                    boolean edge = Math.abs(x) >= r - hi + lo && Math.abs(x) <= r + hi - lo || Math.abs(y) >= r - hi + lo && Math.abs(y) <= r + hi - lo;
                    if (edge && Math.abs(x) <= r + hi && Math.abs(y) <= r + hi) set(m, n, c + x, c + y);
                }
            }
            default -> {                                        // brackets  [  ]  around the centre
                int r = gap + Math.max(2, size / 2) + 1, arm = Math.max(2, size / 2);
                for (int y = -r; y <= r; y++) for (int t = 0; t < thick; t++) { set(m, n, c - r - t, c + y); set(m, n, c + r + t, c + y); }
                for (int d = 0; d < arm; d++) for (int t = 0; t < thick; t++) {
                    set(m, n, c - r + d, c - r - t); set(m, n, c - r + d, c + r + t);
                    set(m, n, c + r - d, c - r - t); set(m, n, c + r - d, c + r + t);
                }
            }
        }
        return new Mask(n, m);
    }

    private static void xArms(boolean[] m, int n, int c, int gap, int size, int lo, int hi) {
        for (int d = gap + 1; d <= gap + size; d++)
            for (int t = lo; t <= hi; t++) {
                set(m, n, c + d + t, c + d); set(m, n, c - d + t, c - d);
                set(m, n, c + d + t, c - d); set(m, n, c - d + t, c + d);
            }
    }

    private static void set(boolean[] m, int n, int x, int y) { if (x >= 0 && y >= 0 && x < n && y < n) m[y * n + x] = true; }

    private static void dot(boolean[] m, int n, int c, int size) {
        int lo = -(size - 1) / 2, hi = size / 2;
        for (int y = lo; y <= hi; y++) for (int x = lo; x <= hi; x++) set(m, n, c + x, c + y);
    }

    // ------------------------------------------------------------------ drawing

    /**
     * Draws the crosshair at the screen centre in real pixels. Returns false (vanilla draws its own) when the module is off.
     */
    public static boolean draw(DrawContext context) {
        boolean indicator = indicatorOn();
        if (indicator && aiming(Features.flag(INDICATOR, "mobs", false))) {
            try {
                drawCentred(context, indicatorMask(), indicatorPixel(), indicatorColour(),
                        (float) Features.value(INDICATOR, "opacity", 1), Features.flag(INDICATOR, "outline", true));
                return true;
            } catch (RuntimeException e) {
                return false;
            }
        }
        // the Crosshair Indicator mod draws its own crosshair right after this one: ours steps aside so only that one shows
        if (!indicator && on() && Features.flag(ID, "giveway", true)) {
            if (otherIndicatorMod() && aiming(false)) return true;
            // any other mod that drew its own picture into the crosshair last frame while you aim at something
            if (otherDrewLast && MinecraftClient.getInstance().targetedEntity != null) return true;
        }
        if (!on()) return false;
        try {
            MinecraftClient mc = MinecraftClient.getInstance();
            float gs = (float) mc.getWindow().getScaleFactor();
            int fw = mc.getWindow().getFramebufferWidth(), fh = mc.getWindow().getFramebufferHeight();
            Mask mask = mask();
            int pixel = style() == DRAWN ? (int) Math.clamp(Math.round(Features.value(ID, "pixel", 2)), 1, 6) : 1;
            context.createNewRootLayer();
            var mx = context.getMatrices();
            mx.pushMatrix();
            mx.scale(1f / gs, 1f / gs);
            int ox = fw / 2 - (mask.n() / 2) * pixel - pixel / 2, oy = fh / 2 - (mask.n() / 2) * pixel - pixel / 2;
            paint(context, mask, ox, oy, pixel, colour(), (float) Features.value(ID, "opacity", 1), Features.flag(ID, "outline", true));
            mx.popMatrix();
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Draws {@code mask} with its top-left pixel at (x, y), each mask pixel {@code pixel} units big. */
    public static void paint(DrawContext context, Mask mask, int x, int y, int pixel, int rgb, float opacity, boolean outline) {
        int a = Math.round(Math.clamp(opacity, .05f, 1f) * 255);
        int n = mask.n();
        if (outline) {                                  // a 1 px dark border round every lit pixel
            int oa = Math.round(a * .85f), big = n + 2;
            boolean[] grown = new boolean[big * big];
            for (int yy = 0; yy < big; yy++) for (int xx = 0; xx < big; xx++) {
                int px = xx - 1, py = yy - 1;
                if (mask.get(px, py)) continue;
                search:
                for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++)
                    if (mask.get(px + dx, py + dy)) { grown[yy * big + xx] = true; break search; }
            }
            runs(context, new Mask(big, grown), x - pixel, y - pixel, pixel, oa << 24);
        }
        runs(context, mask, x, y, pixel, a << 24 | rgb & 0xFFFFFF);
    }

    /** One fill per horizontal run of lit pixels (a crosshair is a few dozen fills). */
    private static void runs(DrawContext context, Mask mask, int x, int y, int pixel, int argb) {
        int n = mask.n();
        for (int yy = 0; yy < n; yy++) {
            int start = -1;
            for (int xx = 0; xx <= n; xx++) {
                boolean lit = xx < n && mask.get(xx, yy);
                if (lit && start < 0) start = xx;
                if (!lit && start >= 0) {
                    context.fill(x + start * pixel, y + yy * pixel, x + xx * pixel, y + (yy + 1) * pixel, argb);
                    start = -1;
                }
            }
        }
    }

    /** Lit pixel positions of a mask (for menu previews that draw with their own primitives). */
    public static List<int[]> pixels(Mask mask) {
        List<int[]> out = new ArrayList<>();
        for (int y = 0; y < mask.n(); y++) for (int x = 0; x < mask.n(); x++) if (mask.get(x, y)) out.add(new int[] {x, y});
        return out;
    }
}
