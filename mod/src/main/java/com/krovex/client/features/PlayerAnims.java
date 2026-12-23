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
 * Player Animations: other ways to stand, walk, run, sneak, jump, fall, land, swim, climb and attack, drawn on the player
 * model (seen in F5, and on other players when "Show on" is Everyone). Picture only, like the emotes: the model's parts are
 * moved after Minecraft has posed them; position, hit box, speed, reach and everything sent to a server stay the same.
 * The styles are pure maths in {@code features/anim}; {@link AnimMixer} blends them.
 */
public final class PlayerAnims {
    private PlayerAnims() {}

    public static final String ID = "player-animations";
    /** Setting keys in the order of the mixer's slots. */
    private static final String[] KEYS = {"idle", "walk", "run", "sneak", "jump", "fall", "land", "swim", "climb", "attack"};
    private static final String[] LABELS = {"Standing", "Walking", "Running", "Sneaking", "Jumping", "Falling", "Landing", "Swimming", "Climbing", "Attacking"};
    private static final String[][] STYLES = {IdleAnims.NAMES, WalkAnims.NAMES, RunAnims.NAMES, SneakAnims.NAMES, JumpAnims.NAMES,
            FallAnims.NAMES, LandAnims.NAMES, SwimAnims.NAMES, ClimbAnims.NAMES, AttackAnims.NAMES};

    private static final Map<Integer, AnimMotion> PLAYERS = new HashMap<>();
    private static int tick;

    public static void controls(List<ModuleSpecs.Control> l) {
        for (int i = 0; i < KEYS.length; i++) l.add(new ModuleSpecs.Pick(LABELS[i], KEYS[i], STYLES[i], 1));
        l.add(new ModuleSpecs.Slider("Strength", "strength", .2, 1, 1, .05, ModuleSpecs::pct));
        l.add(new ModuleSpecs.Choice("Show on", "who", new String[] {"Only me", "Everyone"}));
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
        if (mc.world == null || !Features.on(ID)) {
            if (!PLAYERS.isEmpty()) PLAYERS.clear();
            return;
        }
        if (mc.isPaused()) return;
        tick++;
        boolean everyone = Features.value(ID, "who", 0) >= .5;
        for (PlayerEntity p : mc.world.getPlayers())
            if (everyone || p == mc.player) PLAYERS.computeIfAbsent(p.getId(), k -> new AnimMotion()).tick(p, tick);
        PLAYERS.values().removeIf(m -> tick - m.seen > 40);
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
        if (!preview) {
            if (PLAYERS.isEmpty() || !Features.on(ID)) return;
            AnimMotion m = PLAYERS.get(ps.id);
            if (m == null || ps.sleepingDirection != null || ps.usingRiptide || ps.deathTime > 0) return;
            float part = ps.age - (float) Math.floor(ps.age);
            m.fill(IN, part);
            IN.time = (System.nanoTime() / 1_000_000L % 3_600_000L) / 1000f;
            IN.lookPitch = ps.pitch * RAD;
            IN.lookYaw = ps.relativeHeadYaw * RAD;
            IN.swim = ps.leaningPitch * m.wet(part);
            IN.glide = Math.max(IN.glide, ps.leaningPitch);          // crawling through a gap: Minecraft's own crawl
            if (ps.isGliding || ps.hasVehicle) IN.glide = 1;
            m.swing(IN, ps.handSwingProgress, ps.preferredArm == Arm.LEFT);
        } else {
            AnimDemo.fill(IN, previewTime);
        }
        for (int i = 0; i < KEYS.length; i++) MIX.choice[i] = Math.clamp(Math.round(Features.value(ID, KEYS[i], 1)), 0, STYLES[i].length - 1);
        MIX.strength = (float) Math.clamp(Features.value(ID, "strength", 1), .2, 1);
        MIX.sunk = !preview && ps.isInSneakingPose ? 2 : 0;
        MIX.busyRight = preview ? 0 : busy(ps.rightArmPose, ps.leftArmPose, ps, Arm.RIGHT);
        MIX.busyLeft = preview ? 0 : busy(ps.leftArmPose, ps.rightArmPose, ps, Arm.LEFT);
        ModelPart[] parts = {model.body, model.head, model.rightArm, model.leftArm, model.rightLeg, model.leftLeg};
        for (int i = 0; i < 6; i++) {
            ModelPart p = parts[i];
            VANILLA.at[i].set(p.originX, p.originY, p.originZ);
            VANILLA.turn[i].rotationZYX(p.roll, p.yaw, p.pitch);
            VANILLA.length[i] = 1;
        }
        boolean left = ps.mainArm == Arm.LEFT;                               // the styles are made for a right-handed player
        if (left) {
            mirror(VANILLA);
            if (!preview) { IN.strafe = -IN.strafe; IN.lookYaw = -IN.lookYaw; IN.swingLeft = !IN.swingLeft; }
            float b = MIX.busyRight; MIX.busyRight = MIX.busyLeft; MIX.busyLeft = b;
        }
        if (preview) AnimVanilla.pose(VANILLA, IN);
        AnimPose out = MIX.mix(VANILLA, IN);
        if (left) mirror(out);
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

    /** Left and right swapped. */
    private static void mirror(AnimPose p) {
        for (int i = 0; i < 6; i++) { p.at[i].x = -p.at[i].x; var q = p.turn[i]; q.set(q.x, -q.y, -q.z, q.w); }
        for (int i = AnimPose.RIGHT_ARM; i <= AnimPose.RIGHT_LEG; i += 2) {
            var a = p.at[i]; p.at[i] = p.at[i + 1]; p.at[i + 1] = a;
            var t = p.turn[i]; p.turn[i] = p.turn[i + 1]; p.turn[i + 1] = t;
            float l = p.length[i]; p.length[i] = p.length[i + 1]; p.length[i + 1] = l;
        }
    }

    /** 1 when Minecraft uses this arm for something (bow, crossbow, shield, spyglass, eating ...), so it keeps its real pose. */
    private static float busy(BipedEntityModel.ArmPose own, BipedEntityModel.ArmPose other, PlayerEntityRenderState ps, Arm arm) {
        if (own != BipedEntityModel.ArmPose.EMPTY && own != BipedEntityModel.ArmPose.ITEM) return 1;
        if (other == BipedEntityModel.ArmPose.BOW_AND_ARROW || other == BipedEntityModel.ArmPose.CROSSBOW_CHARGE || other == BipedEntityModel.ArmPose.CROSSBOW_HOLD) return 1;
        boolean main = ps.activeHand != net.minecraft.util.Hand.OFF_HAND;
        return ps.isUsingItem && (ps.mainArm == arm) == main ? 1 : 0;
    }
}
