package com.krovex.client.features.grass;

import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelModifier;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.renderer.v1.mesh.QuadEmitter;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.BushBlock;
import net.minecraft.block.DryVegetationBlock;
import net.minecraft.block.FenceBlock;
import net.minecraft.block.FenceGateBlock;
import net.minecraft.block.FireflyBushBlock;
import net.minecraft.block.FlowerBlock;
import net.minecraft.block.MushroomPlantBlock;
import net.minecraft.block.PaneBlock;
import net.minecraft.block.SaplingBlock;
import net.minecraft.block.ShortPlantBlock;
import net.minecraft.block.SnowBlock;
import net.minecraft.block.SweetBerryBushBlock;
import net.minecraft.block.TallPlantBlock;
import net.minecraft.block.WallBlock;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.client.render.BlockRenderLayer;
import net.minecraft.client.render.model.BlockStateModel;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.util.SpriteIdentifier;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.BlockRenderView;
import org.jspecify.annotations.Nullable;

/**
 * Snow that lies around a plant, a fence or a wall goes on under it instead of leaving a hole. Only a picture: the block
 * itself stays as it is. Asks nothing further than one block away, so chunk borders are always right.
 */
final class SnowUnder extends WrapperBlockStateModel {
    /** Snow at the foot of a plant stays this low (in layers), so the plant can still be seen. */
    private static final int PLANT = 2;
    /** Fences and walls: one layer more would lie in the same plane as the top of a low wall and flicker. */
    private static final int FENCE = 6;
    /** Gate posts and wall ends touch the edge of their block: the snow's side stands this little behind them, or both would flicker. */
    private static final float BEHIND = 1 / 256f;

    private static final Direction[] SIDES = {Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};
    private static final SpriteIdentifier SNOW = new SpriteIdentifier(SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE, Identifier.ofVanilla("block/snow"));
    private static final ThreadLocal<BlockPos.Mutable> AT = ThreadLocal.withInitial(BlockPos.Mutable::new);

    private final Sprite snow;

    private SnowUnder(BlockStateModel model, Sprite snow) {
        super(model);
        this.snow = snow;
    }

    /** For every block state while the models are made: the same model back unless snow can lie under this block. */
    static BlockStateModel wrapIfNeeded(BlockStateModel model, BlockState state, ModelModifier.AfterBakeBlock.Context c) {
        if (most(state) == 0) return model;
        return new SnowUnder(model, c.baker().getSpriteGetter().get(SNOW, () -> "krovex better grass"));
    }

    /** The most layers of snow this block may stand in, 0 = none: not a thin block on the ground, or it stands in water. */
    private static int most(BlockState s) {
        Block b = s.getBlock();
        int most;
        if (b instanceof FenceGateBlock) most = s.get(FenceGateBlock.IN_WALL) ? 2 : FENCE;          // lowered rails: tops at 3 and 6 layers
        else if (fence(s)) most = FENCE;
        else if (b instanceof TallPlantBlock) most = s.get(TallPlantBlock.HALF) == DoubleBlockHalf.LOWER ? PLANT : 0;
        else if (b instanceof ShortPlantBlock || b instanceof FlowerBlock || b instanceof SaplingBlock || b instanceof BushBlock
                || b instanceof DryVegetationBlock || b instanceof FireflyBushBlock || b instanceof MushroomPlantBlock
                || b instanceof SweetBerryBushBlock) most = PLANT;
        else return 0;
        return s.getFluidState().isEmpty() ? most : 0;
    }

    /** Is snow drawn under the block at pos? The ground below it then has to look snowy too. */
    static boolean snowLooksUnder(BlockRenderView view, BlockPos pos) {
        return layers(view, pos, view.getBlockState(pos)) > 0;
    }

    /**
     * The block in front of side d of a whole block: does snow surely lie under it? The place beyond it is two blocks from us
     * and must not be asked, so this is only true when the answer is yes whatever lies there.
     */
    static boolean snowSurelyInFront(BlockRenderView view, BlockPos front, Direction d) {
        BlockState state = view.getBlockState(front);
        int most = most(state);
        if (most == 0) return false;
        BlockPos.Mutable at = AT.get();
        int snow = 0;
        for (int i = 0; i < 2; i++) {
            BlockState next = view.getBlockState(at.set(front, i == 0 ? d.rotateYClockwise() : d.rotateYCounterclockwise()));
            if (next.isOf(Blocks.SNOW)) snow++;
            else if (!closed(next, fence(state))) return false;
        }
        return snow > 0 && holdsSnow(view, at.set(front, Direction.DOWN));
    }

    /**
     * As high as the lowest snow beside it. None without snow beside it, or when more sides are bare than snowy; a whole block
     * or the next piece of the same fence counts as neither, so a fence along a slope has no hole.
     */
    private static int layers(BlockRenderView view, BlockPos pos, BlockState state) {
        int most = most(state);
        if (most == 0) return 0;
        BlockPos.Mutable at = AT.get();
        int snow = 0, bare = 0;
        boolean fence = fence(state);
        for (Direction d : SIDES) {
            BlockState next = view.getBlockState(at.set(pos, d));
            if (next.isOf(Blocks.SNOW)) {
                snow++;
                most = Math.min(most, next.get(SnowBlock.LAYERS));
            } else if (!closed(next, fence)) bare++;
        }
        return snow > 0 && snow >= bare && holdsSnow(view, at.set(pos, Direction.DOWN)) ? most : 0;
    }

    /** Says nothing about snow: a whole block, or for a fence or wall the next one. */
    private static boolean closed(BlockState next, boolean fence) {
        return next.isOpaqueFullCube() || fence && fence(next);
    }

    private static boolean fence(BlockState s) {
        Block b = s.getBlock();
        return b instanceof FenceBlock || b instanceof WallBlock || b instanceof PaneBlock || b instanceof FenceGateBlock;
    }

    /** The game's own rule for where snow can lie (SnowBlock.canPlaceAt). */
    private static boolean holdsSnow(BlockRenderView view, BlockPos ground) {
        BlockState s = view.getBlockState(ground);
        if (s.isIn(BlockTags.SNOW_LAYER_CANNOT_SURVIVE_ON)) return false;
        return s.isIn(BlockTags.SNOW_LAYER_CAN_SURVIVE_ON) || Block.isFaceFullSquare(s.getCollisionShape(view, ground), Direction.UP);
    }

    @Override
    public void emitQuads(QuadEmitter out, BlockRenderView view, BlockPos pos, BlockState state, Random random,
                          Predicate<@Nullable Direction> cull) {
        int layers = 0, open = 0;
        if (BetterGrass.live(pos).snowUnder()) {
            try {                                               // everything is decided before the first quad
                layers = layers(view, pos, state);
                if (layers > 0) open = openSides(view, pos, layers, cull);
            } catch (RuntimeException | LinkageError e) {
                BetterGrass.fail(e);
                layers = 0;
            }
        }
        super.emitQuads(out, view, pos, state, random, cull);
        if (layers == 0) return;
        try {
            // plants stand a little off the middle of their block, and the renderer moves everything drawn here with them
            Vec3d off = state.hasModelOffset() ? state.getModelOffset(pos) : Vec3d.ZERO;
            float top = layers / 8f;
            quad(out, Direction.UP, 1, 1 - top, off);
            for (Direction d : SIDES) if ((open >> d.getIndex() & 1) != 0) quad(out, d, top, atEdge(state, d, layers) ? BEHIND : 0, off);
        } catch (RuntimeException | LinkageError e) {
            BetterGrass.fail(e);                                // never let it reach the chunk builder: that ends the game
        }
    }

    /** Does a gate post (which starts above two layers, in a wall above one) or the end of a wall show in the plane of the snow's side? */
    private static boolean atEdge(BlockState s, Direction d, int layers) {
        Block b = s.getBlock();
        boolean touches = b instanceof FenceGateBlock ? layers > (s.get(FenceGateBlock.IN_WALL) ? 1 : 2) : b instanceof WallBlock;
        return touches && !s.getCullingFace(d).isEmpty();
    }

    /** Sides that can be seen; towards snow that is as high or higher there is nothing to draw. */
    private static int openSides(BlockRenderView view, BlockPos pos, int layers, Predicate<@Nullable Direction> cull) {
        BlockState as = Blocks.SNOW.getDefaultState().with(SnowBlock.LAYERS, layers);
        BlockPos.Mutable at = AT.get();
        int open = 0;
        for (Direction d : SIDES)
            if (!cull.test(d) && Block.shouldDrawSide(as, view.getBlockState(at.set(pos, d)), d)) open |= 1 << d.getIndex();
        return open;
    }

    private void quad(QuadEmitter out, Direction face, float height, float depth, Vec3d off) {
        out.square(face, 0, 0, 1, height, depth).spriteBake(snow, MutableQuadView.BAKE_LOCK_UV).color(-1, -1, -1, -1)
                .renderLayer(BlockRenderLayer.SOLID);       // snow is solid, also under a coloured glass pane
        if (off != Vec3d.ZERO) for (int i = 0; i < 4; i++)
            out.pos(i, (float) (out.x(i) - off.x), (float) (out.y(i) - off.y), (float) (out.z(i) - off.z));
        out.emit();
    }

    /** The shape depends on the neighbours: no shared geometry while there is snow under it. */
    @Override
    public @Nullable Object createGeometryKey(BlockRenderView view, BlockPos pos, BlockState state, Random random) {
        if (BetterGrass.live(pos).snowUnder()) {
            try {
                if (layers(view, pos, state) > 0) return null;
            } catch (RuntimeException | LinkageError e) {
                BetterGrass.fail(e);
            }
        }
        return super.createGeometryKey(view, pos, state, random);
    }
}
