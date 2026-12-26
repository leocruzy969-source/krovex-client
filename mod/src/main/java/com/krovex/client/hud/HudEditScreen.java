package com.krovex.client.hud;

import java.awt.Rectangle;
import java.util.LinkedHashMap;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import com.krovex.client.gui.MenuStyle;

/**
 * The live HUD editor: no backdrop, the game keeps running behind it, and every element is drawn by the real HUD code
 * (sample values where the game has nothing to show). Only the HUD modules that are switched on appear. Drag an element
 * to move it; drag one of the corner handles of the selected element (or scroll, or - / +) to resize it. The arrow keys
 * move the selected one pixel by pixel, Ctrl+Z / Ctrl+Y go through what was done (HudHistory).
 */
public final class HudEditScreen extends Screen {
    private final HudProfileStore profileStore;
    private final HudProfile profile;
    private final Screen parent;
    private final LinkedHashMap<String, Rectangle> bounds = new LinkedHashMap<>();
    private String dragging;
    private Rectangle dragBounds;
    private int offsetX, offsetY;
    private boolean dirty;
    private String selected;
    private static final float MIN_SCALE = .5f, MAX_SCALE = 3f, STEP = .1f;
    private static final int HANDLE = 3;          // half size of a corner handle, GUI px
    /** Corner-drag resize: the element being resized, its scale and the mouse distance from its centre at the start. */
    private String resizing;
    private float resizeScale;
    private double resizeDist, resizeCx, resizeCy;
    /** Snap guides while dragging: screen x / y of the line the element is lined up with (-1 = none). */
    private int guideX = -1, guideY = -1;
    private boolean guideCentreX, guideCentreY;
    private static final int SNAP = 4;            // GUI px
    private static final int GUIDE = 0xFFF0ABFC;
    /** Where the element was when the drag or resize started (for undo). */
    private HudElementLayout.Place before;
    /** "Reset" beside the name of the selected element, as drawn last; null when it is not there. */
    private Rectangle resetBox;
    /** The whole tag with the name, as drawn last: a click just beside "Reset" does nothing. */
    private Rectangle tagBox;
    /** What the last undo / redo did, shown for a moment. */
    private String note;
    private long noteAt, saveAt;

    public HudEditScreen(HudProfileStore profileStore) { this(profileStore, null); }

    public HudEditScreen(HudProfileStore profileStore, Screen parent) {
        super(MenuStyle.lettering(Text.literal("Krovex HUD Editor"), true));
        this.profileStore = profileStore;
        this.profile = profileStore.active();
        this.parent = parent;
    }

    private static final String DONE = "Save & Done";
    private boolean sharpDone;

    @Override protected void init() {
        // above GUI scale 2 the label is drawn by render() (sharp); the button itself then carries no text
        sharpDone = MenuStyle.sharpScale(DONE) < 1f;
        addDrawableChild(ButtonWidget.builder(sharpDone ? Text.empty() : MenuStyle.lettering(Text.literal(DONE), false), button -> close())
                .dimensions(width / 2 - 50, height - 28, 100, 20).build());
        addDrawableChild(MenuStyle.button("Layouts", width / 2 - 122, height - 28, 64, 20, MenuStyle.CARD, () -> {
            finish();
            save();                                          // the window can switch this config to another layout
            com.krovex.client.gui.deck.DeckHudLayoutsScreen.open();
        }));
        addDrawableChild(MenuStyle.button("-", width / 2 + 60, height - 28, 22, 20, MenuStyle.CARD, () -> resize(selected, -STEP)));
        addDrawableChild(MenuStyle.button("+", width / 2 + 86, height - 28, 22, 20, MenuStyle.CARD, () -> resize(selected, STEP)));
    }

    /** Grows or shrinks one widget (drawAt keeps it on-screen), remembered in the profile. */
    private void resize(String id, float delta) {
        if (id == null) return;
        var layout = profile.layoutFor(id);
        float next = Math.clamp(Math.round((layout.scale() + delta) * 20f) / 20f, MIN_SCALE, MAX_SCALE);
        if (next == layout.scale()) return;
        var was = layout.place();
        layout.setScale(next);
        remember(id, was, "size");
        save();
    }

    private void remember(String id, HudElementLayout.Place was, String burst) {
        HudHistory.of(profile).record(profile, id, was, burst, System.nanoTime());
        dirty = true;
    }

    /** Arrow keys: exactly this many pixels, from where the element is seen, never off the screen. */
    private void nudge(String id, int dx, int dy) {
        Rectangle b = bounds.get(id);
        if (b == null) return;
        int x = Math.clamp(b.x + dx, 0, Math.max(0, width - b.width)), y = Math.clamp(b.y + dy, 0, Math.max(0, height - b.height));
        if (x == b.x && y == b.y) return;
        var layout = profile.layoutFor(id);
        var was = layout.place();
        layout.moveTo(x, y, width, height, b.width, b.height);
        b.setLocation(x, y);                                 // a second key press before the next frame goes on from here
        remember(id, was, "move");
        saveAt = System.nanoTime() + 250_000_000L;           // a held key writes the file once, not at every step
    }

    /** Only this element: its shipped place and size. */
    private void reset(String id) {
        var layout = profile.layoutFor(id);
        var was = layout.place();
        layout.resetPlace();
        remember(id, was, null);
        save();
    }

    private void travel(boolean back) {
        var history = HudHistory.of(profile);
        String id = back ? history.undo(profile) : history.redo(profile);
        note = id == null ? back ? "Nothing to undo" : "Nothing to redo"
                : (back ? "Undone: " : "Done again: ") + (id.isEmpty() ? "Reset layout" : HudEditSession.name(id));
        noteAt = System.nanoTime();
        if (id == null) return;
        if (!id.isEmpty()) selected = id;
        dirty = true;
        save();
    }

    @Override public boolean keyPressed(KeyInput input) {
        boolean busy = dragging != null || resizing != null;
        int go = HudEditSession.shortcut(input.key(), input.modifiers());
        if (go != 0) {
            if (!busy) travel(go == 1);
            return true;
        }
        if (selected != null && (input.isLeft() || input.isRight() || input.isUp() || input.isDown())) {
            int step = input.hasShift() ? 10 : 1;
            if (!busy) nudge(selected, input.isLeft() ? -step : input.isRight() ? step : 0, input.isUp() ? -step : input.isDown() ? step : 0);
            return true;
        }
        return super.keyPressed(input);
    }

    private String widgetAt(double x, double y) {
        for (var item : bounds.sequencedEntrySet().reversed()) if (item.getValue().contains(x, y)) return item.getKey();
        return null;
    }

    private static int[][] corners(Rectangle b) {
        return new int[][] {{b.x, b.y}, {b.x + b.width, b.y}, {b.x, b.y + b.height}, {b.x + b.width, b.y + b.height}};
    }

    /** True when (x, y) is on a corner handle of the selected element. */
    private boolean onHandle(double x, double y) {
        Rectangle b = selected == null ? null : bounds.get(selected);
        if (b == null) return false;
        for (int[] h : corners(b)) if (Math.abs(x - h[0]) <= HANDLE + 2 && Math.abs(y - h[1]) <= HANDLE + 2) return true;
        return false;
    }

    @Override public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        String target = widgetAt(mouseX, mouseY);
        if (target == null) target = selected;
        if (target == null || vertical == 0) return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
        selected = target;
        resize(target, vertical > 0 ? STEP : -STEP);
        return true;
    }

    @Override public boolean shouldPause() { return false; }

    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {}

    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        if (saveAt != 0 && System.nanoTime() > saveAt) { saveAt = 0; save(); }
        bounds.clear();
        if (client != null) KrovexHudOverlay.renderEditor(context, client, profile, bounds);
        for (var item : bounds.entrySet()) {
            Rectangle box = item.getValue();
            int x = box.x, y = box.y, right = box.x + box.width, bottom = box.y + box.height;
            boolean chosen = item.getKey().equals(selected);
            int color = chosen || box.contains(mouseX, mouseY) || item.getKey().equals(dragging) ? 0xFFAB78FF : 0x70FFFFFF;
            context.fill(x - 1, y - 1, right + 1, y, color);
            context.fill(x - 1, bottom, right + 1, bottom + 1, color);
            context.fill(x - 1, y, x, bottom, color);
            context.fill(right, y, right + 1, bottom, color);
            if (!chosen) continue;
            for (int[] h : corners(box)) {                  // corner handles: drag one to resize
                context.fill(h[0] - HANDLE - 1, h[1] - HANDLE - 1, h[0] + HANDLE + 1, h[1] + HANDLE + 1, 0xFF000000);
                context.fill(h[0] - HANDLE, h[1] - HANDLE, h[0] + HANDLE, h[1] + HANDLE, 0xFFFFFFFF);
            }
            if (item.getKey().equals(resizing)) {
                String pct = Math.round(profile.layoutFor(resizing).scale() * 100) + "%";
                int tw = textRenderer.getWidth(pct);
                int tx = Math.clamp(x + box.width / 2 - tw / 2, 2, Math.max(2, width - tw - 2));
                int ty = y - 14 < 2 ? bottom + 5 : y - 14;
                context.fill(tx - 3, ty - 2, tx + tw + 3, ty + 10, 0xC0000000);
                context.drawText(textRenderer, pct, tx, ty, 0xFFFFFFFF, false);
            }
        }
        nameTag(context, mouseX, mouseY);
        if (dragging != null) {                             // alignment guides
            if (guideX >= 0) context.fill(guideX, 0, guideX + 1, height, GUIDE);
            if (guideY >= 0) context.fill(0, guideY, width, guideY + 1, GUIDE);
            if (guideCentreX || guideCentreY) {
                String t = guideCentreX && guideCentreY ? "Centered" : guideCentreX ? "Centered left-right" : "Centered up-down";
                int tw = textRenderer.getWidth(t), tx = width / 2 - tw / 2, ty = 6;
                context.fill(tx - 4, ty - 3, tx + tw + 4, ty + 11, 0xC0000000);
                context.drawText(textRenderer, t, tx, ty, GUIDE, false);
            }
        }
        if (note != null && dragging == null) {
            if (System.nanoTime() - noteAt > 1_600_000_000L) note = null;
            else {
                int tw = MenuStyle.sharpWidth(note, false);
                context.fill(width / 2 - tw / 2 - 4, 3, width / 2 + tw / 2 + 4, 17, 0xC0000000);
                MenuStyle.sharpText(context, note, width / 2, 6, 0xFFFFFFFF, false, false, true);
            }
        }
        // Theme-font text goes through MenuStyle.sharpText: the same drawing as before at GUI scale 1 / 2, sharp at 3 / 4
        if (bounds.isEmpty()) MenuStyle.sharpText(context, "No HUD modules are switched on. Turn some on in Modules.",
                width / 2, height / 2 - 4, 0xFFFFFFFF, false, true, true);
        MenuStyle.sharpText(context,
                "Drag to move  \u00b7  drag a corner, scroll or - / + to resize  \u00b7  pink lines show when it is centered or lined up",
                width / 2, height - 42, 0xFFFFFFFF, false, true, true);
        MenuStyle.sharpText(context, "Arrow keys move it by 1, with Shift by 10  \u00b7  Ctrl+Z to undo, Ctrl+Y to redo",
                width / 2, height - 53, 0xFFFFFFFF, false, true, true);
        String label = selected == null ? "Click a widget to select it"
                : "Size " + Math.round(profile.layoutFor(selected).scale() * 100) + "%";
        MenuStyle.sharpText(context, label, width / 2 + 114, height - 22, 0xFFFFFFFF, false, true, false);
        super.render(context, mouseX, mouseY, delta);
        if (sharpDone) MenuStyle.sharpText(context, DONE, width / 2, height - 28 + 6, 0xFFFFFFFF, false, true, true);
    }

    /** The name of the selected element with its "Reset", above it or where there is room; not while it is dragged. */
    private void nameTag(DrawContext context, int mouseX, int mouseY) {
        resetBox = tagBox = null;
        Rectangle b = selected == null || dragging != null || resizing != null ? null : bounds.get(selected);
        if (b == null) return;
        String name = HudEditSession.name(selected);
        int nw = MenuStyle.sharpWidth(name, false), rw = MenuStyle.sharpWidth("Reset", false) + 8, w = nw + rw + 11, h = 15;
        int gap = HANDLE + 3, mid = Math.clamp(b.x + b.width / 2 - w / 2, 2, Math.max(2, width - w - 2));
        int side = Math.clamp(b.y + b.height / 2 - h / 2, 2, Math.max(2, height - h - 2));
        int[][] spots = {{mid, b.y - h - gap}, {mid, b.y + b.height + gap}, {b.x + b.width + gap, side}, {b.x - w - gap, side}};
        Rectangle at = null;
        for (int[] p : spots) {                              // the first one on the screen that covers no other element
            Rectangle r = new Rectangle(p[0], p[1], w, h);
            if (p[0] < 2 || p[1] < 2 || p[0] + w > width - 2 || p[1] + h > height - 2) continue;
            if (at == null) at = r;
            if (bounds.values().stream().noneMatch(r::intersects)) { at = r; break; }
        }
        int x = at == null ? mid : at.x, y = at == null ? Math.max(2, b.y + gap) : at.y;   // as big as the screen: on the element itself
        context.fill(x, y, x + w, y + h, 0xC0000000);
        if (at != null) tagBox = new Rectangle(x, y, w, h);
        MenuStyle.sharpText(context, name, x + 5, y + 4, 0xFFFFFFFF, false, false, false);
        boolean can = !profile.layoutFor(selected).atDefault();
        Rectangle r = new Rectangle(x + w - rw - 2, y + 2, rw, h - 4);
        boolean over = can && r.contains(mouseX, mouseY);
        context.fill(r.x, r.y, r.x + r.width, r.y + r.height, over ? 0xFFAB78FF : can ? 0x40FFFFFF : 0x18FFFFFF);
        MenuStyle.sharpText(context, "Reset", r.x + 4, y + 4, over ? 0xFF17101E : can ? 0xFFFFFFFF : 0x80FFFFFF, false, false, false);
        if (can) resetBox = r;
    }

    @Override public boolean mouseClicked(Click click, boolean doubleClick) {
        if (super.mouseClicked(click, doubleClick)) return true;
        if (click.button() != 0) return false;
        if (selected != null && resetBox != null && resetBox.contains(click.x(), click.y())) {
            reset(selected);
            resetBox = null;
            return true;
        }
        if (tagBox != null && tagBox.contains(click.x(), click.y()) && !onHandle(click.x(), click.y())
                && widgetAt(click.x(), click.y()) == null) return true;
        if (onHandle(click.x(), click.y())) {
            Rectangle b = bounds.get(selected);
            before = profile.layoutFor(selected).place();
            resizing = selected;
            resizeScale = profile.layoutFor(selected).scale();
            resizeCx = b.getCenterX();
            resizeCy = b.getCenterY();
            resizeDist = Math.max(4, Math.hypot(click.x() - resizeCx, click.y() - resizeCy));
            return true;
        }
        for (var item : bounds.sequencedEntrySet().reversed()) {
            var box = item.getValue();
            if (!box.contains(click.x(), click.y())) continue;
            dragging = item.getKey();
            selected = dragging;
            dragBounds = box;
            before = profile.layoutFor(dragging).place();
            offsetX = (int) click.x() - box.x;
            offsetY = (int) click.y() - box.y;
            return true;
        }
        selected = null;
        return false;
    }

    @Override public boolean mouseDragged(Click click, double deltaX, double deltaY) {
        if (resizing != null) {
            // gentle: 100% of size per 160 GUI px moved away from (or toward) the element's centre, in 5% steps
            double d = Math.hypot(click.x() - resizeCx, click.y() - resizeCy);
            float next = Math.clamp(Math.round((resizeScale + (d - resizeDist) / 160.0) * 20f) / 20f, MIN_SCALE, MAX_SCALE);
            var layout = profile.layoutFor(resizing);
            if (next != layout.scale()) { layout.setScale(next); dirty = true; }
            return true;
        }
        if (dragging == null) return super.mouseDragged(click, deltaX, deltaY);
        int x = Math.clamp((int) click.x() - offsetX, 0, Math.max(0, width - dragBounds.width));
        int y = Math.clamp((int) click.y() - offsetY, 0, Math.max(0, height - dragBounds.height));
        int w = dragBounds.width, h = dragBounds.height;
        guideX = guideY = -1;
        guideCentreX = guideCentreY = false;
        // line up with the middle of the screen first, then with the other elements (their middles and edges)
        if (Math.abs(x + w / 2 - width / 2) <= SNAP) { x = (width - w) / 2; guideX = width / 2; guideCentreX = true; }
        if (Math.abs(y + h / 2 - height / 2) <= SNAP) { y = (height - h) / 2; guideY = height / 2; guideCentreY = true; }
        for (var item : bounds.entrySet()) {
            if (item.getKey().equals(dragging)) continue;
            Rectangle o = item.getValue();
            if (guideX < 0) {
                int oc = o.x + o.width / 2;
                if (Math.abs(x + w / 2 - oc) <= SNAP) { x = oc - w / 2; guideX = oc; }
                else if (Math.abs(x - o.x) <= SNAP) { x = o.x; guideX = o.x; }
                else if (Math.abs(x + w - (o.x + o.width)) <= SNAP) { x = o.x + o.width - w; guideX = o.x + o.width; }
            }
            if (guideY < 0) {
                int oc = o.y + o.height / 2;
                if (Math.abs(y + h / 2 - oc) <= SNAP) { y = oc - h / 2; guideY = oc; }
                else if (Math.abs(y - o.y) <= SNAP) { y = o.y; guideY = o.y; }
                else if (Math.abs(y + h - (o.y + o.height)) <= SNAP) { y = o.y + o.height - h; guideY = o.y + o.height; }
            }
        }
        x = Math.clamp(x, 0, Math.max(0, width - w));
        y = Math.clamp(y, 0, Math.max(0, height - h));
        var layout = profile.layoutFor(dragging);
        if (guideCentreX) layout.centre(guideCentreY, y, height);   // a real centre anchor: stays centred at any size
        else layout.dragTo(x, y, width, height, w, h, guideY >= 0 || guideX >= 0 ? 0 : 12);
        dirty = true;
        return true;
    }

    @Override public boolean mouseReleased(Click click) {
        if (resizing == null && dragging == null) return super.mouseReleased(click);
        finish();
        return true;
    }

    /** Ends a drag or resize: one step to undo, however far it went. */
    private void finish() {
        String id = resizing != null ? resizing : dragging;
        if (id == null) return;
        if (before != null && !before.equals(profile.layoutFor(id).place())) remember(id, before, null);
        before = null;
        resizing = dragging = null;
        guideX = guideY = -1;
        guideCentreX = guideCentreY = false;
        save();
    }

    private void save() {
        if (!dirty) return;
        profileStore.save();
        dirty = false;
    }

    @Override public void removed() {
        finish();                                        // closed in the middle of a drag
        save();
        HudEditSession.end();
        super.removed();
    }

    @Override public void close() {
        save();
        if (client != null) client.setScreen(parent);
    }
}
