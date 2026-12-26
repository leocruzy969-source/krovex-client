package com.krovex.client.features;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.menu.ModuleSpecs;
import com.krovex.client.modules.ModuleState;
import com.krovex.client.visuals.ClearQueue;
import com.krovex.client.visuals.GameView;
import com.mojang.blaze3d.systems.ProjectionType;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemDisplayContext;
import net.minecraft.item.Items;
import net.minecraft.util.Identifier;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * Transparent Shield: you look through your own shield, so it does not hide half of the screen while you block. Only ever
 * your own one: what others carry stays solid, or you could see who hides behind it. visuals/ClearQueue does the drawing,
 * KrovexShieldModelMixin asks {@link #alpha} and hands the queue through {@link #wrap}.
 */
public final class ClearShield {
    private ClearShield() {}

    public static final String ID = "transparent-shield";
    public static final String NOTE = "Only your own shield, and only on your screen. Other players' shields always stay solid.";
    public static final String AMOUNT = "amount", BLOCKING = "blocking", THIRD = "third";
    private static final double DEF = .6, FADE = .12;        // seconds from solid to see-through

    private static final Identifier PICTURE = Identifier.ofVanilla("textures/entity/shield_base_nopattern.png");
    private static boolean broken;
    private static float raised;                             // 0 = holding, 1 = blocking, eased
    private static long asked;

    public static void controls(List<ModuleSpecs.Control> l) {
        l.add(new ModuleSpecs.Slider("See-through", AMOUNT, .1, .95, DEF, .05, v -> Math.round(v * 100) + "%"));
        l.add(new ModuleSpecs.Flag("Only while blocking", BLOCKING, false));
        l.add(new ModuleSpecs.Flag("Also in third person", THIRD, false));
    }

    /** How solid this shield is drawn: 1 = as Minecraft does it. The owner may be null (first person is always you). */
    public static float alpha(ItemDisplayContext ctx, LivingEntity ownerOrNull) {
        if (broken || ctx == null || !Features.on(ID)) return 1;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) return 1;
        if (!ctx.isFirstPerson()) {
            boolean hand = ctx == ItemDisplayContext.THIRD_PERSON_LEFT_HAND || ctx == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
            if (!hand || ownerOrNull != mc.player || !Features.flag(ID, THIRD, false)) return 1;
        }
        float through = (float) Math.clamp(Features.value(ID, AMOUNT, DEF), .1, .95);
        return 1 - (Features.flag(ID, BLOCKING, false) ? through * raised(mc) : through);
    }

    /** Goes to 1 while you block and back to 0 after, by time. Asked several times a frame at most. */
    private static float raised(MinecraftClient mc) {
        boolean up = CombatVisuals.fakeBlocking() || mc.player.isUsingItem() && mc.player.getActiveItem().isOf(Items.SHIELD);
        long now = System.nanoTime();
        double dt = Math.min((now - asked) / 1e9, FADE);
        asked = now;
        return raised = (float) Math.clamp(raised + (up ? dt : -dt) / FADE, 0, 1);
    }

    /** The queue to draw the shield into: a see-through one, or {@code q} itself when nothing applies. One per shield drawn. */
    public static OrderedRenderCommandQueue wrap(OrderedRenderCommandQueue q, float alpha) {
        if (broken || q == null || alpha >= .995f) return q;
        // your figure in the inventory has no eye to look from (all lines of sight are parallel): solid there
        return RenderSystem.getProjectionType() == ProjectionType.ORTHOGRAPHIC ? q : new ClearQueue(q, alpha);
    }

    /** Something went wrong while drawing: solid shields until the next start. */
    public static void fail(Throwable e) {
        if (broken) return;
        broken = true;
        LoggerFactory.getLogger("krovex-client").warn("Transparent Shield is off until the next start", e);
    }

    public static boolean broken() { return broken; }

    // ------------------------------------------------------------------ preview

    /** The settings preview: the back of a raised shield in front of your game, as see-through as it is set. */
    public static void preview(ModuleState s, float x, float y, float w, float h) {
        GameView.fill(x, y, w, h, 1.2f);
        // with "Only while blocking" it goes up and down
        boolean only = s.flag(BLOCKING, false);
        double t = System.nanoTime() / 1e9 % 4;
        float up = only ? (float) Math.clamp(Math.min(t - .5, 2.7 - t) / FADE, 0, 1) : 1;
        float alpha = 1 - (float) Math.clamp(s.value(AMOUNT, DEF), .1, .95) * up;
        int tint = Math.round(alpha * 255) << 24 | 0xFFFFFF;
        float px = Math.min(h * .8f / 22, w * .5f / 12), left = x + w / 2 - px * 6, top = y + (h - px * 22) / 2 + (1 - up) * px * 3 + px;
        var m = PreviewKit.at(left, top, Kx.px(px));
        try {
            Kx.c.drawTexture(RenderPipelines.GUI_TEXTURED, PICTURE, 0, 0, 14, 1, 12, 22, 64, 64, tint);      // the back of the plate
            Kx.c.drawTexture(RenderPipelines.GUI_TEXTURED, PICTURE, 5, 8, 40, 6, 2, 6, 64, 64, tint);        // the handle
        } finally {
            m.popMatrix();
        }
        PreviewKit.note(!s.switchedOn() ? "Module is off: this is how it would look" : only ? up > .5f ? "Blocking" : "Holding" : "Your own shield", x, y);
    }
}
