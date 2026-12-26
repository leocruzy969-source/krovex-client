package com.krovex.client.features;

import com.krovex.client.features.grass.BetterGrass;
import com.krovex.client.features.grass.GrassHill;
import com.krovex.client.features.grass.GrassRules;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.menu.ModuleSpecs;
import com.krovex.client.modules.ModuleState;
import com.krovex.client.visuals.GameView;
import com.krovex.client.visuals.SpritePaint;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.SnowyBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.color.world.BiomeColors;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.fluid.FluidState;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.BlockRenderView;
import net.minecraft.world.biome.ColorResolver;
import net.minecraft.world.chunk.light.LightingProvider;
import org.joml.Matrix3x2f;

import java.util.List;

/** Better Grass in the menus: its settings and its preview. A drawn hill asks the same rules as the world. */
public final class GrassMenu {
    private GrassMenu() {}

    /** The line under the module's preview. */
    public static final String NOTE = "Fancy joins the grass on slopes, with soft rims at the corners. Fast does the same with hard edges. "
            + "Full makes every side grass, also on cliffs. Changing a setting redraws the world once. Only what you see changes.";

    /** The module's settings, in order. */
    public static void controls(List<ModuleSpecs.Control> l) {
        l.add(new ModuleSpecs.Pick("Mode", BetterGrass.MODE, BetterGrass.MODES, BetterGrass.FANCY));
        l.add(new ModuleSpecs.Flag("Grass blocks", BetterGrass.GRASS, true));
        l.add(new ModuleSpecs.Flag("Snowy grass", BetterGrass.SNOWY, true));
        l.add(new ModuleSpecs.Flag("Podzol", BetterGrass.PODZOL, true));
        l.add(new ModuleSpecs.Flag("Mycelium", BetterGrass.MYCELIUM, true));
        l.add(new ModuleSpecs.Flag("Nylium", BetterGrass.NYLIUM, true));
        l.add(new ModuleSpecs.Flag("Dirt paths", BetterGrass.PATH, true));
        l.add(new ModuleSpecs.Flag("Snow under plants and fences", BetterGrass.SNOW_UNDER, true));
    }

    // ------------------------------------------------------------------ the preview

    /** How a block of the preview is painted; names are pictures in {@code block/}. */
    private record Look(BlockState state, BlockState under, String top, String side, String overlay, String below, boolean tint) {
        boolean path() { return state.isOf(Blocks.DIRT_PATH); }
        boolean snowy() { return state.contains(SnowyBlock.SNOWY) && state.get(SnowyBlock.SNOWY); }
    }

    /** Heights of the drawn hill, from the back corner; the slopes face the viewer. Slopes, a cliff and an inner corner. */
    private static final int[][] HILL = {{3, 3, 3, 1}, {3, 3, 2, 1}, {2, 2, 2, 1}, {2, 1, 1, 1}};

    private static int atlasW, atlasH;
    private static final java.util.Map<Integer, Little> drawn = new java.util.HashMap<>();

    private static Look look(Block block, String name, String below) {
        return new Look(block.getDefaultState(), Blocks.DIRT.getDefaultState(), name + "_top", name + "_side", null, below, false);
    }

    private static Little build(int kind) {
        BlockState grass = Blocks.GRASS_BLOCK.getDefaultState(), dirt = Blocks.DIRT.getDefaultState();
        return new Little(HILL, switch (kind) {
            case GrassRules.SNOW -> new Look(grass.with(SnowyBlock.SNOWY, true), dirt, "snow", "grass_block_snow", null, "dirt", false);
            case GrassRules.PODZOL -> look(Blocks.PODZOL, "podzol", "dirt");
            case GrassRules.MYCELIUM -> look(Blocks.MYCELIUM, "mycelium", "dirt");
            case GrassRules.CRIMSON -> new Look(Blocks.CRIMSON_NYLIUM.getDefaultState(), Blocks.NETHERRACK.getDefaultState(), "crimson_nylium", "crimson_nylium_side", null, "netherrack", false);
            case GrassRules.PATH -> look(Blocks.DIRT_PATH, "dirt_path", "dirt");
            default -> new Look(grass, dirt, "grass_block_top", "grass_block_side", "grass_block_side_overlay", "dirt", true);
        });
    }

    /** A handful of blocks that can be asked like a world, so the preview can never promise what the game does not draw. */
    private record Little(int[][] heights, Look look) implements BlockRenderView {
        int height(int x, int z) { return z < 0 || x < 0 || z >= heights.length || x >= heights[z].length ? 0 : heights[z][x]; }
        @Override public BlockState getBlockState(BlockPos p) {
            int h = height(p.getX(), p.getZ()), y = p.getY();
            if (h == 0 || y < 0 || y > h) return Blocks.AIR.getDefaultState();
            if (y == h) return (look.snowy() ? Blocks.SNOW : Blocks.AIR).getDefaultState();
            return y == h - 1 ? look.state : look.under;
        }
        @Override public FluidState getFluidState(BlockPos p) { return getBlockState(p).getFluidState(); }
        @Override public BlockEntity getBlockEntity(BlockPos p) { return null; }
        @Override public float getBrightness(Direction d, boolean shaded) { return 1; }
        @Override public LightingProvider getLightingProvider() { return LightingProvider.DEFAULT; }
        @Override public int getColor(BlockPos p, ColorResolver r) { return -1; }
        @Override public int getHeight() { return 16; }
        @Override public int getBottomY() { return 0; }
    }

    /** Pixels of a turned side picture that swing down the joined edge, and where they start (as in the world). */
    private static final int RIM = 7, RIM_TOP = 4;

    /**
     * The preview box in the module's settings (only in a world; Kx units; clipped): the real game, looking at a hill of real
     * blocks that {@link Stage} puts there. Where there is no room for one, the hill is drawn here instead.
     */
    public static void preview(ModuleState s, float x, float y, float w, float h) {
        Stage.request(BetterGrass.ID);
        if (!Stage.noHill()) {
            double fov = Math.toRadians(MinecraftClient.getInstance().options.getFov().getValue());
            GameView.fill(x, y, w, h, (float) Math.max(1, Math.tan(fov / 2) / Math.tan(Math.toRadians(GrassHill.VIEW) / 2)));
            if (Stage.hillStands()) label(s, Stage.hillGround(), x, y);
            return;
        }
        int kind = GrassHill.showing(BetterGrass.settings());
        GameView.fill(x, y, w, h, 1.2f);
        Kx.rect(x, y, w, h, 0, 0x59101018);
        SpriteAtlasTexture atlas = SpritePaint.atlas(SpritePaint.BLOCKS);
        if (atlas != null) {
            atlasW = atlas.getGlTexture().getWidth(0);
            atlasH = atlas.getGlTexture().getHeight(0);
            MinecraftClient mc = MinecraftClient.getInstance();
            int biome = BiomeColors.getGrassColor(mc.world, mc.player.getBlockPos());
            float e = Math.min((h - 44) / 7.1f, (w - 24) / 6.93f);     // one block edge
            draw(atlas, s, !BetterGrass.taken(), drawn.computeIfAbsent(kind, GrassMenu::build), x + w / 2, y + 28 + e * .1f, e, biome);
        }
        label(s, kind, x, y);
    }

    private static void label(ModuleState s, int kind, float x, float y) {
        PreviewKit.note(BetterGrass.taken() ? "Another mod does this" : BetterGrass.MODES[mode(s)] + ": " + GrassHill.name(kind), x, y);
    }

    private static int mode(ModuleState s) { return Math.clamp((int) Math.round(s.value(BetterGrass.MODE, BetterGrass.FANCY)), 0, BetterGrass.MODES.length - 1); }

    /** Draws the blocks from the far corner to the near one; (cx, cy) = the top of the far edge. */
    private static void draw(SpriteAtlasTexture atlas, ModuleState s, boolean on, Little l, float cx, float cy, float e, int biome) {
        Look k = l.look;
        int max = l.height(0, 0);
        Sprite top = sprite(atlas, k.top), side = sprite(atlas, k.side), below = sprite(atlas, k.below);
        Sprite overlay = k.overlay == null ? null : sprite(atlas, k.overlay);
        int zs = l.heights.length, xs = l.heights[0].length;
        for (int sum = 0; sum <= zs + xs - 2; sum++) for (int z = 0; z < zs; z++) {
            int x = sum - z;
            if (x < 0 || x >= xs) continue;
            int h = l.height(x, z);
            for (int d = 0; d < 2; d++) {
                Direction dir = d == 0 ? Direction.SOUTH : Direction.EAST;
                float light = d == 0 ? .8f : .6f;
                int foot = d == 0 ? l.height(x, z + 1) : l.height(x + 1, z);
                for (int y = foot; y < h; y++) {
                    // the face's own axes: a runs to the right along the wall, b down
                    float fx = d == 0 ? x : x + 1, fz = z + 1;
                    Matrix3x2f face = new Matrix3x2f(.866f, d == 0 ? .5f : -.5f, 0, 1, (fx - fz) * .866f, (fx + fz) * .5f - (y + 1 - max));
                    // the path at the foot is a pixel lower, so a line of the ground under this block shows
                    if (y == foot && foot > 0 && k.path()) quad(face, below, 0, 16, 16, 1, 0, 0, shade(-1, light), cx, cy, e);
                    if (y < h - 1) { quad(face, below, 0, 0, 16, 16, 0, 0, shade(-1, light), cx, cy, e); continue; }
                    side(face, l, new BlockPos(x, y, z), dir, s, on, top, side, overlay, biome, light, cx, cy, e);
                }
            }
            float rise = k.path() ? h - .0625f : k.snowy() ? h + .125f : h;
            Matrix3x2f face = new Matrix3x2f(.866f, .5f, -.866f, .5f, (x - z) * .866f, (x + z) * .5f - (rise - max));
            quad(face, top, 0, 0, 16, 16, 0, 0, k.tint ? shade(biome, 1) : -1, cx, cy, e);
        }
    }

    /** One upper side: the normal picture, all grass, or the normal one with the rims turned down its edges. */
    private static void side(Matrix3x2f face, Little l, BlockPos pos, Direction dir, ModuleState s, boolean on, Sprite top, Sprite side,
                             Sprite overlay, int biome, float light, float cx, float cy, float e) {
        Look k = l.look;
        int kind = GrassRules.kind(k.state);
        int plan = on && s.flag(key(kind), true) ? GrassRules.side(l, pos, kind, dir, mode(s), false) : 0;
        int first = k.path() ? 1 : 0;                              // a path is one pixel lower and its side picture starts there
        int grey = shade(-1, light), green = shade(biome, light);
        if (plan == GrassRules.FULL) quad(face, top, 0, first, 16, 16 - first, 0, first, k.tint ? green : grey, cx, cy, e);
        else {
            quad(face, side, 0, first, 16, 16 - first, 0, first, grey, cx, cy, e);
            Sprite rim = overlay == null ? side : overlay;
            int colour = overlay == null ? grey : green;
            if (overlay != null) quad(face, overlay, 0, 0, 16, 16, 0, 0, green, cx, cy, e);
            int from = overlay == null ? RIM_TOP : 0, deep = overlay == null ? RIM : 16;
            if ((plan & GrassRules.LEFT) != 0)
                quad(new Matrix3x2f(face).mul(new Matrix3x2f(0, -1, 1, 0, 0, 1)), rim, 0, 0, 16 - from, deep, 0, first, colour, cx, cy, e);
            if ((plan & GrassRules.RIGHT) != 0)
                quad(new Matrix3x2f(face).mul(new Matrix3x2f(0, 1, -1, 0, 1, 0)), rim, from, 0, 16 - from, deep, from, first, colour, cx, cy, e);
        }
        if (k.snowy()) {                                           // the snow layer lying on it, two pixels high
            Matrix3x2f up = new Matrix3x2f(face);
            up.m21 -= .125f;
            quad(up, top, 0, 0, 16, 2, 0, 14, grey, cx, cy, e);
        }
    }

    private static String key(int kind) {
        return switch (kind) {
            case GrassRules.PODZOL -> BetterGrass.PODZOL;
            case GrassRules.MYCELIUM -> BetterGrass.MYCELIUM;
            case GrassRules.PATH -> BetterGrass.PATH;
            case GrassRules.CRIMSON, GrassRules.WARPED -> BetterGrass.NYLIUM;
            case GrassRules.SNOW -> BetterGrass.SNOWY;
            default -> BetterGrass.GRASS;
        };
    }

    private static Sprite sprite(SpriteAtlasTexture atlas, String name) { return atlas.getSprite(Identifier.ofVanilla("block/" + name)); }

    private static int shade(int rgb, float light) {
        return 0xFF000000 | Math.round((rgb >> 16 & 255) * light) << 16 | Math.round((rgb >> 8 & 255) * light) << 8 | Math.round((rgb & 255) * light);
    }

    /**
     * Part of a block picture on a face: (a, b, w, h) on the face and the part's corner (u, v) in the picture, all in
     * sixteenths of a block. face = one block edge as 1, from the hill's top corner (cx, cy); e = that edge in Kx units.
     */
    private static void quad(Matrix3x2f face, Sprite sprite, int a, int b, int w, int h, int u, int v, int argb, float cx, float cy, float e) {
        int tw = atlasW, th = atlasH;
        float pw = (sprite.getMaxU() - sprite.getMinU()) * tw / 16f, ph = (sprite.getMaxV() - sprite.getMinV()) * th / 16f;
        var m = PreviewKit.at(cx, cy, Kx.px(e));
        try {
            m.mul(face);
            m.scale(1 / 16f, 1 / 16f);
            Kx.c.drawTexture(RenderPipelines.GUI_TEXTURED, SpritePaint.BLOCKS, a, b, sprite.getMinU() * tw + u * pw, sprite.getMinV() * th + v * ph,
                    w, h, Math.max(1, Math.round(w * pw)), Math.max(1, Math.round(h * ph)), tw, th, argb);
        } finally {
            m.popMatrix();
        }
    }
}
