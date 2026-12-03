package com.krovex.client.mixin;

import com.krovex.client.features.ScreenshotTools;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.function.Consumer;

/** Screenshot Tools: wraps the "Saved screenshot as ..." message receiver (method_22690 = saveScreenshot 5 args). */
@Mixin(ScreenshotRecorder.class)
abstract class KrovexScreenshotMixin {
    @ModifyVariable(method = "method_22690", at = @At("HEAD"), argsOnly = true, remap = false, require = 0)
    private static Consumer<Text> krovexWrap(Consumer<Text> receiver) {
        return receiver == null ? null : ScreenshotTools.wrap(receiver);
    }
}
