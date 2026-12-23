package com.krovex.client.features;

import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.List;

/**
 * Durability Tooltip module (default off): items with durability get a line under their name, "Durability: 1450 / 2031"
 * (grey label, numbers green -> yellow -> red like Armor Status); unbreakable items say "Unbreakable". Flag "percent"
 * (default off) adds the percentage. Skipped when vanilla already shows the same (advanced tooltips F3+H on a damaged
 * item, or vanilla's own "Unbreakable" line).
 */
public final class DurabilityTooltip {
    private DurabilityTooltip() {}

    public static final String ID = "durability-tooltip";

    public static void register() {
        ItemTooltipCallback.EVENT.register((stack, context, type, lines) -> {
            try {
                if (Features.on(ID)) add(stack, type.isAdvanced(), lines);
            } catch (RuntimeException ignored) { }
        });
    }

    private static void add(ItemStack stack, boolean advanced, List<Text> lines) {
        if (stack == null || stack.isEmpty() || lines.isEmpty()) return;
        int at = Math.min(1, lines.size());
        if (stack.contains(DataComponentTypes.UNBREAKABLE)) {
            String vanilla = Text.translatable("item.unbreakable").getString();
            for (Text t : lines) if (t.getString().equals(vanilla)) return;
            lines.add(at, Text.literal("Unbreakable").formatted(Formatting.GRAY));
            return;
        }
        if (!stack.isDamageable()) return;
        int max = stack.getMaxDamage();
        if (max <= 0) return;
        if (advanced && stack.isDamaged()) return;        // vanilla's own "Durability: x / y" line is there
        int left = Math.max(0, max - stack.getDamage());
        float frac = left / (float) max;
        int colour = colour(frac);
        Text line = Text.literal("Durability: ").formatted(Formatting.GRAY)
                .append(Text.literal(left + " / " + max).styled(s -> s.withColor(colour)));
        if (Features.flag(ID, "percent", false))
            line = line.copy().append(Text.literal(" (" + Math.round(frac * 100) + "%)").styled(s -> s.withColor(colour)));
        lines.add(at, line);
    }

    /** Same hue ramp as HudWidgets.durabilityColour: green (full) -> yellow -> red (empty). */
    private static int colour(float frac) {
        float h = Math.clamp(frac, 0f, 1f) / 3f;
        return java.awt.Color.HSBtoRGB(h, .78f, 1f) & 0xFFFFFF;
    }
}
