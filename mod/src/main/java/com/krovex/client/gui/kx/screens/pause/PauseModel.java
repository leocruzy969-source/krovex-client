package com.krovex.client.gui.kx.screens.pause;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxAccount;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.entity.EntityPose;
import net.minecraft.item.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector2f;
import org.joml.Vector3f;

/**
 * The new pause screen's big player model (reference look: a large figure, head in the upper part of the screen, the
 * body running off the bottom and faded out for real by PauseFade). It is your own player with only the skin, its outer layer
 * and the cape: held items, armor, head items, parrots, arrows and the Krovex wings / hat / pet are left out so the
 * skin is fully visible. It turns slowly by itself (one turn per {@link #TURN_SECONDS} s of real time); click-drag
 * turns it by hand, after release it eases back into the spin. Outside a world it falls back to the account skin.
 */
public final class PauseModel {
    private PauseModel() {}

    private static final String ID = "pause-model";
    private static final float TURN_SECONDS = 16f, SPIN = 360f / TURN_SECONDS;
    /** Player height in blocks (head top, without the hat layer). */
    private static final float TALL = 1.8f;
    /** Share of the visible model height (from the head top) that stays fully solid before the fade starts. */
    private static final float FADE_FROM = .53f;

    private static float yaw = 18f, speed = SPIN, lastMx;
    private static long lastNanos;
    private static boolean wasDragging;

    /**
     * Draws the model with its head top at (cx, top) (Kx units), {@code perBlock} Kx units per block, clipped to the
     * box (bx, by, bw, bh) (Kx units; the picture never leaves it). (dx, dy, dw, dh) = the area where a drag turns it.
     * {@code interactive} = false while a popup covers the screen (no drag starts then).
     */
    public static void drawModel(float cx, float top, float perBlock, float bx, float by, float bw, float bh,
                                 float dx, float dy, float dw, float dh, boolean interactive) {
        if (bw < 20 || bh < 40 || perBlock < 10) return;
        MinecraftClient mc = MinecraftClient.getInstance();

        // ---- time step: real time, not frames (clamped so a hitch or a reopen never jumps)
        long now = System.nanoTime();
        float dt = lastNanos == 0 ? 0f : Math.min(.1f, (now - lastNanos) / 1e9f);
        lastNanos = now;

        // ---- drag to turn; after release the spin eases back in from zero
        if (interactive && dw > 0 && dh > 0) {
            Kx.hover(ID, dx, dy, dw, dh);
            Kx.clicked(ID, dx, dy, dw, dh);
        }
        boolean drag = interactive && Kx.dragging(ID);
        if (drag) {
            if (wasDragging) yaw += (Kx.mx - lastMx) * .6f;
            speed = 0;
        } else {
            float k = 1 - (float) Math.exp(-dt / .55f);   // ~1.5 s to full speed again
            speed += (SPIN - speed) * k;
            yaw += speed * dt;
        }
        wasDragging = drag;
        lastMx = Kx.mx;
        yaw = ((yaw % 360f) + 360f) % 360f;

        PlayerEntityRenderState ps = playerState(mc);
        boolean drawn = false;
        if (ps != null) {
            try {
                drawEntity(ps, cx, top, perBlock, bx, by, bw, bh, yaw);
                drawn = true;
            } catch (RuntimeException ignored) {
                // only a picture: fall back below
            }
        }
        if (!drawn) {
            try {
                var skin = mc.player != null ? mc.player.getSkin() : KxAccount.skin();
                float h = perBlock * 2f, w = h * .5f;
                KxAccount.drawModel(skin, cx - w / 2, top - perBlock * .1f, w, h, yaw, mc.options);
            } catch (RuntimeException ignored) {
                // nothing to show
            }
        }
    }

    /** A fresh render state of your own player: upright, facing the viewer, skin only (see the class comment). */
    private static PlayerEntityRenderState playerState(MinecraftClient mc) {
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
            ps.isSwimming = false;
            ps.isGliding = false;
            ps.hasVehicle = false;
            ps.leaningPitch = 0f;
            ps.applyFlyingRotation = false;
            ps.usingRiptide = false;
            ps.sleepingDirection = null;
            ps.pose = EntityPose.STANDING;
            ps.deathTime = 0f;
            ps.hurt = false;
            ps.invisibleToPlayer = false;
            ps.limbSwingAmplitude = 0f;
            ps.handSwingProgress = 0f;
            ps.width /= ps.baseScale;
            ps.height /= ps.baseScale;
            ps.baseScale = 1f;
            // skin only: no held items, armor, head items, parrots, stuck arrows / stingers
            ps.rightHandItemState.clear();
            ps.leftHandItemState.clear();
            ps.rightHandItem = ItemStack.EMPTY;
            ps.leftHandItem = ItemStack.EMPTY;
            ps.rightArmPose = BipedEntityModel.ArmPose.EMPTY;
            ps.leftArmPose = BipedEntityModel.ArmPose.EMPTY;
            ps.isUsingItem = false;
            ps.equippedHeadStack = ItemStack.EMPTY;
            ps.equippedChestStack = ItemStack.EMPTY;
            ps.equippedLegsStack = ItemStack.EMPTY;
            ps.equippedFeetStack = ItemStack.EMPTY;
            ps.headItemRenderState.clear();
            ps.wearingSkullType = null;
            ps.wearingSkullProfile = null;
            ps.leftShoulderParrotVariant = null;
            ps.rightShoulderParrotVariant = null;
            ps.stuckArrowCount = 0;
            ps.stingerCount = 0;
            ps.spyglassState.clear();
            // the whole skin, outer layer included
            ps.hatVisible = true;
            ps.jacketVisible = true;
            ps.leftPantsLegVisible = true;
            ps.rightPantsLegVisible = true;
            ps.leftSleeveVisible = true;
            ps.rightSleeveVisible = true;
            // Krovex wings / hat / pet are looked up by this id: another id leaves them out (the cape stays)
            ps.id = Integer.MIN_VALUE;
            return ps;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * Draws {@code ps} with its head top at (cx, top). DrawContext.addEntity takes GUI coordinates and ignores the
     * matrix, so points go through Kx's current matrix. The element puts the model origin at the box centre plus the
     * translation (in blocks, y down after the flip), so the clip box can be any rect and the feet are moved to where
     * they belong with the translation.
     */
    private static void drawEntity(PlayerEntityRenderState ps, float cx, float top, float perBlock,
                                   float bx, float by, float bw, float bh, float yawDeg) {
        var m = Kx.c.getMatrices();
        Vector2f a = m.transformPosition(Kx.px(bx), Kx.px(by), new Vector2f());
        Vector2f b = m.transformPosition(Kx.px(bx + bw), Kx.px(by + bh), new Vector2f());
        Vector2f head = m.transformPosition(Kx.px(cx), Kx.px(top), new Vector2f());
        Vector2f below = m.transformPosition(Kx.px(cx), Kx.px(top + perBlock), new Vector2f());
        int x1 = (int) Math.floor(a.x), y1 = (int) Math.floor(a.y), x2 = (int) Math.ceil(b.x), y2 = (int) Math.ceil(b.y);
        if (x2 - x1 < 4 || y2 - y1 < 4) return;
        float scale = below.y - head.y;                         // GUI px per block
        if (scale < 2) return;
        float feetX = head.x, feetY = head.y + TALL * scale;
        float boxCx = (x1 + x2) / 2f, boxCy = (y1 + y2) / 2f;
        Vector3f tr = new Vector3f((feetX - boxCx) / scale, (feetY - boxCy) / scale, 0);
        Quaternionf q = new Quaternionf().rotateZ((float) Math.PI).rotateX((float) Math.toRadians(-3)).rotateY((float) Math.toRadians(yawDeg));
        // real fade of the lower body (PauseFade): solid down to FADE_FROM of the visible height, 0 at the feet or
        // the bottom of the box, whichever comes first
        float visibleBottom = Math.min(feetY, y2);
        PauseFade.mark(ps, head.y + FADE_FROM * (visibleBottom - head.y), visibleBottom);
        Kx.c.addEntity(ps, scale, tr, q, null, x1, y1, x2, y2);
    }
}
