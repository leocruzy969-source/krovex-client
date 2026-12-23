package com.krovex.client.features;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.lang.ref.WeakReference;

/**
 * Spotlight pause camera: while the Spotlight pause screen is open the camera swings from your eyes around to the front
 * of your player (a short eased move) and looks back at you, with you on the left of the screen. When the screen closes
 * it swings back. Applied at the end of Camera.update (KrovexPauseCamMixin); the hand is hidden while it shows
 * (KrovexPauseHandMixin) and the HUD is hidden (F1 state restored after).
 */
public final class PauseCam {
    private PauseCam() {}

    public record Pose(double x, double y, double z, float yaw, float pitch, boolean third) {}

    private static final float IN_S = .42f, OUT_S = .30f;

    private static volatile long aliveNanos;
    private static boolean engaged, releasing, hudWasHidden, hudTouched, thirdNow;
    private static long startNanos, releaseNanos;
    private static double sx, sy, sz, lx, ly, lz;
    private static float syaw, spitch, lyaw, lpitch;
    private static float chosenOff = Float.NaN;   // the side picked when the camera went out (kept, so it never jumps)
    private static WeakReference<Object> lastWorld = new WeakReference<>(null);   // weak: a left world must not stay in memory

    /** The pause look changed away from Spotlight: swing back now instead of when the game resumes. */
    public static void letGo() {
        aliveNanos = 0;
        if (engaged) { engaged = false; releasing = true; releaseNanos = System.nanoTime(); }
    }

    /** Called every frame by the Spotlight pause screen. */
    public static void keepAlive() { aliveNanos = System.nanoTime(); }

    /** True while the camera shows your player from outside (the first-person hand must not draw). */
    public static boolean showingPlayer() { return thirdNow; }

    private static float ease(float x) { x = Math.clamp(x, 0f, 1f); float k = 1 - x; return 1 - k * k * k; }

    private static float lerpAngle(float a, float b, float t) {
        float d = ((b - a) % 360f + 540f) % 360f - 180f;
        return a + d * t;
    }

    /** The camera pose to use this frame, or null to leave vanilla's. v* = what vanilla just computed. */
    public static Pose pose(Entity focused, float tickDelta, Vec3d v, float vyaw, float vpitch) {
        MinecraftClient mc = MinecraftClient.getInstance();
        long now = System.nanoTime();
        if (mc.world == null || mc.player == null || focused != mc.player) { reset(mc); return null; }
        if (mc.world != lastWorld.get()) {            // a new world: nothing carries over from the last one's Spotlight pause
            lastWorld = new WeakReference<>(mc.world);   // (Save and Quit left it engaged, with the HUD hidden)
            aliveNanos = 0;
            reset(mc);
        }
        boolean want = now - aliveNanos < 250_000_000L
                || (engaged && mc.currentScreen != null && !(mc.currentScreen instanceof ChatScreen));

        if (!engaged && !releasing && !want) { thirdNow = false; return null; }

        if (want && !engaged) {
            if (releasing) { sx = lx; sy = ly; sz = lz; syaw = lyaw; spitch = lpitch; }   // turned around mid-way
            else { sx = v.x; sy = v.y; sz = v.z; syaw = vyaw; spitch = vpitch; }
            engaged = true; releasing = false; startNanos = now; chosenOff = Float.NaN;
            if (!hudTouched) { hudWasHidden = mc.options.hudHidden; hudTouched = true; }
            mc.options.hudHidden = true;
        } else if (!want && engaged) {
            engaged = false; releasing = true; releaseNanos = now;
        }

        if (engaged) {
            Pose target = target(mc, (LivingEntity) focused, tickDelta);
            if (target == null) { reset(mc); return null; }
            float p = ease((now - startNanos) / 1e9f / IN_S);
            lx = sx + (target.x - sx) * p; ly = sy + (target.y - sy) * p; lz = sz + (target.z - sz) * p;
            lyaw = lerpAngle(syaw, target.yaw, p); lpitch = spitch + (target.pitch - spitch) * p;
            thirdNow = p > .05f;
            return new Pose(lx, ly, lz, lyaw, lpitch, thirdNow);
        }
        // releasing: from the last spotlight pose back to vanilla's live pose
        float q = ease((now - releaseNanos) / 1e9f / OUT_S);
        if (q >= 1f) { reset(mc); return null; }
        thirdNow = q < .92f;
        return new Pose(lx + (v.x - lx) * q, ly + (v.y - ly) * q, lz + (v.z - lz) * q,
                lerpAngle(lyaw, vyaw, q), lpitch + (vpitch - lpitch) * q, thirdNow);
    }

    private static void reset(MinecraftClient mc) {
        engaged = releasing = thirdNow = false;
        if (hudTouched) { mc.options.hudHidden = hudWasHidden; hudTouched = false; }
    }

    /** In front of your player, a little to your side, looking back at you with you on the left of the screen. */
    private static Pose target(MinecraftClient mc, LivingEntity e, float tickDelta) {
        Vec3d feet = e.getLerpedPos(tickDelta);
        float h = e.getHeight();
        double cx = feet.x, cy = feet.y + h * .52, cz = feet.z;
        double vfov = Math.toRadians(Math.clamp(mc.options.getFov().getValue(), 30, 110));
        double tanV = Math.tan(vfov / 2);
        double aspect = StretchedRes.aspect((double) Math.max(1, mc.getWindow().getFramebufferWidth()) / Math.max(1, mc.getWindow().getFramebufferHeight()));
        double dist = Math.clamp(h / (.60 * 2 * tanV), 1.5, 5.0);

        // in front of you, a little to your right side; if something is in the way, the first clear side around you
        Vec3d centre = new Vec3d(cx, cy, cz);
        Vec3d cam = null, best = null;
        double bestLen = -1;
        float[] sides = Float.isNaN(chosenOff) ? new float[] {-18f, 18f, -45f, 45f, -75f, 75f, -110f, 110f, 180f} : new float[] {chosenOff};
        float bestOff = sides[0];
        for (float off : sides) {
            double rad = Math.toRadians(e.bodyYaw + off);
            Vec3d want = new Vec3d(cx - Math.sin(rad) * dist, cy + .42, cz + Math.cos(rad) * dist);
            var hit = mc.world.raycast(new RaycastContext(centre, want, RaycastContext.ShapeType.VISUAL, RaycastContext.FluidHandling.NONE, e));
            double len = hit == null || hit.getType() == HitResult.Type.MISS ? dist : hit.getPos().distanceTo(centre) - .25;
            Vec3d at = centre.add(want.subtract(centre).normalize().multiply(Math.max(.6, len)));
            if (len >= dist * .85) { cam = at; bestOff = off; break; }
            if (len > bestLen) { bestLen = len; best = at; bestOff = off; }
        }
        if (cam == null) cam = best;
        chosenOff = bestOff;

        // look at a point a bit above your middle: you sit lower on the screen, with room for the name card above
        double dx = cx - cam.x, dy = cy + .30 - cam.y, dz = cz - cam.z, horiz = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) Math.toDegrees(Math.atan2(-dy, horiz));
        yaw += (float) Math.toDegrees(Math.atan(.42 * tanV * aspect));    // turn right: you end up on the left
        return new Pose(cam.x, cam.y, cam.z, yaw, pitch, true);
    }
}
