package com.krovex.client.hud;

import com.krovex.theme.json.Json;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Where and how one on-screen module/widget sits (section 3: "Let me edit HUD
 * elements over the actual game view. Support dragging, scaling, alignment, edge
 * snapping, opacity, and resetting individual elements. Preserve anchors when the
 * resolution or GUI scale changes."). Position is stored as a FRACTION of the usable
 * area relative to its anchor corner, not raw pixels -- that's what makes it resize-
 * and GUI-scale-independent: a widget anchored TOP_LEFT at (0.02, 0.02) stays 2% in
 * from the top-left corner whether the window is 1280x720 or 3840x2160.
 */
public final class HudElementLayout {

    public enum Anchor { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, CENTER, TOP_CENTER }

    private final String elementId; // e.g. "music_widget", "fps_counter", "crosshair"
    private Anchor anchor;
    private float offsetXFraction; // fraction of screen width from the anchor corner
    private float offsetYFraction; // fraction of screen height from the anchor corner
    private float scale;
    private float opacity;
    private boolean visible;

    public HudElementLayout(String elementId) {
        this.elementId = elementId;
        reset();
    }

    public String elementId() { return elementId; }
    public Anchor anchor() { return anchor; }
    public void setAnchor(Anchor v) { this.anchor = v; }
    public float offsetXFraction() { return offsetXFraction; }
    public float offsetYFraction() { return offsetYFraction; }
    public float scale() { return scale; }
    public void setScale(float v) { this.scale = Math.max(0.25f, Math.min(3.0f, v)); }
    public float opacity() { return opacity; }
    public void setOpacity(float v) { this.opacity = Math.max(0f, Math.min(1f, v)); }
    public boolean visible() { return visible; }
    public void setVisible(boolean v) { this.visible = v; }

    /** Everything about where and how an element sits, for undo. */
    public record Place(Anchor anchor, float x, float y, float scale, float opacity, boolean visible) {}

    public Place place() { return new Place(anchor, offsetXFraction, offsetYFraction, scale, opacity, visible); }

    public void place(Place p) {
        anchor = p.anchor;
        offsetXFraction = p.x;
        offsetYFraction = p.y;
        scale = p.scale;
        opacity = p.opacity;
        visible = p.visible;
    }

    /** Back to the shipped place and size; whether it shows stays as it is. */
    public void resetPlace() {
        boolean shown = visible;
        float o = opacity;
        reset();
        visible = shown;
        opacity = o;
    }

    /** True when the element sits at its shipped place with its shipped size. */
    public boolean atDefault() { return shipped() && scale == SHIPPED.get(elementId).scale; }

    /** One untouched layout per element, to compare with (asked for every element in every frame). */
    private static final Map<String, HudElementLayout> SHIPPED = new java.util.concurrent.ConcurrentHashMap<>();

    /** True at the shipped place, whatever the size. */
    private boolean shipped() {
        var d = SHIPPED.computeIfAbsent(elementId, HudElementLayout::new);
        return d.anchor == anchor && d.offsetXFraction == offsetXFraction && d.offsetYFraction == offsetYFraction;
    }

    /**
     * The places a new player starts with (default-setup.json), arranged on a screen {@link #H} GUI pixels high (1080p at
     * GUI scale 2). They are not the shipped ones, and at GUI scale Auto ping sat on FPS and the held item on the hearts.
     */
    private static final class Setup {
        static final int H = 540;
        static final Map<String, HudElementLayout> PLACES = places();

        @SuppressWarnings("unchecked")
        private static Map<String, HudElementLayout> places() {
            Map<String, HudElementLayout> all = new java.util.HashMap<>();
            try (var in = HudElementLayout.class.getResourceAsStream("/assets/krovex-client/default-setup.json")) {
                if (in != null && Json.parseObject(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)).get("hud") instanceof Map<?, ?> hud
                        && hud.get("elements") instanceof Map<?, ?> els)
                    for (var e : els.entrySet()) if (e.getValue() instanceof Map<?, ?> v) all.put((String) e.getKey(), read((String) e.getKey(), (Map<String, Object>) v));
            } catch (java.io.IOException | RuntimeException ignored) { }      // then they count as places put by hand
            return all;
        }
    }

    /** True at the place the default setup gave it, whatever the size. */
    private boolean asSetUp() {
        var d = Setup.PLACES.get(elementId);
        return d != null && d.anchor == anchor && d.offsetXFraction == offsetXFraction && d.offsetYFraction == offsetYFraction;
    }

    /** Put here by hand: never taken for a shipped place, which has its own rule on small screens (it stays the same pixel). */
    private void byHand() { if (shipped() || asSetUp()) offsetYFraction = Math.nextUp(offsetYFraction); }

    /** Resolves this layout to actual pixel coordinates for a given screen size and element size. */
    public int[] resolvePixelPosition(int screenWidth, int screenHeight, int elementWidth, int elementHeight) {
        return resolvePixelPosition(screenWidth, screenHeight, elementWidth, elementHeight, 1);
    }

    /**
     * The same on a picture of the screen, where one GUI pixel is {@code unit} pixels.
     * A module keeps its size when the screen gets smaller, but shares of the screen move closer together: at 480 x 270 GUI
     * pixels (1080p with GUI scale Auto; the design is 640 x 360) the shipped rows ran into each other. So a shipped place
     * keeps the design's distance to the first one of its corner or, below the crosshair, of its column. Not at the top
     * centre (it would reach the crosshair), and not CPS sideways (the hotbar). A place of the default setup keeps the
     * height it has on the screen it was arranged for; sideways it stays a share (some of them hang near the middle).
     */
    public int[] resolvePixelPosition(int screenWidth, int screenHeight, int elementWidth, int elementHeight, float unit) {
        int x = (int) (offsetXFraction * screenWidth);
        int y = (int) (offsetYFraction * screenHeight);
        if (anchor != Anchor.TOP_CENTER && shipped()) {
            boolean column = anchor == Anchor.CENTER;
            if (!column && !elementId.equals("cps-counter")) x = Math.max(x, apart(offsetXFraction * 1280, 14, screenWidth / 1280f, unit));
            y = Math.max(y, apart(offsetYFraction * 720, column ? 60 : 14, screenHeight / 720f, unit));
        } else if (anchor != Anchor.TOP_CENTER && asSetUp()) y = Math.max(y, (int) (offsetYFraction * Setup.H * unit));
        return switch (anchor) {
            case TOP_LEFT -> new int[]{x, y};
            case TOP_RIGHT -> new int[]{screenWidth - x - elementWidth, y};
            case BOTTOM_LEFT -> new int[]{x, screenHeight - y - elementHeight};
            case BOTTOM_RIGHT -> new int[]{screenWidth - x - elementWidth, screenHeight - y - elementHeight};
            case TOP_CENTER -> new int[]{(screenWidth - elementWidth) / 2 + x, y};
            case CENTER -> new int[]{(screenWidth - elementWidth) / 2 + x, (screenHeight - elementHeight) / 2 + y};
        };
    }

    /** Pixels to a place {@code offset} design px in: {@code first} is a share of the screen, the rest stays as far as designed (0 = it is the first). */
    private static int apart(float offset, float first, float share, float unit) {
        return offset < first + .01f ? 0 : (int) (first * share + (offset - first) * .5f * unit);       // cut off like the shares are
    }

    /**
     * Converts a raw drag to a new anchor + offset, snapping to whichever screen edge
     * the element ends up nearest (the "edge snapping" requirement), while keeping it
     * expressed as fractions so it survives a resolution/GUI-scale change afterward.
     */
    public void dragTo(int newPixelX, int newPixelY, int screenWidth, int screenHeight,
                         int elementWidth, int elementHeight, int snapThresholdPixels) {
        int centerX = newPixelX + elementWidth / 2;
        int centerY = newPixelY + elementHeight / 2;
        boolean nearLeft = newPixelX <= snapThresholdPixels;
        boolean nearRight = (screenWidth - (newPixelX + elementWidth)) <= snapThresholdPixels;
        boolean nearTop = newPixelY <= snapThresholdPixels;
        boolean nearBottom = (screenHeight - (newPixelY + elementHeight)) <= snapThresholdPixels;

        boolean left = nearLeft || (!nearRight && centerX < screenWidth / 2);
        boolean top = nearTop || (!nearBottom && centerY < screenHeight / 2);

        if (left && top) { anchor = Anchor.TOP_LEFT; offsetXFraction = clampFrac(newPixelX, screenWidth); offsetYFraction = clampFrac(newPixelY, screenHeight); }
        else if (!left && top) { anchor = Anchor.TOP_RIGHT; offsetXFraction = clampFrac(screenWidth - newPixelX - elementWidth, screenWidth); offsetYFraction = clampFrac(newPixelY, screenHeight); }
        else if (left) { anchor = Anchor.BOTTOM_LEFT; offsetXFraction = clampFrac(newPixelX, screenWidth); offsetYFraction = clampFrac(screenHeight - newPixelY - elementHeight, screenHeight); }
        else { anchor = Anchor.BOTTOM_RIGHT; offsetXFraction = clampFrac(screenWidth - newPixelX - elementWidth, screenWidth); offsetYFraction = clampFrac(screenHeight - newPixelY - elementHeight, screenHeight); }
        byHand();
    }

    /**
     * Pins the element to the middle of the screen: sideways only (kept at height {@code y}), or both ways. Stored as a
     * centre anchor with no sideways offset, so it stays exactly centred at any resolution or element size.
     */
    public void centre(boolean alsoVertical, int y, int screenHeight) {
        offsetXFraction = 0f;
        if (alsoVertical) { anchor = Anchor.CENTER; offsetYFraction = 0f; }
        else { anchor = Anchor.TOP_CENTER; offsetYFraction = clampFrac(y, screenHeight); }
    }

    /**
     * The CPS chip must never cover the keystrokes panel. The shipped layout puts the chip a fixed share of the screen
     * left of the panel, but the panel's size follows the GUI scale: at a scale bigger than the 1280 x 720 design (GUI
     * scale Auto on a 1080p screen) the chip landed on the SPACE bar. Given both rectangles {x, y, w, h} on a screen
     * {@code sw} x {@code sh}, returns the chip's new top-left: beside the panel on the side facing the middle of the
     * screen with the bottoms lined up, else above it (lined up with its outer edge), else below it, skipping any spot
     * that runs off the screen or covers {@code avoid} (the hotbar); null when the chip does not overlap the panel.
     */
    public static int[] dockBeside(int[] chip, int[] panel, int sw, int sh, int gap, int[] avoid) {
        if (!overlaps(chip, panel)) return null;
        int w = chip[2], h = chip[3];
        boolean leftHalf = panel[0] + panel[2] / 2 < sw / 2;
        int[][] spots = {
                {leftHalf ? panel[0] + panel[2] + gap : panel[0] - gap - w, panel[1] + panel[3] - h},
                {leftHalf ? panel[0] : panel[0] + panel[2] - w, panel[1] - gap - h},
                {leftHalf ? panel[0] : panel[0] + panel[2] - w, panel[1] + panel[3] + gap}};
        for (int[] p : spots) {
            int[] r = {p[0], p[1], w, h};
            if (p[0] >= 0 && p[1] >= 0 && p[0] + w <= sw && p[1] + h <= sh && (avoid == null || !overlaps(r, avoid))) return p;
        }
        return new int[] {Math.clamp(spots[1][0], 0, Math.max(0, sw - w)), Math.clamp(spots[1][1], 0, Math.max(0, sh - h))};
    }

    private static boolean overlaps(int[] a, int[] b) {
        return a[0] < b[0] + b[2] && b[0] < a[0] + a[2] && a[1] < b[1] + b[3] && b[1] < a[1] + a[3];
    }

    /** The vanilla hotbar (with the off-hand slot on either side) in GUI px, scaled by {@code k} (1 = the real screen). */
    public static int[] hotbarArea(int sw, int sh, float k) {
        return new int[] {Math.round((sw / 2f - 91 - 29) * k), Math.round((sh - 23) * k), Math.round((182 + 58) * k), Math.round(23 * k)};
    }

    private float clampFrac(int pixels, int total) {
        if (total <= 0) return 0f;
        return Math.max(0f, Math.min(1f, exactFrac(pixels, total)));
    }

    /** The share of {@code total} that gives exactly {@code pixels} again ((float) 1/3 style rounding could lose one pixel). */
    private static float exactFrac(int pixels, int total) {
        if (total <= 0) return 0f;
        float f = (float) pixels / total;
        for (int i = 0; i < 4 && (int) (f * total) != pixels; i++) f = pixels > 0 ? Math.nextUp(f) : Math.nextDown(f);
        return f;
    }

    /**
     * Puts the element's top-left at exactly this pixel. One that hangs on the middle of the screen keeps doing so (a step
     * up or down leaves it centred sideways); any other takes the nearest corner, like a drag.
     */
    public void moveTo(int x, int y, int screenWidth, int screenHeight, int elementWidth, int elementHeight) {
        if (anchor != Anchor.TOP_CENTER && anchor != Anchor.CENTER) {
            dragTo(x, y, screenWidth, screenHeight, elementWidth, elementHeight, 0);
            return;
        }
        offsetXFraction = exactFrac(x - (screenWidth - elementWidth) / 2, screenWidth);
        offsetYFraction = exactFrac(anchor == Anchor.CENTER ? y - (screenHeight - elementHeight) / 2 : y, screenHeight);
        byHand();
    }

    /**
     * Back to the shipped default for this element: the author's own HUD layout (positions as fractions of the screen,
     * so it holds at any resolution). Elements not listed use the generic top-left default.
     */
    public void reset() {
        this.anchor = Anchor.TOP_LEFT;
        this.offsetXFraction = 0.02f;
        this.offsetYFraction = 0.02f;
        float defaultScale = 1.0f;
        switch (elementId) {
            // RedesignInGame.dc.html (1280 x 720 design = the GUI at scale 2): 14px margins, chips stacked 44px apart (they
            // stay that far apart on smaller screens, see resolvePixelPosition)
            case "fps-counter" -> { offsetXFraction = 14f / 1280; offsetYFraction = 14f / 720; }
            case "ping" -> { offsetXFraction = 14f / 1280; offsetYFraction = 58f / 720; }
            case "coordinates" -> { offsetXFraction = 14f / 1280; offsetYFraction = 102f / 720; }
            case "compass" -> { anchor = Anchor.TOP_RIGHT; offsetYFraction = 0.02f; }
            case "clock" -> { anchor = Anchor.TOP_LEFT; offsetXFraction = 14f / 1280; offsetYFraction = 146f / 720; }
            case "saturation" -> { anchor = Anchor.BOTTOM_LEFT; offsetXFraction = 14f / 1280; offsetYFraction = 342f / 720; }   // above the held item
            case "combo-counter" -> { anchor = Anchor.CENTER; offsetXFraction = 0; offsetYFraction = 60f / 720; }      // just under the crosshair
            case "totem-pops" -> { anchor = Anchor.CENTER; offsetXFraction = 0; offsetYFraction = 148f / 720; }
            case "reach-display" -> { anchor = Anchor.CENTER; offsetXFraction = 0; offsetYFraction = 104f / 720; }
            case "direction-hud" -> { anchor = Anchor.TOP_CENTER; offsetXFraction = 0; offsetYFraction = 128f / 720; }   // below the music pill and the Player Ping Display
            case "party-hud" -> { anchor = Anchor.TOP_LEFT; offsetXFraction = 14f / 1280; offsetYFraction = 240f / 720; }
            case "server-info" -> { anchor = Anchor.TOP_LEFT; offsetXFraction = 14f / 1280; offsetYFraction = 190f / 720; }
            case "session-timer" -> { anchor = Anchor.TOP_RIGHT; offsetYFraction = 0.16f; }
            case "player-ping" -> { anchor = Anchor.TOP_CENTER; offsetXFraction = 0; offsetYFraction = 210f / 720; }
            case "potion-timers" -> { anchor = Anchor.TOP_RIGHT; offsetXFraction = 14f / 1280; offsetYFraction = 14f / 720; }
            case "music-widget" -> { anchor = Anchor.TOP_CENTER; offsetXFraction = 0; offsetYFraction = 14f / 720; }
            case "keystrokes" -> { anchor = Anchor.BOTTOM_RIGHT; offsetXFraction = 14f / 1280; offsetYFraction = 14f / 720; }
            case "cps-counter" -> { anchor = Anchor.BOTTOM_RIGHT; offsetXFraction = 196f / 1280; offsetYFraction = 14f / 720; }
            // four pieces are 188 high, the held item 80 (until 0.1.341 they covered each other: 132 and 78; saved layouts stay as they are)
            case "equipped-item-indicator" -> { anchor = Anchor.BOTTOM_LEFT; offsetXFraction = 14f / 1280; offsetYFraction = 254f / 720; }
            case "armor-status" -> { anchor = Anchor.BOTTOM_LEFT; offsetXFraction = 14f / 1280; offsetYFraction = 58f / 720; }
            case "item-counter" -> { anchor = Anchor.BOTTOM_RIGHT; offsetXFraction = 14f / 1280; offsetYFraction = 216f / 720; }   // above the keystrokes panel
            case "inventory-hud" -> { anchor = Anchor.BOTTOM_RIGHT; offsetXFraction = 196f / 1280; offsetYFraction = 94f / 720; }   // between hotbar and keystrokes, above CPS
            case "toggle-sprint" -> { anchor = Anchor.BOTTOM_LEFT; offsetXFraction = 14f / 1280; offsetYFraction = 14f / 720; }
            case "hud-lyrics" -> { anchor = Anchor.TOP_CENTER; offsetXFraction = 0; offsetYFraction = 14f / 720; }
            case "keybind-conflicts" -> { anchor = Anchor.TOP_CENTER; offsetXFraction = 0; offsetYFraction = 0.17f; }
            default -> { }
        }
        this.scale = defaultScale;
        this.opacity = 1.0f;
        this.visible = true;
    }
    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("anchor", anchor.name());
        m.put("offsetXFraction", (double) offsetXFraction);
        m.put("offsetYFraction", (double) offsetYFraction);
        m.put("scale", (double) scale);
        m.put("opacity", (double) opacity);
        m.put("visible", visible);
        return m;
    }

    public static HudElementLayout fromMap(String elementId, Map<String, Object> m) {
        HudElementLayout layout = read(elementId, m);
        if (m != null) for (var d : new HudElementLayout[] {SHIPPED.computeIfAbsent(elementId, HudElementLayout::new), Setup.PLACES.get(elementId)}) {
            // from a share code: one still at such a place goes exactly there, or its rule for small screens is lost
            if (d == null || layout.anchor != d.anchor || !asInCode(d.offsetXFraction, doubleOr(m, "offsetXFraction", 0.02))
                    || !asInCode(d.offsetYFraction, doubleOr(m, "offsetYFraction", 0.02))) continue;
            layout.offsetXFraction = d.offsetXFraction;
            layout.offsetYFraction = d.offsetYFraction;
        }
        return layout;
    }

    /** Share codes round every number to four decimals (KxSnapshot.round); a saved file never does, so there this is false. */
    private static boolean asInCode(float share, double read) { return read == Math.round(share * 10000.0) / 10000.0; }

    private static HudElementLayout read(String elementId, Map<String, Object> m) {
        HudElementLayout layout = new HudElementLayout(elementId);
        if (m == null) return layout;
        if (m.get("anchor") instanceof String a) try { layout.anchor = Anchor.valueOf(a); } catch (IllegalArgumentException ignored) {}
        layout.offsetXFraction = (float) doubleOr(m, "offsetXFraction", 0.02);
        layout.offsetYFraction = (float) doubleOr(m, "offsetYFraction", 0.02);
        layout.scale = (float) doubleOr(m, "scale", 1.0);
        layout.opacity = (float) doubleOr(m, "opacity", 1.0);
        layout.visible = m.get("visible") instanceof Boolean b ? b : true;
        boolean oldDefault = layout.offsetXFraction == .02f && switch (elementId) {
            case "fps-counter" -> layout.anchor == Anchor.TOP_LEFT && layout.offsetYFraction == .02f;
            case "music-widget" -> layout.anchor == Anchor.TOP_RIGHT && layout.offsetYFraction == .32f;
            case "coordinates" -> layout.anchor == Anchor.TOP_LEFT && (layout.offsetYFraction == .23f || layout.offsetYFraction == .05f);
            case "potion-timers" -> layout.anchor == Anchor.TOP_RIGHT && layout.offsetYFraction == .23f;
            case "keystrokes" -> layout.anchor == Anchor.BOTTOM_LEFT && layout.offsetYFraction == .05f;
            case "cps-counter" -> layout.anchor == Anchor.BOTTOM_LEFT && layout.offsetYFraction == .12f;
            case "equipped-item-indicator" -> (layout.anchor == Anchor.BOTTOM_RIGHT && layout.offsetYFraction == .12f)
                    || (layout.anchor == Anchor.TOP_RIGHT && layout.offsetYFraction == .08f);
            default -> false;
        };
        // 0.1.153: these defaults sat on top of the keystrokes panel / Armor Status; a layout still at the old default moves
        if (layout.offsetXFraction == 14f / 1280 && ((elementId.equals("item-counter") && layout.anchor == Anchor.BOTTOM_RIGHT && layout.offsetYFraction == 132f / 720)
                || (elementId.equals("saturation") && layout.anchor == Anchor.BOTTOM_LEFT && layout.offsetYFraction == 186f / 720))) oldDefault = true;
        // 0.1.214: the compass default sat on the Player Ping Display
        if (elementId.equals("direction-hud") && layout.anchor == Anchor.TOP_CENTER && layout.offsetXFraction == 0 && layout.offsetYFraction == 64f / 720) oldDefault = true;
        if (oldDefault) {
            var defaults = new HudElementLayout(elementId);
            layout.anchor = defaults.anchor;
            layout.offsetXFraction = defaults.offsetXFraction;
            layout.offsetYFraction = defaults.offsetYFraction;
        }
        return layout;
    }

    private static double doubleOr(Map<String, Object> m, String key, double def) {
        Object v = m.get(key);
        return v instanceof Number n ? n.doubleValue() : def;
    }
}

