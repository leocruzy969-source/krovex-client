package com.krovex.client.features;

import com.krovex.client.features.anim.HandMotion;
import com.krovex.client.gui.kx.menu.ModuleSpecs;
import com.krovex.client.modules.ModuleState;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.Arm;
import net.minecraft.util.Hand;
import net.minecraft.util.SwingAnimationType;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * Hand Animations: how the item in your hand moves in first person (swing, switching items, breathing, jumping, inspecting).
 * Picture only and only on your screen: when a hit counts, how long a swing takes and where you look stay Minecraft's, and at
 * rest the item is exactly where Minecraft draws it. The movements are in {@link HandMotion}, KrovexHandAnimsMixin uses them.
 */
public final class HandAnims {
    private HandAnims() {}

    public static final String ID = "hand-animations";
    /** The line under the module's preview. */
    public static final String NOTE = "Only your own first-person view. Hits, timing and reach stay the same. Bows, crossbows, shields, maps, eating and blocking keep Minecraft's look.";
    /** {@link CombatVisuals#preview} while the settings show this module: your hand swings by itself. */
    public static final String PREVIEW = "hands";
    public static KeyBinding KEY;

    /** The module's settings, in order. */
    public static void controls(List<ModuleSpecs.Control> l) {
        l.add(new ModuleSpecs.Pick("Swing", "swing", HandMotion.SWINGS, 1));
        l.add(new ModuleSpecs.Pick("Switching items", "draw", HandMotion.DRAWS, 2));
        l.add(new ModuleSpecs.Pick("Idle sway", "sway", HandMotion.SWAYS, 1));
        l.add(new ModuleSpecs.Flag("Jump and landing weight", "weight", true));
        l.add(new ModuleSpecs.Flag("Swing style while mining too", "mining", false));
    }

    public static void register(KeyBinding.Category category) {
        KEY = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.krovex-client.inspect", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, category));
    }

    /** Every client tick: the inspect key. */
    public static void tick(MinecraftClient mc) {
        if (KEY == null) return;
        boolean pressed = false;
        while (KEY.wasPressed()) pressed = true;
        if (pressed && mc.player != null && mc.currentScreen == null && Features.on(ID)) MAIN.motion.inspect();
    }

    /** One hand: its movement and what it held in the last picture. */
    private static final class State {
        final HandMotion motion = new HandMotion();
        ItemStack stack;
        Item item;
        int slot;
        long nanos;
        boolean ready;
    }

    private static final State MAIN = new State(), OFF = new State();
    private static final float ARM_X = .64000005f, ARM_Y = -.6f, ARM_Z = -.71999997f;     // where Minecraft puts an empty hand

    private static boolean active() {
        String p = CombatVisuals.preview;
        return (p == null || p.equals(PREVIEW)) && Features.on(ID);
    }

    private static boolean ours(ItemStack s) {
        return !s.isEmpty() && !s.isOf(Items.BOW) && !s.isOf(Items.CROSSBOW) && !s.isOf(Items.SHIELD) && !s.isOf(Items.SPYGLASS)
                && !s.contains(DataComponentTypes.MAP_ID);
    }

    /** Works out this picture's movement of a hand. */
    private static State step(AbstractClientPlayerEntity player, Hand hand, ItemStack stack, float swing, float equip) {
        MinecraftClient mc = MinecraftClient.getInstance();
        boolean main = hand == Hand.MAIN_HAND, empty = stack.isEmpty();
        State s = main ? MAIN : OFF;
        HandMotion m = s.motion;
        long now = System.nanoTime();
        float gap = (now - s.nanos) / 1e9f, dt = mc.isPaused() ? 0 : Math.clamp(gap, 0, .1f);
        s.nanos = now;

        boolean whack = empty || stack.getSwingAnimation().type() == SwingAnimationType.WHACK;
        m.swingStyle = whack ? Math.clamp(Math.round(Features.value(ID, "swing", 1)), 0, HandMotion.SWINGS.length - 1) : 0;
        m.drawStyle = empty ? 0 : Math.clamp(Math.round(Features.value(ID, "draw", 2)), 0, HandMotion.DRAWS.length - 1);
        m.sway = empty ? 0 : Math.clamp(Math.round(Features.value(ID, "sway", 1)), 0, HandMotion.SWAYS.length - 1);
        m.weight = !empty && Features.flag(ID, "weight", true);
        m.amount = empty ? .5f : stack.getItem() instanceof BlockItem ? .6f : 1;

        ItemStack held = main ? player.getMainHandStack() : player.getOffHandStack();
        boolean boat = mc.player != null && mc.player.isRiding(), leaving = boat || CombatVisuals.preview == null && stack != held;
        int slot = main ? player.getInventory().getSelectedSlot() : 0;
        if (stack != s.stack) {                                             // a hit also lowers the item, and a server may send it anew: neither is a switch
            if (equip > .55f && (stack.getItem() != s.item || slot != s.slot)) m.drawn();
            s.stack = stack;
            s.item = stack.getItem();
            s.slot = slot;
        } else if (gap > .15f && equip > .55f && !leaving) m.drawn();

        boolean again = false;
        if (PREVIEW.equals(CombatVisuals.preview)) {                        // settings preview: a swing about every second, now and then a new item
            double t = now / 1e9 % 5;
            swing = main ? (float) (t % 1 / .3) : 0;
            if (swing >= 1 || t >= 4) swing = 0;
            if (main && t >= 4.2 && t - dt < 4.2) m.drawn();
            equip = 0;
        } else if (swing > 0) again = player.handSwinging && player.handSwingProgress < player.lastHandSwingProgress;
        boolean using = player.isUsingRiptide() || player.isUsingItem() && player.getItemUseTimeLeft() > 0 && player.getActiveHand() == hand;
        boolean mining = mc.interactionManager != null && mc.interactionManager.isBreakingBlock() && !Features.flag(ID, "mining", false);
        boolean steady = player.isOnGround() || player.isClimbing() || player.isTouchingWater() || player.isGliding() || player.getAbilities().flying || boat;
        var v = player.getVelocity();
        m.begun = player.handSwinging && player.preferredHand == hand;
        m.step(dt, swing, again, mining, equip, leaving, using, (float) v.horizontalLength() / .15f, steady, steady ? 0 : (float) v.y * 20);
        s.ready = !using;
        return s;
    }

    /** What the item is lowered by (instead of {@code equip}), or -1: leave this one to Minecraft. Then {@link #place}. */
    public static float lower(AbstractClientPlayerEntity player, Hand hand, ItemStack stack, float swing, float equip) {
        MAIN.ready &= hand != Hand.MAIN_HAND;
        OFF.ready &= hand != Hand.OFF_HAND;
        if (!active() || !ours(stack)) return -1;
        State s = step(player, hand, stack, swing, equip);
        return s.ready ? s.motion.lowered : equip;
    }

    /** Draw, breathing, jump weight and inspecting, on top of where the item is. */
    public static void place(MatrixStack matrices, Hand hand, Arm arm) {
        apply(matrices, (hand == Hand.MAIN_HAND ? MAIN : OFF).motion.extra, arm == Arm.LEFT);
    }

    /** The swing; false = Minecraft's own. */
    public static boolean swing(MatrixStack matrices, Hand hand, Arm arm) {
        State s = hand == Hand.MAIN_HAND ? MAIN : OFF;
        if (!s.ready) return false;
        s.ready = false;
        apply(matrices, s.motion.swing, arm == Arm.LEFT);
        return true;
    }

    /** An empty hand: only the swing. Returns what it is lowered by, or -1 when Minecraft draws it. */
    public static float emptyHand(MatrixStack matrices, AbstractClientPlayerEntity player, Hand hand, Arm arm, float swing, float equip) {
        if (!active()) return -1;
        State s = step(player, hand, ItemStack.EMPTY, swing, equip);
        s.ready = false;
        if (s.motion.swingStyle == 0) return -1;
        float x = arm == Arm.LEFT ? -ARM_X : ARM_X;
        if (!s.motion.swing.still()) {
            matrices.translate(x, ARM_Y, ARM_Z);
            apply(matrices, s.motion.swing, arm == Arm.LEFT);
            matrices.translate(-x, -ARM_Y, -ARM_Z);
        }
        return s.motion.lowered;
    }

    private static void apply(MatrixStack matrices, HandMotion.Pose p, boolean left) {
        if (p.still()) return;
        var a = p.before(left);
        var b = p.after(left);
        matrices.translate(a.x, a.y, a.z);
        matrices.multiply(p.turn(left));
        matrices.translate(b.x, b.y, b.z);
    }
}
