package com.krovex.client.features;

import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.option.Perspective;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.state.BipedEntityRenderState;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.player.PlayerEntity;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Krovex emotes: full-body animations on the player model ({@link EmotePoses}), picked from the emote wheel (hold the emote key,
 * default Y). Picture only: an emote moves the parts of the drawn model (KrovexEmotePoseMixin) and nothing else;
 * the player's position, hitbox, look direction, camera and everything sent to the game server stay untouched.
 * Your own emote is visible in F5; other Krovex players see it through the cape server (CapeSync.sendEmote / emoteOf).
 * Moving, attacking or being hit cancels your own emote.
 * Emote camera ("capes" flag "emotecam", default on): while your own emote plays the view switches to third person
 * from behind, and the perspective you had comes back when the emote ends, unless you changed it yourself meanwhile.
 * That is the same client-side F5 switch the player can press; nothing about where you look is changed.
 */
public final class Emotes {
    private Emotes() {}

    /** Display names, same order as {@link Outfits#EMOTE_KEYS}. */
    public static final String[] NAMES = {"Wave", "Clap", "Dab", "Salute", "Cheer", "Facepalm", "Point", "Shrug",
            "T-pose", "Bow", "Think", "Flex", "Laugh", "Jumping jacks", "Twerk"};
    public static KeyBinding KEY;

    /** One running emote: which one and when it started on this PC's clock. */
    private record Run(int index, long start) {}

    /** Entity id -> running emote, refreshed every client tick (read by the model hook on the same thread). */
    private static final Map<Integer, Run> ACTIVE = new HashMap<>();
    private static long ownStart;
    private static int ownIndex = -1;
    private static double lastX, lastZ;
    /** Emote camera: the perspective to go back to, while {@code camSet} (we switched to third person back). */
    private static Perspective camBefore;
    private static boolean camSet;

    public static void register(KeyBinding.Category category) {
        KEY = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.krovex-client.emote", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_Y, category));
    }

    public static int count() { return Math.min(NAMES.length, Outfits.EMOTE_KEYS.length); }

    public static float seconds(int index) { return index >= 0 && index < EmotePoses.SECONDS.length ? EmotePoses.SECONDS[index] : 2.5f; }

    /** Starts emote {@code index} for yourself (game thread). */
    public static void play(int index) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || index < 0 || index >= count()) return;
        if (!CapeSync.sendEmote(Outfits.EMOTE_KEYS[index])) return;
        ownIndex = index;
        ownStart = System.nanoTime();
        lastX = mc.player.getX();
        lastZ = mc.player.getZ();
        ACTIVE.put(mc.player.getId(), new Run(index, ownStart));
        // emote camera: look at yourself from behind (a second emote during the first keeps the remembered view)
        if (!camSet && Features.flag("capes", "emotecam", true) && !Freelook.active()) {
            Perspective now = mc.options.getPerspective();
            if (now != Perspective.THIRD_PERSON_BACK) {
                camBefore = now;
                camSet = true;
                mc.options.setPerspective(Perspective.THIRD_PERSON_BACK);
            }
        }
    }

    /**
     * Emote camera off again: back to the perspective from before the emote, but only when the view is still the
     * one we set (F5 pressed meanwhile = the player's choice stays). Waits while Freelook holds the camera.
     */
    private static void restoreCamera(MinecraftClient mc) {
        if (!camSet || Freelook.active()) return;
        camSet = false;
        Perspective before = camBefore;
        camBefore = null;
        if (before != null && mc.options != null && mc.options.getPerspective() == Perspective.THIRD_PERSON_BACK)
            mc.options.setPerspective(before);
    }

    /** Stops your own emote (if one is running). */
    public static void stop() {
        if (ownIndex < 0) return;
        ownIndex = -1;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player != null) ACTIVE.remove(mc.player.getId());
        CapeSync.sendEmote(null);
        restoreCamera(mc);
    }

    /** True while your own emote is playing. */
    public static boolean playing() { return ownIndex >= 0; }

    public static void tick(MinecraftClient mc) {
        if (KEY != null) {
            boolean pressed = false;
            while (KEY.wasPressed()) pressed = true;
            if (pressed && mc.player != null && mc.world != null && mc.currentScreen == null)
                mc.setScreen(new com.krovex.client.gui.kx.screens.KxEmoteWheelScreen());
        }
        if (mc.world == null || mc.player == null) {
            ACTIVE.clear();
            ownIndex = -1;
            restoreCamera(mc);                                           // left the world during an emote
            return;
        }
        long now = System.nanoTime();
        // your own emote: over after its length, cancelled by moving, attacking or being hit
        if (ownIndex >= 0) {
            float t = (now - ownStart) / 1e9f;
            var p = mc.player;
            double dx = p.getX() - lastX, dz = p.getZ() - lastZ;
            lastX = p.getX();
            lastZ = p.getZ();
            var o = mc.options;
            boolean keys = mc.currentScreen == null && (o.forwardKey.isPressed() || o.backKey.isPressed() || o.leftKey.isPressed()
                    || o.rightKey.isPressed() || o.jumpKey.isPressed() || o.sneakKey.isPressed());
            boolean moved = t > .5f && dx * dx + dz * dz > .06 * .06;     // the first half second forgives leftover sliding
            if (t >= seconds(ownIndex)) {
                ownIndex = -1;                                           // finished by itself: nothing to tell the server
            } else if (keys || moved || p.hurtTime > 0 || p.handSwinging || p.isUsingItem() || p.isGliding() || p.hasVehicle()) {
                stop();
            }
        }
        if (ownIndex < 0) restoreCamera(mc);                             // ended, cancelled or stopped from the page
        // who is doing an emote right now (players in view distance only; a map read each)
        ACTIVE.clear();
        for (PlayerEntity p : mc.world.getPlayers()) {
            boolean me = p == mc.player;
            if (me) {
                if (ownIndex >= 0) ACTIVE.put(p.getId(), new Run(ownIndex, ownStart));
                continue;
            }
            UUID id = p.getUuid();
            CapeSync.Emote e = CapeSync.emoteOf(id);
            if (e == null || e.index() < 0 || e.index() >= count()) continue;
            // others: shown from the moment this game learned of it, so the whole emote is seen
            if ((now - e.seenNanos()) / 1e9f >= seconds(e.index())) continue;
            ACTIVE.put(p.getId(), new Run(e.index(), e.seenNanos()));
        }
    }

    // ------------------------------------------------------------------ the pose (called from KrovexEmotePoseMixin)

    // the Cosmetics page preview: one render state (by identity) plays an emote nobody else sees
    private static PlayerEntityRenderState previewState;
    private static Run previewRun;

    /** Plays {@code index} on the Cosmetics preview model only (nothing is sent, the camera stays). */
    public static void preview(int index) { previewRun = index < 0 || index >= count() ? null : new Run(index, System.nanoTime()); }

    /** The state the Cosmetics page is drawing this frame (null when the page is not showing). */
    public static void previewState(PlayerEntityRenderState state) { previewState = state; }

    private static final EmotePoses.Rig RIG = new EmotePoses.Rig();          // render thread only
    private static final Quaternionf TURN = new Quaternionf();
    private static final Vector3f ANGLES = new Vector3f();

    /** Moves the parts of a biped model that was just posed for {@code state}, when that player is doing an emote. */
    public static void pose(BipedEntityModel<?> model, BipedEntityRenderState state) {
        if (!(state instanceof PlayerEntityRenderState ps)) return;
        boolean isPreview = ps == previewState;
        if (!isPreview && ACTIVE.isEmpty()) return;
        Run run = isPreview ? previewRun : ACTIVE.get(ps.id);
        if (run == null) return;
        float t = (System.nanoTime() - run.start) / 1e9f;
        if (state.isGliding || state.isSwimming || state.hasVehicle || state.sleepingDirection != null) return;
        float w = EmotePoses.weight(run.index, t);
        if (w <= 0) return;
        float rad = (float) Math.PI / 180f;
        EmotePoses.pose(RIG, run.index, t, state.pitch * rad, state.relativeHeadYaw * rad);
        put(model.body, EmotePoses.BODY, w);
        put(model.head, EmotePoses.HEAD, w);
        put(model.rightArm, EmotePoses.RIGHT_ARM, w);
        put(model.leftArm, EmotePoses.LEFT_ARM, w);
        put(model.rightLeg, EmotePoses.RIGHT_LEG, w);
        put(model.leftLeg, EmotePoses.LEFT_LEG, w);
    }

    /** One part from the pose it has now toward the emote's, by {@code w}. */
    private static void put(ModelPart part, int i, float w) {
        Vector3f at = RIG.at[i];
        part.originX = lerp(part.originX, at.x, w);
        part.originY = lerp(part.originY, at.y, w);
        part.originZ = lerp(part.originZ, at.z, w);
        TURN.rotationZYX(part.roll, part.yaw, part.pitch).slerp(RIG.turn[i], w).getEulerAnglesZYX(ANGLES);
        part.pitch = ANGLES.x;
        part.yaw = ANGLES.y;
        part.roll = ANGLES.z;
        part.yScale *= lerp(1, RIG.length[i], w);
    }

    private static float lerp(float a, float b, float w) { return a + (b - a) * w; }
}
