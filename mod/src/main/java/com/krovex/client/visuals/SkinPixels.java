package com.krovex.client.visuals;

import com.krovex.client.packmaker.TotemFigure;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.entity.player.PlayerSkinType;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.util.Identifier;

import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The pixels of a player skin the game already holds, for the skin totem (Pack Maker and Skin Totem module): a downloaded
 * skin is read from memory, a default one from the game's files. Nothing is fetched. Render thread only.
 */
public final class SkinPixels {
    private SkinPixels() {}

    private record Key(Identifier picture, boolean slim, boolean outer) {}

    /** What was read, or null for "not readable", and when. */
    private record Read(TotemFigure.Skin skin, long at) {}

    /** The last few: the module and the Pack Maker may ask for different ones in turn, and each must stay the same object. */
    private static final Map<Key, Read> KEPT = new LinkedHashMap<>(8, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Key, Read> eldest) { return size() > 4; }
    };

    /** The skin as the 64 x 64 picture of the figure, or null while it cannot be read (tried again every 2 seconds). */
    public static TotemFigure.Skin read(SkinTextures skin, boolean outer) {
        if (skin == null || skin.body() == null) return null;
        Key key = new Key(skin.body().texturePath(), skin.model() == PlayerSkinType.SLIM, outer);
        long now = System.currentTimeMillis();
        Read kept = KEPT.get(key);
        if (kept != null && (kept.skin != null || now - kept.at < 2000)) return kept.skin;
        int[] px = null;
        try { px = pixels(key.picture, outer); } catch (java.io.IOException | RuntimeException ignored) { }
        TotemFigure.Skin read = px == null ? null : new TotemFigure.Skin(px, key.slim);
        KEPT.put(key, new Read(read, now));
        return read;
    }

    private static int[] pixels(Identifier id, boolean outer) throws java.io.IOException {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.getTextureManager().getTexture(id) instanceof NativeImageBackedTexture t && t.getImage() != null) {
            int[] px = figure(t.getImage(), outer);
            if (px != null) return px;
        }
        var file = mc.getResourceManager().getResource(id);
        if (file.isEmpty()) return null;
        try (InputStream in = file.get().getInputStream(); NativeImage img = NativeImage.read(in)) { return figure(img, outer); }
    }

    private static int[] figure(NativeImage img, boolean outer) {
        int w = img.getWidth(), h = img.getHeight();
        if (w < 64 || w > 4096 || h > 4096) return null;
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) px[y * w + x] = img.getColorArgb(x, y);
        return TotemFigure.skin(px, w, h, outer);
    }
}
