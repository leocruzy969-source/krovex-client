package com.krovex.client.features;

import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

/**
 * Numbers for the Combo Counter, Reach Display and Server Info HUD modules. Everything is read from what the client
 * already knows (your own attacks, hurt animations, the world time the server sends); nothing is sent anywhere.
 */
public final class CombatHud {
    private CombatHud() {}

    public static final String COMBO = "combo-counter", REACH = "reach-display", SERVER = "server-info";

    // ------------------------------------------------------------------ combo

    private static int combo;
    private static long comboAt;          // when the last hit landed (ms)
    private static long comboBumpAt;      // for the little pop when the number goes up
    private static int pendingId = -1;    // entity we swung at and are waiting to see flinch
    private static int pendingTicks;
    private static int pendingHurt;       // its hurtTime when we swung
    private static int ownHurt;

    // ------------------------------------------------------------------ reach

    private static double reach = -1;
    private static long reachAt;

    // ------------------------------------------------------------------ totem pops

    public static final String POPS = "totem-pops";
    private static int myPops, theirPops, popTarget = -1;
    private static String popName = "";
    private static long popsAt;
    private static final java.util.Map<Integer, Long> lastPop = new java.util.HashMap<>();

    public static int myPops() { return myPops; }
    public static int theirPops() { return theirPops; }
    public static String popName() { return popName; }

    /**
     * A totem burst started around {@code entity} (called from the particle hook, which every client sees for every
     * pop nearby). Counts yours and those of the player you are fighting (the last player you hit, else the first
     * other player who pops within 8 blocks).
     */
    public static void totemPop(net.minecraft.entity.Entity entity) {
        TotemEffects.pop(entity);                                     // also while the counter is off
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || !(entity instanceof PlayerEntity p) || !Features.on(POPS)
                || Stage.active() || mc.currentScreen instanceof com.krovex.client.gui.kx.screens.KxSizePreviewScreen) return;
        long now = System.currentTimeMillis();
        Long last = lastPop.put(p.getId(), now);
        if (last != null && now - last < 400) return;                 // the two emitter calls of one pop
        if (p == mc.player) { myPops++; popsAt = now; return; }
        if (popTarget < 0 && p.squaredDistanceTo(mc.player) <= 64) { popTarget = p.getId(); popName = p.getName().getString(); }
        if (p.getId() == popTarget) { theirPops++; popsAt = now; }
    }

    private static void popsTick(MinecraftClient mc, long now) {
        if (myPops == 0 && theirPops == 0 && popTarget < 0) return;
        long hold = Math.round(Math.clamp(Features.value(POPS, "reset", 30), 5, 120) * 1000);
        if (now - popsAt > hold || mc.player.isDead()) { myPops = 0; theirPops = 0; popTarget = -1; popName = ""; lastPop.clear(); }
    }

    public static void register() {
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if (!world.isClient() || entity == player) return ActionResult.PASS;
            boolean isPlayer = entity instanceof PlayerEntity;
            if (isPlayer && Features.on(POPS)) {
                if (entity.getId() != popTarget) { theirPops = 0; popTarget = entity.getId(); popName = entity.getName().getString(); }
                popsAt = System.currentTimeMillis();
            }
            if (Features.on(REACH) && (isPlayer || !Features.flag(REACH, "players", false))) {
                reach = distance(player.getEyePos(), entity.getBoundingBox());
                reachAt = System.currentTimeMillis();
            }
            if (Features.on(COMBO) && entity instanceof LivingEntity le && (isPlayer || !Features.flag(COMBO, "players", false))) {
                pendingId = entity.getId();
                pendingTicks = 10;
                pendingHurt = le.hurtTime;
            }
            return ActionResult.PASS;
        });
    }

    /** Eye to the closest point of the box. */
    private static double distance(Vec3d eye, Box b) {
        double x = Math.clamp(eye.x, b.minX, b.maxX), y = Math.clamp(eye.y, b.minY, b.maxY), z = Math.clamp(eye.z, b.minZ, b.maxZ);
        return Math.sqrt((x - eye.x) * (x - eye.x) + (y - eye.y) * (y - eye.y) + (z - eye.z) * (z - eye.z));
    }

    public static void tick(MinecraftClient mc) {
        if (mc.player == null || mc.world == null) {
            combo = 0; pendingId = -1; ownHurt = 0; tpsReset();
            myPops = 0; theirPops = 0; popTarget = -1; popName = ""; lastPop.clear();
            return;
        }
        tpsTick(mc);
        long now = System.currentTimeMillis();
        popsTick(mc, now);
        // you got hit: the combo is over
        int h = mc.player.hurtTime;
        if (h > ownHurt && combo > 0) combo = 0;
        ownHurt = h;
        if (combo > 0 && now - comboAt > Math.round(Math.clamp(Features.value(COMBO, "reset", 3), 1, 10) * 1000)) combo = 0;
        if (pendingId >= 0) {
            Entity e = mc.world.getEntityById(pendingId);
            if (e instanceof LivingEntity le && le.hurtTime > pendingHurt) {      // the target flinched: the hit landed
                combo++;
                comboAt = comboBumpAt = now;
                pendingId = -1;
            } else {
                if (e instanceof LivingEntity le) pendingHurt = Math.min(pendingHurt, le.hurtTime);
                if (--pendingTicks <= 0 || e == null) pendingId = -1;
            }
        }
    }

    public static int combo() { return combo; }
    /** 1 right after the combo went up, easing to 0 over a quarter second. */
    public static float comboPop() {
        long d = System.currentTimeMillis() - comboBumpAt;
        return d < 0 || d > 250 ? 0f : 1f - d / 250f;
    }

    /** Distance of the last hit in blocks, or -1 when there is nothing to show now. */
    public static double reach() {
        if (reach < 0) return -1;
        long hold = Math.round(Math.clamp(Features.value(REACH, "hold", 3), 1, 10) * 1000);
        return System.currentTimeMillis() - reachAt <= hold ? reach : -1;
    }

    // ------------------------------------------------------------------ server TPS (estimate)

    private static final int WINDOW = 12;                 // seconds of history
    private static final long[] timeAt = new long[WINDOW + 1];     // world time, once a second
    private static final long[] clockAt = new long[WINDOW + 1];    // wall clock (ns) of each sample
    private static int samples, head;
    private static long lastSample;
    private static Object lastWorld;
    private static float tps = -1;

    private static void tpsReset() { samples = 0; head = 0; tps = -1; lastWorld = null; }

    /**
     * The server sets the client's world time about once a second, so over several seconds the world time advances
     * at the server's real tick rate. Game time gained / real seconds = ticks per second.
     */
    private static void tpsTick(MinecraftClient mc) {
        if (mc.world != lastWorld) { tpsReset(); lastWorld = mc.world; }
        long now = System.nanoTime();
        if (samples > 0 && now - lastSample < 1_000_000_000L) return;
        lastSample = now;
        timeAt[head] = mc.world.getTime();
        clockAt[head] = now;
        head = (head + 1) % timeAt.length;
        if (samples < timeAt.length) samples++;
        if (samples < 4) return;
        int newest = (head - 1 + timeAt.length) % timeAt.length;
        int oldest = samples < timeAt.length ? 0 : head;
        double secs = (clockAt[newest] - clockAt[oldest]) / 1e9;
        long ticks = timeAt[newest] - timeAt[oldest];
        if (secs < 2.5 || ticks < 0 || ticks > secs * 40) { tpsReset(); lastWorld = mc.world; return; }   // time was set / jumped
        float v = (float) Math.clamp(ticks / secs, 0, 20);
        tps = tps < 0 ? v : tps + (v - tps) * .5f;
    }

    /** Estimated server ticks per second (0..20), or -1 while there is not enough data yet. */
    public static float tps() { return tps; }
}
