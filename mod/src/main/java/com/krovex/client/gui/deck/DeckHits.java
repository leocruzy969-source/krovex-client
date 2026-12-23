package com.krovex.client.gui.deck;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.cursor.StandardCursors;

import java.util.ArrayList;
import java.util.List;

/**
 * Per-frame hit rects of the new menu (PROMPT 7): rebuilt every frame in draw order, the LAST rect containing the
 * mouse wins. Rects added inside {@link #pushClip} only count while the mouse is also inside that clip.
 *
 * Coordinates are design px like {@link DeckGfx}; the current {@link DeckGfx#pushOffset} offset is added to rects and
 * clips, so pass the same numbers you draw with.
 *
 * Which list answers: while a frame is being drawn ({@link DeckGfx#inFrame()}), queries use the PREVIOUS frame's
 * complete list (ids are stable), so a card can ask "am I hovered" while it draws. Outside a frame (mouse events,
 * which arrive between frames) they use the list the last frame just built.
 */
public final class DeckHits {
    private DeckHits() {}

    public enum Cursor { ARROW, HAND, IBEAM }

    private record Hit(String id, float x, float y, float w, float h, Cursor cursor, Runnable onPress, float[] clip) {
        boolean contains(float mx, float my) {
            if (mx < x || my < y || mx >= x + w || my >= y + h) return false;
            return clip == null || mx >= clip[0] && my >= clip[1] && mx < clip[0] + clip[2] && my < clip[1] + clip[3];
        }
    }

    private static List<Hit> building = new ArrayList<>();
    private static List<Hit> last = new ArrayList<>();
    private static final List<float[]> CLIPS = new ArrayList<>();

    /** Start of frame: clears the list (the old one stays readable as "previous"). */
    public static void begin() {
        List<Hit> t = last;
        last = building;
        building = t;
        building.clear();
        CLIPS.clear();
    }

    /** Adds a hit rect in design px (draw order). */
    public static void add(String id, float x, float y, float w, float h, Cursor c, Runnable onPress) {
        if (w <= 0 || h <= 0) return;
        float ox = DeckGfx.offsetX(), oy = DeckGfx.offsetY();
        float[] clip = CLIPS.isEmpty() ? null : CLIPS.get(CLIPS.size() - 1);
        building.add(new Hit(id, x + ox, y + oy, w, h, c == null ? Cursor.ARROW : c, onPress, clip));
    }

    /** Rects added until {@link #popClip()} only count when the mouse is in this rect (nested clips intersect). */
    public static void pushClip(float x, float y, float w, float h) {
        float[] r = {x + DeckGfx.offsetX(), y + DeckGfx.offsetY(), Math.max(0, w), Math.max(0, h)};
        if (!CLIPS.isEmpty()) {
            float[] p = CLIPS.get(CLIPS.size() - 1);
            float x0 = Math.max(r[0], p[0]), y0 = Math.max(r[1], p[1]);
            float x1 = Math.min(r[0] + r[2], p[0] + p[2]), y1 = Math.min(r[1] + r[3], p[1] + p[3]);
            r = new float[] {x0, y0, Math.max(0, x1 - x0), Math.max(0, y1 - y0)};
        }
        CLIPS.add(r);
    }

    public static void popClip() {
        if (!CLIPS.isEmpty()) CLIPS.remove(CLIPS.size() - 1);
    }

    private static List<Hit> answering() { return DeckGfx.inFrame() ? last : building; }

    private static Hit topHit() {
        float mx = DeckGfx.mouseX(), my = DeckGfx.mouseY();
        List<Hit> list = answering();
        for (int i = list.size() - 1; i >= 0; i--) {
            Hit h = list.get(i);
            if (h.contains(mx, my)) return h;
        }
        return null;
    }

    /** Id of the last rect containing the mouse, or null. */
    public static String top() {
        Hit h = topHit();
        return h == null ? null : h.id();
    }

    /** Would a press here do something? (For the click sound: a plain panel takes the press too.) */
    static boolean live() {
        Hit h = topHit();
        return h != null && h.onPress() != null;
    }

    /** Hover test that respects what is drawn above. */
    public static boolean isTop(String id) {
        String t = top();
        return t != null && t.equals(id);
    }

    /** Left button went down: runs the top rect's onPress, true if any. */
    public static boolean press() {
        Hit h = topHit();
        if (h == null) return false;
        if (h.onPress() != null) h.onPress().run();
        return true;
    }

    /** Sets the OS cursor for the top rect. */
    public static void applyCursor() {
        Hit h = topHit();
        setCursor(h == null ? Cursor.ARROW : h.cursor());
    }

    /** Sets the OS cursor directly (e.g. the hand while a slider is dragged). */
    public static void setCursor(Cursor c) {
        net.minecraft.client.gui.cursor.Cursor mc = switch (c == null ? Cursor.ARROW : c) {
            case HAND -> StandardCursors.POINTING_HAND;
            case IBEAM -> StandardCursors.IBEAM;
            default -> StandardCursors.ARROW;
        };
        // the game applies the DrawContext's cursor after the screen renders (GameRenderer: applyCursorTo), so the
        // frame's context must carry it; outside a frame the window is set directly as well
        var ctx = DeckGfx.ctx();
        if (ctx != null) ctx.setCursor(mc);
        if (!DeckGfx.inFrame()) MinecraftClient.getInstance().getWindow().setCursor(mc);
    }
}
