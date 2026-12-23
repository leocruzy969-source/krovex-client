package com.krovex.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.lwjgl.util.freetype.FT_Face;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Font crash guard, part 2 (TrueTypeFont.TtfGlyph's baked glyph = class_395$class_397$1, upload = method_2030): drawing
 * a glyph bitmap (NativeImage.makeGlyphBitmapSubpixel = class_1011.method_4316) uses the face's glyph slot, so it takes
 * the same face lock as glyph loading and closing, and does nothing for a face that is already closed.
 */
@Mixin(targets = "net.minecraft.class_395$class_397$1", remap = false)
abstract class KrovexFontUploadLockMixin {
    @WrapOperation(method = "method_2030", remap = false, require = 0,
            at = @At(value = "INVOKE", remap = false, target = "Lnet/minecraft/class_1011;method_4316(Lorg/lwjgl/util/freetype/FT_Face;I)Z"))
    private boolean krovexGlyphBitmapLocked(net.minecraft.client.texture.NativeImage image, FT_Face face, int index, Operation<Boolean> original) {
        synchronized (face) {
            if (com.krovex.client.visuals.FontGuard.isClosed(com.krovex.client.visuals.FontGuard.fontOfBaked(this))) return false;
            return original.call(image, face, index);
        }
    }
}
