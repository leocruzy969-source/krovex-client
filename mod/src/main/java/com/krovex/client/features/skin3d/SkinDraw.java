package com.krovex.client.features.skin3d;

import com.krovex.client.features.Features;
import com.krovex.client.features.Outfits;
import com.krovex.client.features.skin3d.SkinMesh.Part;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.entity.feature.ArmorFeatureRenderer;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.Identifier;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The blocks on whole player figures, in the world and in menus. Everything happens at the moment the body is really drawn
 * (KrovexSkinLayerMixin): the flat outer parts that get blocks are switched off, the body is drawn, they are switched on
 * again, and the blocks go into the same buffer with the same pose, light, hurt colour and tint.
 */
public final class SkinDraw {
    private SkinDraw() {}

    private static final Part[] PARTS = Part.values();
    /** Boxes of the outer parts in Minecraft's own model (skin pixels; the sleeves are the wide ones). */
    private static final float[][] BOX = {
            {-4, -8, -4, 4, 0, 4}, {-4, 0, -2, 4, 12, 2}, {-3, -2, -2, 1, 10, 2}, {-1, -2, -2, 3, 10, 2}, {-2, 0, -2, 2, 12, 2}, {-2, 0, -2, 2, 12, 2}};
    private static final int HAT = 1 << Part.HAT.ordinal(), JACKET = 1 << Part.JACKET.ordinal(),
            SLEEVES = 1 << Part.RIGHT_SLEEVE.ordinal() | 1 << Part.LEFT_SLEEVE.ordinal(),
            PANTS = 1 << Part.RIGHT_PANTS.ordinal() | 1 << Part.LEFT_PANTS.ordinal(), ALL = HAT | JACKET | SLEEVES | PANTS;
    /** Next to the part bits: a cape hangs on the back, the jacket stays thin there. */
    private static final int CAPE = 1 << PARTS.length;
    private static final float UNDER_CAPE = .3f;

    // settings, read once a tick
    private static int wanted = ALL;
    private static boolean on, onlyMe;
    private static float hat = (float) Skin3D.HEAD_SIZE_DEFAULT, body = (float) Skin3D.SIZE_DEFAULT;
    private static double distance = Skin3D.DISTANCE_DEFAULT, reach = Skin3D.DISTANCE_DEFAULT;

    /** What we know about a model: which parts are still Minecraft's own box, and thin or wide arms. */
    private record Shape(int parts, boolean slim) {}
    private static final Shape NONE = new Shape(0, false);
    private static final Map<PlayerEntityModel, Shape> SHAPES = new WeakHashMap<>();

    // players drawn with blocks lately (so nobody at the edge flips to and fro), and everybody inside the picked distance
    private static IntOpenHashSet near = new IntOpenHashSet(), before = new IntOpenHashSet();
    private static final IntOpenHashSet CROWD = new IntOpenHashSet();
    private static int crowd, quiet;
    private static boolean inWorld;

    /** Once a client tick. */
    public static void tick(MinecraftClient client) {
        if (Skin3D.taken()) return;
        if (Skin3D.broken()) { on = false; SkinMesh.clear(); return; }   // nothing is drawn any more: let the shapes go
        try {
            boolean was = on;
            on = Skin3D.on();
            if (was && !on) SkinMesh.clear();
            wanted = (flag(Skin3D.HEAD) ? HAT : 0) | (flag(Skin3D.BODY) ? JACKET : 0) | (flag(Skin3D.ARMS) ? SLEEVES : 0) | (flag(Skin3D.LEGS) ? PANTS : 0);
            onlyMe = Features.flag(Skin3D.ID, Skin3D.ONLY_ME, false);
            hat = (float) Math.clamp(Features.value(Skin3D.ID, Skin3D.HEAD_SIZE, Skin3D.HEAD_SIZE_DEFAULT), Skin3D.HEAD_SIZE_MIN, Skin3D.HEAD_SIZE_MAX);
            if (Math.abs(hat - .7f) < .015f) hat = .68f;         // .70 = exactly the brim of the Krovex top hat, that would flicker
            body = (float) Math.clamp(Features.value(Skin3D.ID, Skin3D.SIZE, Skin3D.SIZE_DEFAULT), Skin3D.SIZE_MIN, Skin3D.SIZE_MAX);
            distance = Math.clamp(Features.value(Skin3D.ID, Skin3D.DISTANCE, Skin3D.DISTANCE_DEFAULT), Skin3D.DISTANCE_MIN, Skin3D.DISTANCE_MAX);

            if (!CROWD.isEmpty()) { crowd = CROWD.size(); CROWD.clear(); quiet = 0; }
            else if (++quiet > 20) crowd = 0;                    // slow frames: a tick without a picture says nothing
            // many players near: the blocks end earlier, slowly, so it never jumps
            double to = crowd <= 16 ? distance : Math.max(Math.min(6, distance), distance * 16 / crowd);
            reach += (to - reach) * .1;
            if (!near.isEmpty()) { var old = before; before = near; near = old; near.clear(); }

            SkinMesh.tick();
            boolean world = client.world != null;
            if (inWorld && !world) { SkinMesh.clear(); near.clear(); before.clear(); }
            inWorld = world;
        } catch (RuntimeException | LinkageError e) { on = false; Skin3D.fail(e); }
    }

    private static boolean flag(String key) { return Features.flag(Skin3D.ID, key, true); }

    // ------------------------------------------------------------------ the figure drawn from a render state

    /** The blocks for this body, or null = leave everything as Minecraft draws it. */
    public static SkinMesh mesh(Object model, Object state, int colour) {
        // see-through (an invisible team mate): the sides of the blocks would show through each other
        if (!(model instanceof PlayerEntityModel m) || !(state instanceof PlayerEntityRenderState s) || colour >>> 24 != 255) return null;
        if (!on || Skin3D.broken()) return null;
        try {
            if (s.invisible || s.skinTextures == null || shape(m).parts == 0) return null;
            Identifier skin = s.skinTextures.body().texturePath();
            if (onlyMe && !mine(s, skin) || !close(s) || shadows()) return null;
            return SkinMesh.of(skin, shape(m).slim);
        } catch (RuntimeException | LinkageError e) { Skin3D.fail(e); return null; }
    }

    /** The parts (one bit each) that get blocks now. Reads the model as the pose left it, so parts switched off stay off. */
    public static int parts(PlayerEntityModel m, PlayerEntityRenderState s, SkinMesh mesh) {
        try {
            int parts = shape(m).parts & wanted;
            if (s != null && parts != 0) {
                if ((parts & HAT) != 0 && (covers(s.equippedHeadStack, EquipmentSlot.HEAD) || s.wearingSkullType != null || !s.headItemRenderState.isEmpty()))
                    parts &= ~HAT;
                if (covers(s.equippedChestStack, EquipmentSlot.CHEST)) parts &= ~(JACKET | SLEEVES);
                if (covers(s.equippedLegsStack, EquipmentSlot.LEGS)) parts &= body > .45f ? ~(PANTS | JACKET) : ~PANTS;
            }
            if (parts == 0) return 0;
            for (Part p : PARTS) {
                int bit = 1 << p.ordinal();
                if ((parts & bit) == 0) continue;
                ModelPart flat = flat(m, p), limb = limb(m, p);
                if (!flat.visible || flat.hidden || !limb.visible || !mesh.has(p)) parts &= ~bit;
            }
            return (parts & JACKET) != 0 && s != null && s.capeVisible && s.skinTextures.cape() != null ? parts | CAPE : parts;
        } catch (RuntimeException | LinkageError e) { Skin3D.fail(e); return 0; }
    }

    /** Switches the flat parts off for the one draw call of the body, and on again after it. The model is shared by all players. */
    public static void flat(PlayerEntityModel m, int parts, boolean shown) {
        for (Part p : PARTS) if ((parts & 1 << p.ordinal()) != 0) flat(m, p).visible = shown;
    }

    /** Draws the blocks into the buffer of the body. */
    public static void draw(PlayerEntityModel m, SkinMesh mesh, int parts, MatrixStack matrices, VertexConsumer out, int light, int overlay, int colour) {
        if (Skin3D.broken()) return;
        matrices.push();
        try {
            m.getRootPart().applyTransform(matrices);
            for (Part p : PARTS) {
                if ((parts & 1 << p.ordinal()) == 0) continue;
                matrices.push();
                try {
                    limb(m, p).applyTransform(matrices);
                    flat(m, p).applyTransform(matrices);
                    float t = thickness(p);
                    mesh.emit(p, matrices.peek(), out, t, p == Part.JACKET && (parts & CAPE) != 0 ? Math.min(t, UNDER_CAPE) : t, light, overlay, colour);
                } finally { matrices.pop(); }
            }
        } catch (RuntimeException | LinkageError e) { Skin3D.fail(e); }
        finally { matrices.pop(); }
    }

    /** How far the blocks of a part stand out, in skin pixels. Slightly different, so overlapping fronts never share a plane. */
    static float thickness(Part p) {
        return switch (p) {
            case HAT -> hat;
            case JACKET -> body;
            case RIGHT_SLEEVE, LEFT_SLEEVE -> body + .03f;
            case RIGHT_PANTS, LEFT_PANTS -> body - .03f;
        };
    }

    // ------------------------------------------------------------------ the figure in a menu without a render state

    /** The blocks for a skin shown on a bare model (skin and account pages), or null. */
    public static SkinMesh menuMesh(PlayerEntityModel m, Identifier skin) {
        if (!on || skin == null || Skin3D.broken()) return null;
        try {
            return shape(m).parts == 0 ? null : SkinMesh.of(skin, shape(m).slim);
        } catch (RuntimeException | LinkageError e) { Skin3D.fail(e); return null; }
    }

    // ------------------------------------------------------------------ who and where

    private static boolean mine(PlayerEntityRenderState s, Identifier skin) {
        if (s.id == Integer.MIN_VALUE || Outfits.isFigure(s)) return true;            // the figure in our menus
        var me = MinecraftClient.getInstance().player;
        // our own preview figures have ids below 0; a stranger who happens to wear the same default skin is not you
        return me == null || s.id == me.getId() || s.id < 0 && skin.equals(me.getSkin().body().texturePath());
    }

    private static boolean close(PlayerEntityRenderState s) {
        double d = s.squaredDistanceToCamera;
        if (d <= 0 || s.id == Integer.MIN_VALUE) return true;                         // a figure in a menu
        var me = MinecraftClient.getInstance().player;
        if (me != null && s.id == me.getId()) return true;
        if (d > distance * distance) return false;
        CROWD.add(s.id);
        double r = before.contains(s.id) || near.contains(s.id) ? reach : reach - 1;  // a block nearer before the blocks come back
        if (d > r * r) return false;
        near.add(s.id);
        return true;
    }

    private static boolean covers(ItemStack worn, EquipmentSlot slot) {
        // an elytra sits on the back only
        return worn != null && !worn.isEmpty() && !worn.isOf(Items.ELYTRA) && ArmorFeatureRenderer.hasModel(worn, slot);
    }

    // ------------------------------------------------------------------ the model

    private static Shape shape(PlayerEntityModel m) {
        Shape known = SHAPES.get(m);
        if (known == null) SHAPES.put(m, known = look(m));
        return known;
    }

    /** Capes, ears and armour are player models too, without a jacket. A box other than Minecraft's = another mod changed it: flat. */
    private static Shape look(PlayerEntityModel m) {
        if (m.jacket.isEmpty()) return NONE;
        int parts = 0;
        boolean slim = false;
        for (Part p : PARTS) {
            boolean sleeve = p == Part.RIGHT_SLEEVE || p == Part.LEFT_SLEEVE;
            // a part of another class draws itself in its own way, even around Minecraft's box (SkinBoxes does the same)
            if (flat(m, p).getClass() != ModelPart.class || limb(m, p).getClass() != ModelPart.class) continue;
            float[] want = BOX[p.ordinal()];
            int[] boxes = new int[2];                            // all, Minecraft's own (1 = wide or no arm, 2 = thin arm)
            flat(m, p).forEachCuboid(new MatrixStack(), (entry, path, index, c) -> {
                boxes[0]++;
                if (c.minY != want[1] || c.minZ != want[2] || c.maxY != want[4] || c.maxZ != want[5]) return;
                if (c.minX == want[0] && c.maxX == want[3]) boxes[1] = 1;
                else if (sleeve && c.minX == Math.max(want[0], -2) && c.maxX == Math.min(want[3], 2)) boxes[1] = 2;
            });
            if (boxes[0] != 1 || boxes[1] == 0) continue;
            parts |= 1 << p.ordinal();
            if (boxes[1] == 2) slim = true;
        }
        return parts == 0 ? NONE : new Shape(parts, slim);
    }

    private static ModelPart flat(PlayerEntityModel m, Part p) {
        return switch (p) {
            case HAT -> m.hat;
            case JACKET -> m.jacket;
            case RIGHT_SLEEVE -> m.rightSleeve;
            case LEFT_SLEEVE -> m.leftSleeve;
            case RIGHT_PANTS -> m.rightPants;
            case LEFT_PANTS -> m.leftPants;
        };
    }

    private static ModelPart limb(PlayerEntityModel m, Part p) {
        return switch (p) {
            case HAT -> m.head;
            case JACKET -> m.body;
            case RIGHT_SLEEVE -> m.rightArm;
            case LEFT_SLEEVE -> m.leftArm;
            case RIGHT_PANTS -> m.rightLeg;
            case LEFT_PANTS -> m.leftLeg;
        };
    }

    // ------------------------------------------------------------------ shader packs

    private static boolean iris = FabricLoader.getInstance().isModLoaded("iris");
    private static Object irisApi;
    private static Method irisShadows;

    /** True while an Iris shader pack draws the shadows: the flat layer is enough there and costs half. */
    private static boolean shadows() {
        if (!iris) return false;
        try {
            if (irisShadows == null) {
                Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                irisApi = api.getMethod("getInstance").invoke(null);
                irisShadows = api.getMethod("isRenderingShadowPass");
            }
            return Boolean.TRUE.equals(irisShadows.invoke(irisApi));
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            iris = false;
            return false;
        }
    }
}
