package com.krovex.client.features;

import com.krovex.client.modules.ModuleState;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

/**
 * The live stage behind the settings previews. While a preview is on screen the real game shows the module doing its
 * thing: a preview player is hit or killed, a block gets its outline, a shulker box opens, an arrow flies, the camera
 * turns to see it. The preview box then shows that real frame. Everything here is on your screen only, and is undone as
 * soon as the preview closes.
 */
public final class Stage {
    private Stage() {}

    /** Modules that have a scene. */
    public static final java.util.Set<String> IDS = java.util.Set.of("hit-colour", "hit-particles", "hitboxes",
            "kill-effects", "freelook", "player-outline", "own-nametag", "projectile-trails", "item-physics",
            "block-outline", "block-overlay", "glint-colour", "small-held-items", "shield-size", "totem-size",
            "low-fire", "time-changer", "clear-view", "waypoints", "zoom", "hand-animations");

    /** Modules drawn as a screen element; they are only switched on for the preview. */
    private static final java.util.Set<String> SCREEN = java.util.Set.of("chat-plus", "chat-heads", "better-tab",
            "scoreboard", "boss-titles", "dynamic-hud", "clear-inventory", "custom-hotbar", "saturation",
            "custom-crosshair", "crosshair-indicator", "shulker-preview");

    /** Previews that show your first-person hand. */
    private static final java.util.Set<String> HAND = java.util.Set.of("hand-animations", "glint-colour", "small-held-items", "shield-size", "totem-size");

    private static boolean unhid, hudWasHidden;
    private static String want, id;
    private static long wantNanos, wantSince;
    private static int age;
    private static ClientWorld world;
    private static Vec3d spot;                    // where the preview player / block stands (feet)
    private static PreviewActor actor;
    private static Entity prop;                   // the arrow or the dropped item
    private static BlockPos block;
    private static BlockState replaced;
    private static final java.util.List<BlockPos> floor = new java.util.ArrayList<>();   // under the dropped item
    private static boolean wasOnFire;
    private static net.minecraft.client.option.Perspective view;    // your own F5 view, while a preview uses third person
    private static String blockName;
    private static int nextId = -3_000_000;

    // camera: eased from the player's view to the scene and back
    private static long camStart, camEnd;
    private static double lx, ly, lz;
    private static float lyaw, lpitch;
    private static boolean camOn, camBack, third;

    /** The preview of this module is on screen this frame. */
    public static void request(String module) {
        long now = System.nanoTime();
        if (!module.equals(want) || now - wantNanos > 300_000_000L) wantSince = now;
        want = module;
        wantNanos = now;
    }

    public static boolean active() { return id != null; }
    public static String id() { return id; }
    /** The camera is looking at your own player, as in third person. */
    public static boolean showsPlayer() { return camOn && third; }
    /** The camera is showing a scene, so the first-person hand must not draw over it. */
    public static boolean hidesHand() { return camOn && !"time-changer".equals(id); }
    /** The kind of block the outline / overlay preview shows. */
    public static String blockName() { return blockName; }
    /** The block the preview aims at (its outline is drawn as if you were looking at it). */
    public static BlockHitResult target() {
        if (block == null) return floor.isEmpty() ? null        // the dropped item's floor is only looked at
                : BlockHitResult.createMissed(Vec3d.ofCenter(floor.get(0)), Direction.UP, floor.get(0));
        return new BlockHitResult(Vec3d.ofCenter(block), Direction.UP, block, false);
    }
    public static Vec3d spot() { return spot; }
    /** Previews of your own player: no hitboxes drawn over you, whatever draws them. */
    public static boolean hidesHitboxes() { return "player-outline".equals(id) || "freelook".equals(id); }
    /** The scene has run long enough for the game to have drawn it. */
    public static boolean settled(String module) { return module.equals(id) && age >= 20; }
    /** When your first-person hand was last drawn (set by KrovexFirstPersonItemMixin). */
    public static volatile long handNanos;
    public static boolean handDrawn() { return System.nanoTime() - handNanos < 500_000_000L; }

    /**
     * Ends the menu's preview at once. A screen that shows its own preview calls this first: otherwise the menu's scene
     * is cleaned up a moment later and takes the new screen's item, camera and module switch with it.
     */
    public static void end(MinecraftClient mc) {
        if (id != null) stop(mc);
        want = null;
        wantNanos = 0;
    }

    public static void tick(MinecraftClient mc) {
        long now = System.nanoTime();
        boolean alive = now - wantNanos < 300_000_000L && mc.world != null && mc.player != null && mc.currentScreen != null;
        if (id != null && (!alive || !id.equals(want) || mc.world != world)) stop(mc);
        if (id == null) {
            // a short wait, so running the mouse over the list does not set up a scene for every card
            if (alive && now - wantSince > 150_000_000L && (IDS.contains(want) || SCREEN.contains(want))) start(mc, want);
            return;
        }
        try {
            step(mc);
        } catch (RuntimeException e) {
            org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Preview scene {} stopped", id, e);
            stop(mc);
            want = null;
        }
        age++;
    }

    private static void start(MinecraftClient mc, String module) {
        id = module;
        world = mc.world;
        age = 0;
        spot = findSpot(mc);
        if (HAND.contains(module)) {                        // the preview is your hand: first person, HUD not hidden (F1 / F5)
            view = mc.options.getPerspective();
            mc.options.setPerspective(net.minecraft.client.option.Perspective.FIRST_PERSON);
            hudWasHidden = mc.options.hudHidden;
            mc.options.hudHidden = false;
            unhid = true;
        }
        if (!module.equals("small-held-items")) ModuleState.previewForced = module;   // that one reloads resource packs
        switch (module) {
            case "shield-size" -> CombatVisuals.preview = CombatVisuals.SHIELD;
            case "totem-size" -> CombatVisuals.preview = CombatVisuals.TOTEM;
            case "glint-colour" -> CombatVisuals.preview = "glint";
            case "small-held-items" -> CombatVisuals.preview = "held";
            case "hand-animations" -> CombatVisuals.preview = HandAnims.PREVIEW;
            case "low-fire" -> wasOnFire = mc.player.isOnFire();
            case "block-outline", "block-overlay" -> placeBlock(mc);
            case "player-outline", "freelook" -> {                         // exactly what F5 shows
                view = mc.options.getPerspective();
                mc.options.setPerspective(net.minecraft.client.option.Perspective.THIRD_PERSON_BACK);
            }
            case "item-physics" -> layFloor();
            default -> { }
        }
    }

    private static void stop(MinecraftClient mc) {
        boolean same = mc.world != null && mc.world == world;
        if (same) {
            removeActor(mc);
            removeProp(mc);
            if (block != null && replaced != null) world.setBlockState(block, replaced, 3, 512);
            for (BlockPos at : floor) world.setBlockState(at, Blocks.AIR.getDefaultState(), 3, 512);
        }
        if ("low-fire".equals(id) && mc.player != null) mc.player.setOnFire(wasOnFire);
        if (view != null) mc.options.setPerspective(view);
        if (unhid) mc.options.hudHidden = hudWasHidden;
        unhid = false;
        view = null;
        Freelook.previewEnd();
        blockName = null;
        CombatVisuals.preview = null;
        CombatVisuals.previewBlocking = false;
        ModuleState.previewForced = null;
        actor = null;
        prop = null;
        block = null;
        replaced = null;
        floor.clear();
        world = null;
        id = null;
    }

    private static void step(MinecraftClient mc) {
        var player = mc.player;
        switch (id) {
            case "hit-colour" -> {
                actor(mc);
                if (age % 30 == 8) { hurt(actor); hurt(player); }         // the player too: that is the camera's hurt tilt
            }
            case "hit-particles" -> {
                actor(mc);
                if (age % 16 == 6) {
                    hurt(actor);
                    mc.particleManager.addEmitter(actor, ParticleTypes.CRIT);
                    if (age % 32 == 6 || Features.flag(HitParticles.ID, "always", false))
                        mc.particleManager.addEmitter(actor, ParticleTypes.ENCHANTED_HIT);
                }
            }
            case "hitboxes" -> actor(mc);
            case "kill-effects" -> {
                int t = age % 70;
                if (t == 0) { removeActor(mc); actor(mc); }
                if (t == 20 && actor != null) {
                    actor.setHealth(0);
                    KillEffects.preview(mc, actor.getX(), actor.getY(), actor.getZ(), actor.getHeight());
                }
                if (t == 42) removeActor(mc);
            }
            case "projectile-trails" -> {
                int t = age % 30;
                if (t == 0) {
                    removeProp(mc);
                    ArrowEntity arrow = new ArrowEntity(EntityType.ARROW, world);
                    arrow.setOwner(player);
                    prop = arrow;
                    moveArrow(mc, 0);
                    add(prop);
                } else if (prop != null && t <= 18) moveArrow(mc, t / 18.0);
                else removeProp(mc);
            }
            case "item-physics" -> {
                if (age % 70 == 0) {
                    removeProp(mc);
                    ItemStack held = player.getMainHandStack();
                    ItemEntity item = new ItemEntity(world, spot.x, spot.y + 1.7, spot.z,
                            held.isEmpty() ? new ItemStack(Items.DIAMOND_SWORD) : held.copy(), 0, 0, 0);
                    prop = item;
                    add(item);
                }
            }
            case "freelook" -> Freelook.preview(player.getYaw() + (float) Math.sin(age / 22.0) * 120f, 18f);
            case "totem-size" -> { if (age % 70 == 20) CombatVisuals.testPop(false); }
            case "low-fire" -> player.setOnFire(true);
            default -> { }
        }
    }

    private static void hurt(net.minecraft.entity.LivingEntity e) {
        e.maxHurtTime = 10;
        e.hurtTime = 10;
    }

    private static void add(Entity e) {
        e.setId(nextId--);
        e.setNoGravity(!(e instanceof ItemEntity));
        world.addEntity(e);
    }

    private static void actor(MinecraftClient mc) {
        if (actor != null && !actor.isRemoved()) return;
        actor = new PreviewActor(world, mc.player);
        // turned a little away from straight at you, so its sides show
        float yaw = (float) Math.toDegrees(Math.atan2(-(mc.player.getX() - spot.x), mc.player.getZ() - spot.z)) + 25f;
        actor.refreshPositionAndAngles(spot.x, spot.y, spot.z, yaw, 0f);
        actor.bodyYaw = actor.lastBodyYaw = yaw;
        actor.headYaw = actor.lastHeadYaw = yaw;
        add(actor);
    }

    private static void removeActor(MinecraftClient mc) {
        if (actor != null && world != null) world.removeEntity(actor.getId(), Entity.RemovalReason.DISCARDED);
        actor = null;
    }

    private static void removeProp(MinecraftClient mc) {
        if (prop != null && world != null) world.removeEntity(prop.getId(), Entity.RemovalReason.DISCARDED);
        prop = null;
    }

    /** The arrow crosses the stage from left to right in a low arc. */
    private static void moveArrow(MinecraftClient mc, double f) {
        Vec3d to = spot.subtract(mc.player.getX(), spot.y, mc.player.getZ());
        Vec3d side = new Vec3d(-to.z, 0, to.x).normalize();
        Vec3d p = spot.add(side.multiply(-2.5 + 5 * f)).add(0, 1.1 + Math.sin(f * Math.PI) * .7, 0);
        float yaw = (float) Math.toDegrees(Math.atan2(side.x, side.z));
        prop.refreshPositionAfterTeleport(p);
        prop.setYaw(yaw);
        prop.setPitch((float) (Math.cos(f * Math.PI) * 25));
    }

    /** A copy of the nearest solid block, floating in front of you, so you do not have to look at one. */
    private static void placeBlock(MinecraftClient mc) {
        BlockPos at = BlockPos.ofFloored(spot.x, spot.y + 1.2, spot.z);
        for (int up = 0; up < 4 && !world.getBlockState(at).isReplaceable(); up++) at = at.up();
        BlockState state = nearestBlock(mc);
        block = at;
        replaced = world.getBlockState(at);
        blockName = state.getBlock().getName().getString();
        world.setBlockState(at, state, 3, 512);
    }

    private static BlockState nearestBlock(MinecraftClient mc) {
        BlockPos mid = mc.player.getBlockPos();
        Vec3d from = new Vec3d(mc.player.getX(), mc.player.getY(), mc.player.getZ());
        BlockState best = Blocks.GRASS_BLOCK.getDefaultState();
        double nearest = Double.MAX_VALUE;
        for (BlockPos at : BlockPos.iterate(mid.add(-4, -4, -4), mid.add(4, 3, 4))) {
            BlockState state = world.getBlockState(at);
            if (!state.isOpaqueFullCube()) continue;
            double d = Vec3d.ofCenter(at).squaredDistanceTo(from);
            if (d < nearest) { nearest = d; best = state; }
        }
        return best;
    }

    /** Where there is no ground to land on, a patch of grass just under the spot (on your screen only). */
    private static void layFloor() {
        BlockPos mid = BlockPos.ofFloored(spot.x, spot.y - .5, spot.z);
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            BlockPos at = mid.add(x, 0, z);
            if (!world.getBlockState(at).isAir()) continue;
            world.setBlockState(at, Blocks.GRASS_BLOCK.getDefaultState(), 3, 512);
            floor.add(at);
        }
    }

    /** About three blocks in front of you with a clear line to it; otherwise the first clear side. */
    private static Vec3d findSpot(MinecraftClient mc) {
        var p = mc.player;
        Vec3d eye = p.getEyePos(), feet = new Vec3d(p.getX(), p.getY(), p.getZ());
        Vec3d best = null;
        double bestScore = -1;
        for (float off : new float[] {0, 30, -30, 60, -60, 100, -100, 140, -140, 180}) {
            double rad = Math.toRadians(p.getYaw() + off);
            Vec3d at = feet.add(-Math.sin(rad) * 3.2, 0, Math.cos(rad) * 3.2);
            var hit = mc.world.raycast(new RaycastContext(eye, at.add(0, 1, 0), RaycastContext.ShapeType.COLLIDER,
                    RaycastContext.FluidHandling.NONE, p));
            boolean clear = hit == null || hit.getType() == HitResult.Type.MISS;
            boolean room = world.getBlockState(BlockPos.ofFloored(at.add(0, .5, 0))).isAir()
                    && world.getBlockState(BlockPos.ofFloored(at.add(0, 1.5, 0))).isAir();
            boolean ground = !world.getBlockState(BlockPos.ofFloored(at.add(0, -.5, 0))).isAir();
            double score = (clear ? 4 : 0) + (room ? 2 : 0) + (ground ? 1 : 0);
            if (score > bestScore) { bestScore = score; best = at; }
            if (score >= 7) break;
        }
        return best;
    }

    // ------------------------------------------------------------------ camera

    private static float ease(float x) { x = Math.clamp(x, 0f, 1f); return x * x * (3 - 2 * x); }

    private static float lerpAngle(float a, float b, float t) {
        return a + (((b - a) % 360f + 540f) % 360f - 180f) * t;
    }

    /** The camera pose to use this frame, or null to leave vanilla's. v* = what vanilla just computed. */
    public static PauseCam.Pose pose(Entity focused, float tickDelta, Vec3d v, float vyaw, float vpitch) {
        MinecraftClient mc = MinecraftClient.getInstance();
        long now = System.nanoTime();
        if (mc.world == null || focused != mc.player) { camOn = camBack = false; return null; }
        PauseCam.Pose to = id == null ? null : scenePose(mc, tickDelta, v, vyaw);
        if (to != null) {
            if (!camOn) {
                camOn = true;
                camBack = false;
                camStart = now;
            }
            float p = ease((now - camStart) / 6e8f);
            lx = v.x + (to.x() - v.x) * p; ly = v.y + (to.y() - v.y) * p; lz = v.z + (to.z() - v.z) * p;
            lyaw = lerpAngle(vyaw, to.yaw(), p); lpitch = vpitch + (to.pitch() - vpitch) * p;
            third = to.third() && p > .2f;
            return new PauseCam.Pose(lx, ly, lz, lyaw, lpitch, third);
        }
        if (camOn) { camOn = false; camBack = true; camEnd = now; }
        if (!camBack) return null;
        float q = ease((now - camEnd) / 4e8f);
        if (q >= 1f) { camBack = false; return null; }
        return new PauseCam.Pose(lx + (v.x - lx) * q, ly + (v.y - ly) * q, lz + (v.z - lz) * q,
                lerpAngle(lyaw, vyaw, q), lpitch + (vpitch - lpitch) * q, third && q < .7f);
    }

    private static PauseCam.Pose scenePose(MinecraftClient mc, float tickDelta, Vec3d v, float vyaw) {
        var p = mc.player;
        Vec3d eye = p.getCameraPosVec(tickDelta);
        switch (id) {
            case "hit-colour", "hit-particles", "hitboxes", "kill-effects", "projectile-trails", "item-physics" -> {
                double up = id.equals("kill-effects") ? 1.3 : id.equals("item-physics") ? .3 : .95;
                Vec3d aim = spot.add(0, up, 0);
                // a dropped item falls to wherever the ground is: keep looking at it
                if (id.equals("item-physics") && prop != null) aim = prop.getLerpedPos(tickDelta).add(0, .2, 0);
                double far = id.equals("kill-effects") ? 4.2 : id.equals("projectile-trails") ? 5 : id.equals("item-physics") ? 2.2 : 3;
                Vec3d dir = new Vec3d(eye.x - spot.x, 0, eye.z - spot.z).normalize();
                return look(mc, spot.add(dir.multiply(far)).add(0, up + (id.equals("item-physics") ? 1.3 : .45), 0), aim, false);
            }
            case "block-outline", "block-overlay" -> {
                if (block == null) return null;
                Vec3d aim = Vec3d.ofCenter(block);
                Vec3d dir = new Vec3d(eye.x - aim.x, 0, eye.z - aim.z).normalize().rotateY(.6f);
                return look(mc, aim.add(dir.multiply(2.1)).add(0, 1.15, 0), aim, false);
            }
            case "own-nametag" -> {
                Vec3d body = p.getLerpedPos(tickDelta).add(0, 2.0, 0);
                double rad = Math.toRadians(p.bodyYaw + 12);
                Vec3d cam = body.add(-Math.sin(rad) * 3.4, .6, Math.cos(rad) * 3.4);
                return look(mc, clear(mc, body, cam), body, true);
            }
            case "time-changer" -> { return new PauseCam.Pose(v.x, v.y, v.z, vyaw, -16f, false); }
            default -> { return null; }
        }
    }

    private static Vec3d clear(MinecraftClient mc, Vec3d from, Vec3d to) {
        var hit = mc.world.raycast(new RaycastContext(from, to, RaycastContext.ShapeType.VISUAL, RaycastContext.FluidHandling.NONE, mc.player));
        if (hit == null || hit.getType() == HitResult.Type.MISS) return to;
        return from.add(to.subtract(from).normalize().multiply(Math.max(1, hit.getPos().distanceTo(from) - .25)));
    }

    private static PauseCam.Pose look(MinecraftClient mc, Vec3d cam, Vec3d at, boolean third) {
        double dx = at.x - cam.x, dy = at.y - cam.y, dz = at.z - cam.z;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) Math.toDegrees(Math.atan2(-dy, Math.sqrt(dx * dx + dz * dz)));
        return new PauseCam.Pose(cam.x, cam.y, cam.z, yaw, pitch, third);
    }
}
