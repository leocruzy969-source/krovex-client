package com.krovex.client.features.skin3d;

import com.krovex.client.features.Features;
import com.krovex.client.features.HitColour;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import org.slf4j.LoggerFactory;

/**
 * 3D Skin on your own arm in first person: the empty hand and both hands on a map. The game queues the arm and draws it
 * later from the live model, so the flat sleeves are switched off on the model (the game sets them again for every arm
 * and every player) and the blocks are queued next to it in the same pose.
 */
public final class SkinHands {
    private SkinHands() {}

    /** The arm fills a big part of the screen: a little thinner than on the figure looks the same. */
    private static final double THINNER = .8;
    private static boolean broken;

    /** Before the arm is queued: hides the flat sleeve(s) that get blocks. Null = the arm stays as Minecraft draws it. */
    public static SkinMesh before(PlayerEntityModel model, ModelPart arm, Identifier skin) {
        if (broken || model == null || skin == null || !Skin3D.on() || !Features.flag(Skin3D.ID, Skin3D.HAND, true)) return null;
        try {
            boolean right = arm == model.rightArm;
            if (!right && arm != model.leftArm) return null;
            ModelPart sleeve = right ? model.rightSleeve : model.leftSleeve;
            if (!sleeve.visible || sleeve.hidden) return null;   // switched off in Skin Customization
            int r = SkinBoxes.kind(model.rightSleeve), l = SkinBoxes.kind(model.leftSleeve);
            boolean slim = r == SkinBoxes.RIGHT_SLIM && l == SkinBoxes.LEFT_SLIM;
            if (!slim && !(r == SkinBoxes.RIGHT_WIDE && l == SkinBoxes.LEFT_WIDE)) return null;
            SkinMesh mesh = SkinMesh.of(skin, slim);
            if (mesh == null) return null;
            // With a map both arms are queued before the first one is drawn, and queueing one shows both sleeves again.
            if (mesh.has(SkinMesh.Part.RIGHT_SLEEVE)) model.rightSleeve.visible = false;
            if (mesh.has(SkinMesh.Part.LEFT_SLEEVE)) model.leftSleeve.visible = false;
            return mesh.has(part(right)) ? mesh : null;
        } catch (RuntimeException | LinkageError e) {
            stop(e);
            return null;
        }
    }

    /** After the arm is queued: the blocks, in the pose the arm has right now. */
    public static void after(SkinMesh mesh, PlayerEntityModel model, ModelPart arm, MatrixStack matrices,
                             OrderedRenderCommandQueue queue, Identifier skin, int light, int overlay) {
        if (mesh == null) return;
        boolean right = arm == model.rightArm;
        SkinMesh.Part part = part(right);
        float thickness = (float) (THINNER * Math.clamp(Features.value(Skin3D.ID, Skin3D.SIZE, Skin3D.SIZE_DEFAULT), Skin3D.SIZE_MIN, Skin3D.SIZE_MAX));
        int hurt = HitColour.armHurt() ? HitColour.hurtUv() : overlay;
        matrices.push();
        try {
            arm.applyTransform(matrices);
            (right ? model.rightSleeve : model.leftSleeve).applyTransform(matrices);
            queue.submitCustom(matrices, RenderLayers.entityTranslucent(skin), (at, out) -> {
                if (broken) return;
                try {
                    mesh.emit(part, at, out, thickness, light, hurt, -1);
                } catch (RuntimeException | LinkageError e) {
                    stop(e);
                }
            });
        } catch (RuntimeException | LinkageError e) {
            stop(e);
        } finally {
            matrices.pop();
        }
    }

    private static SkinMesh.Part part(boolean right) { return right ? SkinMesh.Part.RIGHT_SLEEVE : SkinMesh.Part.LEFT_SLEEVE; }

    private static void stop(Throwable e) {
        if (broken) return;
        broken = true;
        LoggerFactory.getLogger("krovex-client").warn("3D Skin: the first person arm stays flat until the next start", e);
    }
}
