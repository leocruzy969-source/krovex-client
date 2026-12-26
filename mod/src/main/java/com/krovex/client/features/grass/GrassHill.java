package com.krovex.client.features.grass;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.FenceBlock;
import net.minecraft.block.SnowyBlock;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The little hill of the live preview: real blocks with slopes, a cliff and corners, one kind of ground after the other.
 * Made to be seen from its low corner. Stage puts it into the world, on your screen only.
 */
public final class GrassHill {
    private GrassHill() {}

    /** Blocks along one side, and the room it needs upwards (with the plants on it). */
    public static final int SIZE = 5, TALL = 5;
    /** The camera: this far from the middle, this high above the lowest blocks, looking at this height; the box shows this many degrees. */
    public static final double FAR = 6.8, UP = 5.2, AIM = 1.05, VIEW = 54;

    /** Heights from the back corner; the viewer stands beyond the last one. */
    private static final int[][] H = {{3, 3, 3, 3, 1}, {3, 3, 3, 2, 1}, {3, 3, 2, 2, 1}, {3, 2, 2, 1, 1}, {2, 2, 1, 1, 1}};

    /** The order they are shown in, and their names. */
    private static final int[] KINDS = {GrassRules.GRASS, GrassRules.SNOW, GrassRules.PODZOL, GrassRules.MYCELIUM, GrassRules.CRIMSON, GrassRules.PATH};

    public static String name(int kind) {
        return switch (kind) {
            case GrassRules.SNOW -> "snowy grass";
            case GrassRules.PODZOL -> "podzol";
            case GrassRules.MYCELIUM -> "mycelium";
            case GrassRules.CRIMSON -> "nylium";
            case GrassRules.PATH -> "dirt path";
            default -> "grass";
        };
    }

    /** Where a hill stands: its lowest corner block and how many quarter turns bring its low corner to the viewer. */
    public record Place(BlockPos at, int turn) {
        public BlockPos end() { return at.add(SIZE - 1, TALL - 1, SIZE - 1); }
        private Vec3d middle(double up) { return new Vec3d(at.getX() + SIZE / 2.0, at.getY() + up, at.getZ() + SIZE / 2.0); }
        public Vec3d camera() { return middle(UP).add(viewer(turn).multiply(FAR)); }
        public Vec3d aim() { return middle(AIM); }
    }

    /** From the middle of the hill to the viewer. A little beside the corner, so one side shows more than the other. */
    public static Vec3d viewer(int turn) {
        double a = Math.toRadians(38 + 90 * turn);
        return new Vec3d(Math.cos(a), 0, Math.sin(a));
    }

    /** All blocks of the hill at their places in the world. */
    public static Map<BlockPos, BlockState> blocks(int kind, Place place) {
        Map<BlockPos, BlockState> all = new LinkedHashMap<>();
        BlockState ground = ground(kind), under = (kind == GrassRules.CRIMSON ? Blocks.NETHERRACK : Blocks.DIRT).getDefaultState();
        BlockState bare = kind == GrassRules.SNOW ? Blocks.GRASS_BLOCK.getDefaultState() : ground;       // no snow lies on it
        for (int z = 0; z < SIZE; z++) for (int x = 0; x < SIZE; x++) {
            int h = H[z][x];
            BlockState on = on(kind, x, z);
            for (int y = 0; y < h - 1; y++) put(all, place, x, y, z, under);
            put(all, place, x, h - 1, z, on == null || on.isOf(Blocks.SNOW) ? ground : bare);
            if (on != null) put(all, place, x, h, z, on);
        }
        return all;
    }

    private static void put(Map<BlockPos, BlockState> all, Place p, int x, int y, int z, BlockState s) {
        for (int i = 0; i < p.turn; i++) { int t = x; x = SIZE - 1 - z; z = t; }
        all.put(p.at.add(x, y, z), s.rotate(BlockRotation.values()[p.turn]));
    }

    private static BlockState ground(int kind) {
        return switch (kind) {
            case GrassRules.SNOW -> Blocks.GRASS_BLOCK.getDefaultState().with(SnowyBlock.SNOWY, true);
            case GrassRules.PODZOL -> Blocks.PODZOL.getDefaultState();
            case GrassRules.MYCELIUM -> Blocks.MYCELIUM.getDefaultState();
            case GrassRules.CRIMSON -> Blocks.CRIMSON_NYLIUM.getDefaultState();
            case GrassRules.PATH -> Blocks.DIRT_PATH.getDefaultState();
            default -> Blocks.GRASS_BLOCK.getDefaultState();
        };
    }

    /** What stands on the ground there: a few plants, away from the slopes they would cover. */
    private static BlockState on(int kind, int x, int z) {
        if (kind == GrassRules.SNOW) {                                  // a piece of fence and a plant without snow of their own
            if (z == 0 && x < 2) return Blocks.SPRUCE_FENCE.getDefaultState().with(x == 0 ? FenceBlock.EAST : FenceBlock.WEST, true);
            return (x == 3 && z == 4 ? Blocks.SHORT_GRASS : Blocks.SNOW).getDefaultState();
        }
        Block[] plants = switch (kind) {
            case GrassRules.GRASS -> new Block[] {Blocks.SHORT_GRASS, Blocks.POPPY, Blocks.DANDELION, Blocks.SHORT_GRASS};
            case GrassRules.PODZOL -> new Block[] {Blocks.FERN, Blocks.BROWN_MUSHROOM, Blocks.FERN, null};
            case GrassRules.MYCELIUM -> new Block[] {Blocks.RED_MUSHROOM, Blocks.BROWN_MUSHROOM, null, null};
            case GrassRules.CRIMSON -> new Block[] {Blocks.CRIMSON_FUNGUS, Blocks.CRIMSON_ROOTS, Blocks.CRIMSON_ROOTS, null};
            default -> new Block[4];
        };
        int i = z == 0 && x == 0 ? 0 : z == 4 && x == 3 ? 1 : z == 0 && x == 2 ? 2 : z == 3 && x == 0 ? 3 : -1;
        return i < 0 || plants[i] == null ? null : plants[i].getDefaultState();
    }

    // ---- which kind is on show (client thread) ----

    private static int shown;
    private static long since, asked;
    private static BetterGrass.Live before;

    /** The kind to show now: one after the other, but a switch that was just used comes at once. Kinds that are off are left out. */
    public static int showing(BetterGrass.Live set) {
        long now = System.nanoTime();
        if (before == null || now - asked > 1_000_000_000L) { shown = 0; since = now; before = set; }
        asked = now;
        int used = -1;
        for (int i = 0; i < KINDS.length; i++) if (before.joins(KINDS[i]) != set.joins(KINDS[i])) used = i;
        if (before.snowUnder() != set.snowUnder()) used = 1;
        before = set;
        if (used >= 0) { shown = used; since = now; }
        else if (now - since > (shown == 0 ? 5_000_000_000L : 3_000_000_000L)) {
            since = now;
            for (int i = 0; i < KINDS.length; i++) {
                shown = (shown + 1) % KINDS.length;
                if (shown == 0 || set.joins(KINDS[shown])) break;
            }
        }
        return KINDS[shown];
    }
}
