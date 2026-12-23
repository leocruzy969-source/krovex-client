package com.krovex.client.features;

import com.krovex.client.KrovexConfigPaths;
import com.krovex.client.config.ConfigFiles;
import com.krovex.client.visuals.Puddles;
import com.krovex.theme.json.Json;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Waypoints module: press B (a normal KeyBinding) to mark where you stand; a "Death" point is added when you die. Points
 * are kept per world / server and per dimension in config/krovex-client/waypoints.json and drawn on the HUD as a small
 * marker with the name and distance, projected with the matrices of the last world frame (Puddles.project).
 */
public final class Waypoints {
    private Waypoints() {}

    public static final String ID = "waypoints";
    public static KeyBinding KEY;

    /** colour = 0 for the theme colour, else 0xRRGGBB. */
    public record Point(String name, int x, int y, int z, String dim, boolean death, int colour) {
        public Point(String name, int x, int y, int z, String dim, boolean death) { this(name, x, y, z, dim, death, 0); }
        Point withName(String n) { return new Point(n, x, y, z, dim, death, colour); }
        Point withColour(int c) { return new Point(name, x, y, z, dim, death, c); }
    }

    /** The colours a waypoint can have (0 = theme colour). */
    public static final int[] COLOURS = {0, 0xFF5A5A, 0xFFA24C, 0xFFE15A, 0x6EE77A, 0x4FD8E8, 0x5A8CFF, 0xC77DFF, 0xFF7AC8, 0xFFFFFF};

    private static Map<String, List<Point>> all;
    private static boolean wasDead;

    public static void register(KeyBinding.Category category) {
        KEY = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.krovex-client.waypoint", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_B, category));
    }

    private static Path file() { return KrovexConfigPaths.configDir().resolve("waypoints.json"); }

    /** "sp:<world>" or "mp:<address>", or null outside a world. */
    private static String worldKey() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null) return null;
        if (mc.isIntegratedServerRunning() && mc.getServer() != null) return "sp:" + mc.getServer().getSaveProperties().getLevelName();
        var entry = mc.getCurrentServerEntry();
        return entry == null ? "mp:unknown" : "mp:" + entry.address.toLowerCase(java.util.Locale.ROOT);
    }

    public static String currentDim() { return dim(); }

    private static String dim() {
        MinecraftClient mc = MinecraftClient.getInstance();
        return mc.world == null ? "" : mc.world.getRegistryKey().getValue().toString();
    }

    @SuppressWarnings("unchecked")
    private static synchronized Map<String, List<Point>> data() {
        if (all != null) return all;
        all = new LinkedHashMap<>();
        try {
            if (Files.exists(file())) {
                Map<String, Object> raw = Json.parseObject(ConfigFiles.readText(file()));
                boolean skipped = false;
                for (var e : raw.entrySet()) {
                    List<Point> list = new ArrayList<>();
                    if (e.getValue() instanceof List<?> l) for (Object o : l) if (o instanceof Map<?, ?> m) {
                        Map<String, Object> p = (Map<String, Object>) m;
                        list.add(new Point(String.valueOf(p.getOrDefault("name", "Waypoint")), num(p, "x"), num(p, "y"), num(p, "z"),
                                String.valueOf(p.getOrDefault("dim", "minecraft:overworld")), Boolean.TRUE.equals(p.get("death")), num(p, "colour")));
                    }
                    if (!(e.getValue() instanceof List<?> l) || l.size() != list.size()) skipped = true;
                    all.put(e.getKey(), list);
                }
                if (skipped) ConfigFiles.keepBroken(file(), new IllegalArgumentException("some waypoints in it are not readable"));
            }
        } catch (IOException | RuntimeException e) {   // unreadable file: none for now, the file itself is kept
            ConfigFiles.keepBroken(file(), e);
            all = new LinkedHashMap<>();
        }
        return all;
    }

    private static int num(Map<String, Object> m, String k) { return m.get(k) instanceof Number n ? n.intValue() : 0; }

    private static synchronized void save() {
        Map<String, Object> out = new LinkedHashMap<>();
        for (var e : data().entrySet()) {
            List<Object> l = new ArrayList<>();
            for (Point p : e.getValue()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("name", p.name()); m.put("x", p.x()); m.put("y", p.y()); m.put("z", p.z()); m.put("dim", p.dim());
                if (p.death()) m.put("death", true);
                if (p.colour() != 0) m.put("colour", p.colour());
                l.add(m);
            }
            out.put(e.getKey(), l);
        }
        ConfigFiles.save(file(), Json.write(out, true));      // a small file, written at once: two quick saves stay in order
    }

    /** The waypoints of the world you are in (all dimensions). */
    public static List<Point> here() {
        String key = worldKey();
        return key == null ? List.of() : data().computeIfAbsent(key, k -> new ArrayList<>());
    }

    public static void addHere(String name, boolean death) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || worldKey() == null) return;
        List<Point> list = here();
        if (death) list.removeIf(Point::death);                       // keep only the latest death point
        if (name == null) {
            int n = 1;
            for (Point p : list) if (!p.death()) n++;
            name = "Waypoint " + n;
        }
        var pos = mc.player.getBlockPos();
        list.add(new Point(name, pos.getX(), pos.getY(), pos.getZ(), dim(), death));
        save();
        if (!death) mc.inGameHud.setOverlayMessage(Text.literal("Added " + name + (StreamerMode.hidesCoords() ? "" : " at " + pos.getX() + " " + pos.getY() + " " + pos.getZ())), false);
    }

    /** Renames the i-th waypoint of this world (blank names are kept as they were). */
    public static void rename(int i, String name) {
        List<Point> list = here();
        if (i < 0 || i >= list.size() || name == null || name.isBlank() || name.equals(list.get(i).name())) return;
        list.set(i, list.get(i).withName(name.strip()));
        save();
    }

    public static void setColour(int i, int colour) {
        List<Point> list = here();
        if (i < 0 || i >= list.size()) return;
        list.set(i, list.get(i).withColour(colour));
        save();
    }

    public static void delete(int i) {
        List<Point> list = here();
        if (i < 0 || i >= list.size()) return;
        list.remove(i);
        save();
    }

    /** The colour a point is drawn in (0xRRGGBB). */
    public static int colourOf(Point p) {
        if (p.colour() != 0) return p.colour();
        return p.death() ? 0xFF5A5A : ModuleColour.accent(ID, Features.accentBright()) & 0xFFFFFF;
    }

    public static void deleteNearest() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) return;
        Point best = null;
        double bestD = Double.MAX_VALUE;
        for (Point p : here()) {
            if (!p.dim().equals(dim())) continue;
            double d = mc.player.squaredDistanceTo(p.x() + .5, p.y(), p.z() + .5);
            if (d < bestD) { bestD = d; best = p; }
        }
        if (best == null) { mc.inGameHud.setOverlayMessage(Text.literal("No waypoints here"), false); return; }
        here().remove(best);
        save();
        mc.inGameHud.setOverlayMessage(Text.literal("Deleted " + best.name()), false);
    }

    public static void clearWorld() {
        here().clear();
        save();
        MinecraftClient.getInstance().inGameHud.setOverlayMessage(Text.literal("Deleted all waypoints in this world"), false);
    }

    public static void tick(MinecraftClient mc) {
        if (mc.player == null) { wasDead = false; return; }
        boolean on = Features.on(ID);
        while (KEY != null && KEY.wasPressed()) if (on && mc.currentScreen == null) mc.setScreen(new com.krovex.client.gui.kx.screens.KxWaypointsScreen(null));
        boolean dead = mc.player.isDead() || mc.player.getHealth() <= 0;
        if (dead && !wasDead && on && Features.flag(ID, "death", true)) addHere("Death", true);
        wasDead = dead;
    }

    /** A waypoint's marker: the diamond with its name and distance under it, at screen point x, y. */
    public static void marker(DrawContext ctx, int x, int y, String label, int colour) {
        MinecraftClient mc = MinecraftClient.getInstance();
        int tw = mc.textRenderer.getWidth(label);
        for (int i = 0; i < 4; i++) ctx.fill(x - i, y - 7 + i, x + i + 1, y - 6 + i, 0xFF000000 | colour);
        for (int i = 0; i < 3; i++) ctx.fill(x - (2 - i), y - 3 + i, x + (2 - i) + 1, y - 2 + i, 0xFF000000 | colour);
        int bx = x - tw / 2 - 3, by = y + 1;
        ctx.fill(bx, by, bx + tw + 6, by + 11, 0xA0000000);
        ctx.fill(bx, by + 10, bx + tw + 6, by + 11, 0xFF000000 | colour);
        ctx.drawText(mc.textRenderer, label, bx + 3, by + 1, 0xFFFFFFFF, false);
    }

    /** Draws the markers (from the HUD overlay, GUI coordinates). */
    public static void render(DrawContext ctx) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.world == null || !Features.on(ID)) return;
        List<Point> list = here();
        if (list.isEmpty()) return;
        int sw = ctx.getScaledWindowWidth(), sh = ctx.getScaledWindowHeight();
        double max = Features.value(ID, "range", 0);
        boolean showDist = Features.flag(ID, "distance", true);
        float[] s = new float[2];
        var cam = Puddles.cameraPos();
        String dim = dim();
        boolean deaths = Features.flag(ID, "death", true);
        for (Point p : list) {
            if (!p.dim().equals(dim)) continue;
            if (p.death() && !deaths) continue;                          // death waypoints switched off: hide the old one too
            double px = p.x() + .5, py = p.y() + 1.2, pz = p.z() + .5;
            double dist = Math.sqrt(mc.player.squaredDistanceTo(px, p.y(), pz));
            if (max > 0 && dist > max) continue;
            // far points are pulled in along the view ray so they stay inside the projection's far plane
            double dx = px - cam.x, dy = py - cam.y, dz = pz - cam.z, len = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (len > 200) { double k = 200 / len; px = cam.x + dx * k; py = cam.y + dy * k; pz = cam.z + dz * k; }
            if (!Puddles.project(px, py, pz, s)) continue;
            int x = Math.round(s[0] * sw), y = Math.round(s[1] * sh);
            if (x < -50 || y < -20 || x > sw + 50 || y > sh + 20) continue;
            String label = p.name() + (showDist ? "  " + (dist < 1000 ? Math.round(dist) + "m" : String.format(java.util.Locale.ROOT, "%.1fkm", dist / 1000)) : "");
            marker(ctx, x, y, label, colourOf(p));
        }
    }
}
