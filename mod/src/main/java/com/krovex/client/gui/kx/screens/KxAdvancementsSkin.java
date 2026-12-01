package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.kx.Kx;
import net.minecraft.advancement.AdvancementDisplay;
import net.minecraft.advancement.AdvancementEntry;
import net.minecraft.advancement.AdvancementProgress;
import net.minecraft.advancement.PlacedAdvancement;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ClickableWidget;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Krovex Advancements (design/new-screens/Advancements.dc.html), painted over vanilla's AdvancementsScreen. The tree is
 * vanilla's: the same advancements, the positions vanilla's positioner gave them (AdvancementDisplay x / y), the same
 * visibility rule (hidden ones show once done), drag to scroll, tabs select vanilla's tab (which tells the server). The
 * look is the design's: root tabs as chips, glass node tiles (accent when done), elbow connector lines, a detail card.
 */
public final class KxAdvancementsSkin {
    private KxAdvancementsSkin() {}

    public static boolean handles(Screen s) { return s != null && s.getClass() == net.minecraft.client.gui.screen.advancement.AdvancementsScreen.class; }

    private static final float SX = 92, SY = 70, NODE = 54;
    private static final class State { AdvancementEntry tab; float ox = 40, oy = 40, lastMx, lastMy; PlacedAdvancement hover; }
    private static final Map<Screen, State> STATE = new WeakHashMap<>();

    public static void draw(Screen s, float age) {
        MinecraftClient mc = MinecraftClient.getInstance();
        State st = STATE.computeIfAbsent(s, k -> new State());
        Kx.rect(0, 0, Kx.W, Kx.H, 0, 0xFF12072B);
        Kx.blob(Kx.W / 2, Kx.H / 2 - 40, 420, 90, 0x59E879F9);
        float pw = Math.min(960, Kx.W - 80), ph = Math.min(640, Kx.H - 80), pad = 26, px = (Kx.W - pw) / 2, py = (Kx.H - ph) / 2;
        Kx.enter(age, .5f, 12, .97f, px + pw / 2, py + ph / 2);
        KxHost.panel(px, py, pw, ph);
        float x = px + pad, y = py + pad, w = pw - 2 * pad;
        KxHost.title(s.getTitle().getString(), "What you have done in this world", x, y);
        ClickableWidget done = KxHost.find(s, "gui.done");
        if (KxHost.btn("adv-done", "Done", x + w - 140, y + 4, 140, 46, true, true)) {
            if (done != null) KxHost.press(done); else KxHost.later(s::close);
        }
        y += 54 + 14;
        var handler = mc.getNetworkHandler() == null ? null : mc.getNetworkHandler().getAdvancementHandler();
        if (handler == null) { Kx.endEnter(); return; }
        var tree = handler.getManager();
        @SuppressWarnings("unchecked")
        Map<AdvancementEntry, AdvancementProgress> progress = KxHost.field(handler, Map.class);
        List<PlacedAdvancement> roots = new ArrayList<>();
        for (PlacedAdvancement r : tree.getRoots()) if (r.getAdvancementEntry().value().display().isPresent()) roots.add(r);
        if (roots.isEmpty()) {
            Kx.textC("No advancements yet", x + w / 2, y + 80, 15, 700, 0xFFD6CCF7, Kx.Font.BODY);
            Kx.endEnter();
            return;
        }
        if (st.tab == null) {
            AdvancementEntry sel = KxHost.field(handler, AdvancementEntry.class);
            st.tab = sel != null ? sel : roots.get(0).getAdvancementEntry();
        }
        // ---- tabs
        float tx = x;
        PlacedAdvancement root = roots.get(0);
        for (PlacedAdvancement r : roots) {
            AdvancementDisplay d = r.getAdvancementEntry().value().display().get();
            String name = d.getTitle().getString();
            float tw = Kx.textW(name, 13, 700) + 32;
            if (tx + tw > x + w) break;
            boolean on = r.getAdvancementEntry().equals(st.tab);
            if (on) root = r;
            String id = "adv-tab-" + r.getAdvancementEntry().id();
            boolean over = Kx.hover(id, tx, y, tw, 36);
            Kx.box(tx, y, tw, 36, 8, on ? Kx.grad(145, 0xFFA78BFA, 0xFF7C3AED) : Kx.solid(over ? 0xD82A1560 : 0xB81A0B3D), 1, 0x33FFFFFF);
            Kx.textC(name, tx + tw / 2, y + 10, 13, 700, 0xFFFFFFFF, Kx.Font.BODY);
            if (Kx.area(id, tx, y, tw, 36) && !on) {
                st.tab = r.getAdvancementEntry();
                st.ox = 40; st.oy = 40;
                handler.selectTab(r.getAdvancementEntry(), true);
            }
            tx += tw + 8;
        }
        y += 36 + 14;
        // ---- canvas
        float cx = x, cy = y, cw = w, ch = py + ph - pad - y;
        Kx.glass(cx, cy, cw, ch, 22);
        String cid = "adv-canvas";
        Kx.hover(cid, cx, cy, cw, ch);
        Kx.clicked(cid, cx, cy, cw, ch);
        if (Kx.dragging(cid)) { st.ox += Kx.mx - st.lastMx; st.oy += Kx.my - st.lastMy; }
        st.lastMx = Kx.mx;
        st.lastMy = Kx.my;
        List<PlacedAdvancement> nodes = new ArrayList<>();
        collect(root, progress, nodes);
        float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (PlacedAdvancement n : nodes) {
            AdvancementDisplay d = n.getAdvancementEntry().value().display().get();
            minX = Math.min(minX, d.getX()); maxX = Math.max(maxX, d.getX()); minY = Math.min(minY, d.getY()); maxY = Math.max(maxY, d.getY());
        }
        float treeW = (maxX - minX) * SX + NODE, treeH = (maxY - minY) * SY + NODE;
        st.ox = Math.clamp(st.ox, Math.min(40, cw - treeW - 40), 40);
        st.oy = Math.clamp(st.oy, Math.min(30, ch - 90 - treeH - 30), 30);
        float bx = cx + st.ox - minX * SX, by = cy + st.oy - minY * SY;
        Kx.clip(cx + 2, cy + 2, cw - 4, ch - 4);
        for (PlacedAdvancement n : nodes) {               // connectors first (parent right edge -> child left edge, elbow)
            PlacedAdvancement p = n.getParent();
            if (p == null || !nodes.contains(p)) continue;
            AdvancementDisplay a = p.getAdvancementEntry().value().display().get(), b = n.getAdvancementEntry().value().display().get();
            float x1 = bx + a.getX() * SX + NODE, y1 = by + a.getY() * SY + NODE / 2, x2 = bx + b.getX() * SX, y2 = by + b.getY() * SY + NODE / 2;
            float mid = (x1 + x2) / 2;
            int col = 0x59FFFFFF;
            Kx.rect(x1, y1 - 1, mid - x1 + 1, 2, 0, col);
            Kx.rect(mid - 1, Math.min(y1, y2) - 1, 2, Math.abs(y2 - y1) + 2, 0, col);
            Kx.rect(mid, y2 - 1, x2 - mid, 2, 0, col);
        }
        st.hover = null;
        for (PlacedAdvancement n : nodes) {
            AdvancementDisplay d = n.getAdvancementEntry().value().display().get();
            float nx = bx + d.getX() * SX, ny = by + d.getY() * SY;
            boolean got = done(progress, n);
            boolean over = Kx.hover("adv-n-" + n.getAdvancementEntry().id(), nx, ny, NODE, NODE);
            if (over) st.hover = n;
            float r = d.getFrame() == net.minecraft.advancement.AdvancementFrame.CHALLENGE ? 27 : d.getFrame() == net.minecraft.advancement.AdvancementFrame.GOAL ? 22 : 16;
            if (got) {
                Kx.shadow(nx, ny, NODE, NODE, r, 0, 18, 0xB3A78BFA);
                Kx.box(nx, ny, NODE, NODE, r, Kx.grad(145, 0xFFC4B5FD, 0xFF7C3AED), 1, 0x59FFFFFF);
            } else Kx.box(nx, ny, NODE, NODE, r, Kx.solid(0xB31A0B3D), 1, 0x59FFFFFF);
            if (over) Kx.outline(nx - 2, ny - 2, NODE + 4, NODE + 4, r + 2, 2, 0xFFFFFFFF);
            var m = Kx.c.getMatrices();
            m.pushMatrix();
            m.translate(Kx.px(nx + 11), Kx.px(ny + 11));
            m.scale(Kx.px(32) / 16f, Kx.px(32) / 16f);
            Kx.c.drawItem(d.getIcon(), 0, 0);
            m.popMatrix();
        }
        Kx.unclip();
        // ---- detail card: hovered node, else the tab's root
        PlacedAdvancement shown = st.hover != null ? st.hover : root;
        AdvancementDisplay d = shown.getAdvancementEntry().value().display().get();
        AdvancementProgress pr = progress == null ? null : progress.get(shown.getAdvancementEntry());
        String state = done(progress, shown) ? "done" : pr != null && pr.getProgressBarFraction() != null ? pr.getProgressBarFraction().getString() + " done" : "not done yet";
        float dy = cy + ch - 18 - 64;
        Kx.glass(cx + 20, dy, cw - 40, 64, 16);
        Kx.textFit(d.getTitle().getString(), cx + 36, dy + 12, cw - 72, 14, 800, 0xFFFFFFFF, false);
        Kx.textFit(d.getDescription().getString() + " · " + state, cx + 36, dy + 36, cw - 72, 12, 500, 0xFFD6CCF7, false);
        Kx.endEnter();
    }

    private static boolean done(Map<AdvancementEntry, AdvancementProgress> progress, PlacedAdvancement n) {
        if (progress == null) return false;
        AdvancementProgress p = progress.get(n.getAdvancementEntry());
        return p != null && p.isDone();
    }

    /** Vanilla's visibility: a node shows when it is not hidden, or once it (or something under it) is done. */
    private static void collect(PlacedAdvancement n, Map<AdvancementEntry, AdvancementProgress> progress, List<PlacedAdvancement> out) {
        var d = n.getAdvancementEntry().value().display();
        if (d.isEmpty()) return;
        if (!d.get().isHidden() || anyDone(n, progress)) out.add(n);
        for (PlacedAdvancement c : n.getChildren()) collect(c, progress, out);
    }

    private static boolean anyDone(PlacedAdvancement n, Map<AdvancementEntry, AdvancementProgress> progress) {
        if (done(progress, n)) return true;
        for (PlacedAdvancement c : n.getChildren()) if (anyDone(c, progress)) return true;
        return false;
    }
}
