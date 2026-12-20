package com.krovex.client.features;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.menu.ModuleSpecs;
import com.krovex.client.modules.ModuleState;
import com.krovex.client.visuals.GameView;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.DrawStyle;
import net.minecraft.entity.Entity;
import net.minecraft.entity.TntEntity;
import net.minecraft.entity.vehicle.TntMinecartEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.debug.gizmo.GizmoDrawing;
import net.minecraft.world.debug.gizmo.TextGizmo;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * TNT Timer: seconds left over lit TNT. The label is part of the world (walls hide it) and is left out completely while the
 * TNT itself can't be seen, so it never tells you about TNT behind something.
 */
public final class TntTimer {
    private TntTimer() {}

    public static final String ID = "tnt-timer";

    /** The line under the module's preview. */
    public static final String NOTE = "Only over TNT you can see, never through walls. TNT in one spot shows one timer, the one that goes off first.";

    private static final int MAX = 48;                       // labels at once
    private record Lit(Entity entity, int fuse, double distance) {}
    private static List<Lit> shown = List.of();

    /** The module's settings, in order. */
    public static void controls(List<ModuleSpecs.Control> l) {
        l.add(new ModuleSpecs.Slider("Size", "size", .5, 2.5, 1, .05, ModuleSpecs::pct));
        l.add(new ModuleSpecs.Flag("Dark background", "background", true));
        l.add(new ModuleSpecs.Flag("TNT minecarts too", "minecarts", true));
        l.add(new ModuleSpecs.Slider("Show up to", "range", 8, 96, 48, 4, v -> Math.round(v) + " blocks"));
    }

    /** Once at start (after the keys of the modules). */
    public static void register() {
    }

    /** Ticks until it blows up, or -1 for anything that isn't lit TNT. */
    private static int fuse(Entity e) {
        if (e instanceof TntEntity tnt) return tnt.getFuse();
        return e instanceof TntMinecartEntity cart && cart.isPrimed() ? cart.getFuseTicks() : -1;
    }

    /** Every client tick, also in menus: picks the lit TNT that gets a label. */
    public static void tick(MinecraftClient client) {
        if (client.world == null || client.player == null || !Features.on(ID)) { shown = List.of(); return; }
        boolean carts = Features.flag(ID, "minecarts", true);
        double range = Features.value(ID, "range", 48);
        Vec3d eye = client.gameRenderer.getCamera().getCameraPos();
        List<Lit> near = null;
        for (Entity e : client.world.getEntities()) {
            if (!(e instanceof TntEntity) && !(carts && e instanceof TntMinecartEntity)) continue;
            int fuse = fuse(e);
            double d = e.getEntityPos().distanceTo(eye);
            if (fuse < 0 || d > range) continue;
            if (near == null) near = new ArrayList<>();
            near.add(new Lit(e, fuse, d));
        }
        if (near == null) { shown = List.of(); return; }
        near.sort(Comparator.comparingInt(Lit::fuse));
        List<Lit> out = new ArrayList<>();
        int rays = 0;
        next:
        for (Lit t : near) {
            if (out.size() >= MAX || rays >= MAX * 2) break;
            for (Lit other : out) if (other.entity().squaredDistanceTo(t.entity()) < .3) continue next;    // a pile: the first one to go
            rays++;
            if (seen(client, eye, t.entity())) out.add(t);
        }
        shown = out;
    }

    private static boolean seen(MinecraftClient client, Vec3d eye, Entity e) {
        double h = e.getHeight();
        return clear(client, eye, e.getEntityPos().add(0, h * .5, 0)) || clear(client, eye, e.getEntityPos().add(0, h * .98, 0));
    }

    private static boolean clear(MinecraftClient client, Vec3d eye, Vec3d to) {
        return client.world.raycast(new RaycastContext(eye, to, RaycastContext.ShapeType.VISUAL, RaycastContext.FluidHandling.NONE,
                client.player)).getType() == HitResult.Type.MISS;
    }

    /** Green with a full fuse, over yellow, to red. */
    private static int colour(float ticks) {
        return java.awt.Color.HSBtoRGB(Math.clamp(ticks / 80f, 0f, 1f) / 3f, .85f, 1f) & 0xFFFFFF;
    }

    private static String label(float ticks) { return String.format(Locale.ROOT, "%.1f", Math.max(0, ticks) / 20f); }

    /** From the game's debug drawing step, every frame (KrovexWorldMarksMixin). */
    public static void draw(float tickProgress) {
        if (shown.isEmpty() || !Features.on(ID)) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.options.hudHidden) return;                                // F1 hides name tags too
        float size = (float) Math.clamp(Features.value(ID, "size", 1), .5, 2.5);
        boolean background = Features.flag(ID, "background", true);
        var turn = mc.gameRenderer.getCamera().getRotation();
        Vec3d right = new Vec3d(turn.transform(new Vector3f(1, 0, 0)));
        Vec3d up = new Vec3d(turn.transform(new Vector3f(0, 1, 0)));
        Vec3d toEye = new Vec3d(turn.transform(new Vector3f(0, 0, 1)));
        for (Lit t : shown) {
            Entity e = t.entity();
            if (e.isRemoved()) continue;
            float ticks = fuse(e) - tickProgress;
            if (ticks <= -1) continue;
            String text = label(ticks);
            float scale = .55f * size * (float) Math.max(1, t.distance() / 14);    // readable from far away too
            double px = scale / 16;                                                // one font pixel in blocks
            Vec3d at = e.getLerpedPos(tickProgress).add(0, e.getHeight() + .22, 0).add(up.multiply(9 * px));   // top of the text
            if (background) {
                double half = (mc.textRenderer.getWidth(text) / 2.0 + 2) * px;
                Vec3d o = at.add(toEye.multiply(-.02)), l = o.add(right.multiply(-half)), r = o.add(right.multiply(half));
                Vec3d top = up.multiply(2 * px), bottom = up.multiply(-9 * px);
                GizmoDrawing.quad(l.add(top), l.add(bottom), r.add(bottom), r.add(top), DrawStyle.filled(0x90000000));
            } else {
                GizmoDrawing.text(text, at.add(right.multiply(px)).add(up.multiply(-px)).add(toEye.multiply(-.01)),
                        TextGizmo.Style.left(0xB0000000).scaled(scale));
            }
            // alpha 254: see-through things are drawn fills first, then text, so the background never covers the number
            GizmoDrawing.text(text, at, TextGizmo.Style.left(0xFE000000 | colour(ticks)).scaled(scale));
        }
    }

    /** The preview box in the module's settings (only in a world; Kx units; clipped). */
    public static void preview(ModuleState s, float x, float y, float w, float h) {
        GameView.fill(x, y, w, h, 1.6f);
        float size = (float) Math.clamp(s.value("size", 1), .5, 2.5);
        float ticks = 80 - Kx.time() * 20 % 80;
        float block = h * .42f, cx = x + w / 2, top = y + h * .5f;
        float swell = ticks < 10 ? 1 + (float) Math.pow(1 - ticks / 10, 4) * .3f : 1;       // the game's own last swelling
        var m = PreviewKit.at(cx, top + block / 2, Kx.px(block) / 16f * swell);
        Kx.c.drawItem(new ItemStack(Items.TNT), -8, -8);
        m.popMatrix();
        if (!s.enabled()) { PreviewKit.note("Module is off", x, y); return; }
        String text = label(ticks);
        boolean background = s.flag("background", true);
        var font = MinecraftClient.getInstance().textRenderer;
        int tw = font.getWidth(text);
        m = PreviewKit.at(cx, top - 6, Kx.px(h * .0165f) * size);
        if (background) Kx.c.fill(-tw / 2 - 2, -11, tw - tw / 2 + 1, 0, 0x90000000);
        Kx.c.drawText(font, text, -tw / 2, -9, 0xFF000000 | colour(ticks), !background);
        m.popMatrix();
    }
}
