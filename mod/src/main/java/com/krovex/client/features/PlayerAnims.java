package com.krovex.client.features;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.features.anim.*;
import com.krovex.client.gui.kx.menu.ModuleSpecs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.state.BipedEntityRenderState;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Arm;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Player Animations: other ways to stand, walk, run, sneak, jump, fall, land, swim, climb, attack, eat, drink, hold a map, row and
 * ride, drawn on the player model (seen in F5). Picture only, like the emotes: the model's parts are moved after Minecraft has posed them; position,
 * hit box, speed, reach and everything sent to a Minecraft server stay the same.
 * Other Krovex players: while cosmetics are shared, the cape server passes on which styles somebody uses ({@link #wire}), and
 * they are drawn with those styles even while this module is off ("See other players' animations", on by default). Everybody
 * else moves like in Minecraft, or with your own styles when "Put my styles on" is Everyone.
 * The styles are pure maths in {@code features/anim}, the last five kinds are made in Blender ({@link AnimClip}); {@link AnimMixer}
 * blends them.
 */
public final class PlayerAnims {
    private PlayerAnims() {}

    public static final String ID = "player-animations";
    /** Setting keys in the order of the mixer's slots. */
    private static final String[] KEYS = {"idle", "walk", "run", "sneak", "jump", "fall", "land", "swim", "climb", "attack",
            "eat", "drink", "map", "boat", "ride"};
    private static final String[] LABELS = {"Standing", "Walking", "Running", "Sneaking", "Jumping", "Falling", "Landing", "Swimming", "Climbing", "Attacking",
            "Eating", "Drinking", "Holding a map", "Boat", "Riding"};
    private static final String[][] STYLES = {IdleAnims.NAMES, WalkAnims.NAMES, RunAnims.NAMES, SneakAnims.NAMES, JumpAnims.NAMES,
            FallAnims.NAMES, LandAnims.NAMES, SwimAnims.NAMES, ClimbAnims.NAMES, AttackAnims.NAMES,
            AnimClip.EAT, AnimClip.DRINK, AnimClip.MAP, AnimClip.BOAT, AnimClip.RIDE};

    /** The style nobody picked yet: the first own one, but the kinds from 0.1.340 (eating and on) start as Vanilla. */
    private static int first(int slot) { return slot < AnimMixer.EAT ? 1 : 0; }

    private static int own(int slot) { return Math.clamp(Math.round(Features.value(ID, KEYS[slot], first(slot))), 0, STYLES[slot].length - 1); }

    /** The setting key of a slot, for the preview. */
    public static String key(int slot) { return KEYS[slot]; }

    /** One animated player: how they move, and the styles they shared (null = your own settings). */
    private static final class Shown {
        final AnimMotion motion = new AnimMotion();
        int[] styles;
    }

    private static final Map<Integer, Shown> PLAYERS = new HashMap<>();
    private static int tick;

    public static void controls(List<ModuleSpecs.Control> l) {
        for (int i = 0; i < KEYS.length; i++) l.add(new ModuleSpecs.Pick(LABELS[i], KEYS[i], STYLES[i], first(i)));
        l.add(new ModuleSpecs.Slider("Strength", "strength", .2, 1, 1, .05, ModuleSpecs::pct));
        l.add(new ModuleSpecs.Flag("See other players' animations", "others", true));
        l.add(new ModuleSpecs.Choice("Put my styles on", "who", new String[] {"Only me", "Everyone"}));
        l.add(new ModuleSpecs.Buttons(new String[] {"Surprise me", "All vanilla"}, new Runnable[] {() -> all(true), () -> all(false)}));
    }

    private static void all(boolean random) {
        var store = KrovexClientMod.moduleStateStore();
        if (store == null) return;
        var s = store.stateFor(ID);
        for (int i = 0; i < KEYS.length; i++)
            s.setValue(KEYS[i], random && STYLES[i].length > 1 ? ThreadLocalRandom.current().nextInt(1, STYLES[i].length) : 0);
        store.save();
    }

    /** Every client tick, after the world. */
    public static void tick(MinecraftClient mc) {
        boolean on = Features.on(ID), others = Features.flag(ID, "others", true);
        if (mc.world == null || !on && !others) {
            if (!PLAYERS.isEmpty()) PLAYERS.clear();
            return;
        }
        if (mc.isPaused()) return;
        tick++;
        AnimClip.prepare();
        boolean everyone = on && Features.value(ID, "who", 0) >= .5;
        for (PlayerEntity p : mc.world.getPlayers()) {
            int[] theirs = others && p != mc.player ? CapeSync.animsOf(p.getUuid()) : null;
            if (theirs == null && !(p == mc.player ? on : everyone)) { PLAYERS.remove(p.getId()); continue; }
            Shown s = PLAYERS.computeIfAbsent(p.getId(), k -> new Shown());
            s.styles = theirs;
            for (int i = 0; i < s.motion.fade.length; i++) {
                int slot = AnimMixer.EAT + i;
                int style = theirs != null ? theirs[slot + 1] : own(slot);
                s.motion.fade[i] = AnimClip.fade(slot, style);
                if (i < 2) s.motion.styled[i] = AnimClip.there(slot, style);
            }
            s.motion.tick(p, tick);
        }
        PLAYERS.values().removeIf(s -> tick - s.motion.seen > 40);
    }

    // ------------------------------------------------------------------ sharing (sent and looked up by CapeSync)

    /**
     * Your styles as the cape server keeps them: Strength in percent, then the style of every slot in the order of KEYS,
     * "100.3.1.0...". "" = nothing to show (module off, or every slot is Vanilla). Styles go by index: only ever append one.
     */
    static String wire() {
        var store = KrovexClientMod.moduleStateStore();
        if (store == null) return "";
        var s = store.stateFor(ID);
        if (!s.switchedOn()) return "";                                      // a preview that shows the module sends nothing
        StringBuilder sb = new StringBuilder().append(Math.round(Math.clamp(s.value("strength", 1), .2, 1) * 100));
        boolean any = false;
        for (int i = 0; i < KEYS.length; i++) {
            int style = (int) Math.clamp(Math.round(s.value(KEYS[i], first(i))), 0, STYLES[i].length - 1);
            any |= style > 0;
            sb.append('.').append(style);
        }
        return any ? sb.toString() : "";
    }

    /** {@link #wire} of another player as numbers, or null when it is none. A style this version does not know yet = Vanilla. */
    static int[] parse(Object wire) {
        if (!(wire instanceof String w) || !w.matches("\\d{2,3}(\\.\\d{1,2}){1,40}")) return null;
        String[] p = w.split("\\.");
        int[] out = new int[KEYS.length + 1];
        out[0] = Math.clamp(Integer.parseInt(p[0]), 20, 100);
        boolean any = false;
        for (int i = 0; i < KEYS.length && i + 1 < p.length; i++) {
            int style = Integer.parseInt(p[i + 1]);
            if (style >= STYLES[i].length) style = 0;
            out[i + 1] = style;
            any |= style > 0;
        }
        return any ? out : null;
    }

    // ------------------------------------------------------------------ the pose (called from KrovexEmotePoseMixin, before the emotes)

    private static final AnimIn IN = new AnimIn();                       // render thread only
    private static final AnimPose VANILLA = new AnimPose();
    private static final AnimMixer MIX = new AnimMixer();
    private static final Vector3f ANGLES = new Vector3f();
    private static final float RAD = (float) Math.PI / 180f;

    private static PlayerEntityRenderState previewState;
    private static float previewTime;

    /** The state the module's preview draws this frame plays {@link AnimDemo} at {@code t}. */
    public static void preview(PlayerEntityRenderState state, float t) { previewState = state; previewTime = t; }

    public static void pose(BipedEntityModel<?> model, BipedEntityRenderState state) {
        if (!(state instanceof PlayerEntityRenderState ps)) return;
        boolean preview = ps == previewState;
        int[] theirs = null;
        float useRight = 0, useLeft = 0;
        if (!preview) {
            Shown s = PLAYERS.get(ps.id);
            if (s == null || s.styles == null && !Features.on(ID)) return;
            theirs = s.styles;
            AnimMotion m = s.motion;
            if (ps.sleepingDirection != null || ps.usingRiptide || ps.deathTime > 0) return;
            float part = ps.age - (float) Math.floor(ps.age);
            m.fill(IN, part);
            IN.time = (System.nanoTime() / 1_000_000L % 3_600_000L) / 1000f;
            IN.lookPitch = ps.pitch * RAD;
            IN.lookYaw = ps.relativeHeadYaw * RAD;
            IN.swim = ps.leaningPitch * m.wet(part);
            IN.glide = Math.max(IN.glide, ps.leaningPitch);          // crawling through a gap: Minecraft's own crawl
            if (ps.isGliding || ps.hasVehicle) IN.glide = 1;
            IN.seat = ps.hasVehicle ? 1 : 0;
            useRight = m.using(false, part);
            useLeft = m.using(true, part);
            m.swing(IN, ps.handSwingProgress, ps.preferredArm == Arm.LEFT);
        } else {
            AnimClip.prepare();
            AnimDemo.fill(IN, previewTime);
        }
        for (int i = 0; i < KEYS.length; i++)
            MIX.choice[i] = theirs != null ? theirs[i + 1] : own(i);
        MIX.strength = theirs != null ? theirs[0] / 100f : (float) Math.clamp(Features.value(ID, "strength", 1), .2, 1);
        MIX.sunk = !preview && ps.isInSneakingPose ? 2 : 0;
        MIX.busyRight = preview ? 0 : busy(ps.rightArmPose, ps.leftArmPose, useRight);
        MIX.busyLeft = preview ? 0 : busy(ps.leftArmPose, ps.rightArmPose, useLeft);
        ModelPart[] parts = {model.body, model.head, model.rightArm, model.leftArm, model.rightLeg, model.leftLeg};
        for (int i = 0; i < 6; i++) {
            ModelPart p = parts[i];
            VANILLA.at[i].set(p.originX, p.originY, p.originZ);
            VANILLA.turn[i].rotationZYX(p.roll, p.yaw, p.pitch);
            VANILLA.length[i] = 1;
        }
        boolean left = ps.mainArm == Arm.LEFT;                               // the styles are made for a right-handed player
        if (left) {
            VANILLA.mirror();
            if (!preview) {
                IN.strafe = -IN.strafe; IN.lookYaw = -IN.lookYaw; IN.swingLeft = !IN.swingLeft;
                IN.eatLeft = !IN.eatLeft; IN.drinkLeft = !IN.drinkLeft; IN.mapLeft = !IN.mapLeft;
                float r = IN.rowRight; IN.rowRight = IN.rowLeft; IN.rowLeft = r;
                r = IN.pullRight; IN.pullRight = IN.pullLeft; IN.pullLeft = r;
            }
            float b = MIX.busyRight; MIX.busyRight = MIX.busyLeft; MIX.busyLeft = b;
        }
        if (preview) AnimVanilla.pose(VANILLA, IN);
        AnimPose out = MIX.mix(VANILLA, IN);
        if (left) out.mirror();
        for (int i = 0; i < 6; i++) if (!out.at[i].isFinite() || !out.turn[i].isFinite()) return;
        for (int i = 0; i < 6; i++) {
            ModelPart p = parts[i];
            p.originX = out.at[i].x;
            p.originY = out.at[i].y;
            p.originZ = out.at[i].z;
            out.turn[i].getEulerAnglesZYX(ANGLES);
            p.pitch = ANGLES.x;
            p.yaw = ANGLES.y;
            p.roll = ANGLES.z;
            p.yScale *= out.length[i];
        }
    }

    /** 1 when Minecraft uses this arm for something (bow, crossbow, shield, spyglass ...), so it keeps its real pose; {@code using} for the rest, eased. */
    private static float busy(BipedEntityModel.ArmPose own, BipedEntityModel.ArmPose other, float using) {
        if (own != BipedEntityModel.ArmPose.EMPTY && own != BipedEntityModel.ArmPose.ITEM) return 1;
        if (other == BipedEntityModel.ArmPose.BOW_AND_ARROW || other == BipedEntityModel.ArmPose.CROSSBOW_CHARGE || other == BipedEntityModel.ArmPose.CROSSBOW_HOLD) return 1;
        return using;
    }
}
