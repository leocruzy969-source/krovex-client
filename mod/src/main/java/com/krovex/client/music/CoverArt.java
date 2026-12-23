package com.krovex.client.music;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import java.io.InputStream;
import java.nio.file.Files;

/** The song cover the music app reports (via the Windows media session), as a texture. Render thread only. */
public final class CoverArt {
    public static final Identifier ID = Identifier.of("krovex-client", "now_playing_cover");
    /** The cover image is this many pixels square. */
    public static final int SIZE = 64;
    private static String loadedToken = "";
    private static boolean has;
    private static int accent;

    private CoverArt() {}

    /** The texture id of the current cover, or null when the song has none (the last one stays while nothing plays: the pill fades out with it). */
    public static Identifier current() {
        String token = LocalMediaSession.get().coverToken();
        if (token == null) return has ? ID : null;
        if (token.isEmpty()) return null;
        if (!token.equals(loadedToken)) {
            loadedToken = token;
            try (InputStream in = Files.newInputStream(LocalMediaSession.coverFile())) {
                NativeImage image = NativeImage.read(in);
                accent = strongest(image);
                var textures = MinecraftClient.getInstance().getTextureManager();
                textures.destroyTexture(ID);
                textures.registerTexture(ID, new NativeImageBackedTexture(() -> "krovex_cover", image));
                has = true;
            } catch (Exception e) {
                has = false;
                accent = 0;
            }
        }
        return has ? ID : null;
    }

    /** The strongest colour of the cover (0xFFrrggbb), 0 when there is no cover or it has no colour. */
    public static int accent() { return current() == null ? 0 : accent; }

    /** Counts the colours in 24 groups around the colour wheel; bright, colourful pixels count more. The winner's average is the answer. */
    private static int strongest(NativeImage image) {
        float[] weight = new float[24], r = new float[24], g = new float[24], b = new float[24], hsb = new float[3];
        for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
            int c = image.getColorArgb(x, y);
            java.awt.Color.RGBtoHSB(c >> 16 & 255, c >> 8 & 255, c & 255, hsb);
            float w = hsb[1] * hsb[1] * hsb[2];
            if (hsb[1] < .25f || hsb[2] < .2f) continue;
            int k = Math.min(23, (int) (hsb[0] * 24));
            weight[k] += w; r[k] += w * (c >> 16 & 255); g[k] += w * (c >> 8 & 255); b[k] += w * (c & 255);
        }
        int best = 0;
        for (int k = 1; k < 24; k++) if (weight[k] > weight[best]) best = k;
        if (weight[best] < image.getWidth() * image.getHeight() * .004f) return 0;
        return 0xFF000000 | Math.round(r[best] / weight[best]) << 16 | Math.round(g[best] / weight[best]) << 8 | Math.round(b[best] / weight[best]);
    }
}