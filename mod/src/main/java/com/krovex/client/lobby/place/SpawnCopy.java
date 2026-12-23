package com.krovex.client.lobby.place;

import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.command.argument.BlockArgumentParser;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.LightType;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.ChunkManager;
import net.minecraft.world.chunk.ChunkNibbleArray;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.PalettedContainer;
import net.minecraft.world.chunk.ReadableContainer;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.chunk.light.LightingProvider;

/**
 * The part of a world that becomes a {@link SpawnSnap}. The game thread only copies the packed 16x16x16 pieces ({@link #step},
 * some microseconds each); reading every block, its light and the colours of the biomes is done on a worker ({@link #snap}).
 */
final class SpawnCopy {
    /** Fewer blocks than this are a waiting room in the void (a platform, a glass box), not a spawn. */
    static final int FEWEST = 400;
    /** Minecraft's own default for mixing the colours of neighbouring biomes. */
    private static final int BLEND = 2;
    /** Barrier blocks while the copy is read; {@link #floors} makes them a floor or air. */
    private static final short BARRIER = -1;

    /** What {@link #snap} notes for barrier blocks instead of a number of the palette. */
    private static final int NO_BLOCK = -2;

    private final double x, y, z;
    private final float yaw;
    private final boolean lit, daylight;
    private final int time;
    /** The box in world blocks, and in pieces. */
    private final int x0, y0, z0, sizeX, sizeY, sizeZ, cx0, cy0, cz0, nx, ny, nz;

    private final PalettedContainer<BlockState>[] blocks;
    private final ReadableContainer<RegistryEntry<Biome>>[] biomes;
    private final ChunkNibbleArray[] sky, glow;
    /** Per chunk: the lowest sky light piece above the box. A piece without its own sky light takes it from the next one above; none = open sky. */
    private final ChunkNibbleArray[] above;
    private int next;
    /** Were all chunks there at the start? Then one that is missing since makes the copy {@code torn}: you were taken away meanwhile. */
    boolean all, torn;
    /** Is this the spawn, or only where you joined? */
    boolean spawn;

    /** {@code x, y, z} = the feet of somebody standing at the spawn; {@code lit} = the world has sky light, {@code daylight} = and a day. */
    @SuppressWarnings("unchecked")
    SpawnCopy(double x, double y, double z, float yaw, int bottom, int top, boolean lit, boolean daylight, int time) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = MathHelper.wrapDegrees(yaw);
        this.lit = lit;
        this.daylight = daylight;
        this.time = time;
        int feet = (int) Math.round(y);
        x0 = MathHelper.floor(x) - SpawnSnap.AROUND;
        z0 = MathHelper.floor(z) - SpawnSnap.AROUND;
        y0 = Math.max(bottom, feet - SpawnSnap.BELOW);
        sizeX = sizeZ = 2 * SpawnSnap.AROUND + 1;
        sizeY = Math.min(top, feet + SpawnSnap.ABOVE) - y0 + 1;
        cx0 = x0 >> 4;
        cy0 = y0 >> 4;
        cz0 = z0 >> 4;
        nx = (x0 + sizeX - 1 >> 4) - cx0 + 1;
        ny = (y0 + sizeY - 1 >> 4) - cy0 + 1;
        nz = (z0 + sizeZ - 1 >> 4) - cz0 + 1;
        blocks = new PalettedContainer[nx * ny * nz];
        biomes = new ReadableContainer[blocks.length];
        sky = new ChunkNibbleArray[blocks.length];
        glow = new ChunkNibbleArray[blocks.length];
        above = new ChunkNibbleArray[nx * nz];
    }

    /** Loads this class on a worker: from the jar that takes longer than a whole copy. */
    static void warm() { new SpawnCopy(0, 0, 0, 0, 0, 15, false, false, 0); }

    // ------------------------------------------------------------------ game thread

    /** Copies whole chunks until {@code nanos} are over; true = everything is copied. A chunk that is not there stays air. */
    boolean step(ChunkManager chunks, LightingProvider light, long nanos) {
        long end = System.nanoTime() + nanos;
        while (next < nx * nz) {
            chunk(chunks.getWorldChunk(cx0 + next % nx, cz0 + next / nx, false), light);
            next++;
            if (System.nanoTime() - end >= 0) break;
        }
        return next == nx * nz;
    }

    private void chunk(WorldChunk chunk, LightingProvider light) {
        if (chunk == null) {
            torn |= all;
            return;
        }
        ChunkSection[] sections = chunk.getSectionArray();
        int cx = cx0 + next % nx, cz = cz0 + next / nx;
        for (int j = 0; j < ny; j++) {
            int i = j * nx * nz + next, s = chunk.sectionCoordToIndex(cy0 + j);
            if (s < 0 || s >= sections.length) continue;
            if (!sections[s].isEmpty()) blocks[i] = sections[s].getBlockStateContainer().copy();
            biomes[i] = sections[s].getBiomeContainer();                          // the game never changes this one, it puts a new one there
            sky[i] = lit ? light(light, LightType.SKY, cx, cy0 + j, cz) : null;
            glow[i] = light(light, LightType.BLOCK, cx, cy0 + j, cz);
        }
        if (lit && sky[(ny - 1) * nx * nz + next] == null) {
            for (int cy = cy0 + ny, top = light.getTopY(); cy < top && above[next] == null; cy++) above[next] = light(light, LightType.SKY, cx, cy, cz);
        }
    }

    private static ChunkNibbleArray light(LightingProvider light, LightType type, int cx, int cy, int cz) {
        ChunkNibbleArray n = light.get(type).getLightSection(ChunkSectionPos.from(cx, cy, cz));
        return n == null ? null : n.copy();
    }

    // ------------------------------------------------------------------ worker

    /** Null when there is next to nothing in the box. */
    SpawnSnap snap() {
        int layer = sizeX * sizeZ;
        short[] cells = new short[layer * sizeY];
        byte[] light = new byte[cells.length];
        List<String> palette = new ArrayList<>(List.of("minecraft:air"));
        Reference2IntOpenHashMap<BlockState> numbers = new Reference2IntOpenHashMap<>();
        numbers.defaultReturnValue(-1);
        int[] top = new int[layer];
        Arrays.fill(top, -1);
        int count = 0, barriers = 0;
        List<BlockState> states = new ArrayList<>(List.of(Blocks.AIR.getDefaultState()));
        for (int cy = 0; cy < ny; cy++) for (int cz = 0; cz < nz; cz++) for (int cx = 0; cx < nx; cx++) {
            int piece = (cy * nz + cz) * nx + cx;
            PalettedContainer<BlockState> from = blocks[piece];
            ChunkNibbleArray sun = null;
            for (int up = cy; up < ny && sun == null; up++) sun = sky[(up * nz + cz) * nx + cx];
            boolean own = sun != null && sun == sky[piece];
            if (sun == null) sun = above[cz * nx + cx];
            ChunkNibbleArray lamp = glow[piece];
            // the part of this piece inside the box, in world blocks
            int bx = cx0 + cx << 4, by = cy0 + cy << 4, bz = cz0 + cz << 4;
            for (int wy = Math.max(by, y0); wy < Math.min(by + 16, y0 + sizeY); wy++) for (int wz = Math.max(bz, z0); wz < Math.min(bz + 16, z0 + sizeZ); wz++) {
                int row = ((wy - y0) * sizeZ + wz - z0) * sizeX - x0;
                for (int wx = Math.max(bx, x0); wx < Math.min(bx + 16, x0 + sizeX); wx++) {
                    int lx = wx & 15, ly = wy & 15, lz = wz & 15;
                    int s = !lit ? 0 : sun == null ? 15 : sun.get(lx, own ? ly : 0, lz);
                    light[row + wx] = (byte) (s << 4 | (lamp == null ? 0 : lamp.get(lx, ly, lz)));
                    if (from == null) continue;
                    BlockState state = from.get(lx, ly, lz);
                    int n = numbers.getInt(state);
                    if (n == -1) {
                        if (state.isOf(Blocks.BARRIER) && state.getFluidState().isEmpty()) n = NO_BLOCK;
                        else if (nothing(state)) n = 0;
                        else {
                            n = palette.size();
                            palette.add(BlockArgumentParser.stringifyBlockState(state));
                            states.add(state);
                        }
                        numbers.put(state, n);
                    }
                    if (n == 0) continue;
                    if (n == NO_BLOCK) {
                        cells[row + wx] = BARRIER;
                        barriers++;
                        continue;
                    }
                    cells[row + wx] = (short) n;
                    top[(wz - z0) * sizeX + wx - x0] = wy - y0;                    // pieces come from the bottom up
                    count++;
                }
            }
        }
        if (count < FEWEST || palette.size() >= Short.MAX_VALUE) return null;
        if (barriers > 0 && floors(cells, states)) palette.add("minecraft:barrier");
        return cut(cells, light, palette.toArray(new String[0]), colours(top));
    }

    /**
     * Keeps the barrier blocks one stands on (as the number after the last one) and makes all others air: walls, ceilings, and
     * what lies close above real ground. Kept is a floor joined by steps to where you stand at the spawn. True = there is one.
     */
    private boolean floors(short[] cells, List<BlockState> states) {
        int layer = sizeX * sizeZ, kept = 0;
        boolean[] firm = new boolean[states.size()], free = new boolean[states.size()];
        for (int i = 0; i < firm.length; i++) {
            firm[i] = states.get(i).isSolid();
            free[i] = !firm[i] && states.get(i).getFluidState().isEmpty();
        }
        // 1 = real ground (barriers above it are thrown away), 2 = a floor of barriers
        byte[] stand = new byte[cells.length];
        int px = MathHelper.floor(x) - x0, py = (int) Math.round(y) - y0 - 1, pz = MathHelper.floor(z) - z0, start = -1, best = Integer.MAX_VALUE;
        for (int i = 0; i < cells.length; i++) {
            short c = cells[i];
            if (c == BARRIER ? !free(cells, free, i + layer, false) || !free(cells, free, i + 2 * layer, false) || wall(cells, i) || grounded(cells, firm, free, i)
                    : !firm[c] || !free(cells, free, i + layer, true) || !free(cells, free, i + 2 * layer, true)) continue;
            stand[i] = (byte) (c == BARRIER ? 2 : 1);
            int dx = i % sizeX - px, dz = i / sizeX % sizeZ - pz, dy = i / layer - py, far = (dx * dx + dz * dz) * 4 + (dy > 0 ? dy * 4 : -dy);
            if (far < best) { best = far; start = i; }
        }
        boolean[] reached = new boolean[cells.length];
        if (start >= 0) {
            int[] queue = new int[cells.length];
            int to = 0;
            reached[queue[to++] = start] = true;
            for (int from = 0; from < to; from++) {
                int i = queue[from], cx = i % sizeX, cz = i / sizeX % sizeZ;
                for (int d = 0; d < 4; d++) {
                    if (d == 0 ? cx == sizeX - 1 : d == 1 ? cx == 0 : d == 2 ? cz == sizeZ - 1 : cz == 0) continue;
                    int beside = i + (d == 0 ? 1 : d == 1 ? -1 : d == 2 ? sizeX : -sizeX);
                    for (int k = beside - layer; k <= beside + layer; k += layer) if (k >= 0 && k < cells.length && stand[k] != 0 && !reached[k]) reached[queue[to++] = k] = true;
                }
            }
        }
        for (int i = 0; i < cells.length; i++) if (cells[i] == BARRIER) {
            boolean floor = reached[i] && stand[i] == 2;
            cells[i] = floor ? (short) states.size() : 0;
            if (floor) kept++;
        }
        return kept > 0;
    }

    /** Is there room for a body in this cell (above the box there is)? {@code through} = barrier blocks count as air. */
    private static boolean free(short[] cells, boolean[] free, int i, boolean through) { return i >= cells.length || (cells[i] == BARRIER ? through : free[cells[i]]); }

    /** Is this the top of a wall: more barrier beneath it, and nowhere two by two wide? One would walk along it in the air. */
    private boolean wall(short[] cells, int i) {
        int layer = sizeX * sizeZ, cx = i % sizeX, cz = i / sizeX % sizeZ;
        if (i < layer || cells[i - layer] != BARRIER) return false;
        for (int dx = -1; dx <= 1; dx += 2) for (int dz = -1; dz <= 1; dz += 2) {
            if (cx + dx < 0 || cx + dx >= sizeX || cz + dz < 0 || cz + dz >= sizeZ) continue;
            if (cells[i + dx] == BARRIER && cells[i + dz * sizeX] == BARRIER && cells[i + dx + dz * sizeX] == BARRIER) return false;
        }
        return true;
    }

    /** Could one stand on real ground up to three blocks below this barrier, were it not there? */
    private boolean grounded(short[] cells, boolean[] firm, boolean[] free, int i) {
        int layer = sizeX * sizeZ;
        for (int k = i - layer; k >= Math.max(0, i - 3 * layer); k -= layer) {
            if (cells[k] != BARRIER && firm[cells[k]] && free(cells, free, k + layer, true) && free(cells, free, k + 2 * layer, true)) return true;
        }
        return false;
    }

    /** Air, and what the game does not draw either. */
    private static boolean nothing(BlockState s) {
        return s.isAir() || (s.isOf(Blocks.BARRIER) || s.isOf(Blocks.LIGHT) || s.isOf(Blocks.STRUCTURE_VOID)) && s.getFluidState().isEmpty();
    }

    /** Grass, leaves and water colour of every column, taken at its highest block and mixed with the neighbours like the game does. */
    private int[][] colours(int[] top) {
        int layer = sizeX * sizeZ, feet = (int) Math.round(y) - y0;
        int[][] raw = new int[3][layer];
        boolean[] known = new boolean[layer];
        for (int i = 0; i < layer; i++) {
            int wx = x0 + i % sizeX, wy = y0 + (top[i] < 0 ? Math.clamp(feet, 0, sizeY - 1) : top[i]), wz = z0 + i / sizeX;
            var from = biomes[(((wy >> 4) - cy0) * nz + (wz >> 4) - cz0) * nx + (wx >> 4) - cx0];
            if (from == null) continue;
            Biome b = from.get(wx >> 2 & 3, wy >> 2 & 3, wz >> 2 & 3).value();
            raw[0][i] = b.getGrassColorAt(wx, wz) & 0xFFFFFF;
            raw[1][i] = b.getFoliageColor() & 0xFFFFFF;
            raw[2][i] = b.getWaterColor() & 0xFFFFFF;
            known[i] = true;
        }
        int[][] mixed = new int[3][layer];
        for (int c = 0; c < 3; c++) for (int i = 0; i < layer; i++) mixed[c][i] = mix(raw[c], known, i % sizeX, i / sizeX, c == 0 ? 0x79C05A : c == 1 ? 0x59AE30 : 0x3F76E4);
        return mixed;
    }

    private int mix(int[] raw, boolean[] known, int cx, int cz, int none) {
        int r = 0, g = 0, b = 0, n = 0;
        for (int z = Math.max(0, cz - BLEND); z <= Math.min(sizeZ - 1, cz + BLEND); z++) for (int x = Math.max(0, cx - BLEND); x <= Math.min(sizeX - 1, cx + BLEND); x++) {
            int i = z * sizeX + x;
            if (!known[i]) continue;
            r += raw[i] >> 16;
            g += raw[i] >> 8 & 255;
            b += raw[i] & 255;
            n++;
        }
        return n == 0 ? none : r / n << 16 | g / n << 8 | b / n;
    }

    /** The box without the empty layers on its six sides: an island in the void needs no more than the island and room for you. */
    private SpawnSnap cut(short[] cells, byte[] light, String[] palette, int[][] colours) {
        int px = MathHelper.floor(x) - x0, py = (int) Math.round(y) - y0, pz = MathHelper.floor(z) - z0;
        int[] lo = {px, py, pz}, hi = {px, py + 2, pz};
        for (int i = 0; i < cells.length; i++) {
            if (cells[i] == 0) continue;
            int cx = i % sizeX, cz = i / sizeX % sizeZ, cy = i / sizeX / sizeZ;
            lo[0] = Math.min(lo[0], cx);
            hi[0] = Math.max(hi[0], cx);
            lo[1] = Math.min(lo[1], cy);
            hi[1] = Math.max(hi[1], cy);
            lo[2] = Math.min(lo[2], cz);
            hi[2] = Math.max(hi[2], cz);
        }
        // one more layer of air all around keeps the light on the outer blocks
        int ax = Math.max(0, lo[0] - 1), ay = Math.max(0, lo[1] - 1), az = Math.max(0, lo[2] - 1);
        int sx = Math.min(sizeX - 1, hi[0] + 1) - ax + 1, sy = Math.min(sizeY - 1, hi[1] + 1) - ay + 1, sz = Math.min(sizeZ - 1, hi[2] + 1) - az + 1;
        short[] c = new short[sx * sy * sz];
        byte[] l = new byte[c.length];
        int[][] col = new int[3][sx * sz];
        for (int cy = 0; cy < sy; cy++) for (int cz = 0; cz < sz; cz++) {
            int from = ((cy + ay) * sizeZ + cz + az) * sizeX + ax, to = (cy * sz + cz) * sx;
            System.arraycopy(cells, from, c, to, sx);
            System.arraycopy(light, from, l, to, sx);
        }
        for (int k = 0; k < 3; k++) for (int cz = 0; cz < sz; cz++) System.arraycopy(colours[k], (cz + az) * sizeX + ax, col[k], cz * sx, sx);
        return new SpawnSnap(sx, sy, sz, palette, c, l, col[0], col[1], col[2],
                (float) (x - x0 - ax), (float) (y - y0 - ay), (float) (z - z0 - az), yaw, daylight, time);
    }
}
