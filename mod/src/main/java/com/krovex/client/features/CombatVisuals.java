package com.krovex.client.features;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleType;
import net.minecraft.particle.ParticleTypes;

/**
 * Cheap reads for the PvP visual modules, used from the mixins: Low Fire, Shield Size, Totem Size, Coloured Hitboxes
 * and the particle switches of Particle Controls.
 */
public final class CombatVisuals {
    private CombatVisuals() {}

    public static final String LOW_FIRE = "low-fire", SHIELD = "shield-size", TOTEM = "totem-size", HITBOXES = "hitboxes";

    // ------------------------------------------------------------------ low fire

    /** How far the burning overlay is pushed down (0 = vanilla). The fire picture is 1 unit high, its top sits at 0.2. */
    public static float fireDrop() {
        if (!Features.on(LOW_FIRE)) return 0;
        return (float) (1 - Math.clamp(Features.value(LOW_FIRE, "height", .4), 0, 1)) * .55f;
    }

    /** The fire overlay's alpha (vanilla 0.9). */
    public static float fireAlpha(float vanilla) {
        if (!Features.on(LOW_FIRE)) return vanilla;
        return (float) Math.clamp(Features.value(LOW_FIRE, "opacity", .9), .1, 1);
    }

    // ------------------------------------------------------------------ shield / totem

    /** {@link #preview} of Shield Skins and Transparent Shield: a shield in your other hand, held and raised in turn. */
    public static final String SHIELD_LOOK = "shieldlook";

    /** Which item the in-game size preview shows in your hands (SHIELD / TOTEM), or null when it is not open. */
    public static volatile String preview;
    /** Shield preview: show the shield raised (blocking). */
    public static volatile boolean previewBlocking;

    /** Size of the shield in your hand (1 = vanilla). While the preview is open it always follows the slider. */
    public static float shieldScale() {
        return Features.on(SHIELD) || SHIELD.equals(preview) ? (float) Math.clamp(Features.value(SHIELD, "size", .7), .2, 1.5) : 1f;
    }

    /** Size of a totem held in your hand, first person (1 = vanilla). */
    public static float heldTotemScale() {
        return Features.on(TOTEM) || TOTEM.equals(preview) ? (float) Math.clamp(Features.value(TOTEM, "held", 1), .2, 1.5) : 1f;
    }

    /** Size of the totem that pops up on screen when one saves you (1 = vanilla). */
    public static float totemScale() {
        return Features.on(TOTEM) || TOTEM.equals(preview) ? (float) Math.clamp(Features.value(TOTEM, "size", .5), .1, 1.5) : 1f;
    }

    /** First-person size for an item in your hand (shield / totem), 1 for everything else. */
    public static float firstPersonScale(net.minecraft.item.ItemStack stack) {
        if (stack == null || stack.isEmpty()) return 1f;
        if (stack.isOf(net.minecraft.item.Items.SHIELD)) return shieldScale();
        if (stack.isOf(net.minecraft.item.Items.TOTEM_OF_UNDYING)) return heldTotemScale();
        return 1f;
    }

    private static final net.minecraft.item.ItemStack PREVIEW_SHIELD = new net.minecraft.item.ItemStack(net.minecraft.item.Items.SHIELD),
            PREVIEW_TOTEM = new net.minecraft.item.ItemStack(net.minecraft.item.Items.TOTEM_OF_UNDYING);

    private static final net.minecraft.item.ItemStack PREVIEW_SWORD = new net.minecraft.item.ItemStack(net.minecraft.item.Items.DIAMOND_SWORD),
            PREVIEW_GLINT = glinting(), PREVIEW_TORCH = new net.minecraft.item.ItemStack(net.minecraft.item.Items.TORCH);

    private static net.minecraft.item.ItemStack glinting() {
        var sword = new net.minecraft.item.ItemStack(net.minecraft.item.Items.DIAMOND_SWORD);
        sword.set(net.minecraft.component.DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return sword;
    }

    /** The item drawn in {@code hand} in first person: your real one, or the preview's (picture only, never your inventory). */
    public static net.minecraft.item.ItemStack previewStack(net.minecraft.util.Hand hand, net.minecraft.item.ItemStack real) {
        String p = preview;
        if (hand == net.minecraft.util.Hand.MAIN_HAND && "glint".equals(p)) return PREVIEW_GLINT;
        if (hand == net.minecraft.util.Hand.MAIN_HAND && "held".equals(p) && real.isEmpty()) return PREVIEW_SWORD;
        if (SHIELD.equals(p) || SHIELD_LOOK.equals(p)) return hand == net.minecraft.util.Hand.OFF_HAND ? PREVIEW_SHIELD : real;
        if (TOTEM.equals(p)) return PREVIEW_TOTEM;
        if ("torch".equals(p)) return hand == net.minecraft.util.Hand.MAIN_HAND && Stage.torchLit() ? PREVIEW_TORCH : net.minecraft.item.ItemStack.EMPTY;
        if ("mace".equals(p)) return MaceColours.shown(hand == net.minecraft.util.Hand.MAIN_HAND ? MaceColours.DENSITY : MaceColours.BREACH);
        if ("skins".equals(p)) return WeaponSkins.shown(hand);
        return real;
    }

    /** The shield preview fakes "using the off-hand item" so the shield is drawn raised. */
    public static boolean fakeBlocking() {
        return previewBlocking && SHIELD.equals(preview) || SHIELD_LOOK.equals(preview) && System.nanoTime() / 1_000_000L % 5000 >= 2500;
    }

    /** The shield that is only there for a preview: it counts as raised while {@link #fakeBlocking}. */
    public static boolean previewShield(net.minecraft.item.ItemStack stack) { return stack == PREVIEW_SHIELD; }

    /** The same shield on your figure in third person, picture only. */
    public static void wearPreviewShield(net.minecraft.client.render.entity.state.PlayerEntityRenderState ps) {
        var mc = net.minecraft.client.MinecraftClient.getInstance();
        if (!SHIELD_LOOK.equals(preview) || mc.player == null) return;
        boolean left = ps.mainArm != net.minecraft.util.Arm.LEFT;
        var pose = fakeBlocking() ? net.minecraft.client.render.entity.model.BipedEntityModel.ArmPose.BLOCK
                : net.minecraft.client.render.entity.model.BipedEntityModel.ArmPose.ITEM;
        if (left) ps.leftArmPose = pose; else ps.rightArmPose = pose;
        var hand = left ? ps.leftHandItemState : ps.rightHandItemState;
        hand.clear();
        mc.getItemModelManager().updateForLivingEntity(hand, PREVIEW_SHIELD, left ? net.minecraft.item.ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                : net.minecraft.item.ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, mc.player);
    }

    /** "Test pop": the totem animation (at the Pop size), its sound and particles, on your screen only. */
    public static void testPop() { testPop(true); }

    public static void testPop(boolean sound) {
        var mc = net.minecraft.client.MinecraftClient.getInstance();
        if (mc.player == null) return;
        mc.gameRenderer.showFloatingItem(PREVIEW_TOTEM.copy());
        mc.particleManager.addEmitter(mc.player, ParticleTypes.TOTEM_OF_UNDYING, 30);
        if (sound) mc.getSoundManager().play(net.minecraft.client.sound.PositionedSoundInstance.ui(net.minecraft.sound.SoundEvents.ITEM_TOTEM_USE, 1f));
    }

    // ------------------------------------------------------------------ hitboxes

    public static boolean hitboxes() { return Features.on(HITBOXES); }

    public static final String[] HITBOX_COLOURS = HitColour.NAMES;
    private static final int[] RGB = {-1, 0xFF3B3B, 0xFF7A1A, 0xFFE03B, 0x3BFF6E, 0x3BE8FF, 0x3B6BFF, 0xFF4FC3, 0xFFFFFF};

    /** The box colour (opaque ARGB) for the main hitbox. */
    public static int hitboxColour(int vanilla) {
        if (!hitboxes()) return vanilla;
        return hitboxColourAt(HITBOXES, (int) Math.round(Features.value(HITBOXES, "colour", 0)));
    }

    /** Colour number i of the list (0 = theme), opaque ARGB, for the Hitboxes module; also used by the settings preview. */
    public static int hitboxColourAt(int i) { return hitboxColourAt(HITBOXES, i); }

    /** Colour number i of the list (0 = theme, last = that module's "Custom" colour), opaque ARGB. */
    public static int hitboxColourAt(String moduleId, int i) {
        i = Math.clamp(i, 0, HITBOX_COLOURS.length - 1);
        if (ModuleColour.isCustom(HITBOX_COLOURS, i)) return 0xFF000000 | ModuleColour.custom(moduleId);
        i = Math.min(i, RGB.length - 1);
        return 0xFF000000 | (RGB[i] < 0 ? Features.accentBright() & 0xFFFFFF : RGB[i]);
    }

    /** False = skip this entity's hitbox (filters by kind while the module is on). */
    public static boolean hitboxFor(Entity e) {
        if (!hitboxes()) return true;
        if (e instanceof PlayerEntity) return Features.flag(HITBOXES, "players", true);
        if (e instanceof net.minecraft.entity.LivingEntity) return Features.flag(HITBOXES, "mobs", true);
        return Features.flag(HITBOXES, "other", true);
    }

    /** The red eye-height line and the blue look / speed arrows. */
    public static boolean hitboxExtras() {
        return !hitboxes() || Features.flag(HITBOXES, "look", false);
    }

    // ------------------------------------------------------------------ particles

    /** False = Particle Controls hides this kind of particle. */
    public static boolean particleAllowed(ParticleEffect effect) {
        if (effect == null || !Features.on("particle-controls")) return true;
        ParticleType<?> t = effect.getType();
        if (t == ParticleTypes.EXPLOSION || t == ParticleTypes.EXPLOSION_EMITTER) return Features.flag("particle-controls", "explosion", true);
        if (t == ParticleTypes.GUST || t == ParticleTypes.SMALL_GUST || t == ParticleTypes.GUST_EMITTER_LARGE
                || t == ParticleTypes.GUST_EMITTER_SMALL) return Features.flag("particle-controls", "wind", true);
        if (t == ParticleTypes.DUST_PILLAR) return Features.flag("particle-controls", "mace", true);
        if (t == ParticleTypes.TOTEM_OF_UNDYING) return Features.flag("particle-controls", "totem", true);
        return true;
    }
}
