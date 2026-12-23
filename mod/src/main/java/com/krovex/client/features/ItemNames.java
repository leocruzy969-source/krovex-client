package com.krovex.client.features;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.state.EntityRenderState;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.EntityAttachmentType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Vec3d;

/**
 * Dropped Item Names: a small name tag ("Diamond x5") above dropped items near you. It looks like a vanilla name tag, but
 * is not drawn through the entity's own label path: that one draws every tag a second time through walls (and in half
 * strength only when the entity sneaks). The text is filled in at the end of ItemEntityRenderer.updateRenderState and
 * drawn at the end of its render, once and behind walls not at all (KrovexItemNamesMixin).
 */
public final class ItemNames {
    private ItemNames() {}

    public static final String ID = "item-names";

    /** What {@link #label} leaves in an item's render state for {@link #draw} (put there by KrovexItemStateMixin). */
    public interface Label {
        void krovex$label(Text label);
        Text krovex$label();
    }

    /** Gives the item's render state a label when the module wants one. */
    public static void label(ItemEntity entity, EntityRenderState state, float tickProgress) {
        if (!(state instanceof Label tag)) return;
        tag.krovex$label(null);                        // the game uses the same state again for the next frame
        if (entity == null || state.displayName != null || !Features.on(ID)) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.options.hudHidden || mc.player == null) return;
        ItemStack stack = entity.getStack();
        if (stack == null || stack.isEmpty()) return;
        double range = Math.clamp(Features.value(ID, "range", 12), 4, 32);
        if (state.squaredDistanceToCamera > range * range) return;
        if (Features.flag(ID, "looking", false) && !lookingAt(mc, entity, tickProgress)) return;

        MutableText text = Text.empty().append(Features.flag(ID, "rarity", true) ? stack.getFormattedName() : stack.getName());
        if (stack.getCount() > 1 && Features.flag(ID, "count", true)) {
            text.append(Text.literal(" x" + stack.getCount()).formatted(Formatting.GRAY));
        }
        tag.krovex$label(text);
        Vec3d at = entity.getAttachments().getPointNullable(EntityAttachmentType.NAME_TAG, 0, entity.getLerpedYaw(tickProgress));
        state.nameLabelPos = at != null ? at : new Vec3d(0, entity.getHeight(), 0);
    }

    /** The label, at the place and with the colours of a vanilla name tag, hidden by whatever is in front of it. */
    public static void draw(EntityRenderState state, MatrixStack matrices, OrderedRenderCommandQueue queue, CameraRenderState camera) {
        if (!(state instanceof Label tag) || tag.krovex$label() == null || state.nameLabelPos == null) return;
        if (state.displayName != null) return;         // another mod gave it a name of its own in the meantime
        MinecraftClient mc = MinecraftClient.getInstance();
        Text text = tag.krovex$label();
        matrices.push();
        matrices.translate(state.nameLabelPos.x, state.nameLabelPos.y + .5, state.nameLabelPos.z);
        matrices.multiply(camera.orientation);
        matrices.scale(.025f, -.025f, .025f);
        // a shadow instead of the dark box: that box hides water, glass and other items behind it
        queue.submitText(matrices, -mc.textRenderer.getWidth(text) / 2f, 0, text.asOrderedText(), true, TextRenderer.TextLayerType.NORMAL,
                LightmapTextureManager.applyEmission(state.light, 2), 0xFFFFFFFF, 0, 0);
        matrices.pop();
    }

    /** True when the item is close to the middle of your view (within about 8 degrees, at least 0.8 blocks sideways). */
    private static boolean lookingAt(MinecraftClient mc, ItemEntity entity, float tickProgress) {
        Vec3d eye = mc.player.getCameraPosVec(tickProgress);
        Vec3d look = mc.player.getRotationVec(tickProgress);
        Vec3d to = entity.getLerpedPos(tickProgress).add(0, entity.getHeight() * .5, 0).subtract(eye);
        double along = to.dotProduct(look);
        if (along <= 0) return false;
        double side = to.subtract(look.multiply(along)).length();
        return side <= Math.max(.8, along * Math.tan(Math.toRadians(8)));
    }
}
