package com.krovex.client.features;

import java.util.WeakHashMap;
import net.minecraft.client.render.entity.state.ItemEntityRenderState;
import net.minecraft.client.render.entity.state.ItemStackEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.ItemEntity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;

/**
 * Item Physics: dropped items lie flat on the ground instead of bobbing and spinning; in the air they tumble.
 * Flat items (sprites) lie on their side; items with a 3D model (blocks, heads...) stand upright on the ground,
 * because a block lying on its side looks the same as one standing. Picture only.
 */
public final class ItemPhysics {
    private ItemPhysics() {}

    public static final String ID = "item-physics";
    /** Vanilla's own limit between a flat item model and a 3D one (model depth). */
    private static final float FLAT_DEPTH = .0625f;

    /** Implemented by the item entity's render state (mixin): the pose worked out when the state was filled in. */
    public interface Pose {
        void krovex$pose(boolean active, float angle, float rest);
        boolean krovex$active();
        float krovex$angle();
        float krovex$rest();
    }

    /** Per dropped item: tumble angle in degrees, how settled it is (0 air .. 1 resting), time of the last update. */
    private static final WeakHashMap<ItemEntity, float[]> BODIES = new WeakHashMap<>();

    /** Fills the pose into the render state (render-state extraction, once per item per frame). */
    public static void extract(ItemEntity entity, ItemEntityRenderState state, float tickProgress) {
        if (!((Object) state instanceof Pose pose)) return;
        if (entity == null || !Features.on(ID)) {
            pose.krovex$pose(false, 0, 0);
            return;
        }
        float now = entity.age + tickProgress;
        boolean settled = entity.isOnGround() || entity.isTouchingWater() || entity.isInLava();
        float[] body = BODIES.get(entity);
        if (body == null) {
            body = new float[] {0, settled ? 1 : 0, now};
            BODIES.put(entity, body);
        }
        float dt = Math.clamp(now - body[2], 0f, 5f);
        body[2] = now;
        boolean flat = state.itemRenderState.getModelBoundingBox().getLengthZ() <= FLAT_DEPTH;
        float step = flat ? 180f : 360f;                       // a flat item may land on either face, a block only upright
        float ease = 1f - (float) Math.exp(-dt * .55f);
        if (!settled && Features.flag(ID, "spin", true)) {
            body[0] += dt * 22f;
            if (body[0] >= 720f) body[0] -= 720f;
        } else {
            float target = Math.round(body[0] / step) * step;
            body[0] += (target - body[0]) * ease;
        }
        body[1] += ((settled ? 1f : 0f) - body[1]) * ease;
        pose.krovex$pose(true, body[0], body[1]);
    }

    public static boolean active(ItemStackEntityRenderState state) {
        return (Object) state instanceof Pose pose && pose.krovex$active() && state instanceof ItemEntityRenderState;
    }

    /** Applies the pose to a matrix that holds only the item entity's position (no vanilla bob / spin). */
    public static void pose(MatrixStack matrices, ItemStackEntityRenderState state, Box box) {
        Pose pose = (Pose) (Object) state;
        float depth = (float) box.getLengthZ();
        boolean flat = depth <= FLAT_DEPTH;
        int copies = Math.max(1, state.renderedAmount);
        float centreY = (float) ((box.minY + box.maxY) / 2);
        // resting height of the model centre above the ground
        float restLift = flat
                ? (float) -box.minZ + depth * 1.5f * (copies - 1) / 2f + .004f      // lying: half its thickness + the stack below
                : (float) box.getLengthY() / 2f + .002f + (copies > 1 ? .06f : 0f); // upright: half its height
        float lift = MathHelper.lerp(MathHelper.clamp(pose.krovex$rest(), 0f, 1f), .125f, restLift);
        float yaw = ((ItemEntityRenderState) state).uniqueOffset;                   // a fixed random direction per item
        matrices.translate(0f, lift, 0f);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotation(yaw));
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees((flat ? -90f : 0f) + pose.krovex$angle()));
        matrices.translate(0f, -centreY, 0f);
    }
}
