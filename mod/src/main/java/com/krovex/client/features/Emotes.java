package com.krovex.client.features;

import com.krovex.client.features.EmoteDuo.Run;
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
import net.minecraft.entity.player.PlayerSkinType;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
 * The last four are dances: they go on until you move, are hit, or stop (ten minutes at most), and all dancers are in step ({@link PartyDance}).
 */
public final class Emotes {
    private Emotes() {}

    /** Display names, same order as {@link Outfits#EMOTE_KEYS}. */
    public static final String[] NAMES = {"Wave", "Clap", "Dab", "Salute", "Cheer", "Facepalm", "Point", "Shrug",
            "T-pose", "Bow", "Think", "Flex", "Laugh", "Jumping jacks", "Twerk",
            "Spin", "Sit", "Headbang", "Victory", "High five", "Handshake", "Fist bump",
            "Groove", "Shuffle", "Robot", "Disco"};
    public static KeyBinding KEY;

    /** Entity id -> running emote, refreshed every client tick (read by the model hook on the same thread). */
    private static final Map<Integer, Run> ACTIVE = new HashMap<>();
    private static long ownStart;
    private static int ownIndex = -1;
    private static double lastX, lastZ;
    /** A dance nobody ends (away from the keyboard) stops after this many seconds: it costs everybody near questions to the server. */
    private static final float DANCE_MAX = 600;
    /** When a dance last began near you. */
    private static long danceAt;
    /** Dancers who are walking: entity id -> ticks in a row, below 0 = not shown until they stood still that long. */
    private static final Map<Integer, Integer> WALK = new HashMap<>();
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
        keep(mc.player.getId(), index, ownStart);
        // emote camera: look at yourself from behind (a second emote during the first keeps the remembered view)
        if (!camSet && Features.flag("capes", "emotecam", true) && !Freelook.active()) {
            Perspective now = mc.options.getPerspective();
            Perspective want = camView();
            if (now != want) {
                camBefore = now;
                camSet = true;
                mc.options.setPerspective(want);
            }
        }
    }

    /**
     * Emote camera off again: back to the perspective from before the emote, but only when the view is still the
     * one we set (F5 pressed meanwhile = the player's choice stays). Waits while Freelook or a module preview holds the camera.
     */
    private static void restoreCamera(MinecraftClient mc) {
        if (!camSet || Freelook.active() || Stage.holdsView()) return;
        camSet = false;
        Perspective before = camBefore;
        camBefore = null;
        if (before != null && mc.options != null && mc.options.getPerspective() == camView())
            mc.options.setPerspective(before);
    }

    /** Where the emote camera goes: "capes" value "emoteview" 0 = behind you (default), 1 = in front of you. */
    public static Perspective camView() {
        return Features.value("capes", "emoteview", 0) >= .5 ? Perspective.THIRD_PERSON_FRONT : Perspective.THIRD_PERSON_BACK;
    }

    /** Stops your own emote (if one is running). */
    public static void stop() {
        if (ownIndex < 0) return;
        ownIndex = -1;
        MinecraftClient mc = MinecraftClient.getInstance();
        Run run = mc.player == null ? null : ACTIVE.get(mc.player.getId());
        if (run != null && run.dance()) run.on = false;                  // a dance fades out
        else if (run != null) {
            ACTIVE.remove(mc.player.getId());
            leave(run);
        }
        CapeSync.sendEmote(null);
        restoreCamera(mc);
    }

    /** True while your own emote is playing. */
    public static boolean playing() { return ownIndex >= 0; }

    /** True while you dance. */
    static boolean dancing() { return ownIndex >= 0 && EmotePoses.dance(ownIndex); }

    /** The dance this player is doing right now, -1 = none. */
    static int danceOf(PlayerEntity p) {
        Run r = ACTIVE.get(p.getId());
        return r != null && r.on && r.dance() ? r.index : -1;
    }

    /** A dance near you began less than a minute ago: worth asking more often what goes on. */
    static boolean danceNews(long now) { return now - danceAt < 60_000_000_000L && anyDance(); }

    static boolean anyDance() {
        for (Run r : ACTIVE.values()) if (r.on && r.dance()) return true;
        return false;
    }

    private static boolean moveKeys(MinecraftClient mc) {
        var o = mc.options;
        return mc.currentScreen == null && (o.forwardKey.isPressed() || o.backKey.isPressed() || o.leftKey.isPressed()
                || o.rightKey.isPressed() || o.jumpKey.isPressed() || o.sneakKey.isPressed());
    }

    private static boolean busy(PlayerEntity p) {
        return p.hurtTime > 0 || p.handSwinging || p.isUsingItem() || p.isGliding() || p.hasVehicle();
    }

    /** Nothing that would end your own emote at once. */
    static boolean still(MinecraftClient mc) { return !moveKeys(mc) && !busy(mc.player) && !mc.player.isSpectator() && !mc.player.isSwimming() && !mc.player.isSleeping(); }

    public static void tick(MinecraftClient mc) {
        if (KEY != null) {
            boolean pressed = false;
            while (KEY.wasPressed()) pressed = true;
            if (pressed && mc.player != null && mc.world != null && mc.currentScreen == null)
                mc.setScreen(new com.krovex.client.gui.kx.screens.KxEmoteWheelScreen());
        }
        if (mc.world == null || mc.player == null) {
            ACTIVE.clear();
            WALK.clear();
            if (dancing()) CapeSync.sendEmote(null);                     // the server would keep a dance a while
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
            boolean keys = moveKeys(mc), dance = dancing();
            boolean moved = t > .5f && dx * dx + dz * dz > .06 * .06;     // the first half second forgives leftover sliding
            Run own = ACTIVE.get(p.getId());                             // a duo emote may wait for the other one
            if (!dance && (own != null && own.index == ownIndex && own.duo() ? own.over : t >= seconds(ownIndex))) {
                ownIndex = -1;                                           // finished by itself: nothing to tell the server
            } else if (keys || moved || busy(p) || dance && t > DANCE_MAX) {
                stop();
            } else if (dance && !(mc.isInSingleplayer() && mc.world.getPlayers().size() < 2)) CapeSync.keepDance(Outfits.EMOTE_KEYS[ownIndex]);
        }
        if (!dancing()) CapeSync.endLobbyDance();
        if (ownIndex < 0) restoreCamera(mc);                             // ended, cancelled or stopped from the page
        // who is doing an emote right now (players in view distance only; a map read each)
        SEEN.clear();
        for (PlayerEntity p : mc.world.getPlayers()) {
            boolean me = p == mc.player;
            if (me) {
                if (ownIndex >= 0) keep(p.getId(), ownIndex, ownStart);
                continue;
            }
            CapeSync.Emote e = CapeSync.emoteOf(p.getUuid());
            if (e == null || e.index() < 0 || e.index() >= count()) continue;
            if (EmotePoses.dance(e.index()) && walks(p)) {                // they stopped, the server's word for it comes later
                CapeSync.dropDance(p.getUuid());
                continue;
            }
            // others: shown from the moment this game learned of it, so the whole emote is seen
            keep(p.getId(), e.index(), e.seenNanos());
        }
        if (!WALK.isEmpty()) WALK.keySet().removeIf(id -> !(mc.world.getEntityById(id) instanceof PlayerEntity));
        ACTIVE.entrySet().removeIf(e -> {
            Run r = e.getValue();
            if (SEEN.contains(e.getKey())) return false;
            if (r.dance()) {                                             // stopped: it fades out first
                r.on = false;
                return r.over;
            }
            leave(r);
            return true;
        });
        for (Run r : ACTIVE.values()) r.advance(now);
        duoTick(mc, now);
    }

    private static final Set<Integer> SEEN = new HashSet<>();

    /** Somebody else's dance is over when they walk, fight or are hit, like your own, or when they are too far to be asked about. */
    private static boolean walks(PlayerEntity p) {
        double dx = p.getX() - p.lastX, dz = p.getZ() - p.lastZ;
        int was = WALK.getOrDefault(p.getId(), 0), is = walk(was, busy(p), dx * dx + dz * dz > .06 * .06);
        if (is != was) { if (is == 0) WALK.remove(p.getId()); else WALK.put(p.getId(), is); }
        MinecraftClient mc = MinecraftClient.getInstance();
        return is < 0 || p.squaredDistanceTo(mc.player) > 50 * 50;
    }

    /** One tick further: two ticks of walking in a row end the dance (one may be a small push), half a second of standing still clears it. */
    static int walk(int was, boolean busy, boolean moving) {
        if (busy || moving && (was < 0 || was >= 1)) return -10;
        return moving ? was + 1 : was < 0 ? was + 1 : 0;
    }

    /** This player does this emote now; one that is already running goes on. */
    private static void keep(int id, int index, long start) {
        SEEN.add(id);
        Run old = ACTIVE.get(id);
        if (old != null && old.index == index && old.dance()) {
            old.on = true;                                               // the same dance, told again or taken up again
            return;
        }
        if (old != null && old.index == index && old.start == start) return;
        Run run = new Run(index, start);
        if (run.dance()) danceAt = System.nanoTime();
        if (old != null) {
            leave(old);
            if (old.dance()) {
                old.before = null;
                run.before = old;
            }
        }
        ACTIVE.put(id, run);
    }

    private static void leave(Run r) {
        if (r.with != null) r.with.alone();
        r.alone();
    }

    // ------------------------------------------------------------------ duo emotes

    /**
     * Two players close together (3.2 blocks), roughly face to face, doing the same duo emote started within 4.5 s of each
     * other become a pair ({@link EmoteDuo}); when their hands meet: a small burst and a sound right there. Client-side only.
     */
    private static void duoTick(MinecraftClient mc, long now) {
        boolean any = false;
        for (Run r : ACTIVE.values()) any |= r.duo() && !r.over;
        if (!any) return;
        for (var e : ACTIVE.entrySet()) {
            Run a = e.getValue();
            if (!a.duo() || a.over || !(mc.world.getEntityById(e.getKey()) instanceof PlayerEntity pa)) continue;
            if (a.with != null) {
                if (a.with.over || !(mc.world.getEntityById(a.withId) instanceof PlayerEntity pb) || !near(pa, pb, EmoteDuo.REACH + .6)) { leave(a); continue; }
                if (!a.met && now >= a.contactAt - 25_000_000L) {
                    a.met = a.with.met = true;
                    burst(mc, a.index, (pa.getX() + pb.getX()) / 2, (pa.getY() + pb.getY()) / 2 + EmoteDuo.height(a.index, pb.getY() - pa.getY()), (pa.getZ() + pb.getZ()) / 2);
                }
                continue;
            }
            if (a.contactAt != 0) continue;
            a.waiting = false;
            PlayerEntity best = null;
            for (PlayerEntity pb : mc.world.getPlayers()) {
                if (pb == pa || pb instanceof PreviewActor || !near(pa, pb, EmoteDuo.REACH) || !facing(pa, pb)) continue;
                Run b = ACTIVE.get(pb.getId());
                if (b == null || !b.duo() || b.over) a.waiting = true;       // they may still join
                else if (EmoteDuo.fits(a, b, now) && (best == null || pa.squaredDistanceTo(pb) < pa.squaredDistanceTo(best))) best = pb;
            }
            if (best != null) EmoteDuo.pair(a, pa.getId(), ACTIVE.get(best.getId()), best.getId(), now);
        }
    }

    /** Who could still join your own duo emote right now: the players in front of you, a new list; empty when you do not wait. */
    static List<UUID> awaited(MinecraftClient mc) {
        List<UUID> l = new ArrayList<>();
        if (!EmotePoses.duo(ownIndex) || mc.player == null || mc.world == null) return l;
        Run own = ACTIVE.get(mc.player.getId());
        if (own == null || own.over || !own.waiting || own.with != null || own.contactAt != 0) return l;
        for (PlayerEntity p : mc.world.getPlayers()) {
            if (p == mc.player || p instanceof PreviewActor || !near(mc.player, p, EmoteDuo.REACH) || !facing(mc.player, p)) continue;
            l.add(p.getUuid());
            if (l.size() >= 8) break;
        }
        return l;
    }

    private static void burst(MinecraftClient mc, int index, double x, double y, double z) {
        for (int i = 0; i < 10; i++) {
            double ang = i * Math.PI * 2 / 10;
            mc.world.addParticleClient(net.minecraft.particle.ParticleTypes.CRIT, true, true, x, y, z,
                    Math.cos(ang) * .18, .08 + (i % 2) * .06, Math.sin(ang) * .18);
        }
        mc.world.addParticleClient(net.minecraft.particle.ParticleTypes.FIREWORK, true, true, x, y, z, 0, .05, 0);
        mc.world.playSoundClient(x, y, z, net.minecraft.sound.SoundEvents.ENTITY_PLAYER_ATTACK_WEAK,
                net.minecraft.sound.SoundCategory.PLAYERS, .7f, index == EmotePoses.FIRST_DUO ? 1.6f : 1.25f, false);
    }

    /** Close enough for a duo emote, and both of them there to be seen (somebody invisible is never given away). */
    private static boolean near(PlayerEntity a, PlayerEntity b, double reach) {
        double dx = b.getX() - a.getX(), dz = b.getZ() - a.getZ();
        return dx * dx + dz * dz <= reach * reach && Math.abs(b.getY() - a.getY()) <= EmoteDuo.STEP + (reach > EmoteDuo.REACH ? .4 : 0)
                && !a.isInvisible() && !b.isInvisible() && !a.isSpectator() && !b.isSpectator()
                && !b.isGliding() && !b.hasVehicle() && !b.isSleeping() && !b.isSwimming();
    }

    /** Roughly face to face: one looks at the other (70 degrees), who has to turn a bit at most (110 degrees). */
    private static boolean facing(PlayerEntity a, PlayerEntity b) {
        double dx = b.getX() - a.getX(), dz = b.getZ() - a.getZ(), x = off(a, dx, dz), y = off(b, -dx, -dz);
        return Math.min(x, y) < 70 && Math.max(x, y) < 110;
    }

    /** How many degrees the player's body is turned away from the direction (dx, dz). */
    private static double off(PlayerEntity p, double dx, double dz) {
        double want = Math.toDegrees(Math.atan2(-dx, dz));
        return Math.abs(((p.bodyYaw - want) % 360 + 540) % 360 - 180);
    }

    // ------------------------------------------------------------------ the pose (called from KrovexEmotePoseMixin)

    // the Cosmetics page preview: one render state (by identity) plays an emote nobody else sees
    private static PlayerEntityRenderState previewState;
    private static Run previewRun;

    /** Plays {@code index} on the Cosmetics preview model only (nothing is sent, the camera stays). */
    public static void preview(int index) {
        previewRun = index < 0 || index >= count() ? null : new Run(index, System.nanoTime());
        if (previewRun != null && previewRun.dance()) previewRun.limit = seconds(index);
    }

    /** True while an emote picked on the Cosmetics page is still playing on the preview model. */
    public static boolean previewing() {
        Run r = previewRun;
        return r != null && !r.over;
    }

    /** The state the Cosmetics page is drawing this frame (null when the page is not showing). */
    public static void previewState(PlayerEntityRenderState state) { previewState = state; }

    private static final EmotePoses.Rig RIG = new EmotePoses.Rig();          // render thread only
    private static final EmoteDuo.Meet MEET = new EmoteDuo.Meet();
    private static final Quaternionf TURN = new Quaternionf();
    private static final Vector3f ANGLES = new Vector3f();

    /** Moves the parts of a biped model that was just posed for {@code state}, when that player is doing an emote. */
    public static void pose(BipedEntityModel<?> model, BipedEntityRenderState state) {
        if (!(state instanceof PlayerEntityRenderState ps)) return;
        boolean isPreview = ps == previewState;
        if (!isPreview && ACTIVE.isEmpty()) return;
        Run run = isPreview ? previewRun : ACTIVE.get(ps.id);
        if (run == null) return;
        long now = System.nanoTime();
        run.advance(now);
        if (state.isGliding || state.isSwimming || state.hasVehicle || state.sleepingDirection != null) return;
        if (run.before != null) show(model, state, run.before, null);
        if (!run.over) show(model, state, run, isPreview ? null : meet(run, ps, now));
    }

    private static void show(BipedEntityModel<?> model, BipedEntityRenderState state, Run run, EmoteDuo.Meet meet) {
        float w = run.weight();
        if (w <= 0) return;
        float rad = (float) Math.PI / 180f;
        EmotePoses.pose(RIG, run.index, run.tau, state.pitch * rad, state.relativeHeadYaw * rad, meet);
        put(model.body, EmotePoses.BODY, w);
        put(model.head, EmotePoses.HEAD, w);
        put(model.rightArm, EmotePoses.RIGHT_ARM, w);
        put(model.leftArm, EmotePoses.LEFT_ARM, w);
        put(model.rightLeg, EmotePoses.RIGHT_LEG, w);
        put(model.leftLeg, EmotePoses.LEFT_LEG, w);
    }

    /** Where the other one of a duo emote is for this drawn figure; null = alone, or a figure in a menu (it only gets the pose). */
    private static EmoteDuo.Meet meet(Run run, PlayerEntityRenderState ps, long now) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (run.contactAt == 0 || run.close <= 0 && run.with == null || mc.world == null || !(mc.world.getEntityById(ps.id) instanceof PlayerEntity me)) return null;
        float part = mc.getRenderTickCounter().getTickProgress(true);
        float turned = MathHelper.wrapDegrees(ps.bodyYaw - MathHelper.lerpAngleDegrees(part, me.lastBodyYaw, me.bodyYaw));
        if (Math.abs(turned) > 8) return null;
        if (run.with != null && mc.world.getEntityById(run.withId) instanceof PlayerEntity other) {
            Vec3d at = other.getLerpedPos(part);
            run.x = at.x;
            run.y = at.y;
            run.z = at.z;
        }
        MEET.set(run.index, ps.x, ps.y, ps.z, ps.bodyYaw, run.x, run.y, run.z, ps.isInSneakingPose ? .125f * ps.baseScale : 0, ps.baseScale,
                ps.skinTextures != null && ps.skinTextures.model() == PlayerSkinType.SLIM);
        MEET.close = run.close;
        MEET.step = run.step(now);
        return MEET;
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
