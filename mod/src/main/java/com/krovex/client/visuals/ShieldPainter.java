package com.krovex.client.visuals;

import com.krovex.client.features.ClearShield;
import com.krovex.client.features.ShieldSkins;
import com.krovex.client.visuals.SkinPainter.Front;
import com.krovex.client.visuals.SkinPainter.Skin;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.item.ItemRenderState;
import net.minecraft.client.render.model.ModelBaker;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.component.Component;
import net.minecraft.component.ComponentMap;
import net.minecraft.component.ComponentType;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemDisplayContext;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.util.HeldItemContext;
import net.minecraft.util.math.Direction;
import org.joml.Vector3f;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Shield Skins on Minecraft's own shield. The shield is a small model, not a flat picture, so the look travels with what
 * the model is told about the item ({@link Dressed}, from KrovexShieldStateMixin). When it is drawn (KrovexShieldModelMixin)
 * the plate loses its two big sides and gets them back with a picture of {@link SkinPainter} (in first person you only see
 * the inner one); edges and handle are the resource pack's. A shield with a banner keeps it. Transparent Shield (ClearShield) comes along the same way.
 * Render thread only. While both modules are off a shield costs a few checks and nothing is made.
 */
public final class ShieldPainter {
    private ShieldPainter() {}

    private static boolean broken, clearBroken;

    /** What the shield model is told: the item's components as always, its painted front (or null) and how see-through it is. */
    public static final class Dressed implements ComponentMap {
        private final ComponentMap item;
        private final Front front;
        private final boolean glow;
        private final float alpha;

        private Dressed(ComponentMap item, Front front, boolean glow, float alpha) {
            this.item = item;
            this.front = front;
            this.glow = glow;
            this.alpha = alpha;
        }

        public Front front() { return front; }

        @Override public <T> T get(ComponentType<? extends T> type) { return item.get(type); }
        @Override public Set<ComponentType<?>> getTypes() { return item.getTypes(); }
        @Override public boolean contains(ComponentType<?> type) { return item.contains(type); }
        @Override public Iterator<Component<?>> iterator() { return item.iterator(); }
        @Override public int size() { return item.size(); }

        // the inventory's item cache tells pictures apart by this
        @Override public boolean equals(Object o) {
            return o == this || o instanceof Dressed d && d.front == front && d.glow == glow && d.alpha == alpha && d.item.equals(item);
        }
        @Override public int hashCode() { return item.hashCode() * 31 + System.identityHashCode(front); }
    }

    // ------------------------------------------------------------------ an item gets its model

    /** Called for every item with a model of its own kind (chests, heads, shields): gives a shield its look. */
    public static Object dress(Object data, ItemRenderState state, ItemStack stack, ItemDisplayContext ctx, HeldItemContext holder) {
        if (!stack.isOf(Items.SHIELD) || !(data instanceof ComponentMap item)) return data;
        LivingEntity owner = holder == null ? null : holder.getEntity();
        Front front = null;
        boolean glow = false;
        try {
            if (!broken && !SkinPainter.broken() && ShieldSkins.on() && plain(stack)) {
                MinecraftClient mc = MinecraftClient.getInstance();
                Skin skin = mc.player == null || !mc.isOnThread() ? null : skin(mc, stack, ctx, owner);
                if (skin != null && skin.style > 0) {
                    front = SkinPainter.front(mc.getAtlasManager().getSprite(ModelBaker.SHIELD_BASE_NO_PATTERN), skin, size(ctx));
                    glow = skin.mine;
                }
            }
        } catch (RuntimeException e) {
            fail(e);
            front = null;
        }
        float alpha = alpha(ctx, owner);
        if (front == null && alpha >= 1) return data;
        if (front != null && alpha < 1) {
            ClearQueue.know(RenderLayers.entitySolid(front.id()), front.id());
            ClearQueue.know(RenderLayers.entityTranslucent(front.id()), front.id());
        }
        if (front != null) state.markAnimated();             // a slot shows the picture as it is now, every frame
        return new Dressed(item, front, glow, alpha);
    }

    private static float alpha(ItemDisplayContext ctx, LivingEntity owner) {
        if (clearBroken) return 1;
        try {
            return ClearShield.alpha(ctx, owner);
        } catch (RuntimeException e) {
            clearFail(e);
            return 1;
        }
    }

    private static Skin skin(MinecraftClient mc, ItemStack stack, ItemDisplayContext ctx, LivingEntity owner) {
        // a slot is yours; the game names you as the owner of every icon, also when a HUD draws what somebody else holds
        if (ctx == ItemDisplayContext.GUI) return owner != null && owner != mc.player || heldByOther(mc, stack) ? null : ShieldSkins.mine();
        if (owner == null) return ctx.isFirstPerson() ? ShieldSkins.mine() : null;       // a mod that draws the hand itself may not say whose it is
        if (owner == mc.player) return ShieldSkins.mine();
        return ctx == ItemDisplayContext.THIRD_PERSON_LEFT_HAND || ctx == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND ? ShieldSkins.of(owner) : null;
    }

    /** Some HUD mods draw what another player holds as an icon: that is not your shield. */
    private static boolean heldByOther(MinecraftClient mc, ItemStack stack) {
        if (mc.world == null) return false;
        for (AbstractClientPlayerEntity p : mc.world.getPlayers())
            if (p != mc.player && (p.getMainHandStack() == stack || p.getOffHandStack() == stack)) return true;
        return false;
    }

    /** No banner, no dye, and no other model given by a server or a data pack. */
    private static boolean plain(ItemStack stack) {
        var patterns = stack.get(DataComponentTypes.BANNER_PATTERNS);
        return (patterns == null || patterns.layers().isEmpty()) && !stack.contains(DataComponentTypes.BASE_COLOR)
                && Registries.ITEM.getId(stack.getItem()).equals(stack.get(DataComponentTypes.ITEM_MODEL))
                && !stack.contains(DataComponentTypes.CUSTOM_MODEL_DATA);
    }

    private static int size(ItemDisplayContext ctx) {
        return switch (ctx) {
            case GUI -> SkinPainter.SLOT;
            case FIRST_PERSON_LEFT_HAND, FIRST_PERSON_RIGHT_HAND -> SkinPainter.HAND;
            default -> SkinPainter.FAR;
        };
    }

    // ------------------------------------------------------------------ the model is drawn

    /** Where the shield is drawn to: the game's own queue, or Transparent Shield's in front of it. */
    public static OrderedRenderCommandQueue queue(ComponentMap data, OrderedRenderCommandQueue queue) {
        if (!(data instanceof Dressed d) || d.alpha >= 1 || clearBroken) return queue;
        try {
            return ClearShield.wrap(queue, d.alpha);
        } catch (RuntimeException e) {
            clearFail(e);
            return queue;
        }
    }

    /** The painted front that goes on this plate, or null: then it is drawn as it is. */
    public static Front front(ComponentMap data, ModelPart plate) {
        if (broken || !(data instanceof Dressed d) || d.front == null) return null;
        try {
            if (!usual(plate)) return null;
            rest();                                          // all of it is made here, so that nothing can go wrong half way
            face();
            painted(d.front);
            return d.front;
        } catch (RuntimeException e) {
            fail(e);
            return null;
        }
    }

    /** Your own glows a little in the dark, like your weapons. */
    public static int light(ComponentMap data, int light) {
        return data instanceof Dressed d && d.glow ? LightmapTextureManager.applyEmission(light, 7) : light;
    }

    private static final float X = -6, Y = -11, Z = -2, W = 12, H = 22, D = 1;
    private static final Set<Direction> BIG = EnumSet.of(Direction.NORTH, Direction.SOUTH);      // outside and inside
    private static ModelPart rest, face;
    private static final Map<ModelPart, Boolean> USUAL = new IdentityHashMap<>();    // held and raised shields have a plate each
    private static final Map<Integer, ModelPart> PAINTED = new HashMap<>();          // by the width of the picture

    /** The plate still is Minecraft's: another mod may have given the shield another shape, which then stays as it is. */
    private static boolean usual(ModelPart plate) {
        Boolean known = USUAL.get(plate);
        if (known != null) return known;
        if (USUAL.size() > 8) USUAL.clear();                 // the old ones of a resource reload
        int[] boxes = new int[2];
        plate.forEachCuboid(new MatrixStack(), (entry, path, index, c) -> {
            boxes[0]++;
            if (c.minX == X && c.minY == Y && c.minZ == Z && c.maxX == X + W && c.maxY == Y + H && c.maxZ == Z + D && c.sides.length == 6) boxes[1]++;
        });
        boolean usual = plate.getClass() == ModelPart.class && boxes[0] == 1 && boxes[1] == 1;
        USUAL.put(plate, usual);
        return usual;
    }

    /** Draws its sides itself: Sodium keeps its own copy of a box from the moment it is made and would use the old places in the picture. */
    private static final class Plate extends ModelPart.Cuboid {
        private Plate(Set<Direction> sides) { super(0, 0, X, Y, Z, W, H, D, 0, 0, 0, false, 64, 64, sides); }

        @Override public void renderCuboid(MatrixStack.Entry at, VertexConsumer out, int light, int overlay, int color) {
            Vector3f n = new Vector3f(), p = new Vector3f();
            for (ModelPart.Quad q : sides) {
                at.transformNormal(q.direction(), n);
                for (ModelPart.Vertex v : q.vertices()) {
                    at.getPositionMatrix().transformPosition(v.worldX(), v.worldY(), v.worldZ(), p);
                    out.vertex(p.x, p.y, p.z, color, v.u(), v.v(), overlay, light, n.x, n.y, n.z);
                }
            }
        }
    }

    private static ModelPart.Cuboid cuboid(Set<Direction> sides) {
        return new ModelPart.Cuboid(0, 0, X, Y, Z, W, H, D, 0, 0, 0, false, 64, 64, sides);
    }

    /** The plate without its two big sides. */
    public static ModelPart rest() {
        return rest != null ? rest : (rest = new ModelPart(List.of(cuboid(EnumSet.complementOf(EnumSet.copyOf(BIG)))), Map.of()));
    }

    /** The two big sides alone, as the game has them: for the shine, which goes by the place in the game's own picture. */
    public static ModelPart face() {
        return face != null ? face : (face = new ModelPart(List.of(cuboid(BIG)), Map.of()));
    }

    /** The two big sides alone, on our picture (that one shows nothing else, with a small border round it). */
    public static ModelPart painted(Front f) {
        ModelPart part = PAINTED.get(f.w());
        if (part != null) return part;
        ModelPart.Cuboid c = new Plate(BIG);
        for (int side = 0; side < c.sides.length; side++) {
            ModelPart.Quad q = c.sides[side];
            float left = 64;                                 // the outside is at 1, 1 of the unfolded picture, the inside at 14, 1
            for (ModelPart.Vertex v : q.vertices()) left = Math.min(left, v.u() * 64);
            ModelPart.Vertex[] to = new ModelPart.Vertex[q.vertices().length];
            for (int i = 0; i < to.length; i++) {
                ModelPart.Vertex v = q.vertices()[i];
                float u = (v.u() * 64 - left) / W, t = (v.v() * 64 - 1) / H;        // 0..1 on this side
                to[i] = v.remap((1 + u * (f.w() - 2)) / f.w(), (1 + t * (f.h() - 2)) / f.h());
            }
            c.sides[side] = new ModelPart.Quad(to, q.direction());
        }
        PAINTED.put(f.w(), part = new ModelPart(List.of(c), Map.of()));
        return part;
    }

    private static void fail(RuntimeException e) {
        broken = true;
        org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Shield Skins switched off for this session", e);
    }

    private static void clearFail(RuntimeException e) {
        clearBroken = true;
        org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Transparent Shield switched off for this session", e);
    }
}
