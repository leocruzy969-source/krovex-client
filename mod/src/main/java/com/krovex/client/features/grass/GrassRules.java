package com.krovex.client.features.grass;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.SnowyBlock;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.BlockRenderView;

/**
 * Which sides of a grass block join up with the ground in front of them. Only asks the given view and never further than one
 * block away: the game draws a chunk again when something within one block of it changes, so nothing goes stale at chunk
 * borders. Safe on every thread; the module's preview asks the same rules.
 */
public final class GrassRules {
    private GrassRules() {}

    /** What a block counts as; only equal kinds join. SNOW = grass, podzol or mycelium with snow on top. */
    public static final int NONE = -1, GRASS = 0, PODZOL = 1, MYCELIUM = 2, PATH = 3, CRIMSON = 4, WARPED = 5, SNOW = 6;

    /** Answer for one side: all grass, or the normal side with a rim down its left / right edge (seen from outside). */
    public static final int FULL = 1, LEFT = 2, RIGHT = 4;

    private static final ThreadLocal<BlockPos.Mutable> AT = ThreadLocal.withInitial(BlockPos.Mutable::new);

    public static int kind(BlockState s) {
        Block b = s.getBlock();
        if (b == Blocks.GRASS_BLOCK) return s.get(SnowyBlock.SNOWY) ? SNOW : GRASS;
        if (b == Blocks.PODZOL) return s.get(SnowyBlock.SNOWY) ? SNOW : PODZOL;
        if (b == Blocks.MYCELIUM) return s.get(SnowyBlock.SNOWY) ? SNOW : MYCELIUM;
        if (b == Blocks.DIRT_PATH) return PATH;
        if (b == Blocks.CRIMSON_NYLIUM) return CRIMSON;
        return b == Blocks.WARPED_NYLIUM ? WARPED : NONE;
    }

    /** The edge on the left of side d for somebody who looks at it from outside. */
    public static Direction left(Direction d) { return d.rotateYClockwise(); }
    public static Direction right(Direction d) { return d.rotateYCounterclockwise(); }

    /** Does ground of this kind go on at the foot of a side? front = the block before the side, below = the one under that. */
    public static boolean joins(int kind, BlockState front, BlockState below) {
        if (kind == NONE) return false;
        if (kind == SNOW) return front.isOf(Blocks.SNOW)
                || (below.isOf(Blocks.SNOW_BLOCK) || below.isOf(Blocks.POWDER_SNOW)) && topSeen(front);
        return kind(below) == kind && topSeen(front);
    }

    /**
     * A slab, a carpet or a whole block on top hides the ground under it; plants, fences, water and glass do not. Asked for a
     * whole block of dirt: a path is a little lower, so for the game its top would always count as seen.
     */
    private static boolean topSeen(BlockState front) {
        return front.isAir() || Block.shouldDrawSide(Blocks.DIRT.getDefaultState(), front, Direction.UP);
    }

    /**
     * How side d of the block at pos looks in this mode: FULL, any of LEFT and RIGHT, or 0 for the normal side.
     * under = snow is also drawn under plants and fences, so that counts as snow at the foot.
     */
    public static int side(BlockRenderView view, BlockPos pos, int kind, Direction d, int mode, boolean under) {
        if (kind == NONE) return 0;
        if (mode == BetterGrass.FULL) return FULL;
        BlockPos.Mutable at = AT.get();
        BlockState front = view.getBlockState(at.set(pos, d));
        if (foot(view, at, kind, front) || under && plantInSnow(view, pos, kind, d, front)) return FULL;
        if (mode != BetterGrass.FANCY) return 0;
        int rims = 0;
        if (rim(view, pos, kind, d, left(d), at, under)) rims |= LEFT;
        if (rim(view, pos, kind, d, right(d), at, under)) rims |= RIGHT;
        return rims;
    }

    /** at = the place of front; asks the block under it only when that can matter. */
    private static boolean foot(BlockRenderView view, BlockPos.Mutable at, int kind, BlockState front) {
        if (kind == SNOW && front.isOf(Blocks.SNOW)) return true;
        return joins(kind, front, view.getBlockState(at.move(Direction.DOWN)));
    }

    /** The step ends at a plant or fence that has snow drawn under it. */
    private static boolean plantInSnow(BlockRenderView view, BlockPos pos, int kind, Direction d, BlockState front) {
        return kind == SNOW && !front.isAir() && SnowUnder.snowSurelyInFront(view, pos.offset(d), d);
    }

    /** A rim where the wall goes on to that hand and is all grass there, or where our own side around the corner is. */
    private static boolean rim(BlockRenderView view, BlockPos pos, int kind, Direction d, Direction hand, BlockPos.Mutable at, boolean under) {
        BlockState next = view.getBlockState(at.set(pos, hand));
        if (kind(next) == kind) return foot(view, at, kind, view.getBlockState(at.move(d)));
        return foot(view, at, kind, next) || under && plantInSnow(view, pos, kind, hand, next);
    }
}
