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
import org.lwjgl.glfw.GLFW;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Krovex emotes: short arm / head animations on the player model, picked from the emote wheel (hold the emote key,
 * default Y). Picture only: an emote changes the angles of the drawn model (KrovexEmotePoseMixin) and nothing else;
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
            "T-pose", "Bow", "Think", "Flex", "Laugh", "Jumping jacks"};
    /** Length of each emote in seconds. */
    private static final float[] SECONDS = {2.6f, 2.6f, 2.4f, 2.4f, 3.0f, 3.0f, 2.4f, 2.4f,
            2.6f, 2.8f, 3.0f, 2.8f, 3.0f, 3.2f};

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

    public static float seconds(int index) { return index >= 0 && index < SECONDS.length ? SECONDS[index] : 2.5f; }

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

    /** Bends head and arms of a biped model that was just posed for {@code state}, when that player is doing an emote. */
    public static void pose(BipedEntityModel<?> model, BipedEntityRenderState state) {
        if (!(state instanceof PlayerEntityRenderState ps)) return;
        boolean isPreview = ps == previewState;
        if (!isPreview && ACTIVE.isEmpty()) return;
        Run run = isPreview ? previewRun : ACTIVE.get(ps.id);
        if (run == null) return;
        float len = seconds(run.index);
        float t = (System.nanoTime() - run.start) / 1e9f;
        if (t < 0 || t >= len) return;
        if (state.isGliding || state.isSwimming || state.hasVehicle || state.sleepingDirection != null) return;
        float w = Math.min(1f, Math.min(t / .18f, (len - t) / .25f));
        w = w * w * (3 - 2 * w);
        ModelPart head = model.head, ra = model.rightArm, la = model.leftArm, body = model.body;
        float pi = (float) Math.PI;
        switch (run.index) {
            case 0 -> {          // wave: right arm up and out, swinging from the shoulder
                float s = (float) Math.sin(t * 11);
                set(ra, 0, 0, 2.45f + s * .32f, w);
                head.roll = lerp(head.roll, s * .06f, w);
            }
            case 1 -> {          // clap: both arms forward, hands meeting
                float c = .5f + .5f * (float) Math.sin(t * 17);
                set(ra, -1.3f, -(.30f + c * .26f), 0, w);
                set(la, -1.3f, .30f + c * .26f, 0, w);
            }
            case 2 -> {          // dab: face into the right arm, left arm stretched up and out
                set(ra, -1.95f, -.95f, 0, w);
                set(la, 0, 0, -2.2f, w);
                head.pitch = lerp(head.pitch, .5f, w);
                head.yaw = lerp(head.yaw, .35f, w);
                body.roll = lerp(body.roll, .05f, w);
            }
            case 3 -> {          // salute: right hand to the forehead
                set(ra, -2.4f, -.5f, 0, w);
                head.pitch = lerp(head.pitch, -.05f, w);
                head.yaw = lerp(head.yaw, 0, w);
            }
            case 4 -> {          // cheer: both arms up, pumping
                float s = (float) Math.sin(t * 10);
                set(ra, -pi + .25f + s * .22f, 0, -.32f, w);
                set(la, -pi + .25f - s * .22f, 0, .32f, w);
                head.pitch = lerp(head.pitch, -.3f, w);
            }
            case 5 -> {          // facepalm: right hand over the face, head down and shaking slowly
                set(ra, -2.0f, -.75f, 0, w);
                head.pitch = lerp(head.pitch, .45f, w);
                head.yaw = lerp(head.yaw, (float) Math.sin(t * 4.5f) * .12f, w);
            }
            case 6 -> {          // point: right arm straight where you look, a small jab at the start
                float jab = (float) Math.exp(-t * 3) * (float) Math.sin(t * 14) * .15f;
                float pitch = -pi / 2 + state.pitch * pi / 180f * .8f + jab;
                set(ra, pitch, Math.clamp(state.relativeHeadYaw * pi / 180f, -.6f, .6f) * .6f, 0, w);
            }
            case 7 -> {          // shrug: both arms a little out and forward, twice, head tilted
                float up = (float) Math.pow(Math.max(0, Math.sin(t / len * pi * 2)), .6);
                set(ra, -.45f * up, .5f * up, .55f * up, w);
                set(la, -.45f * up, -.5f * up, -.55f * up, w);
                head.roll = lerp(head.roll, .16f * up, w);
            }
            case 8 -> {          // T-pose: arms straight out, head level
                set(ra, 0, 0, pi / 2, w);
                set(la, 0, 0, -pi / 2, w);
                head.pitch = lerp(head.pitch, 0, w);
                head.yaw = lerp(head.yaw, 0, w);
            }
            case 9 -> {          // bow: the upper body leans forward like vanilla's sneak pose (same offsets), head down
                float down = Math.min(1f, Math.min(t / .5f, (len - t) / .5f));
                down = down * down * (3 - 2 * down);
                if (!state.isInSneakingPose) {
                    body.pitch += .5f * down;
                    body.originY += 3.2f * down;
                    head.originY += 4.2f * down;
                    ra.originY += 3.2f * down;
                    la.originY += 3.2f * down;
                    model.rightLeg.originZ += 4f * down;
                    model.leftLeg.originZ += 4f * down;
                    model.rightLeg.originY += .2f * down;
                    model.leftLeg.originY += .2f * down;
                }
                set(ra, .35f, 0, .08f, w * down);
                set(la, .35f, 0, -.08f, w * down);
                head.pitch = lerp(head.pitch, .85f, w * down);
                head.yaw = lerp(head.yaw, 0, w * down);
            }
            case 10 -> {         // think: right hand toward the chin, left arm across, head tilted and slowly turning
                set(ra, -1.75f, -.7f, 0, w);
                set(la, -.6f, .6f, 0, w);
                head.roll = lerp(head.roll, .15f, w);
                head.pitch = lerp(head.pitch, -.1f, w);
                head.yaw = lerp(head.yaw, (float) Math.sin(t * 1.5f) * .15f, w);
            }
            case 11 -> {         // flex: both arms out and up, pumping, looking from one arm to the other
                float s = (float) Math.sin(t * 8) * .12f;
                set(ra, 0, 0, 2.0f + s, w);
                set(la, 0, 0, -2.0f - s, w);
                head.yaw = lerp(head.yaw, (float) Math.sin(t * 2.5f) * .5f, w);
                head.pitch = lerp(head.pitch, 0, w);
            }
            case 12 -> {         // laugh: hands on the belly, head back, everything shaking
                float s = (float) Math.sin(t * 16);
                set(ra, -.75f + s * .06f, -.55f, 0, w);
                set(la, -.75f - s * .06f, .55f, 0, w);
                head.pitch = lerp(head.pitch, -.35f + s * .08f, w);
                body.pitch += s * .02f * w;
            }
            default -> {         // jumping jacks: arms from the sides to overhead and back, legs out and in (no real jump)
                float open = .5f - .5f * (float) Math.cos(t * pi * 2 * 1.5f);
                set(ra, 0, 0, .15f + 2.75f * open, w);
                set(la, 0, 0, -.15f - 2.75f * open, w);
                model.rightLeg.pitch = lerp(model.rightLeg.pitch, 0, w);
                model.leftLeg.pitch = lerp(model.leftLeg.pitch, 0, w);
                model.rightLeg.roll = lerp(model.rightLeg.roll, .3f * open, w);
                model.leftLeg.roll = lerp(model.leftLeg.roll, -.3f * open, w);
            }
        }
    }

    private static void set(ModelPart part, float pitch, float yaw, float roll, float w) {
        part.pitch = lerp(part.pitch, pitch, w);
        part.yaw = lerp(part.yaw, yaw, w);
        part.roll = lerp(part.roll, roll, w);
    }

    private static float lerp(float a, float b, float w) { return a + (b - a) * w; }
}
