package com.krovex.client.features.grass;

import net.fabricmc.fabric.api.client.model.loading.v1.ModelModifier;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.renderer.v1.mesh.QuadTransform;
import net.fabricmc.fabric.api.renderer.v1.mesh.ShadeMode;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.block.BlockState;
import net.minecraft.client.render.model.BakedQuad;
import net.minecraft.client.render.model.BlockModelPart;
import net.minecraft.client.render.model.BlockStateModel;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.texture.SpriteContents;
import net.minecraft.client.util.SpriteIdentifier;
import net.minecraft.client.util.math.Vector2f;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.BlockRenderView;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * A grass block (or podzol, path ...) that looks at its neighbours. A joined side shows the block's own top picture; a rim is
 * the block's own side picture once more, turned so that its fringe hangs along the edge. No pictures of our own, so every
 * resource pack fits. Runs on many chunk builders at once: everything here is final, the settings are read once per block.
 */
final class JoinModel extends WrapperBlockStateModel {
    private static final Direction[] SIDES = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    /** Rims cut into the face: the fringe on top stays whole down to here, a turned piece is this wide (texel edges at 16x). */
    private static final float TOP = 4 / 16f, WIDE = 7 / 16f;

    // a plan: three bits of GrassRules per side, then the sides that can be seen, then "snow is drawn on top of this block"
    private static final int SEEN = 12, WHITE = 1 << 16;

    private static final ThreadLocal<BlockPos.Mutable> AT = ThreadLocal.withInitial(BlockPos.Mutable::new);
    private static final ThreadLocal<Random> RANDOM = ThreadLocal.withInitial(() -> Random.create(0));

    /** Leaves out the quads of the sides we draw ourselves; one for every set of directions. */
    private static final QuadTransform[] WITHOUT = new QuadTransform[64];
    static {
        for (int i = 0; i < WITHOUT.length; i++) {
            int gone = i;
            WITHOUT[i] = q -> q.cullFace() == null || (gone >> q.cullFace().getIndex() & 1) == 0;
        }
    }

    /** One picture on a side, with its place in the biome tint list (-1 = no tint). */
    private record Layer(Sprite sprite, int tint) {}

    /**
     * One side of the block as the resource pack made it. plain = a quad with the exact corners, a and b = where its corners
     * are (from the left, from the top). stack = the last picture is a see-through fringe that can be laid on top once more.
     */
    private record Face(BakedQuad plain, float[] a, float[] b, float height, Layer[] side, Layer[] full, boolean stack, boolean rims) {}

    /** All sides of one variant. white = the same block with snow on top. */
    private record Look(BlockModelPart part, TriState smooth, Face[] own, Face[] white) {}

    private final int kind;
    private final Look[] looks;
    private final Sprite snow, snowSide;

    private JoinModel(BlockStateModel wrapped, int kind, Sprite snow, Sprite snowSide) {
        super(wrapped);
        this.kind = kind;
        this.snow = snow;
        this.snowSide = snowSide;
        this.looks = variants();
    }

    /** Called for every block state while models are loaded. */
    static BlockStateModel wrapIfNeeded(BlockStateModel model, BlockState state, ModelModifier.AfterBakeBlock.Context c) {
        int kind = GrassRules.kind(state);
        if (kind == GrassRules.NONE) return model;
        return new JoinModel(model, kind, sprite(c, "block/snow"), sprite(c, "block/grass_block_snow"));
    }

    private static Sprite sprite(ModelModifier.AfterBakeBlock.Context c, String name) {
        return c.baker().getSpriteGetter().get(new SpriteIdentifier(SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE, Identifier.ofVanilla(name)),
                () -> "krovex better grass");
    }

    // ---- while models are loaded ----

    /** The random variants of this state (grass has four turns), found by asking often enough. */
    private Look[] variants() {
        List<Look> found = new ArrayList<>();
        Random random = Random.create(42);
        ask:
        for (int i = 0; i < 64; i++) {
            List<BlockModelPart> parts = wrapped.getParts(random);
            if (parts.size() != 1) continue;
            for (Look l : found) if (l.part == parts.get(0)) continue ask;
            found.add(look(parts, true));
        }
        return found.toArray(new Look[0]);
    }

    /** pixels = the pictures may be looked at (only safe while the models are loaded). */
    private Look look(List<BlockModelPart> parts, boolean pixels) {
        TriState smooth = TriState.DEFAULT;
        List<Layer> top = new ArrayList<>();
        for (BlockModelPart p : parts) {
            if (!p.useAmbientOcclusion()) smooth = TriState.FALSE;
            for (BakedQuad q : p.getQuads(Direction.UP)) addTop(top, q);
            for (BakedQuad q : p.getQuads(null)) if (q.face() == Direction.UP) addTop(top, q);
        }
        Layer[] white = {new Layer(snow, -1)};
        Layer[] full = kind == GrassRules.SNOW ? white : top.toArray(new Layer[0]);
        Face[] own = new Face[4], snowy = new Face[4];
        for (int i = 0; i < 4; i++) {
            own[i] = full.length == 0 ? null : face(parts, SIDES[i], full, pixels);
            if (own[i] != null) {
                Face f = own[i];
                snowy[i] = new Face(f.plain, f.a, f.b, f.height, new Layer[]{new Layer(snowSide, -1)}, white, false, true);
            }
        }
        return new Look(parts.isEmpty() ? null : parts.get(0), smooth, own, snowy);
    }

    private static void addTop(List<Layer> top, BakedQuad q) {
        for (int i = 0; i < 4; i++) {
            Vector3fc p = q.getPosition(i);
            if (!edge(p.x()) || !edge(p.z()) || p.y() < .9f) return;
        }
        top.add(new Layer(q.sprite(), q.tintIndex()));
    }

    /** One side, or null when the pack made something else than whole flat pictures of it: then we leave it alone. */
    private static Face face(List<BlockModelPart> parts, Direction d, Layer[] full, boolean pixels) {
        List<Layer> side = new ArrayList<>();
        BakedQuad plain = null;
        float[] a = null, b = null;
        float height = 0;
        boolean straight = true;
        for (BlockModelPart part : parts) for (BakedQuad q : part.getQuads(d)) {
            float[] qa = new float[4], qb = new float[4];
            float h = 0, sumA = 0, sumB = 0;
            for (int i = 0; i < 4; i++) {
                Vector3fc p = q.getPosition(i);
                float deep = switch (d) { case NORTH -> p.z(); case SOUTH -> 1 - p.z(); case WEST -> p.x(); default -> 1 - p.x(); };
                qa[i] = switch (d) { case NORTH -> 1 - p.x(); case SOUTH -> p.x(); case WEST -> p.z(); default -> 1 - p.z(); };
                qb[i] = 1 - p.y();
                if (Math.abs(deep) > 1e-3f || !edge(qa[i])) return null;
                qa[i] = Math.round(qa[i]);
                h = Math.max(h, p.y());
                sumA += qa[i];
            }
            for (int i = 0; i < 4; i++) {
                boolean foot = Math.abs(qb[i] - 1) < 1e-3f;
                if (!foot && Math.abs(qb[i] - (1 - h)) > 1e-3f) return null;
                if (foot) sumB++;
                if (Math.abs(place(q.sprite().getMinU(), q.sprite().getMaxU(), Vector2f.getX(q.getTexcoords(i))) - qa[i]) > .03f
                        || Math.abs(place(q.sprite().getMinV(), q.sprite().getMaxV(), Vector2f.getY(q.getTexcoords(i))) - qb[i]) > .03f) straight = false;
            }
            if (h < .9f || h > 1.001f || Math.abs(sumA - 2) > .01f || Math.abs(sumB - 2) > .01f || plain != null && Math.abs(h - height) > 1e-3f) return null;
            if (plain == null) { plain = q; a = qa; b = qb; height = h; }
            side.add(new Layer(q.sprite(), q.tintIndex()));
        }
        if (plain == null) return null;
        boolean stack = pixels && side.size() > 1 && fringe(side.get(side.size() - 1).sprite.getContents());
        return new Face(plain, a, b, height, side.toArray(new Layer[0]), full, stack, straight);
    }

    private static boolean edge(float v) { return Math.abs(v) < 1e-3f || Math.abs(v - 1) < 1e-3f; }
    private static float place(float min, float max, float v) { return max == min ? 0 : (v - min) / (max - min); }

    /** A picture that is mostly see-through with something at the top, like vanilla's grass fringe. */
    private static boolean fringe(SpriteContents c) {
        int w = c.getWidth(), h = c.getHeight(), clear = 0;
        boolean top = false;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            if (c.isPixelTransparent(0, x, y)) clear++;
            else if (y * 4 < h) top = true;
        }
        return top && clear * 2 >= w * h;
    }

    // ---- while a chunk is built ----

    private int plan(BetterGrass.Live set, BlockRenderView view, BlockPos pos, Predicate<Direction> hidden) {
        int plan = 0;
        for (int i = 0; i < 4; i++) if (!hidden.test(SIDES[i])) plan |= 1 << SEEN + i;
        if (plan == 0) return 0;                            // flat ground: done without asking a single neighbour
        int k = kind, sides = 0;
        boolean white = false;
        if (set.snowUnder() && k <= GrassRules.MYCELIUM) {
            BlockPos.Mutable up = AT.get().set(pos, Direction.UP);
            if (!view.getBlockState(up).isAir() && SnowUnder.snowLooksUnder(view, up)) { white = true; k = GrassRules.SNOW; }
        }
        if (set.joins(k)) for (int i = 0; i < 4; i++) {
            if ((plan >> SEEN + i & 1) != 0) sides |= GrassRules.side(view, pos, k, SIDES[i], set.mode(), set.snowUnder()) << i * 3;
        }
        if (sides == 0 && !white) return 0;
        return plan | sides | (white ? WHITE : 0);
    }

    /** The variant the game picks for this place. */
    private Look at(BlockState state, BlockPos pos) {
        if (looks.length == 1) return looks[0];
        Random random = RANDOM.get();                       // our own: the one we are given has to stay untouched
        random.setSeed(state.getRenderingSeed(pos));
        List<BlockModelPart> parts = wrapped.getParts(random);
        if (parts.size() == 1) for (Look l : looks) if (l.part == parts.get(0)) return l;
        return look(parts, false);
    }

    @Override
    public void emitQuads(QuadEmitter out, BlockRenderView view, BlockPos pos, BlockState state, Random random, Predicate<Direction> hidden) {
        BetterGrass.Live set = BetterGrass.live(pos);
        if (!set.on()) { super.emitQuads(out, view, pos, state, random, hidden); return; }
        int plan = 0, gone = 0;
        Look look = null;
        try {                                                // all decisions first: after the first quad there is no way back
            plan = plan(set, view, pos, hidden);
            if (plan != 0) {
                look = at(state, pos);
                gone = gone(plan, look);
            }
        } catch (RuntimeException | LinkageError e) {
            BetterGrass.fail(e);
            plan = gone = 0;
        }
        if (gone == 0) super.emitQuads(out, view, pos, state, random, hidden);
        else {
            out.pushTransform(WITHOUT[gone]);
            try { super.emitQuads(out, view, pos, state, random, hidden); } finally { out.popTransform(); }
        }
        if (plan == 0) return;
        try {
            for (int i = 0; i < 4; i++) draw(out, plan, i, look);
        } catch (RuntimeException | LinkageError e) {
            BetterGrass.fail(e);                             // a side is missing until the chunks are drawn again, which follows
        }
    }

    private static Face face(int plan, int i, Look look) {
        return (plan >> SEEN + i & 1) == 0 ? null : (plan & WHITE) != 0 ? look.white[i] : look.own[i];
    }

    /** The directions (bits by index) whose normal quads are left out. */
    private static int gone(int plan, Look look) {
        int gone = 0;
        for (int i = 0; i < 4; i++) {
            Face f = face(plan, i, look);
            if (f == null) continue;
            int how = plan >> i * 3 & 7;
            if ((plan & WHITE) != 0 || (how & GrassRules.FULL) != 0 || how != 0 && f.rims && !f.stack) gone |= 1 << SIDES[i].getIndex();
        }
        return gone;
    }

    private static void draw(QuadEmitter out, int plan, int i, Look look) {
        Face f = face(plan, i, look);
        if (f == null) return;
        Direction d = SIDES[i];
        int how = plan >> i * 3 & 7;
        if ((how & GrassRules.FULL) != 0) {
            for (Layer l : f.full) whole(out, d, look, f, l, 0);
        } else if (how == 0 || !f.rims) {
            if ((plan & WHITE) != 0) for (Layer l : f.side) whole(out, d, look, f, l, 0);
        } else if (f.stack) {
            Layer fringe = f.side[f.side.length - 1];
            if ((how & GrassRules.LEFT) != 0) whole(out, d, look, f, fringe, GrassRules.LEFT);
            if ((how & GrassRules.RIGHT) != 0) whole(out, d, look, f, fringe, GrassRules.RIGHT);
        } else {
            float from = (how & GrassRules.LEFT) != 0 ? WIDE : 0, to = (how & GrassRules.RIGHT) != 0 ? 1 - WIDE : 1;
            for (Layer l : f.side) {
                piece(out, d, look, f, l, 0, 0, 1, 1 - f.height, TOP);
                if (from > 0) piece(out, d, look, f, l, GrassRules.LEFT, 0, from, TOP, 1);
                piece(out, d, look, f, l, 0, from, to, TOP, 1);
                if (to < 1) piece(out, d, look, f, l, GrassRules.RIGHT, to, 1, TOP, 1);
            }
        }
    }

    /** The whole side with one picture. Same corners as the normal quad to the last bit, or two layers would flicker. */
    private static void whole(QuadEmitter out, Direction d, Look look, Face f, Layer l, int turn) {
        out.fromBakedQuad(f.plain);
        for (int i = 0; i < 4; i++) uv(out, i, l.sprite, f.a[i], f.b[i], turn, 1 - f.height);
        finish(out, d, look, l);
    }

    /** A part of the side: a from the left, b from the top. */
    private static void piece(QuadEmitter out, Direction d, Look look, Face f, Layer l, int turn, float a0, float a1, float b0, float b1) {
        out.square(d, a0, 1 - b1, a1, 1 - b0, 0);
        float skip = 1 - f.height;
        uv(out, 0, l.sprite, a0, b0, turn, skip);
        uv(out, 1, l.sprite, a0, b1, turn, skip);
        uv(out, 2, l.sprite, a1, b1, turn, skip);
        uv(out, 3, l.sprite, a1, b0, turn, skip);
        out.diffuseShade(f.plain.shade());
        finish(out, d, look, l);
    }

    /** turn = the picture lies on its side, its top along the left or right edge. skip = rows at the top that are empty (paths). */
    private static void uv(QuadEmitter out, int i, Sprite s, float a, float b, int turn, float skip) {
        float u = turn == 0 ? a : turn == GrassRules.LEFT ? 1 - b : b;
        float v = turn == 0 ? b : Math.min(1, (turn == GrassRules.LEFT ? a : 1 - a) + skip);
        out.uv(i, s.getFrameU(u), s.getFrameV(v));
    }

    private static void finish(QuadEmitter out, Direction d, Look look, Layer l) {
        out.color(-1, -1, -1, -1).cullFace(d).tintIndex(l.tint).ambientOcclusion(look.smooth).shadeMode(ShadeMode.VANILLA).emit();
    }

    /** The shape depends on the neighbours, which the key of the normal model knows nothing about: null = never shared. */
    @Override
    public Object createGeometryKey(BlockRenderView view, BlockPos pos, BlockState state, Random random) {
        return BetterGrass.live(pos).on() ? null : super.createGeometryKey(view, pos, state, random);
    }
}
