package com.krovex.client.mixin;

import com.krovex.client.gui.kx.menu.HudScenes;
import net.minecraft.client.gui.hud.ChatHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The preview chat's sample lines stay out of the game log. method_45027 = logChatMessage. */
@Mixin(ChatHud.class)
abstract class KrovexPreviewChatMixin {
    @Inject(method = "method_45027", at = @At("HEAD"), remap = false, require = 0, cancellable = true)
    private void krovexNoLog(CallbackInfo ci) {
        if (HudScenes.isPreviewChat(this)) ci.cancel();
    }
}
