package com.krovex.client.gui.kx.menu;

import com.krovex.client.features.CombatVisuals;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.modules.ModuleState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import org.joml.Matrix3x2f;
import org.joml.Quaternionf;
import org.joml.Vector2f;
import org.joml.Vector3f;

/**
 * Live previews on the module settings page for the PvP visual modules: a small mock of your screen with the shield
 * (holding, then blocking), the totem pop, the fire overlay and a hitbox, all drawn at the slider's size.
 * Shield and totem are shown first person (as you see them in game). In a world, the hitbox preview uses your real
 * player model seen from the front, like F5; on the title screen it falls back to a flat drawing.
 */
final class VisualPreviews {
    private VisualPreviews() {}

    private static final ItemStack SHIELD = new ItemStack(Items.SHIELD), TOTEM = new ItemStack(Items.TOTEM_OF_UNDYING);

    /** Draws the preview for {@code id} centred on (cx, cy) inside maxW x maxH; false = not one of these modules. */
    static boolean draw(String id, ModuleState s, float cx, float cy, float maxW, float maxH) {
        if (!id.equals(CombatVisuals.SHIELD) && !id.equals(CombatVisuals.TOTEM) && !id.equals(CombatVisuals.LOW_FIRE)
                && !id.equals(CombatVisuals.HITBOXES)) return false;
        float sh = Math.min(maxH, maxW * 9 / 16), sw = sh * 16 / 9;
        float sx = cx - sw / 2, sy = cy - sh / 2;
        if ((id.equals(CombatVisuals.SHIELD) || id.equals(CombatVisuals.TOTEM)) && MinecraftClient.getInstance().world != null) {
            // in a world the preview is the real game: your own hand, live, with the sliders on top (like the size panel in-game)
            Kx.rect(sx, sy, sw, sh, 14, 0x33000000);
            Kx.outline(sx, sy, sw, sh, 14, 1, 0x40FFFFFF);
            boolean shield = id.equals(CombatVisuals.SHIELD);
            String head = shield ? "See the shield in your own hand" : "See the totem in your own hand";
            String sub = shield ? "Holding and shielding, live while you drag the slider." : "Resize it live, and Test pop plays the pop at your size.";
            Kx.text(head, cx - Kx.textW(head, 18, 800) / 2, cy - 34, 18, 800, 0xFFFFFFFF);
            Kx.text(sub, cx - Kx.textW(sub, 12, 600) / 2, cy - 10, 12, 600, 0xB3FFFFFF);
            float bw = 240;
            if (com.krovex.client.gui.kx.screens.KxHost.btn("vp-live-" + id, "Preview in game", cx - bw / 2, cy + 12, bw, 46, true, true))
                ModuleSpecs.openSizePreview(id, false);
            return true;
        }
        double t = System.nanoTime() / 1e9;
        // the "screen": your game view in a world, else a drawn sky over grass
        if (!com.krovex.client.visuals.GameView.fill(sx, sy, sw, sh, 1f)) {
            Kx.rectRaw(sx, sy, sw, sh, 14, Kx.grad(180, 0xFF2A3F66, 0xFF4F6E9C));
            Kx.rectRaw(sx, sy + sh * .62f, sw, sh * .38f, 0, Kx.grad(180, 0xFF3E7A35, 0xFF2C5A26));
        }
        int x1 = (int) Kx.px(sx), y1 = (int) Kx.px(sy), x2 = (int) Math.ceil(Kx.px(sx + sw)), y2 = (int) Math.ceil(Kx.px(sy + sh));
        Kx.c.enableScissor(x1, y1, x2, y2);
        try {
            switch (id) {
                case CombatVisuals.SHIELD -> shield(s, t, sx, sy, sw, sh);
                case CombatVisuals.TOTEM -> totem(s, t, sx, sy, sw, sh);
                case CombatVisuals.LOW_FIRE -> fire(s, sx, sy, sw, sh);
                default -> hitbox(s, sx, sy, sw, sh);
            }
        } finally {
            Kx.c.disableScissor();
        }
        Kx.outline(sx, sy, sw, sh, 14, 1, 0x40FFFFFF);
        LivePreview.button(id, sx, sy, sw, sh);
        return true;
    }

    private static float smooth(double v) {
        float x = (float) Math.clamp(v, 0, 1);
        return x * x * (3 - 2 * x);
    }

    private static void item(ItemStack stack, float cx, float cy, float size, float degrees) {
        var m = Kx.c.getMatrices();
        m.pushMatrix();
        m.translate(Kx.px(cx), Kx.px(cy));
        if (degrees != 0) m.rotate((float) Math.toRadians(degrees));
        float k = Kx.px(size) / 16f;
        m.scale(k, k);
        Kx.c.drawItem(stack, -8, -8);
        m.popMatrix();
    }

    private static void ghost(float cx, float cy, float size) {
        Kx.outline(cx - size / 2, cy - size / 2, size, size, 8, 1.5f, 0x59FFFFFF);
    }

    private static void label(String text, float sx, float sy) { Kx.chip(text, sx + 12, sy + 12); }

    private static void shield(ModuleState s, double t, float sx, float sy, float sw, float sh) {
        float size = (float) Math.clamp(s.value("size", .7), .2, 1.5);
        double phase = t % 3.6;
        float block = smooth((phase - 1.8) / .3) * (1 - smooth((phase - 3.3) / .3));
        float vanilla = sh * .62f;
        float hx = sx + sw * .80f, hy = sy + sh * .84f, bx = sx + sw * .63f, by = sy + sh * .66f;
        float x = hx + (bx - hx) * block, y = hy + (by - hy) * block;
        ghost(x, y, vanilla);
        item(SHIELD, x, y, vanilla * size, -8 + 8 * block);
        label(block > .5f ? "Shielding" : "Holding", sx, sy);
    }

    private static void totem(ModuleState s, double t, float sx, float sy, float sw, float sh) {
        float size = (float) Math.clamp(s.value("size", .5), .1, 1.5);
        float vanilla = sh * .62f;
        float cx = sx + sw / 2, cy = sy + sh * .46f;
        item(TOTEM, sx + sw * .24f, sy + sh * .86f, sh * .22f, 0);             // the totem in your off hand
        ghost(cx, cy, vanilla);
        double phase = t % 2.6;
        if (phase < 1.6) {
            double p = phase / 1.6;
            float grow = smooth(p / .25) * (1 - smooth((p - .8) / .2));
            float rise = (float) (1 - smooth(p / .3)) * sh * .35f;
            float spin = (float) (Math.sin(p * Math.PI * 2) * 12);
            if (grow > .01f) item(TOTEM, cx, cy + rise, vanilla * size * (.55f + .45f * grow), spin);
        }
        label("Totem pops", sx, sy);
    }

    private static void fire(ModuleState s, float sx, float sy, float sw, float sh) {
        float height = (float) Math.clamp(s.value("height", .4), 0, 1);
        float alpha = (float) Math.clamp(s.value("opacity", .9), .1, 1);
        int a = Math.round(alpha * 255);
        float top = sy + sh * (.30f + .42f * (1 - height));
        float vanillaTop = sy + sh * .30f;
        for (int side = 0; side < 2; side++) {
            float fw = sw * .42f, fx = side == 0 ? sx - sw * .02f : sx + sw * .60f;
            Kx.outline(fx, vanillaTop, fw, sy + sh - vanillaTop + 20, 18, 1.5f, 0x40FFFFFF);
            Kx.rectRaw(fx, top, fw, sy + sh - top + 20, 18,
                    Kx.grad(180, 0x00FFD36A, (a * 2 / 3) << 24 | 0xFFB347, a << 24 | 0xFF6A1A, a << 24 | 0xE23A12));
        }
        label(height >= .995f ? "Vanilla fire" : "Low fire", sx, sy);
    }

    private static void hitbox(ModuleState s, float sx, float sy, float sw, float sh) {
        int colour = CombatVisuals.hitboxColourAt((int) Math.round(s.value("colour", 0)));
        PlayerEntityRenderState ps = playerState();
        if (ps != null) {
            modelHitbox(ps, s.flag("look", false), colour, sx + sw * .2f, sy + sh * .06f, sw * .6f, sh * .9f);
            LivePreview.note(CombatVisuals.HITBOX_COLOURS[Math.clamp((int) Math.round(s.value("colour", 0)), 0, CombatVisuals.HITBOX_COLOURS.length - 1)] + " hitbox", sx, sy);
            return;
        }
        float bw = sh * .22f, bh = sh * .56f, bx = sx + sw / 2 - bw / 2 + sw * .14f, by = sy + sh * .26f;
        // a simple player shape inside the box
        Kx.rectRaw(bx + bw * .3f, by + bh * .02f, bw * .4f, bw * .4f, 3, 0xFFC69C7A);
        Kx.rectRaw(bx + bw * .22f, by + bh * .02f + bw * .42f, bw * .56f, bh * .38f, 3, 0xFF2F8FBF);
        Kx.rectRaw(bx + bw * .24f, by + bh * .02f + bw * .42f + bh * .38f, bw * .52f, bh * .5f - bw * .42f, 3, 0xFF3B3F8F);
        Kx.outline(bx, by, bw, bh, 0, 2, colour);
        if (s.flag("look", false)) {
            Kx.rectRaw(bx, by + bh * .1f, bw, 2, 0, 0xFFFF0000);
            Kx.rectRaw(bx + bw / 2, by + bh * .1f, sw * .12f, 2, 0, 0xFF0000FF);
        }
        label(CombatVisuals.HITBOX_COLOURS[Math.clamp((int) Math.round(s.value("colour", 0)), 0, CombatVisuals.HITBOX_COLOURS.length - 1)] + " hitbox", sx, sy);
    }

    // ------------------------------------------------------------------ your real player model

    /** A fresh render state of your own player, standing and facing the viewer; null outside a world. */
    static PlayerEntityRenderState playerState() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.world == null) return null;
        try {
            if (!(mc.getEntityRenderDispatcher().getRenderer(mc.player).getAndUpdateRenderState(mc.player, 1f) instanceof PlayerEntityRenderState ps))
                return null;
            ps.light = 15728880;
            ps.shadowPieces.clear();
            ps.outlineColor = 0;
            ps.displayName = null;
            ps.playerName = null;
            ps.bodyYaw = 180f;
            ps.relativeHeadYaw = 0f;
            ps.pitch = 0f;
            ps.isInSneakingPose = false;
            ps.handSwingProgress = 0f;
            ps.width /= ps.baseScale;
            ps.height /= ps.baseScale;
            ps.baseScale = 1f;
            return ps;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The camera turn for the model: yaw (left/right) and pitch (looking down a little), in degrees. */
    static Quaternionf view(float yaw, float pitch) {
        return new Quaternionf().rotateZ((float) Math.PI).rotateX((float) Math.toRadians(pitch)).rotateY((float) Math.toRadians(yaw));
    }

    /** GUI coordinates of a design-unit point (through Kx's current matrix, so menu animations are followed). */
    private static Vector2f gui(float x, float y) {
        return Kx.c.getMatrices().transformPosition(Kx.px(x), Kx.px(y), new Vector2f());
    }

    /** Pixels per block for a model {@code blocksTall} high in the box; draws it; returns {centreX, centreY, scale} in GUI px. */
    static float[] model(PlayerEntityRenderState ps, float x, float y, float w, float h, float blocksTall, Quaternionf q) {
        Vector2f a = gui(x, y), b = gui(x + w, y + h);
        float scale = (b.y - a.y) / blocksTall;
        Kx.c.addEntity(ps, scale, new Vector3f(0, ps.height / 2f, 0), q, null,
                (int) Math.floor(a.x), (int) Math.floor(a.y), (int) Math.ceil(b.x), (int) Math.ceil(b.y));
        return place(x, y, w, h, blocksTall);
    }

    /** What {@link #model} returns for the same box, without drawing: {centreX, centreY, scale} in GUI px. */
    static float[] place(float x, float y, float w, float h, float blocksTall) {
        Vector2f a = gui(x, y), b = gui(x + w, y + h);
        float scale = (b.y - a.y) / blocksTall;
        return new float[] {(float) Math.floor(a.x) + ((int) Math.ceil(b.x) - (int) Math.floor(a.x)) / 2f,
                (float) Math.floor(a.y) + ((int) Math.ceil(b.y) - (int) Math.floor(a.y)) / 2f, scale};
    }

    /** Your model with its hitbox drawn around it the way the game projects it (same camera turn as the model). */
    private static void modelHitbox(PlayerEntityRenderState ps, boolean look, int colour, float x, float y, float w, float h) {
        Quaternionf q = view(-32, -14);
        float[] c = model(ps, x, y, w, h, 2.4f, q);
        Matrix3x2f back = new Matrix3x2f(Kx.c.getMatrices()).invert();
        float hw = ps.width / 2f, top = ps.height;
        float[][] p = new float[8][];
        for (int i = 0; i < 8; i++) p[i] = project(ps, q, c, back, (i & 1) == 0 ? -hw : hw, (i & 2) == 0 ? 0 : top, (i & 4) == 0 ? -hw : hw);
        int[][] edges = {{0, 1}, {2, 3}, {4, 5}, {6, 7}, {0, 2}, {1, 3}, {4, 6}, {5, 7}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};
        for (int[] e : edges) line(p[e[0]], p[e[1]], 1.6f, colour);
        if (!look) return;
        float eye = 1.62f * ps.height / 1.8f;
        float[][] r = new float[4][];
        for (int i = 0; i < 4; i++) r[i] = project(ps, q, c, back, (i & 1) == 0 ? -hw : hw, eye, (i & 2) == 0 ? -hw : hw);
        line(r[0], r[1], 1.6f, 0xFFFF0000); line(r[2], r[3], 1.6f, 0xFFFF0000);
        line(r[0], r[2], 1.6f, 0xFFFF0000); line(r[1], r[3], 1.6f, 0xFFFF0000);
        line(project(ps, q, c, back, 0, eye, 0), project(ps, q, c, back, 0, eye, -2f), 1.6f, 0xFF0000FF);
    }

    /** Entity-space point -> design units on the menu (the GUI entity renderer: centre + scale * (translation + q * p)). */
    static float[] project(PlayerEntityRenderState ps, Quaternionf q, float[] c, Matrix3x2f back, float x, float y, float z) {
        Vector3f v = q.transform(new Vector3f(x, y, z)).add(0, ps.height / 2f, 0).mul(c[2]);
        Vector2f d = back.transformPosition(c[0] + v.x, c[1] + v.y, new Vector2f());
        return new float[] {d.x / Kx.u, d.y / Kx.u};
    }

    private static void line(float[] a, float[] b, float width, int colour) {
        float dx = b[0] - a[0], dy = b[1] - a[1], len = (float) Math.hypot(dx, dy);
        if (len < .01f) return;
        var m = Kx.c.getMatrices();
        m.pushMatrix();
        m.translate(Kx.px(a[0]), Kx.px(a[1]));
        m.rotate((float) Math.atan2(dy, dx));
        Kx.rectRaw(0, -width / 2, len, width, 0, colour);
        m.popMatrix();
    }
}
