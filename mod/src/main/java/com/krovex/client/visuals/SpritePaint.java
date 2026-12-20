package com.krovex.client.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.texture.SpriteContents;
import net.minecraft.util.Identifier;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/**
 * Repaints single pictures inside one of the game's texture atlases, without a resource reload. Every renderer (vanilla,
 * Sodium, other HUD mods) samples the atlas, so nothing that draws the picture has to know. The game keeps its own copy of
 * each picture from the active resource packs; that copy is only read here, so {@link #restore} always brings the original
 * back. A resource reload rebuilds the atlas: callers compare {@link #stamp} and paint again.
 * Render thread only, never inside a render pass (client ticks are fine).
 */
public final class SpritePaint {
    private SpritePaint() {}

    public static final Identifier BLOCKS = SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE;
    public static final Identifier GUI = Identifier.ofVanilla("textures/atlas/gui.png");

    private static Field imageField, mipsField;

    /** The atlas, or null while it is not there (start, resource reload). */
    public static SpriteAtlasTexture atlas(Identifier id) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.getOverlay() != null || mc.getTextureManager() == null) return null;
        return mc.getTextureManager().getTexture(id) instanceof SpriteAtlasTexture a ? a : null;
    }

    /** Changes whenever the atlas was rebuilt (and so holds the originals again). */
    public static Object stamp(SpriteAtlasTexture atlas) { return atlas.getGlTexture(); }

    /** The sprite, or null when there is none of that name. Animated ones are left alone: the game repaints those itself. */
    public static Sprite sprite(SpriteAtlasTexture atlas, Identifier id) {
        Sprite s = atlas.getSprite(id);
        return s != null && s.getContents().getId().equals(id) && !s.getContents().isAnimated() ? s : null;
    }

    /** The original picture, full size. Read only; belongs to the game. */
    public static NativeImage original(Sprite sprite) throws ReflectiveOperationException {
        fields();
        return (NativeImage) imageField.get(sprite.getContents());
    }

    // found by type: the names differ between the development and the real game
    private static void fields() throws NoSuchFieldException {
        if (imageField != null && mipsField != null) return;
        for (Field f : SpriteContents.class.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())) continue;
            if (f.getType() == NativeImage.class && imageField == null) { f.setAccessible(true); imageField = f; }
            if (f.getType() == NativeImage[].class && mipsField == null) { f.setAccessible(true); mipsField = f; }
        }
        if (imageField == null || mipsField == null) throw new NoSuchFieldException("sprite pictures");
    }

    /** Puts the original picture back. */
    public static void restore(SpriteAtlasTexture atlas, Sprite sprite) throws ReflectiveOperationException {
        fields();
        write(atlas, sprite, (NativeImage[]) mipsField.get(sprite.getContents()));
    }

    /** Writes the picture and its smaller copies ({@code levels[0]} = full size) into the sprite's place. */
    public static void write(SpriteAtlasTexture atlas, Sprite sprite, NativeImage[] levels) {
        GpuTexture texture = atlas.getGlTexture();
        // the atlas leaves a border round each sprite, filled with the sprite's own edge pixels
        int padding = Math.max(0, Math.round(sprite.getMinU() * texture.getWidth(0)) - sprite.getX());
        for (int m = 0; m < Math.min(levels.length, texture.getMipLevels()); m++) {
            NativeImage in = levels[m];
            int w = in.getWidth(), h = in.getHeight(), p = padding >> m, ow = w + p * 2, oh = h + p * 2;
            var encoder = RenderSystem.getDevice().createCommandEncoder();
            if (p == 0) {
                encoder.writeToTexture(texture, in, m, 0, sprite.getX() >> m, sprite.getY() >> m, w, h, 0, 0);
                continue;
            }
            try (NativeImage out = new NativeImage(ow, oh, false)) {
                for (int y = 0; y < oh; y++) for (int x = 0; x < ow; x++)
                    out.setColorArgb(x, y, in.getColorArgb(Math.clamp(x - p, 0, w - 1), Math.clamp(y - p, 0, h - 1)));
                encoder.writeToTexture(texture, out, m, 0, sprite.getX() >> m, sprite.getY() >> m, ow, oh, 0, 0);
            }
        }
    }
}
