package com.krovex.client.gui.kx.screens;

import com.krovex.client.features.Waypoints;
import com.krovex.client.gui.kx.Kx;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.HashMap;
import java.util.Map;

/**
 * The Waypoints menu (key B, or "Open waypoints menu" in the module settings): every waypoint of the world you are in,
 * a name box + "Set here" to add one where you stand, and per waypoint a colour dot (click = next colour), its name
 * (click to rename, saved when you click away or press Enter), coordinates, distance, dimension and delete.
 */
public final class KxWaypointsScreen extends Screen {
    private static final String NEW = "wpm-new";
    private final Screen back;
    private final long openedAt = System.nanoTime();
    private final Map<Integer, String> names = new HashMap<>();
    private String newName = "";
    private float scroll;

    public KxWaypointsScreen(Screen back) {
        super(Text.literal("Waypoints"));
        this.back = back;
    }

    @Override
    public void render(DrawContext context, int mx, int my, float delta) {
        KxHost.render(this, context, mx, my, 900f, this::ui);
    }

    private void ui() {
        MinecraftClient mc = MinecraftClient.getInstance();
        float t = (System.nanoTime() - openedAt) / 1e9f;
        float pw = Math.min(760, Kx.W - 60), ph = Math.min(620, Kx.H - 60);
        float px = (Kx.W - pw) / 2, py = (Kx.H - ph) / 2, pad = 26;
        Kx.rect(0, 0, Kx.W, Kx.H, 0, 0x66000000);
        Kx.enter(t, .3f, 8, .98f, px + pw / 2, py + ph / 2);
        Kx.rect(px, py, pw, ph, 20, 0xEE120A22);
        Kx.outline(px, py, pw, ph, 20, 1, 0x33FFFFFF);
        float x = px + pad, y = py + pad, w = pw - pad * 2;

        Kx.text("WAYPOINTS", x, y + 16, 16, 800, 0xFFFFFFFF);
        String hint = "B or Esc to close";
        Kx.text(hint, x + w - Kx.textW(hint, 11, 600), y + 16, 11, 600, 0x80FFFFFF);
        y += 34;
        boolean inWorld = mc.player != null && mc.world != null;
        String where = inWorld
                ? "You are at " + com.krovex.client.features.StreamerMode.coords(mc.player.getBlockX() + " " + mc.player.getBlockY() + " " + mc.player.getBlockZ()) + "  ·  " + dimName(Waypoints.currentDim())
                : "Join a world to use waypoints.";
        Kx.text(where, x, y + 5, 12, 500, 0xB3FFFFFF);      // clear of the name box below
        y += 30;

        // ---- new waypoint
        float bw = 150;
        newName = Kx.field(NEW, newName, "Name (optional)", x, y, w - bw - 12, 46, 14, null, 32);
        if (KxHost.btn("wpm-add", "Set here", x + w - bw, y, bw, 46, true, inWorld)) add();
        y += 46 + 20;

        // ---- list
        var list = Waypoints.here();
        Kx.text("In this world (" + list.size() + ")", x, y + 12, 13, 800, 0xFFFFFFFF);
        if (!list.isEmpty()) {
            String del = "Delete all";
            if (Kx.pill("wpm-clear", del, x + w - 110, y - 4, 110, 30, Kx.Pill.GLASS)) {
                Kx.confirmDanger("Delete all waypoints?", "Every waypoint in this world will be deleted.", "Yes, delete", () -> { names.clear(); Waypoints.clearWorld(); });
            }
        }
        y += 30;
        float listY = y, listH = py + ph - pad - 46 - 14 - y, rowH = 60;
        if (list.isEmpty()) {
            Kx.text(inWorld ? "None yet: type a name above and press Set here." : "", x, y + 16, 12, 500, 0x99FFFFFF);
        } else {
            float content = list.size() * rowH;
            float max = Math.max(0, content - listH);
            scroll = Math.max(0, Math.min(max, scroll - Kx.wheel("wpm-list", x, listY, w, listH) * 40));
            Kx.clip(x - 4, listY, w + 8, listH);
            float ry = listY - scroll;
            for (int i = 0; i < list.size(); i++, ry += rowH) {
                if (ry + rowH < listY || ry > listY + listH) continue;
                if (row(mc, list.get(i), i, x, ry, w, rowH - 8)) break;
            }
            Kx.unclip();
            if (max > 0) {
                float bh = Math.max(30, listH * listH / content), by = listY + (listH - bh) * (scroll / max);
                Kx.rect(x + w + 8, by, 4, bh, 2, 0x55FFFFFF);
            }
        }

        if (KxHost.btn("wpm-done", "Done", x, py + ph - pad - 46, w, 46, false, true)) close();
        Kx.endEnter();
    }

    /** One waypoint row; true when it was deleted (stop drawing this frame). */
    private boolean row(MinecraftClient mc, Waypoints.Point p, int i, float x, float y, float w, float h) {
        Kx.glass(x, y, w, h, 14);
        int col = Waypoints.colourOf(p);
        float dot = 26, dx = x + 12, dy = y + (h - dot) / 2;
        Kx.rectRaw(dx, dy, dot, dot, 13, Kx.solid(0xFF000000 | col));
        Kx.outline(dx, dy, dot, dot, 13, 1, 0x66FFFFFF);
        if (Kx.area("wpm-col-" + i, dx, dy, dot, dot)) {
            int[] cs = Waypoints.COLOURS;
            int at = 0;
            for (int k = 0; k < cs.length; k++) if (cs[k] == p.colour()) at = k;
            Waypoints.setColour(i, cs[(at + 1) % cs.length]);
        }
        String fid = "wpm-name-" + i;
        String cur = names.getOrDefault(i, p.name());
        float fx = dx + dot + 12, fw = Math.min(260, w * .4f);
        String nv = Kx.field(fid, cur, "Name", fx, y + (h - 36) / 2, fw, 36, 18, null, 32);
        if (Kx.focused(fid)) names.put(i, nv);
        else if (names.containsKey(i)) Waypoints.rename(i, names.remove(i));

        float ix = fx + fw + 16;
        Kx.text(com.krovex.client.features.StreamerMode.coords(p.x() + " " + p.y() + " " + p.z()), ix, y + 14, 13, 700, 0xFFFFFFFF);
        String sub = dimName(p.dim());
        if (mc.player != null && p.dim().equals(Waypoints.currentDim())) {
            double d = Math.sqrt(mc.player.squaredDistanceTo(p.x() + .5, p.y(), p.z() + .5));
            sub = Math.round(d) + " m away  ·  " + sub;
        }
        if (p.death()) sub = "Death point  ·  " + sub;
        Kx.text(Kx.fit(sub, x + w - 12 - 40 - 10 - ix, 11, 500), ix, y + 32, 11, 500, 0x99FFFFFF);

        if (Kx.pill("wpm-del-" + i, "✕", x + w - 12 - 40, y + (h - 34) / 2, 40, 34, Kx.Pill.GLASS)) {
            names.clear();
            Waypoints.delete(i);
            return true;
        }
        return false;
    }

    private static String dimName(String id) {
        if (id == null || id.isEmpty()) return "";
        return switch (id) {
            case "minecraft:overworld" -> "Overworld";
            case "minecraft:the_nether" -> "Nether";
            case "minecraft:the_end" -> "End";
            default -> id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
        };
    }

    private void add() {
        String n = newName.strip();
        Waypoints.addHere(n.isEmpty() ? null : n, false);
        newName = "";
        Kx.clearFocus();
        scroll = Float.MAX_VALUE;   // clamped next frame: shows the new one at the bottom
    }

    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }
    @Override public void close() { if (client != null) client.setScreen(back); }
    @Override public boolean mouseClicked(Click click, boolean doubled) { return KxHost.click(click); }
    @Override public boolean mouseReleased(Click click) { return KxHost.release(click); }
    @Override public boolean mouseScrolled(double x, double y, double h, double v) { return KxHost.scroll(v); }
    @Override public boolean mouseDragged(Click click, double dx, double dy) { return true; }
    @Override public boolean charTyped(CharInput input) { return KxHost.chars(input); }

    @Override
    public boolean keyPressed(KeyInput input) {
        int k = input.key();
        if ((k == GLFW.GLFW_KEY_ENTER || k == GLFW.GLFW_KEY_KP_ENTER) && Kx.focused(NEW)) { add(); return true; }
        // B closes the menu again, unless you are typing a name
        if (Waypoints.KEY != null && Waypoints.KEY.matchesKey(input) && !Kx.hasFocus()) { close(); return true; }
        return KxHost.key(input, this::close);
    }

    @Override public boolean shouldPause() { return false; }
}
