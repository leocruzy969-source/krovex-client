package com.krovex.client.features;

import com.krovex.client.features.skin3d.Skin3D;
import com.krovex.client.gui.kx.menu.ModuleSpecs;
import com.krovex.client.mixin.ItemRenderStateAccess;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.BipedEntityRenderState;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.render.item.ItemRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemDisplayContext;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.util.Arm;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;

/**
 * Sheathed: the weapons you are not holding hang on your own player. The sword at the waist, mace, spear, trident, bow and
 * crossbow on the back, an axe behind the other hip. They are the game's own item models (as you would hold them), so
 * resource packs, the enchantment shine, Mace Colours and Weapon Skins all show. A player layer of its own, only for you and
 * only on your screen: other players' weapons are never read, and nothing is sent.
 */
public final class Sheathed {
    private Sheathed() {}

    public static final String ID = "sheathed";
    public static final String NOTE = "Only you see it, so it never shows others what you carry. Look at yourself with F5 or in your inventory.";
    public static final String[] SIDES = {"Left", "Right"};
    public static final String[] LOOKS = {"In a sheath", "Bare blade"};

    public static void controls(List<ModuleSpecs.Control> l) {
        l.add(new ModuleSpecs.Choice("Sword side", "side", SIDES));
        l.add(new ModuleSpecs.Choice("Sword look", "look", LOOKS));
        l.add(new ModuleSpecs.Flag("Belt and straps", "belt", true));
        l.add(new ModuleSpecs.Flag("Sword", "sword", true));
        l.add(new ModuleSpecs.Flag("Mace", "mace", true));
        l.add(new ModuleSpecs.Flag("Spear", "spear", true));
        l.add(new ModuleSpecs.Flag("Axe", "axe", false));
        l.add(new ModuleSpecs.Flag("Trident", "trident", false));
        l.add(new ModuleSpecs.Flag("Bow and crossbow", "bow", false));
        l.add(new ModuleSpecs.Flag("Only from the hotbar", "hotbar", true));
    }

    // ------------------------------------------------------------------ what hangs where

    /**
     * One kind of weapon. {@code dir} = from the handle to the tip in Minecraft's own model of it, held in the right hand,
     * {@code flat} = the way its flat side looks; {@code min} / {@code max} = how long it may be on the body (skin pixels).
     */
    enum Kind {
        SWORD("sword", true, Items.DIAMOND_SWORD, 15, 17.5f, 1, 1, 0, -90, 55),
        SPEAR("spear", true, Items.IRON_SPEAR, 26, 34, -1, 1, 5, 270, -40),
        TRIDENT("trident", false, Items.TRIDENT, 24, 32, 0, 1, 0, 60, 0),
        MACE("mace", true, Items.MACE, 16, 20, 1, 1, 0, -90, 55),
        BOW("bow", false, Items.BOW, 14, 19, 1, 1, -80, 260, -40),
        CROSSBOW("bow", false, Items.CROSSBOW, 13, 18, -1, 1, -90, 0, -60),
        AXE("axe", false, Items.IRON_AXE, 12, 17, 1, 1, 0, -90, 55);

        final String key;
        final boolean usual;
        final Item sample;
        final float min, max;
        final Vector3f dir, flat;

        Kind(String key, boolean usual, Item sample, float min, float max, float x, float y, float rx, float ry, float rz) {
            this.key = key; this.usual = usual; this.sample = sample; this.min = min; this.max = max;
            Quaternionf q = new Quaternionf().rotationXYZ((float) Math.toRadians(rx), (float) Math.toRadians(ry), (float) Math.toRadians(rz));
            dir = q.transform(new Vector3f(x, y, 0).normalize());
            flat = q.transform(new Vector3f(0, 0, 1));
        }

        boolean waist() { return this == SWORD || this == AXE; }

        /** How good this item is as one of these; 0 = it is something else. */
        int rank(ItemStack s) {
            return switch (this) {
                case SWORD -> tier(s, ItemTags.SWORDS, Items.NETHERITE_SWORD, Items.DIAMOND_SWORD, Items.IRON_SWORD, Items.COPPER_SWORD, Items.GOLDEN_SWORD, Items.STONE_SWORD, Items.WOODEN_SWORD);
                case SPEAR -> tier(s, ItemTags.SPEARS, Items.NETHERITE_SPEAR, Items.DIAMOND_SPEAR, Items.IRON_SPEAR, Items.COPPER_SPEAR, Items.GOLDEN_SPEAR, Items.STONE_SPEAR, Items.WOODEN_SPEAR);
                case AXE -> tier(s, ItemTags.AXES, Items.NETHERITE_AXE, Items.DIAMOND_AXE, Items.IRON_AXE, Items.COPPER_AXE, Items.GOLDEN_AXE, Items.STONE_AXE, Items.WOODEN_AXE);
                default -> s.isOf(sample) ? 1 : 0;
            };
        }

        /** Best first. A weapon of another mod counts between iron and diamond. */
        private static int tier(ItemStack s, TagKey<Item> family, Item... best) {
            for (int k = 0; k < best.length; k++) if (s.isOf(best[k])) return (best.length - k) * 2;
            return s.isIn(family) ? 11 : 0;
        }
    }

    private static final Kind[] KINDS = Kind.values();

    /** What one place on the body holds now. */
    private static final class Place {
        ItemStack stack = ItemStack.EMPTY;                   // the best one you have, also while you hold it
        int slot = -1;
        boolean held;
        long since;                                          // when it was put there
        boolean fromHand;                                    // it came out of your hand: it moves over
    }

    private static final Place[] PLACES = new Place[KINDS.length];
    static { for (int i = 0; i < PLACES.length; i++) PLACES[i] = new Place(); }

    // settings, read once a tick
    private static boolean on, broken, bare, belt = true;
    private static int side = 1;                             // 1 = the sword hangs on the player's left, -1 = right
    private static final boolean[] shown = new boolean[KINDS.length];
    /** "See it in game": weapons you do not have are shown as examples. */
    public static boolean examples;
    private static long previewed;                           // when the settings preview was last drawn
    private static WeakReference<PlayerEntityRenderState> preview = new WeakReference<>(null);
    private static ItemStack[] samples;

    private static final long MOVE = 260_000_000L, APPEAR = 160_000_000L;

    /** Once a client tick: reads the settings and looks through your own hotbar. */
    public static void tick(MinecraftClient mc) {
        if (broken) return;
        boolean was = on;
        on = Features.on(ID);
        if (!on && !(previewed != 0 && System.nanoTime() - previewed < 500_000_000L)) {
            if (was || previewed != 0) for (Place p : PLACES) { p.stack = ItemStack.EMPTY; p.held = false; }
            previewed = 0;
            return;
        }
        try {
            side = Math.round(Features.value(ID, "side", 0)) == 1 ? -1 : 1;
            bare = Math.round(Features.value(ID, "look", 0)) == 1;
            belt = Features.flag(ID, "belt", true);
            for (Kind k : KINDS) shown[k.ordinal()] = Features.flag(ID, k.key, k.usual);
            ClientPlayerEntity me = mc.player;
            if (me == null) { for (Place p : PLACES) p.stack = ItemStack.EMPTY; return; }
            var bag = me.getInventory();
            look(bag::getStack, Features.flag(ID, "hotbar", true) ? 9 : 36, bag.getSelectedSlot(), System.nanoTime());
        } catch (RuntimeException e) { fail(e); }
    }

    /** Finds the best weapon of each kind; with enchantments wins between two of the same. */
    static void look(IntFunction<ItemStack> slots, int end, int selected, long now) {
        for (Kind k : KINDS) {
            ItemStack best = ItemStack.EMPTY;
            int slot = -1, rank = 0;
            if (shown[k.ordinal()]) for (int i = 0; i < end; i++) {
                ItemStack s = slots.apply(i);
                if (s.isEmpty()) continue;
                int r = k.rank(s);
                if (r > 0 && s.hasEnchantments()) r++;
                if (r > rank) { rank = r; best = s; slot = i; }
            }
            put(PLACES[k.ordinal()], best, slot, slot >= 0 && slot == selected, now);
        }
    }

    private static void put(Place p, ItemStack stack, int slot, boolean held, long now) {
        boolean hung = !p.stack.isEmpty() && !p.held, same = !p.stack.isEmpty() && !stack.isEmpty() && p.stack.getItem() == stack.getItem();
        if (!stack.isEmpty() && !held && !(hung && same)) {
            p.fromHand = p.held && same;
            p.since = now;
        }
        p.stack = stack;
        p.slot = slot;
        p.held = held;
    }

    private static void fail(Throwable e) {
        broken = true;
        org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Sheathed switched off for this session", e);
    }

    // ------------------------------------------------------------------ the player layer

    public static void register() {
        LivingEntityFeatureRendererRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (renderer instanceof PlayerEntityRenderer<?> player) helper.register(new Layer(player, context));
        });
    }

    private static final class Layer extends FeatureRenderer<PlayerEntityRenderState, PlayerEntityModel> {
        private final PlayerEntityModel pose;                // only for the pose, like OutfitFeature: never drawn

        Layer(FeatureRendererContext<PlayerEntityRenderState, PlayerEntityModel> player, EntityRendererFactory.Context context) {
            super(player);
            pose = new PlayerEntityModel(context.getPart(EntityModelLayers.PLAYER), false);
        }

        @Override
        public void render(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, PlayerEntityRenderState state, float limbAngle, float limbDistance) {
            if (broken) return;
            boolean example = preview.get() == state;
            if (!on && !example) return;
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc.player == null || !example && state.id != mc.player.getId() && !Outfits.isFigure(state)) return;
            if (hidden(state)) return;
            try {
                hang(mc, matrices, queue, light, state, pose, example);
            } catch (RuntimeException e) { fail(e); }
        }
    }

    static boolean hidden(PlayerEntityRenderState s) {
        return s.invisible || s.spectator || s.isGliding || s.isInPose(EntityPose.SLEEPING);
    }

    private static void hang(MinecraftClient mc, MatrixStack matrices, OrderedRenderCommandQueue queue, int light,
                             PlayerEntityRenderState state, PlayerEntityModel pose, boolean example) {
        Body body = null;
        long now = System.nanoTime();
        boolean menu = example || Outfits.isFigure(state);   // a figure in a menu: nothing moves over from its hand
        for (Kind k : KINDS) {
            Place p = PLACES[k.ordinal()];
            if (!shown[k.ordinal()]) continue;
            ItemStack stack = p.stack;
            float t = 1;
            boolean empty = false;                           // the sword is in your hand: its sheath stays on the belt
            if (stack.isEmpty()) {
                if (!example && !examples) continue;
                stack = sample(k);
            } else if (!example) {
                empty = p.held || p.slot == mc.player.getInventory().getSelectedSlot();
                if (empty && (k != Kind.SWORD || bare)) continue;
                if (!menu) t = Math.min(1, (now - p.since) / (float) (p.fromHand ? MOVE : APPEAR));
            }
            if (body == null) {
                pose.setAngles(state);
                body = new Body(state, pose, side);
            }
            // a state of its own each time: the queue keeps its lists until everything is drawn
            ItemRenderState item = new ItemRenderState();
            mc.getItemModelManager().updateForLivingEntity(item, stack, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, mc.player);
            if (item.isEmpty()) continue;
            Grip grip = Grip.of(k, item);
            Matrix4f at = body.place(k, grip);
            if (k == Kind.SWORD) SheathGear.submit(matrices, queue, light, body.torso, body.out(), side, at, grip, SheathGear.look(stack), !bare && grip.fits(), belt);
            if (empty) continue;
            submit(matrices, queue, light, state.outlineColor, item, t >= 1 ? at : p.fromHand ? body.fromHand(k, grip, at, t) : grow(grip, at, t));
        }
    }

    static void submit(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, int outline, ItemRenderState item, Matrix4f at) {
        Vector3f move = at.getTranslation(new Vector3f()), size = at.getScale(new Vector3f());
        matrices.push();
        try {
            matrices.translate(move.x, move.y, move.z);
            matrices.multiply(at.getNormalizedRotation(new Quaternionf()));
            matrices.scale(size.x, size.y, size.z);
            item.render(matrices, queue, light, HitColour.overlay(OverlayTexture.DEFAULT_UV), outline);
        } finally {
            matrices.pop();
        }
    }

    // ------------------------------------------------------------------ the shape of an item

    /**
     * Where an item's handle, tip and flat side are, measured on the model as it is held in the right hand (blocks). Every
     * pack makes its models fit the hand, so this also works for 3D models and models of another size.
     */
    record Grip(Vector3f dir, Vector3f flat, Vector3f across, float low, float high, float midFlat, float midAcross, float half, float scale, float mouth, float wide, float thick) {
        private static final Map<Object, Grip> KNOWN = new HashMap<>();

        static Grip of(Kind k, ItemRenderState item) {
            Object key = null;
            if (item instanceof ItemRenderStateAccess a && a.krovex$layerCount() > 0) {
                var quads = a.krovex$layers()[0].getQuads();
                key = quads.isEmpty() ? null : new Key(quads.get(0), quads.size(), k);
            }
            Grip g = key == null ? null : KNOWN.get(key);
            if (g != null) return g;
            g = measure(k, item);
            if (KNOWN.size() > 64) KNOWN.clear();            // moving models, resource packs
            if (key != null) KNOWN.put(key, g);
            return g;
        }

        /** By identity: the pieces of a model are made once per resource load. */
        private record Key(Object quad, int count, Kind kind) {
            @Override public int hashCode() { return System.identityHashCode(quad) * 31 + count; }
            @Override public boolean equals(Object o) { return o instanceof Key k && k.quad == quad && k.count == count && k.kind == kind; }
        }

        static Grip measure(Kind k, ItemRenderState item) {
            java.util.ArrayList<Vector3f> points = new java.util.ArrayList<>();
            item.load(v -> points.add(new Vector3f(v)));
            Vector3f dir = new Vector3f(k.dir), flat = new Vector3f(k.flat);
            points.removeIf(v -> !v.isFinite());
            if (points.size() < 4) return new Grip(dir, flat, dir.cross(flat, new Vector3f()), -.6f, .6f, 0, 0, .03f, 1, .4f, 1.5f, .5f);
            // a pack that holds it clearly at another angle: from the middle of its lower end to the middle of its upper end
            float[] ends = range(points, dir, 0);
            float part = (ends[1] - ends[0]) * .2f;
            Vector3f from = middle(points, dir, ends[0], ends[0] + part), to = middle(points, dir, ends[1] - part, ends[1]);
            if (from != null && to != null && to.distanceSquared(from) > 1e-4f) {
                Vector3f real = to.sub(from).normalize();
                float cos = real.dot(dir);
                if (cos < .96f && cos > .6f) {
                    dir = real;
                    flat.sub(new Vector3f(dir).mul(flat.dot(dir))).normalize();
                }
            }
            Vector3f across = dir.cross(flat, new Vector3f());
            float[] l = range(points, dir, points.size() > 60 ? 4 : 0), f = range(points, flat, 0);
            float[] a = new float[points.size()];
            for (int i = 0; i < a.length; i++) a[i] = points.get(i).dot(across);
            Arrays.sort(a);
            float length = Math.max(.05f, l[1] - l[0]) * 16;
            float scale = Math.clamp(length, k.min, k.max) / length;
            float midFlat = (f[0] + f[1]) / 2, midAcross = a[a.length / 2];
            float[] blade = blade(points, dir, flat, across, l[0], l[1], midFlat, midAcross);
            return new Grip(dir, flat, across, l[0], l[1], midFlat, midAcross, (f[1] - f[0]) / 2, scale, blade[0], blade[1] * 16 * scale, blade[2] * 16 * scale);
        }

        /** Where the blade begins behind the guard (0 = handle end, 1 = tip), and half its width and thickness. */
        private static float[] blade(List<Vector3f> points, Vector3f dir, Vector3f flat, Vector3f across, float low, float high, float midFlat, float midAcross) {
            int n = 20;
            List<List<Float>> in = new java.util.ArrayList<>();
            for (int i = 0; i < n; i++) in.add(new java.util.ArrayList<>());
            for (Vector3f v : points) {
                float d = (v.dot(dir) - low) / Math.max(.01f, high - low);
                if (d >= 0 && d <= 1) in.get(Math.min(n - 1, (int) (d * n))).add(Math.abs(v.dot(across) - midAcross));
            }
            float[] wide = new float[n];                     // -1 = nothing there; what lies far outside is the empty corners of a flat picture
            for (int i = 0; i < n; i++) {
                List<Float> l = in.get(i);
                l.sort(null);
                int last = l.size() - 1;
                while (last > 0 && l.get(last) > Math.max(.05f, l.get(l.size() / 2) * 2.1f)) last--;
                wide[i] = last < 0 ? -1 : l.get(last);
            }
            int guard = 2;
            for (int i = 2; i < n / 2; i++) if (wide[i] > wide[guard]) guard = i;
            int start = guard + 1;
            while (start < n / 2 && wide[start] > wide[guard] * .75f) start++;
            float mouth = Math.clamp((start - .8f) / n, .28f, .42f), w = 0, t = 0;
            for (int i = (int) (mouth * n) + 1; i < n; i++) w = Math.max(w, wide[i]);
            for (Vector3f v : points) if ((v.dot(dir) - low) / Math.max(.01f, high - low) > mouth + .05f) t = Math.max(t, Math.abs(v.dot(flat) - midFlat));
            return new float[] {mouth, w, t};
        }

        /** A sheath of a sensible size can hold it. */
        boolean fits() { return wide > .3f && wide < 3.2f && thick < 1.6f; }

        /** The two ends along a line, without the {@code skip} outermost corners (the empty corners of a flat picture). */
        private static float[] range(List<Vector3f> points, Vector3f line, int skip) {
            float[] d = new float[points.size()];
            for (int i = 0; i < d.length; i++) d[i] = points.get(i).dot(line);
            Arrays.sort(d);
            return new float[] {d[skip], d[d.length - 1 - skip]};
        }

        private static Vector3f middle(List<Vector3f> points, Vector3f line, float from, float to) {
            Vector3f sum = new Vector3f();
            int n = 0;
            for (Vector3f v : points) { float d = v.dot(line); if (d >= from && d <= to) { sum.add(v); n++; } }
            return n == 0 ? null : sum.div(n);
        }

        float length() { return (high - low) * scale; }

        /** The model put so that its handle end is at {@code end}, its tip points along {@code to} and its flat side along {@code face}. */
        Matrix4f at(Vector3f end, Vector3f to, Vector3f face) {
            Vector3f a = new Vector3f(to).normalize(), n = new Vector3f(face).sub(new Vector3f(a).mul(a.dot(face))).normalize(), w = a.cross(n, new Vector3f());
            Matrix3f turn = new Matrix3f(a, n, w).mul(new Matrix3f(dir, flat, across).transpose());
            Vector3f handle = new Vector3f(dir).mul(low).add(new Vector3f(flat).mul(midFlat)).add(new Vector3f(across).mul(midAcross));
            return new Matrix4f().translation(end).mul(new Matrix4f().set(turn)).scale(scale).translate(handle.negate());
        }

        /** The middle of the item, in its own space. */
        Vector3f centre() {
            return new Vector3f(dir).mul((low + high) / 2).add(new Vector3f(flat).mul(midFlat)).add(new Vector3f(across).mul(midAcross));
        }
    }

    // ------------------------------------------------------------------ the places on the body

    private static float ease(float x) { x = Math.clamp(x, 0f, 1f); return x * x * (3 - 2 * x); }

    /** Your body as it is posed this moment. Lengths below are skin pixels: x to the player's left, y down, z to the back. */
    static final class Body {
        private final PlayerEntityRenderState state;
        private final PlayerEntityModel pose;
        private final Matrix4f torso;
        private final int side, over;                        // over: the shoulder the spear comes over, so that its lower end is not at the sword
        private final boolean chest, legs, wings, cape, elytra;
        private final float bent, sit, lean, back;
        private float depth;

        Body(PlayerEntityRenderState state, PlayerEntityModel pose, int side) { this(state, pose, side, Outfits.wearsWings(state)); }

        Body(PlayerEntityRenderState state, PlayerEntityModel pose, int side, boolean winged) {
            this.state = state;
            this.pose = pose;
            this.side = side;
            over = side;
            MatrixStack m = new MatrixStack();
            pose.getRootPart().applyTransform(m);
            pose.body.applyTransform(m);
            torso = new Matrix4f(m.peek().getPositionMatrix());
            chest = covers(state.equippedChestStack, EquipmentSlot.CHEST);
            legs = covers(state.equippedLegsStack, EquipmentSlot.LEGS);
            elytra = state.equippedChestStack != null && state.equippedChestStack.contains(DataComponentTypes.GLIDER);
            cape = !elytra && state.capeVisible && state.skinTextures != null && state.skinTextures.cape() != null;
            wings = winged && !elytra;
            // how far the torso leans forward, however it got there (sneaking, an emote, an animation)
            Vector3f down = torso.transformDirection(new Vector3f(0, 1, 0)).normalize();
            bent = (float) Math.atan2(down.z, Math.max(.01f, down.y));
            // both legs forward = sitting on something
            sit = ease((-Math.max(pose.leftLeg.pitch, pose.rightLeg.pitch) - .75f) / .5f);
            float hang = cape ? 6 + state.field_53537 / 2 + state.field_53536 : 0;
            lean = (float) Math.toRadians(elytra ? 13 : cape ? Math.clamp(hang, 0, 24) : 0);
            back = elytra ? 5 : cape ? chest ? 4.2f : 3.1f : chest ? 3.1f : 2.35f;
            depth = back + (wings ? 1.1f : 0);
        }

        /** How far armor stands out at the belt, in pixels. */
        float out() { return Math.max(chest ? 1.05f : legs ? .55f : 0, Skin3D.on() ? .6f : 0); }

        private static boolean covers(ItemStack s, EquipmentSlot slot) {
            if (s == null || s.isEmpty()) return false;
            var worn = s.get(DataComponentTypes.EQUIPPABLE);
            return worn != null && worn.slot() == slot && worn.assetId().isPresent() && !s.contains(DataComponentTypes.GLIDER);
        }

        /** Where this one hangs, from the item held in the right hand to the player's model space (blocks). */
        Matrix4f place(Kind k, Grip g) {
            Matrix4f at = new Matrix4f(torso).mul(k.waist() ? waist(k, g) : back(k, g));
            if (!k.waist()) return at;
            // a long one is lifted a little instead of going into the ground
            float low = at.transformPosition(new Vector3f(g.dir).mul(k == Kind.SWORD ? g.high : g.low).add(new Vector3f(g.across).mul(g.midAcross))).y * 16
                    - (state.isInSneakingPose ? 19.2f : 22.4f);  // the game draws a sneaking player 2 pixels lower
            return low <= 0 ? at : new Matrix4f().translation(0, -Math.min(low, 8) / 16, 0).mul(at);
        }

        private Matrix4f waist(Kind k, Grip g) { return k == Kind.SWORD ? belted(g) : axe(g); }

        /** The axe: its head behind the other hip, the handle down and forward. */
        private Matrix4f axe(Grip g) {
            int s = -side;
            float out = Math.max(legs ? .6f : 0, chest ? 1f : 0);
            // the leg on that side pushes it a little, gravity keeps it hanging while the body leans
            float leg = Math.clamp((s > 0 ? pose.leftLeg : pose.rightLeg).pitch, -1f, 1f) * (1 - sit);
            float angle = (float) Math.toRadians(42) - (leg * .15f - bent * .75f);
            Vector3f to = new Vector3f(s * .06f, -(float) Math.cos(angle), (float) Math.sin(angle)).normalize();
            Vector3f hip = new Vector3f(s * (4.95f + out + g.half * 16 * g.scale + sit * .9f), 13.7f + out * .8f - sit * 3.2f + bent * 2.4f, .2f - bent * 2.6f);
            Vector3f end = hip.sub(new Vector3f(to).mul(g.length() * 16 * .5f)).div(16);
            return g.at(end, to, new Vector3f(s, 0, 0));
        }

        /** The sword: the mouth of its sheath right under the belt, the handle in front of the arm, the blade back along the leg. */
        private Matrix4f belted(Grip g) {
            float leg = Math.clamp((side > 0 ? pose.leftLeg : pose.rightLeg).pitch, -1f, 1f) * (1 - sit);
            float angle = (float) Math.toRadians(56 + 20 * sit) + leg * .12f - bent * .55f;
            Vector3f to = new Vector3f(side * .1f, (float) Math.cos(angle), (float) Math.sin(angle)).normalize();
            Vector3f mouth = new Vector3f(side * (4.75f + out() + Math.max(.75f, g.thick + .3f)), 11.9f - sit * 1.6f + bent * .6f, -2.3f - bent * 1.4f);
            return g.at(mouth.sub(new Vector3f(to).mul(g.length() * 16 * g.mouth)).div(16), to, new Vector3f(side, 0, 0));
        }

        /** On the back, one layer behind the other: they lean to different sides, so two of them cross. */
        private Matrix4f back(Kind k, Grip g) {
            float half = Math.min(3, g.half * 16 * g.scale);
            depth += half + .15f;
            if (k == Kind.MACE) depth = Math.max(depth, 3.6f + half); // its head reaches up to yours
            float z = depth;
            depth += half;
            boolean pole = k == Kind.SPEAR || k == Kind.TRIDENT;
            int s = k == Kind.SPEAR || k == Kind.BOW ? over : -over;
            float degrees = (pole ? 39 : k == Kind.MACE ? 48 : 38) + 12 * sit;
            if (wings) degrees = pole ? 24 : 22;
            float angle = (float) Math.toRadians(degrees), len = g.length() * 16;
            Vector3f to = new Vector3f(s * (float) Math.sin(angle), -(float) Math.cos(angle), 0);
            float height = (pole ? 6.2f : k == Kind.MACE ? 6.6f : 6f) - 3f * sit + Math.max(0, bent) * 2.5f;
            Vector3f end = new Vector3f(0, height, z).sub(new Vector3f(to).mul(len / 2)).div(16);
            // it lies on the cape or the folded elytra
            return new Matrix4f().rotateX(lean).mul(g.at(end, to, new Vector3f(0, 0, 1)));
        }

        /** On its way from the hand that just let go of it. */
        Matrix4f fromHand(Kind k, Grip g, Matrix4f to, float t) {
            boolean left = state.mainArm == Arm.LEFT;
            MatrixStack m = new MatrixStack();
            pose.setArmAngle(state, left ? Arm.LEFT : Arm.RIGHT, m);
            Matrix4f hand = new Matrix4f(m.peek().getPositionMatrix()).rotateX((float) -Math.PI / 2).rotateY((float) Math.PI)
                    .translate((left ? -1 : 1) / 16f, .125f, -.625f);
            // around the body, not through it: in front of the hips, or past the arm that held it
            float bow = (float) Math.sin(Math.PI * ease(t)) * 6 / 16f;
            Vector3f around = torso.transformDirection(k.waist() ? new Vector3f(0, 0, -bow) : new Vector3f(left ? bow : -bow, 0, bow));
            return new Matrix4f().translation(around).mul(between(g, hand, to, ease(t)));
        }
    }

    /** From one place to the other: the middle of the item moves in a line, the item turns the short way. */
    static Matrix4f between(Grip g, Matrix4f from, Matrix4f to, float t) {
        Vector3f c = g.centre(), a = from.transformPosition(new Vector3f(c)), b = to.transformPosition(new Vector3f(c));
        float size = from.getScale(new Vector3f()).x * (1 - t) + to.getScale(new Vector3f()).x * t;
        Quaternionf turn = from.getNormalizedRotation(new Quaternionf()).slerp(to.getNormalizedRotation(new Quaternionf()), t);
        return new Matrix4f().translation(a.lerp(b, t)).rotate(turn).scale(size).translate(c.negate());
    }

    /** A weapon that was not in your hand before (picked up, moved in the inventory) grows into its place. */
    static Matrix4f grow(Grip g, Matrix4f at, float t) {
        Vector3f c = g.centre();
        return new Matrix4f(at).translate(c).scale(.4f + .6f * ease(t)).translate(c.negate());
    }

    // ------------------------------------------------------------------ the arm over the sheath

    /** After the game posed a player: your arm on that side hangs a little further out, over the sheath and not through it. */
    public static void arm(BipedEntityModel<?> model, BipedEntityRenderState any) {
        if (broken || !(any instanceof PlayerEntityRenderState state)) return;
        boolean example = preview.get() == state;
        if (!on && !example || !shown[0] || PLACES[0].stack.isEmpty() && !example && !examples) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || !example && state.id != mc.player.getId() && !Outfits.isFigure(state) || hidden(state)) return;
        rest(side > 0 ? model.leftArm : model.rightArm, side);
    }

    static void rest(ModelPart arm, int side) {
        float free = Math.clamp(1 - (Math.abs(arm.pitch) - .7f) / .6f, 0f, 1f), now = -arm.roll * side;       // raised arms stay as they are
        if (now < .24f) arm.roll -= side * (.24f - Math.max(now, -.1f)) * .8f * free;
    }

    // ------------------------------------------------------------------ the settings preview

    private static ItemStack sample(Kind k) {
        if (samples == null) {
            samples = new ItemStack[KINDS.length];
            for (Kind i : KINDS) samples[i.ordinal()] = new ItemStack(i.sample);
        }
        return samples[k.ordinal()];
    }

    /** The settings preview draws this figure now: it carries what you have, and an example of what you do not have. */
    public static void markPreview(PlayerEntityRenderState state) {
        preview = new WeakReference<>(state);
        previewed = System.nanoTime();
    }
}
