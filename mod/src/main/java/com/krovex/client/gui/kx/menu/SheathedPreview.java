package com.krovex.client.gui.kx.menu;

import com.krovex.client.features.Sheathed;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.modules.ModuleState;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.entity.EntityPose;

/** The preview of Sheathed: your own player with empty hands, turning, drawn by the game itself. Drag to turn it. */
final class SheathedPreview {
    private SheathedPreview() {}

    private static final String DRAG = "sheathed-preview";
    private static final float SPIN = 360f / 16f;
    private static float yaw, lastMx;
    private static boolean wasDragging;
    private static int side = -1;
    private static long last;

    static void draw(ModuleState s, float x, float y, float w, float h) {
        long now = System.nanoTime();
        boolean fresh = now - last > 1_000_000_000L;                        // the page was just opened
        float dt = fresh ? 0 : Math.min(.1f, (now - last) / 1e9f);
        last = now;

        // the bottom belongs to the "See it in game" button
        Kx.hover(DRAG, x, y, w, h - 34);
        Kx.clicked(DRAG, x, y, w, h - 34);
        boolean drag = Kx.dragging(DRAG);
        int worn = (int) Math.round(s.value("side", 0));
        if (fresh || worn != side) yaw = worn == 1 ? 125 : -125;            // from behind, at the side with the sword
        else if (!drag) yaw += SPIN * dt;
        else if (wasDragging) yaw += (Kx.mx - lastMx) * .6f;
        side = worn;
        wasDragging = drag;
        lastMx = Kx.mx;
        yaw %= 360f;

        PlayerEntityRenderState ps = VisualPreviews.playerState();
        if (ps == null) return;
        // standing still with nothing in the hands, whatever you are doing now
        ps.rightHandItemState.clear();
        ps.leftHandItemState.clear();
        ps.rightArmPose = ps.leftArmPose = BipedEntityModel.ArmPose.EMPTY;
        ps.limbSwingAmplitude = 0;
        ps.leaningPitch = 0;
        ps.pose = EntityPose.STANDING;
        ps.hasVehicle = ps.isGliding = ps.isSwimming = ps.isUsingItem = ps.invisible = ps.spectator = false;
        Sheathed.markPreview(ps);
        VisualPreviews.model(ps, x, y, w, h, 2.5f, VisualPreviews.view(yaw, -10));
    }
}
