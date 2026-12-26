package com.krovex.client.visuals;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.visuals.SkinPainter.Front;
import com.krovex.client.visuals.SkinPainter.Skin;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.render.model.ModelBaker;
import net.minecraft.util.Identifier;

/** The front of a shield as a flat, sharp picture for the settings (the game only ever draws a small one in a slot). */
public final class ShieldView {
    private ShieldView() {}

    private static final Identifier PICTURE = Identifier.ofVanilla("textures/entity/shield_base_nopattern.png");

    /** Kx units, {@code h} high and 12 / 22 of that wide. {@code skin} null or Off = the resource pack's own shield. */
    public static void draw(Skin skin, float x, float y, float h) {
        var m = Kx.c.getMatrices();
        Front f = skin == null || SkinPainter.broken() ? null
                : SkinPainter.front(MinecraftClient.getInstance().getAtlasManager().getSprite(ModelBaker.SHIELD_BASE_NO_PATTERN), skin, SkinPainter.HAND);
        int w = f == null ? 12 : f.w() - 2, t = f == null ? 22 : f.h() - 2;                 // ours has a border of one pixel
        m.pushMatrix();
        try {
            m.translate(Kx.px(x), Kx.px(y));
            m.scale(Kx.px(h) / t, Kx.px(h) / t);
            Kx.c.drawTexture(RenderPipelines.GUI_TEXTURED, f == null ? PICTURE : f.id(), 0, 0, 1, 1, w, t,
                    f == null ? 64 : f.w(), f == null ? 64 : f.h(), 0xFFFFFFFF);
        } finally {
            m.popMatrix();
        }
    }
}
