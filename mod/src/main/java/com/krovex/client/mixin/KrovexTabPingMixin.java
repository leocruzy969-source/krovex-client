package com.krovex.client.mixin;

import com.krovex.client.features.Features;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.PlayerListHud;
import net.minecraft.client.network.PlayerListEntry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Better Tab List: the ping as a coloured number in ms instead of the bars. method_1923 = PlayerListHud.renderLatencyIcon
 * (context, width, x, y, entry); vanilla draws a 10 x 8 icon at x + width - 11. The number is drawn at 70% size so up to
 * three digits fit in the same slot.
 */
@Mixin(PlayerListHud.class)
abstract class KrovexTabPingMixin {
    @Inject(method = "method_1923", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void krovexTabPing(DrawContext ctx, int width, int x, int y, PlayerListEntry entry, CallbackInfo ci) {
        if (!Features.on("better-tab") || !Features.flag("better-tab", "ms", true)) return;
        int ms = entry.getLatency();
        String text = ms <= 0 ? "?" : ms > 999 ? "999" : Integer.toString(ms);
        int colour = 0xFFFFFFFF;
        if (Features.flag("better-tab", "colour", true) && ms > 0)
            colour = ms < 60 ? 0xFF55FF7A : ms < 120 ? 0xFFC8FF55 : ms < 200 ? 0xFFFFD84A : ms < 350 ? 0xFFFF9A3C : 0xFFFF5555;
        var tr = MinecraftClient.getInstance().textRenderer;
        var m = ctx.getMatrices();
        m.pushMatrix();
        m.translate(x + width - 1, y + 1.5f);
        m.scale(.7f, .7f);
        ctx.drawText(tr, text, -tr.getWidth(text), 0, colour, true);
        m.popMatrix();
        ci.cancel();
    }
}
