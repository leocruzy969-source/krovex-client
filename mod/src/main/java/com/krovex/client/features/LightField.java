package com.krovex.client.features;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;
import net.minecraft.world.chunk.ChunkNibbleArray;
import net.minecraft.world.chunk.light.ChunkLightProvider;

import java.util.Arrays;
import java.util.List;
import java.util.function.LongFunction;

/**
 * Spreads light from a few places the way the game spreads the light of a torch: one level less per block, two or more
 * through leaves and water, none through solid blocks, and slabs and stairs only stop it on their closed sides.
 * The result is one byte (0..15) per block, in chunk sections of 16 x 16 x 16.
 */
final class LightField {
    private LightField() {}

    /** A light in the middle of nowhere: where, and how bright (1..15). */
    record Source(int x, int y, int z, int level) {}

    private static final Direction[] SIDES = Direction.values();

    /** The place of a block in its section's array (the order of the game's own light arrays). */
    static int index(int x, int y, int z) { return (y & 15) << 8 | (z & 15) << 4 | x & 15; }

    static Long2ObjectMap<byte[]> spread(BlockView world, List<Source> sources) {
        var out = new Long2ObjectOpenHashMap<byte[]>();
        var queues = new LongArrayList[16];                // the blocks that got this level, still to be passed on
        int low = world.getBottomY() - 16, high = low + world.getHeight() + 32;      // light goes one section past the world, as in the game
        for (Source s : sources) {
            if (s.y < low || s.y >= high) continue;
            byte[] in = out.computeIfAbsent(section(s.x, s.y, s.z), k -> new byte[4096]);
            int i = index(s.x, s.y, s.z), level = Math.clamp(s.level, 1, 15);
            if (in[i] >= level) continue;
            in[i] = (byte) level;
            add(queues, level, BlockPos.asLong(s.x, s.y, s.z));
        }
        var from = new BlockPos.Mutable();
        var to = new BlockPos.Mutable();
        long key = Long.MIN_VALUE;
        byte[] cells = null;
        for (int level = 15; level > 1; level--) {         // brightest first: every block gets its final level at once
            LongArrayList queue = queues[level];
            if (queue == null) continue;
            for (int q = 0; q < queue.size(); q++) {
                from.set(queue.getLong(q));
                int fx = from.getX(), fy = from.getY(), fz = from.getZ();
                if (out.get(section(fx, fy, fz))[index(fx, fy, fz)] != level) continue;      // brighter by now
                BlockState here = null;
                for (Direction side : SIDES) {
                    int x = fx + side.getOffsetX(), y = fy + side.getOffsetY(), z = fz + side.getOffsetZ();
                    if (y < low || y >= high) continue;
                    long k = section(x, y, z);
                    if (k != key) { key = k; cells = out.get(k); }
                    int i = index(x, y, z);
                    if (cells != null && cells[i] >= level - 1) continue;
                    to.set(x, y, z);
                    BlockState next = world.getBlockState(to);
                    int left = level - Math.max(1, next.getOpacity());
                    if (left <= 0 || cells != null && cells[i] >= left) continue;
                    if (here == null) here = world.getBlockState(from);
                    if ((shaped(here) || shaped(next)) && VoxelShapes.unionCoversFullCube(ChunkLightProvider.getOpaqueShape(here, side),
                            ChunkLightProvider.getOpaqueShape(next, side.getOpposite()))) continue;
                    if (cells == null) out.put(k, cells = new byte[4096]);
                    cells[i] = (byte) left;
                    if (left > 1) add(queues, left, BlockPos.asLong(x, y, z));
                }
            }
        }
        return out;
    }

    /** Slabs, stairs and the like: closed on some sides, open on others. */
    private static boolean shaped(BlockState s) { return s.isOpaque() && s.hasSidedTransparency(); }

    private static void add(LongArrayList[] queues, int level, long pos) {
        if (queues[level] == null) queues[level] = new LongArrayList();
        queues[level].add(pos);
    }

    private static long section(int x, int y, int z) { return ChunkSectionPos.asLong(x >> 4, y >> 4, z >> 4); }

    /**
     * The chunk sections that look different with the layer {@code now} instead of {@code was} (null = none). Where the
     * stored light is as bright anyway nothing changes. A block at the edge of a section also counts for its neighbours: the
     * game mixes the light of the blocks around a corner.
     */
    static LongOpenHashSet changed(Long2ObjectMap<byte[]> was, Long2ObjectMap<byte[]> now, LongFunction<ChunkNibbleArray> stored) {
        var out = new LongOpenHashSet();
        var keys = new LongOpenHashSet();
        if (was != null) keys.addAll(was.keySet());
        if (now != null) keys.addAll(now.keySet());
        for (long key : keys) {
            byte[] a = was == null ? null : was.get(key), b = now == null ? null : now.get(key);
            if (a == b || a != null && b != null && Arrays.equals(a, b)) continue;
            ChunkNibbleArray under = stored.apply(key);
            int touched = 0;                               // one bit per neighbour (3 x 3 x 3), the middle one is the section itself
            for (int i = 0; i < 4096; i++) {
                int from = a == null ? 0 : a[i], to = b == null ? 0 : b[i];
                if (from == to) continue;
                int x = i & 15, z = i >> 4 & 15, y = i >> 8;
                if (under != null && under.get(x, y, z) >= Math.max(from, to)) continue;
                touched |= bits(x, y, z);
            }
            if (touched == 0) continue;
            int sx = ChunkSectionPos.unpackX(key), sy = ChunkSectionPos.unpackY(key), sz = ChunkSectionPos.unpackZ(key);
            for (int n = 0; n < 27; n++) if ((touched >> n & 1) != 0) out.add(ChunkSectionPos.asLong(sx + n % 3 - 1, sy + n / 9 - 1, sz + n / 3 % 3 - 1));
        }
        return out;
    }

    private static int bits(int x, int y, int z) {
        int out = 0;
        for (int dy = y == 0 ? -1 : 0; dy <= (y == 15 ? 1 : 0); dy++)
            for (int dz = z == 0 ? -1 : 0; dz <= (z == 15 ? 1 : 0); dz++)
                for (int dx = x == 0 ? -1 : 0; dx <= (x == 15 ? 1 : 0); dx++) out |= 1 << (dy + 1) * 9 + (dz + 1) * 3 + dx + 1;
        return out;
    }
}
