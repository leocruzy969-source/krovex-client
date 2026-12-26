package com.krovex.client.gui.kx.menu;

import com.krovex.client.features.skin3d.Skin3D;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxAccount;
import com.krovex.client.modules.ModuleState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.player.PlayerModelPart;
import org.joml.Quaternionf;
import org.joml.Vector2f;
import org.joml.Vector3f;

import java.util.List;

/**
 * The menu side of 3D Skin: its settings, its note and the preview. The preview is your own player (skin only) drawn by the
 * game's player renderer, so it goes through the same code as in the world. It needs no world: on the title screen the
 * account's skin is used.
 */
public final class SkinPreview {
    private SkinPreview() {}

    /** The line under the preview. */
    static final String NOTE = "Only what you see changes. Parts you switched off in Skin Customization stay off, parts under "
            + "armour stay flat, and so do skins with extra large pictures. The preview shows it even while the module is off.";

    /** The module's settings, in order. */
    static void controls(List<ModuleSpecs.Control> l) {
        l.add(new ModuleSpecs.Flag("Head", Skin3D.HEAD, true));
        l.add(new ModuleSpecs.Flag("Body", Skin3D.BODY, true));
        l.add(new ModuleSpecs.Flag("Arms", Skin3D.ARMS, true));
        l.add(new ModuleSpecs.Flag("Legs", Skin3D.LEGS, true));
        l.add(new ModuleSpecs.Slider("Head thickness", Skin3D.HEAD_SIZE, Skin3D.HEAD_SIZE_MIN, Skin3D.HEAD_SIZE_MAX, Skin3D.HEAD_SIZE_DEFAULT, .05, ModuleSpecs::pct));
        l.add(new ModuleSpecs.Slider("Body thickness", Skin3D.SIZE, Skin3D.SIZE_MIN, Skin3D.SIZE_MAX, Skin3D.SIZE_DEFAULT, .05, ModuleSpecs::pct));
        l.add(new ModuleSpecs.Flag("My hand in first person", Skin3D.HAND, true));
        l.add(new ModuleSpecs.Flag("Player heads", Skin3D.HEADS, true));
        l.add(new ModuleSpecs.Flag("Only me", Skin3D.ONLY_ME, false));
        l.add(new ModuleSpecs.Slider("Flat again after", Skin3D.DISTANCE, Skin3D.DISTANCE_MIN, Skin3D.DISTANCE_MAX, Skin3D.DISTANCE_DEFAULT, 1,
                v -> Math.round(v) + " blocks"));
    }

    // ------------------------------------------------------------------ the preview

    private static final String DRAG = "skin3d-preview";
    private static final float SPIN = 360f / 14f;
    /** Seconds of one round: the whole figure, then the head close up. */
    private static final double ROUND = 16, CLOSE_FROM = 9;

    private static final long FIRST = System.nanoTime();
    private static float yaw = 28f, lastMx, close;
    private static boolean wasDragging;
    private static long last, heldUntil;
    private static boolean heldClose;
    private static double headNow = Double.NaN, restNow = Double.NaN;

    /** Draws itself on the title screen too. */
    static boolean anywhere(String id) { return Skin3D.ID.equals(id); }

    static void draw(ModuleState s, float x, float y, float w, float h) {
        MinecraftClient mc = MinecraftClient.getInstance();
        long now = System.nanoTime();
        boolean fresh = now - last > 1_000_000_000L;                        // the page was just opened
        float dt = fresh ? 0 : Math.min(.1f, (now - last) / 1e9f);
        last = now;

        // drag to turn, else a slow turn (the bottom belongs to the "See it in game" button)
        Kx.hover(DRAG, x, y, w, h - 34);
        Kx.clicked(DRAG, x, y, w, h - 34);
        boolean drag = Kx.dragging(DRAG);
        if (!drag) yaw += SPIN * dt;
        else if (wasDragging) yaw += (Kx.mx - lastMx) * .6f;
        wasDragging = drag;
        lastMx = Kx.mx;
        yaw = (yaw % 360f + 360f) % 360f;

        // the whole figure and the head in turn; a setting that was just changed shows its part at once
        double head = s.value(Skin3D.HEAD_SIZE, Skin3D.HEAD_SIZE_DEFAULT) + (s.flag(Skin3D.HEAD, true) ? 10 : 0);
        double rest = s.value(Skin3D.SIZE, Skin3D.SIZE_DEFAULT) + (s.flag(Skin3D.BODY, true) ? 10 : 0)
                + (s.flag(Skin3D.ARMS, true) ? 20 : 0) + (s.flag(Skin3D.LEGS, true) ? 40 : 0);
        if (!fresh && (head != headNow || rest != restNow)) {
            heldClose = head != headNow;
            heldUntil = now + 5_000_000_000L;
        }
        headNow = head;
        restNow = rest;
        boolean near = now < heldUntil ? heldClose : (now - FIRST) / 1e9 % ROUND > CLOSE_FROM;
        close = fresh ? (near ? 1 : 0) : close + ((near ? 1 : 0) - close) * (1 - (float) Math.exp(-dt / .35f));

        if (!Skin3D.taken()) ModuleState.previewForced = Skin3D.ID;         // shown in 3D also while the module is off (see tick)
        PlayerEntityRenderState ps = state(mc);
        if (ps == null) return;                                             // the player models are not loaded yet
        float tall = 2.35f + (1.12f - 2.35f) * close, middle = .95f + (1.52f - .95f) * close;
        var m = Kx.c.getMatrices();
        Vector2f a = m.transformPosition(Kx.px(x), Kx.px(y), new Vector2f());
        Vector2f b = m.transformPosition(Kx.px(x + w), Kx.px(y + h), new Vector2f());
        int x1 = (int) Math.floor(a.x), y1 = (int) Math.floor(a.y), x2 = (int) Math.ceil(b.x), y2 = (int) Math.ceil(b.y);
        if (x2 - x1 < 4 || y2 - y1 < 4) return;
        Quaternionf q = VisualPreviews.view(yaw, -10);
        // the point of the figure that belongs in the middle of the box, turned like the figure itself
        Vector3f at = q.transform(new Vector3f(0, middle, 0)).negate();
        Kx.c.addEntity(ps, (b.y - a.y) / tall, at, q, null, x1, y1, x2, y2);
        if (!(ps.hatVisible || ps.jacketVisible || ps.leftSleeveVisible || ps.rightSleeveVisible || ps.leftPantsLegVisible || ps.rightPantsLegVisible))
            Kx.chip("Off in Skin Customization", x + 10, y + h - 34);
    }

    /** Your player standing with empty hands, skin only. Not taken from the world: it also works on the title screen. */
    private static PlayerEntityRenderState state(MinecraftClient mc) {
        PlayerEntityRenderState ps = new PlayerEntityRenderState();
        ps.entityType = EntityType.PLAYER;
        ps.skinTextures = mc.player != null ? mc.player.getSkin() : KxAccount.skin();
        if (ps.skinTextures == null) return null;
        ps.light = 15728880;
        ps.width = .6f;
        ps.height = 1.8f;
        ps.standingEyeHeight = 1.62f;
        ps.bodyYaw = 180f;
        ps.pose = EntityPose.STANDING;
        ps.id = Integer.MIN_VALUE;                          // "you" for 3D Skin, and nothing of Krovex Cosmetics is worn
        ps.age = (System.nanoTime() - FIRST) / 50_000_000f; // real time, so the arms also move in a paused world
        GameOptions o = mc.options;
        ps.hatVisible = o.isPlayerModelPartEnabled(PlayerModelPart.HAT);
        ps.jacketVisible = o.isPlayerModelPartEnabled(PlayerModelPart.JACKET);
        ps.leftSleeveVisible = o.isPlayerModelPartEnabled(PlayerModelPart.LEFT_SLEEVE);
        ps.rightSleeveVisible = o.isPlayerModelPartEnabled(PlayerModelPart.RIGHT_SLEEVE);
        ps.leftPantsLegVisible = o.isPlayerModelPartEnabled(PlayerModelPart.LEFT_PANTS_LEG);
        ps.rightPantsLegVisible = o.isPlayerModelPartEnabled(PlayerModelPart.RIGHT_PANTS_LEG);
        ps.capeVisible = false;
        return mc.getEntityRenderDispatcher().getRenderer(ps) == null ? null : ps;
    }

    // ------------------------------------------------------------------ every client tick

    /** Lets go of the preview's "on" once its page is closed. Runs before SkinDraw.tick, which reads it. */
    public static void tick() {
        if (Skin3D.ID.equals(ModuleState.previewForced) && System.nanoTime() - last > 300_000_000L) ModuleState.previewForced = null;
    }
}
