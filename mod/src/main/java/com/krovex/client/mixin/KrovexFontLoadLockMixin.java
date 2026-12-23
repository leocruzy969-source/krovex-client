package com.krovex.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.lwjgl.util.freetype.FT_Face;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Font crash guard (TrueTypeFont = class_395). Native crashes in freetype.dll were seen while packs reload: Minecraft
 * loads glyphs on many threads holding only the face's own lock, but closes a face (FT_Done_Face) holding a different,
 * global lock, so a face could be freed while another thread was still loading a glyph from it. Krovex ships many TTF
 * fonts, which makes that race far more likely. Here closing a face also takes the face's own lock, and a glyph load
 * that waited for that lock returns no glyph when the face was closed meanwhile (that font is being thrown away anyway).
 */
@Mixin(value = net.minecraft.client.font.TrueTypeFont.class, remap = false)
abstract class KrovexFontLoadLockMixin {
    /** close(): FT_Done_Face under the face's own lock (getOrLoadGlyph and glyph uploads lock the same object). */
    @WrapOperation(method = "close", remap = false, require = 0,
            at = @At(value = "INVOKE", remap = false, target = "Lorg/lwjgl/util/freetype/FreeType;FT_Done_Face(Lorg/lwjgl/util/freetype/FT_Face;)I"))
    private int krovexDoneFaceLocked(FT_Face face, Operation<Integer> original) {
        synchronized (face) {
            int r = original.call(face);
            com.krovex.client.visuals.FontGuard.closed(this);
            return r;
        }
    }

    /** loadGlyph (method_61902) inside getOrLoadGlyph (method_61901, already holding the face lock): skip a closed face. */
    @WrapOperation(method = "method_61901", remap = false, require = 0,
            at = @At(value = "INVOKE", remap = false, target = "Lnet/minecraft/class_395;method_61902(ILorg/lwjgl/util/freetype/FT_Face;I)Lnet/minecraft/class_11759;"))
    private net.minecraft.client.font.Glyph krovexLoadGlyphIfOpen(net.minecraft.client.font.TrueTypeFont self, int codePoint, FT_Face face, int index,
                                                           Operation<net.minecraft.client.font.Glyph> original) {
        if (com.krovex.client.visuals.FontGuard.isClosed(this)) return null;    // closed meanwhile: no glyph (that font is being thrown away)
        return original.call(self, codePoint, face, index);
    }
}
