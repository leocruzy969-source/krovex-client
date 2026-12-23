package com.krovex.client.lobby;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;

/** Block pictures by the names a {@link LobbyMesh} uses. Any thread. */
public final class LobbyPictures {
    private LobbyPictures() {}

    /** A picture as it is on disk; {@code frames} = the parts of a strip in playing order (null = it stands still), {@code ticks} game ticks each. */
    public record Raw(int[] argb, int w, int h, int[] frames, int ticks) {}

    /**
     * {@code name} "oak_log" = minecraft:textures/block/oak_log.png; with a colon the whole place below textures/, like
     * "minecraft:block/oak_log" or "somemod:block/lamp_on". Null when it is missing or broken.
     */
    public static Raw read(LobbyFiles files, String name) {
        int colon = name.indexOf(':');
        String space = colon < 0 ? "minecraft" : name.substring(0, colon), path = "textures/" + (colon < 0 ? "block/" + name : name.substring(colon + 1)) + ".png";
        try (InputStream in = files.open(space, path)) {
            if (in == null) return null;
            var img = ImageIO.read(in);
            if (img == null) return null;
            int w = img.getWidth(), h = img.getHeight();
            int[] ticks = {1}, frames = null;
            try (InputStream meta = files.open(space, path + ".mcmeta")) {
                if (meta != null) frames = LobbyAtlas.frames(JsonParser.parseReader(new InputStreamReader(meta, StandardCharsets.UTF_8)).getAsJsonObject(), h / Math.max(1, w), ticks);
            }
            return new Raw(img.getRGB(0, 0, w, h, null, 0, w), w, h, frames, ticks[0]);
        } catch (IOException | RuntimeException e) {
            return null;                                    // a broken picture in some pack: a plain block instead
        }
    }
}
