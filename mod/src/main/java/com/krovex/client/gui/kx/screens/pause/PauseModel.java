package com.krovex.client.gui.kx.screens.pause;

import com.krovex.client.features.Capes;
import com.krovex.client.features.Outfits;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxAccount;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.player.PlayerModelPart;
import net.minecraft.entity.player.SkinTextures;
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
 *
 * <p>{@link #drawFigure} is the same model WITH what you wear: your Minecraft or Krovex cape, Krovex wings, hat and pet. It
 * also works with no world loaded (title screen): the render state is then built by hand from the account skin.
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
        drawModel(cx, top, perBlock, bx, by, bw, bh, dx, dy, dw, dh, interactive, FADE_FROM);
    }

    /** Same, with the share of the visible height that stays solid ({@code solid}, 0..1). */
    static void drawModel(float cx, float top, float perBlock, float bx, float by, float bw, float bh,
                          float dx, float dy, float dw, float dh, boolean interactive, float solid) {
        draw(cx, top, perBlock, bx, by, bw, bh, dx, dy, dw, dh, interactive, solid, false, null);
    }

    /**
     * Your own player with the cape, wings, hat and pet you wear (no held items, no armor); works without a world too.
     * Same parameters as {@link #drawModel}. Wings need about one block (perBlock) on each side of cx inside the box and a
     * hat about half a block above {@code top}, or the box cuts them.
     */
    public static void drawFigure(float cx, float top, float perBlock, float bx, float by, float bw, float bh,
                                  float dx, float dy, float dw, float dh, boolean interactive, float solid) {
        drawFigure(null, cx, top, perBlock, bx, by, bw, bh, dx, dy, dw, dh, interactive, solid);
    }

    /** Same with another account's skin and cape ({@code skin} null = the one you play with); the Krovex cosmetics stay yours. */
    public static void drawFigure(SkinTextures skin, float cx, float top, float perBlock, float bx, float by, float bw, float bh,
                                  float dx, float dy, float dw, float dh, boolean interactive, float solid) {
        draw(cx, top, perBlock, bx, by, bw, bh, dx, dy, dw, dh, interactive, solid, true, skin);
    }

    /** Turns the player's back (and cape) to the viewer; the slow spin goes on from there. */
    public static void showBack() { yaw = 200f; }

    /** The player is being turned with the mouse. */
    public static boolean turning() { return wasDragging; }

    /** Set when drawing the figure threw (another mod that needs a real player): plain skin model from then on. */
    private static boolean figureBroken;

    /** Called by KrovexGuiEntityFadeMixin, which swallowed {@code e}. */
    public static void figureFailed(RuntimeException e) {
        if (figureBroken) return;
        figureBroken = true;
        org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Menu player figure replaced by the plain skin model", e);
    }

    private static void draw(float cx, float top, float perBlock, float bx, float by, float bw, float bh,
                             float dx, float dy, float dw, float dh, boolean interactive, float solid, boolean cosmetics, SkinTextures other) {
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

        PlayerEntityRenderState ps = cosmetics && !figureBroken ? figureState(mc, other) : null;
        if (ps == null && other == null) ps = playerState(mc);
        boolean drawn = false;
        if (ps != null) {
            try {
                drawEntity(ps, cx, top, perBlock, bx, by, bw, bh, yaw, solid);
                drawn = true;
            } catch (RuntimeException ignored) {
                // only a picture: fall back below
            }
        }
        if (!drawn) {
            try {
                var skin = other != null ? other : mc.player != null ? mc.player.getSkin() : KxAccount.skin();
                float h = perBlock * 2f, w = h * .5f;
                if (cosmetics) Kx.c.enableScissor((int) Math.floor(Kx.px(bx)), (int) Math.floor(Kx.px(by)),
                        (int) Math.ceil(Kx.px(bx + bw)), (int) Math.ceil(Kx.px(by + bh)));
                try {
                    KxAccount.drawModel(skin, cx - w / 2, top - perBlock * .1f, w, h, yaw, mc.options);
                } finally {
                    if (cosmetics) Kx.c.disableScissor();
                }
            } catch (RuntimeException ignored) {
                // nothing to show
            }
        }
    }

    /** The state for {@link #drawFigure}: your player in the world, or one built from the account (or {@code other}) when there is none. */
    private static PlayerEntityRenderState figureState(MinecraftClient mc, SkinTextures other) {
        try {
            PlayerEntityRenderState ps;
            if (other == null && mc.player != null && mc.world != null) {
                ps = playerState(mc);
                if (ps == null) return null;
                parts(ps, mc.options);
            } else {
                // every field not set here keeps the value of a standing player with empty hands (checked against what
                // PlayerEntityRenderer, its features and its models read)
                ps = new PlayerEntityRenderState();
                ps.entityType = EntityType.PLAYER;
                ps.skinTextures = Capes.apply(other != null ? other : KxAccount.skin());
                ps.light = 15728880;
                ps.width = .6f;
                ps.height = 1.8f;
                ps.standingEyeHeight = 1.62f;
                ps.bodyYaw = 180f;
                ps.pose = EntityPose.STANDING;
                ps.id = Integer.MIN_VALUE;                  // no entity has it (emotes are looked up by id)
                parts(ps, mc.options);
                if (mc.getEntityRenderDispatcher().getRenderer(ps) == null) return null;   // models not loaded yet
            }
            if (ps.skinTextures == null) return null;
            ps.invisible = false;
            ps.spectator = false;
            // real time in ticks, so cape, wings and pet also move on the title screen and in a paused world
            ps.age = (System.nanoTime() - FIRST) / 50_000_000f;
            // cape at rest (degrees), breathing a little
            ps.field_53536 = 0f;
            ps.field_53537 = 3f + 2.5f * (float) Math.sin(ps.age * .07f);
            ps.field_53538 = 0f;
            // Krovex wings take the place of a normal cape, as in the world
            var cape = ps.skinTextures.cape();
            if (cape == null || Outfits.myWings() > 0 && !"krovex-client".equals(cape.texturePath().getNamespace())) ps.capeVisible = false;
            Outfits.markFigure(ps);
            return ps;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static final long FIRST = System.nanoTime();

    /** Skin layers and cape as switched on in Skin Customization. */
    private static void parts(PlayerEntityRenderState ps, GameOptions o) {
        ps.hatVisible = o.isPlayerModelPartEnabled(PlayerModelPart.HAT);
        ps.jacketVisible = o.isPlayerModelPartEnabled(PlayerModelPart.JACKET);
        ps.leftPantsLegVisible = o.isPlayerModelPartEnabled(PlayerModelPart.LEFT_PANTS_LEG);
        ps.rightPantsLegVisible = o.isPlayerModelPartEnabled(PlayerModelPart.RIGHT_PANTS_LEG);
        ps.leftSleeveVisible = o.isPlayerModelPartEnabled(PlayerModelPart.LEFT_SLEEVE);
        ps.rightSleeveVisible = o.isPlayerModelPartEnabled(PlayerModelPart.RIGHT_SLEEVE);
        ps.capeVisible = o.isPlayerModelPartEnabled(PlayerModelPart.CAPE);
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
                                   float bx, float by, float bw, float bh, float yawDeg, float solid) {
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
        PauseFade.mark(ps, head.y + solid * (visibleBottom - head.y), visibleBottom);
        Kx.c.addEntity(ps, scale, tr, q, null, x1, y1, x2, y2);
    }
}
