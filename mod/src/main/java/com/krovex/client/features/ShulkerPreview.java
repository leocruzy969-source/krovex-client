package com.krovex.client.features;

import net.fabricmc.fabric.api.client.rendering.v1.TooltipComponentCallback;
import net.minecraft.block.Block;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.tooltip.TooltipComponent;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipData;
import net.minecraft.util.DyeColor;

import java.util.List;
import java.util.Optional;

/**
 * Shulker Box Preview: hovering a shulker box (or another container item with contents) in an inventory shows its
 * inside as a picture, like opening it: slots in the box's colour with the items, counts and durability bars.
 * Replaces vanilla's "Diamond x3 ... and 5 more" text lines (KrovexContainerLinesMixin). Client-side picture only.
 */
public final class ShulkerPreview {
    private ShulkerPreview() {}

    public static final String ID = "shulker-preview";
    private static final int COLS = 9, SLOT = 18, PAD = 4;
    /** Undyed shulker box purple. */
    private static final int PLAIN_SHULKER = 0xFF8E6A97;
    /** Vanilla container screen grey (chests, barrels, dispensers...). */
    private static final int CONTAINER_GREY = 0xFFC6C6C6;

    /** What the tooltip shows: every slot (empty ones too) and the box colour. */
    public record Data(List<ItemStack> stacks, int rows, int colour) implements TooltipData {}

    public static void register() {
        TooltipComponentCallback.EVENT.register(data -> data instanceof Data d ? new Box(d) : null);
    }

    /** Module on, and Shift held when the "only with Shift" switch is on. */
    public static boolean active() {
        if (!Features.on(ID)) return false;
        return !Features.flag(ID, "shift", false) || MinecraftClient.getInstance().isShiftPressed();
    }

    /** True when this container item would get the picture (so its text lines are left out). */
    public static boolean covers(ContainerComponent contents) {
        return contents != null && contents.streamNonEmpty().findAny().isPresent();
    }

    /** The picture data for a stack, or null when it gets none (not a container, empty, module off). */
    public static Data dataFor(ItemStack stack) {
        if (!active()) return null;
        return picture(stack);
    }

    /** The picture for a container stack whether or not the module or Shift asks for it (the settings preview). */
    public static Data picture(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        ContainerComponent contents = stack.get(DataComponentTypes.CONTAINER);
        if (!covers(contents)) return null;
        Block block = stack.getItem() instanceof BlockItem bi ? bi.getBlock() : null;
        boolean shulker = block instanceof ShulkerBoxBlock;
        if (!shulker && !Features.flag(ID, "others", true)) return null;
        List<ItemStack> list = contents.stream().map(ItemStack::copy).toList();
        int rows = Math.max(shulker ? 3 : 1, (list.size() + COLS - 1) / COLS);
        rows = Math.min(rows, 6);
        int colour = CONTAINER_GREY;
        if (shulker) {
            colour = PLAIN_SHULKER;
            if (Features.flag(ID, "colour", true)) {
                DyeColor dye = ((ShulkerBoxBlock) block).getColor();
                if (dye != null) colour = 0xFF000000 | dye.getEntityColor();
            }
        }
        return new Data(list, rows, colour);
    }

    /** Called by the ItemStack.getTooltipData mixin. */
    public static Optional<TooltipData> tooltipData(ItemStack stack, Optional<TooltipData> vanilla) {
        if (vanilla != null && vanilla.isPresent()) return vanilla;
        Data d = dataFor(stack);
        return d == null ? vanilla : Optional.of(d);
    }

    // ------------------------------------------------------------------------------------------------ drawing

    private static int shade(int c, float k) {
        int r = Math.min(255, Math.round((c >> 16 & 255) * k)), g = Math.min(255, Math.round((c >> 8 & 255) * k)), b = Math.min(255, Math.round((c & 255) * k));
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    private static int toWhite(int c, float k) {
        int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
        return 0xFF000000 | Math.round(r + (255 - r) * k) << 16 | Math.round(g + (255 - g) * k) << 8 | Math.round(b + (255 - b) * k);
    }

    private static final class Box implements TooltipComponent {
        private final Data d;

        Box(Data d) { this.d = d; }

        private int boxW() { return COLS * SLOT + PAD * 2; }
        private int boxH() { return d.rows() * SLOT + PAD * 2; }

        @Override public int getWidth(TextRenderer tr) { return boxW(); }
        @Override public int getHeight(TextRenderer tr) { return boxH() + 2; }

        @Override
        public void drawItems(TextRenderer tr, int x, int y, int width, int height, DrawContext c) {
            int base = d.colour(), w = boxW(), h = boxH();
            int edge = shade(base, .30f), face = toWhite(base, .12f), light = toWhite(base, .55f), dark = shade(base, .55f);
            // panel with a vanilla-style bevel
            c.fill(x, y, x + w, y + h, edge);
            c.fill(x + 1, y + 1, x + w - 1, y + h - 1, face);
            c.fill(x + 1, y + 1, x + w - 2, y + 2, light);
            c.fill(x + 1, y + 1, x + 2, y + h - 2, light);
            c.fill(x + 2, y + h - 2, x + w - 1, y + h - 1, dark);
            c.fill(x + w - 2, y + 2, x + w - 1, y + h - 1, dark);
            int slotIn = shade(base, .62f), slotTop = shade(base, .38f), slotBottom = toWhite(base, .5f);
            for (int r = 0; r < d.rows(); r++) {
                for (int col = 0; col < COLS; col++) {
                    int sx = x + PAD + col * SLOT, sy = y + PAD + r * SLOT;
                    c.fill(sx, sy, sx + SLOT, sy + SLOT, slotIn);
                    c.fill(sx, sy, sx + SLOT - 1, sy + 1, slotTop);
                    c.fill(sx, sy, sx + 1, sy + SLOT - 1, slotTop);
                    c.fill(sx + 1, sy + SLOT - 1, sx + SLOT, sy + SLOT, slotBottom);
                    c.fill(sx + SLOT - 1, sy + 1, sx + SLOT, sy + SLOT, slotBottom);
                }
            }
            List<ItemStack> stacks = d.stacks();
            int max = Math.min(stacks.size(), d.rows() * COLS);
            for (int i = 0; i < max; i++) {
                ItemStack s = stacks.get(i);
                if (s.isEmpty()) continue;
                int sx = x + PAD + (i % COLS) * SLOT + 1, sy = y + PAD + (i / COLS) * SLOT + 1;
                c.drawItem(s, sx, sy);
                c.drawStackOverlay(tr, s, sx, sy);
            }
        }
    }
}
