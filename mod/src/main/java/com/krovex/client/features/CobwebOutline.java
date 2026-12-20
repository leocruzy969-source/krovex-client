package com.krovex.client.features;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.menu.ModuleSpecs;
import com.krovex.client.modules.ModuleState;
import com.krovex.client.visuals.GameView;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.debug.gizmo.Gizmo;
import net.minecraft.world.debug.gizmo.GizmoDrawer;
import net.minecraft.world.debug.gizmo.GizmoDrawing;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Cobweb Outline: coloured lines (and a light fill) round the cobwebs near you, depth tested, so walls hide them.
 * Cobwebs are found chunk section by chunk section, a few per tick; a section's block palette says at once whether it can
 * hold any, so nearly all sections cost nothing. Lines between touching cobwebs are left out. The lines are only worked out
 * again when the cobwebs change or you have moved.
 */
public final class CobwebOutline {
    private CobwebOutline() {}

    public static final String ID = "cobweb-outline";

    /** The line under the module's preview. */
    public static final String NOTE = "Only cobwebs you can see: walls hide the outline. Cobwebs next to each other share one outline.";

    private static final int MAX_WEBS = 900;
    private static final int CHECKS = 16, SCANS = 4;         // per tick: sections looked at / sections read block by block
    private static final double INSET = .004;                // keeps lines and fills out of the blocks next to the cobweb
    private static final Vec3d[] NONE = {};
    private static final long[] NO_WEBS = {};

    private static final Long2ObjectOpenHashMap<long[]> found = new Long2ObjectOpenHashMap<>();
    private static World world;
    private static int cursor;
    private static boolean dirty;
    private static Vec3d builtAt = Vec3d.ZERO;
    private static double builtRange;
    private static Vec3d[] lines = NONE, quads = NONE;

    /** The module's settings, in order. */
    public static void controls(List<ModuleSpecs.Control> l) {
        l.add(new ModuleSpecs.Pick("Colour", "colour", HitColour.NAMES));
        l.add(ModuleSpecs.pickerFor("colour", HitColour.NAMES));
        l.add(new ModuleSpecs.Slider("Thickness", "thickness", 1, 8, 2.5, .5, v -> String.format(Locale.ROOT, "%.1f px", v)));
        l.add(new ModuleSpecs.Slider("Fill", "fill", 0, .5, .1, .05, v -> v < .01 ? "Off" : ModuleSpecs.pct(v)));
        l.add(new ModuleSpecs.Slider("Show up to", "range", 4, 32, 16, 1, v -> Math.round(v) + " blocks"));
    }

    /** Once at start (after the keys of the modules). */
    public static void register() {
    }

    private static int rgb() { return HitColour.colourFor(ID, (int) Math.round(Features.value(ID, "colour", 0))) & 0xFFFFFF; }

    private static int fill() { return (int) Math.round(Math.clamp(Features.value(ID, "fill", .1), 0, .5) * 255); }

    private static void clear() {
        found.clear();
        lines = quads = NONE;
        cursor = 0;
        dirty = false;
    }

    /** Every client tick, also in menus. */
    public static void tick(MinecraftClient client) {
        if (client.world != world) { world = client.world; clear(); }
        if (client.world == null || client.player == null || !Features.on(ID)) {
            if (!found.isEmpty() || lines.length > 0) clear();
            return;
        }
        double range = Math.clamp(Features.value(ID, "range", 16), 4, 32);
        Vec3d at = client.player.getEyePos();
        int r = (int) Math.ceil(range);
        BlockPos p = BlockPos.ofFloored(at);
        // the sections right around you every tick, so a cobweb placed next to you shows at once
        for (int cx = p.getX() - 5 >> 4; cx <= p.getX() + 5 >> 4; cx++)
            for (int cy = p.getY() - 5 >> 4; cy <= p.getY() + 5 >> 4; cy++)
                for (int cz = p.getZ() - 5 >> 4; cz <= p.getZ() + 5 >> 4; cz++) scan(cx, cy, cz);
        // the rest in turns
        int x0 = p.getX() - r >> 4, y0 = p.getY() - r >> 4, z0 = p.getZ() - r >> 4;
        int nx = (p.getX() + r >> 4) - x0 + 1, ny = (p.getY() + r >> 4) - y0 + 1, nz = (p.getZ() + r >> 4) - z0 + 1, total = nx * ny * nz;
        for (int i = 0, full = 0; i < Math.min(CHECKS, total) && full < SCANS; i++) {
            if (cursor >= total) {
                cursor = 0;
                forgetFar(x0, y0, z0, nx, ny, nz);
            }
            if (scan(x0 + cursor % nx, y0 + cursor / nx % ny, z0 + cursor / (nx * ny))) full++;
            cursor++;
        }
        if (dirty || range != builtRange || !found.isEmpty() && builtAt.squaredDistanceTo(at) > 1) build(at, range);
    }

    /** Reads one section. True when it had to be read block by block. */
    private static boolean scan(int cx, int cy, int cz) {
        long key = ChunkSectionPos.asLong(cx, cy, cz);
        var chunk = world.getChunkManager().getChunk(cx, cz, ChunkStatus.FULL, false);
        int index = world.sectionCoordToIndex(cy);
        ChunkSection section = chunk == null || index < 0 || index >= chunk.getSectionArray().length ? null : chunk.getSectionArray()[index];
        if (section == null || section.isEmpty() || !section.hasAny(s -> s.isOf(Blocks.COBWEB))) {
            if (found.remove(key) != null) dirty = true;
            return false;
        }
        LongArrayList webs = new LongArrayList();
        for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++)
            if (section.getBlockState(x, y, z).isOf(Blocks.COBWEB)) webs.add(BlockPos.asLong((cx << 4) + x, (cy << 4) + y, (cz << 4) + z));
        long[] now = webs.toLongArray();
        long[] before = now.length == 0 ? found.remove(key) : found.put(key, now);
        if (!Arrays.equals(before == null ? NO_WEBS : before, now)) dirty = true;
        return true;
    }

    private static void forgetFar(int x0, int y0, int z0, int nx, int ny, int nz) {
        if (found.keySet().removeIf((long key) -> {
            int x = ChunkSectionPos.unpackX(key) - x0, y = ChunkSectionPos.unpackY(key) - y0, z = ChunkSectionPos.unpackZ(key) - z0;
            return x < 0 || y < 0 || z < 0 || x >= nx || y >= ny || z >= nz;
        })) dirty = true;
    }

    private static double distance(long web, Vec3d at) {
        double dx = BlockPos.unpackLongX(web) + .5 - at.x, dy = BlockPos.unpackLongY(web) + .5 - at.y, dz = BlockPos.unpackLongZ(web) + .5 - at.z;
        return dx * dx + dy * dy + dz * dz;
    }

    /** Works out the lines and faces on the outside of every group of touching cobwebs. */
    private static void build(Vec3d at, double range) {
        dirty = false;
        builtAt = at;
        builtRange = range;
        LongArrayList near = new LongArrayList();
        for (long[] section : found.values()) for (long web : section) if (distance(web, at) <= range * range) near.add(web);
        if (near.size() > MAX_WEBS) {                        // a whole field of them: the nearest ones
            near.sort((long a, long b) -> Double.compare(distance(a, at), distance(b, at)));
            near.size(MAX_WEBS);
        }
        if (near.isEmpty()) { lines = quads = NONE; return; }
        LongOpenHashSet set = new LongOpenHashSet(near);
        List<Vec3d> ls = new ArrayList<>(), qs = new ArrayList<>();
        int[] b = new int[3], cell = new int[3];
        double[] v = new double[3];
        for (int n = 0; n < near.size(); n++) {
            long web = near.getLong(n);
            b[0] = BlockPos.unpackLongX(web); b[1] = BlockPos.unpackLongY(web); b[2] = BlockPos.unpackLongZ(web);
            for (int a = 0; a < 3; a++) {
                int u = (a + 1) % 3, w = (a + 2) % 3;
                for (int k = 0; k < 4; k++) edge(set, b, cell, v, a, u, w, k, ls);
                for (int side = 0; side < 2; side++) {       // the 2 faces across this axis, corners counter-clockwise from outside
                    System.arraycopy(b, 0, cell, 0, 3);
                    cell[a] += side * 2 - 1;
                    if (set.contains(BlockPos.asLong(cell[0], cell[1], cell[2]))) continue;
                    v[a] = side == 1 ? b[a] + 1 - INSET : b[a] + INSET;
                    for (int c = 0; c < 4; c++) {
                        int o = side == 1 ? c : 3 - c;
                        v[u] = b[u] + (o == 1 || o == 2 ? 1 : 0);
                        v[w] = b[w] + (o >= 2 ? 1 : 0);
                        qs.add(new Vec3d(v[0], v[1], v[2]));
                    }
                }
            }
        }
        lines = ls.toArray(NONE);
        quads = qs.toArray(NONE);
    }

    /** One of a cobweb's 4 edges along axis {@code a}; bit 0 of {@code k} = the far side along u, bit 1 = along w. */
    private static void edge(LongOpenHashSet set, int[] b, int[] cell, double[] v, int a, int u, int w, int k, List<Vec3d> out) {
        int eu = b[u] + (k & 1), ew = b[w] + (k >> 1), mask = 0;
        double su = 0, sw = 0;
        for (int c = 0; c < 4; c++) {                        // the 4 blocks that share the edge; c = k is this cobweb
            cell[a] = b[a]; cell[u] = eu - (c & 1); cell[w] = ew - (c >> 1);
            if (!set.contains(BlockPos.asLong(cell[0], cell[1], cell[2]))) continue;
            mask |= 1 << c;
            su += .5 - (c & 1);
            sw += .5 - (c >> 1);
        }
        if (Integer.numberOfTrailingZeros(mask) != k) return;                             // another cobweb draws this one
        if (mask == 0b1111 || mask == 0b0011 || mask == 0b1100 || mask == 0b0101 || mask == 0b1010) return;   // inside, or a flat side
        v[a] = b[a]; v[u] = eu + Math.signum(su) * INSET; v[w] = ew + Math.signum(sw) * INSET;
        out.add(new Vec3d(v[0], v[1], v[2]));
        v[a] += 1;
        out.add(new Vec3d(v[0], v[1], v[2]));
    }

    /** All cobwebs of this frame as one gizmo. */
    private record Webs(Vec3d[] lines, Vec3d[] quads, int line, int fill, float width) implements Gizmo {
        @Override public void draw(GizmoDrawer drawer, float opacity) {
            if (fill >>> 24 != 0) for (int i = 0; i + 3 < quads.length; i += 4) drawer.addQuad(quads[i], quads[i + 1], quads[i + 2], quads[i + 3], fill);
            for (int i = 0; i + 1 < lines.length; i += 2) drawer.addLine(lines[i], lines[i + 1], line, width);
        }
    }

    /** From the game's debug drawing step, every frame (KrovexWorldMarksMixin). */
    public static void draw() {
        if (lines.length == 0 || !Features.on(ID)) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.options.hudHidden) return;
        int rgb = rgb();
        float scale = Math.max(1f, mc.getWindow().getFramebufferWidth() / 1920f);
        GizmoDrawing.collect(new Webs(lines, quads, 0xFF000000 | rgb, fill() << 24 | rgb, (float) Math.clamp(Features.value(ID, "thickness", 2.5), 1, 8) * scale));
    }

    /** The preview box in the module's settings (only in a world; Kx units; clipped). */
    public static void preview(ModuleState s, float x, float y, float w, float h) {
        GameView.fill(x, y, w, h, 1.6f);
        float size = h * .5f, cx = x + w / 2, cy = y + h * .54f;
        var m = PreviewKit.at(cx - size / 2, cy - size / 2, Kx.px(size) / 16f);
        Kx.c.drawItem(new ItemStack(Items.COBWEB), 0, 0);
        m.popMatrix();
        if (!s.enabled()) { PreviewKit.note("Module is off", x, y); return; }
        // a block seen slightly from above, swinging a little
        double turn = Math.toRadians(28 + 10 * Math.sin(Kx.time() * .7)), cos = Math.cos(turn), sin = Math.sin(turn);
        float[][] c = new float[8][];
        float x0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y0 = x0, y1 = x1;
        for (int i = 0; i < 8; i++) {
            double px = (i & 1) - .5, py = (i >> 1 & 1) - .5, pz = (i >> 2) - .5;
            double rx = px * cos - pz * sin, rz = px * sin + pz * cos, ry = py * .94 + rz * .34, near = 3.2 / (3.2 + rz);
            c[i] = new float[] {cx + (float) (rx * near) * size, cy - (float) (ry * near) * size};
            x0 = Math.min(x0, c[i][0]); x1 = Math.max(x1, c[i][0]);
            y0 = Math.min(y0, c[i][1]); y1 = Math.max(y1, c[i][1]);
        }
        int rgb = rgb(), fill = fill();
        if (fill > 0) Kx.rectRaw(x0 + (x1 - x0) * .08f, y0 + (y1 - y0) * .1f, (x1 - x0) * .84f, (y1 - y0) * .8f, 0, fill << 24 | rgb);
        float width = (float) Math.clamp(Features.value(ID, "thickness", 2.5), 1, 8);
        for (int i = 0; i < 8; i++) for (int bit = 1; bit < 8; bit <<= 1)
            if ((i & bit) == 0) PreviewKit.line(c[i][0], c[i][1], c[i | bit][0], c[i | bit][1], width, 0xFF000000 | rgb);
    }
}
