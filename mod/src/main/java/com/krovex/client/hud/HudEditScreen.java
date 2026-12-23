package com.krovex.client.hud;

import java.awt.Rectangle;
import java.util.LinkedHashMap;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import com.krovex.client.gui.MenuStyle;

/**
 * The live HUD editor: no backdrop, the game keeps running behind it, and every element is drawn by the real HUD code
 * (sample values where the game has nothing to show). Only the HUD modules that are switched on appear. Drag an element
 * to move it; drag one of the corner handles of the selected element (or scroll, or - / +) to resize it.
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
            save();                                          // the window can switch this config to another layout
            dragging = resizing = null;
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
        layout.setScale(next);
        dirty = true;
        save();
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
        // Theme-font text goes through MenuStyle.sharpText: the same drawing as before at GUI scale 1 / 2, sharp at 3 / 4
        if (bounds.isEmpty()) MenuStyle.sharpText(context, "No HUD modules are switched on. Turn some on in Modules.",
                width / 2, height / 2 - 4, 0xFFFFFFFF, false, true, true);
        MenuStyle.sharpText(context,
                "Drag to move  \u00b7  drag a corner, scroll or - / + to resize  \u00b7  pink lines show when it is centered or lined up",
                width / 2, height - 42, 0xFFFFFFFF, false, true, true);
        String label = selected == null ? "Click a widget to select it"
                : "Size " + Math.round(profile.layoutFor(selected).scale() * 100) + "%";
        MenuStyle.sharpText(context, label, width / 2 + 114, height - 22, 0xFFFFFFFF, false, true, false);
        super.render(context, mouseX, mouseY, delta);
        if (sharpDone) MenuStyle.sharpText(context, DONE, width / 2, height - 28 + 6, 0xFFFFFFFF, false, true, true);
    }

    @Override public boolean mouseClicked(Click click, boolean doubleClick) {
        if (super.mouseClicked(click, doubleClick)) return true;
        if (click.button() != 0) return false;
        if (onHandle(click.x(), click.y())) {
            Rectangle b = bounds.get(selected);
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
        if (resizing != null) {
            resizing = null;
            save();
            return true;
        }
        if (dragging == null) return super.mouseReleased(click);
        dragging = null;
        guideX = guideY = -1;
        guideCentreX = guideCentreY = false;
        save();
        return true;
    }

    private void save() {
        if (!dirty) return;
        profileStore.save();
        dirty = false;
    }

    @Override public void removed() {
        save();
        HudEditSession.end();
        super.removed();
    }

    @Override public void close() {
        save();
        if (client != null) client.setScreen(parent);
    }
}
