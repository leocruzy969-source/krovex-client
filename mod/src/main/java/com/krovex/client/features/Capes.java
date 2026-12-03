package com.krovex.client.features;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.util.AssetInfo;
import net.minecraft.util.Identifier;

/**
 * Krovex Capes: capes drawn in code (64 x 32, the vanilla cape layout) put on players through their skin textures
 * (KrovexCapeMixin on getSkin). Your own cape comes from your setting; other Krovex players' capes come from the
 * Krovex cape server (CapeSync), so Krovex players see each other's capes.
 */
public final class Capes {
    private Capes() {}

    public static final String[] NAMES = {"Krovex Purple", "Theme colour", "Midnight", "Aurora", "Ember", "Monochrome"};
    /** The names the cape server stores (same order as NAMES). */
    public static final String[] KEYS = {"purple", "theme", "midnight", "aurora", "ember", "mono"};
    private static final java.util.Map<String, Identifier> TEXTURES = new java.util.HashMap<>();

    /** The vanilla cape layout: front face at (1,1) 10 x 16. */
    private static final String[] K = {
            "..........",
            "..........",
            "..##...##.",
            "..##..##..",
            "..##.##...",
            "..####....",
            "..###.....",
            "..####....",
            "..##.##...",
            "..##..##..",
            "..##...##.",
            "..........",
            "..........",
            "..........",
            "..........",
            ".........."};

    /** Your chosen style (index into NAMES). */
    public static int myStyle() { return (int) Math.clamp(Math.round(Features.value("capes", "cape", 0)), 0, NAMES.length - 1); }

    public static int styleOf(String key) {
        for (int i = 0; i < KEYS.length; i++) if (KEYS[i].equals(key)) return i;
        return -1;
    }

    /** Your own cape (module on). */
    public static SkinTextures apply(SkinTextures skin) {
        if (!Features.on("capes")) return skin;
        return apply(skin, myStyle());
    }

    /** {@code skin} with Krovex cape {@code style}. */
    public static SkinTextures apply(SkinTextures skin, int style) {
        if (style < 0) return skin;
        Identifier id = texture(style);
        if (id == null) return skin;
        AssetInfo.TextureAssetInfo asset = new AssetInfo.TextureAssetInfo(id, id);
        return new SkinTextures(skin.body(), asset, skin.elytra(), skin.model(), skin.secure());
    }

    /** The cape texture for {@code style} (64 x 32; outside face at 1,1, inside at 12,1, each 10 x 16); null if it could not be made. */
    public static Identifier texture(int style) {
        int accent = style == 1 ? Features.accentBright() & 0xFFFFFF : 0;
        String key = style + "/" + accent;
        Identifier have = TEXTURES.get(key);
        if (have != null) return have;
        try {
            NativeImage img = draw(style, accent);
            var tm = MinecraftClient.getInstance().getTextureManager();
            Identifier id = Identifier.of("krovex-client", "capes/cape_" + style + "_" + Integer.toHexString(accent));
            tm.registerTexture(id, new NativeImageBackedTexture(() -> "krovex_cape", img));
            if (style == 1) {                                  // only one theme-colour texture at a time
                for (var it = TEXTURES.entrySet().iterator(); it.hasNext(); ) {
                    var e = it.next();
                    if (e.getKey().startsWith("1/")) { tm.destroyTexture(e.getValue()); it.remove(); }
                }
            }
            TEXTURES.put(key, id);
            return id;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static int mix(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return r << 16 | g << 8 | bl;
    }

    private static NativeImage draw(int style, int accent) {
        int top, bottom, mark;
        switch (style) {
            case 1 -> { top = mix(accent, 0xFFFFFF, .15f); bottom = mix(accent, 0x000000, .55f); mark = 0xFFFFFF; }
            case 2 -> { top = 0x1A2350; bottom = 0x05060F; mark = 0xC9D6FF; }
            case 3 -> { top = 0x1BD6A0; bottom = 0x24145A; mark = 0xE8FFF6; }
            case 4 -> { top = 0xFFB347; bottom = 0x8A1410; mark = 0xFFF1D6; }
            case 5 -> { top = 0xE6E6E6; bottom = 0x2A2A2A; mark = 0x111111; }
            default -> { top = 0xC4B5FD; bottom = 0x4C1D95; mark = 0xFFFFFF; }
        }
        NativeImage img = new NativeImage(64, 32, true);
        java.util.Random rnd = new java.util.Random(style * 31L + 7);
        for (int y = 0; y < 32; y++) for (int x = 0; x < 64; x++) {
            float t = Math.min(1f, Math.max(0f, (y - 1) / 16f));
            int c = mix(top, bottom, t);
            if (style == 2 && rnd.nextInt(14) == 0) c = mix(c, 0xFFFFFF, .7f);                 // stars
            if (style == 3) c = mix(c, 0x7CFFCB, (float) Math.max(0, Math.sin((x + y * .6) * .7)) * .25f);
            img.setColorArgb(x, y, 0xFF000000 | c);
        }
        // The outside face (what players behind you see) is the 10 x 16 region at (1,1), read upright from behind; it
        // gets a thin light hem and the K. The inside face (12,1) faces your back: plain and a little darker, no K
        // (a K there showed mirrored / upside down whenever the cape flipped up).
        for (int y = 1; y <= 16; y++) for (int x = 12; x < 22; x++) img.setColorArgb(x, y, 0xFF000000 | mix(img.getColorArgb(x, y) & 0xFFFFFF, 0, .25f));
        for (int i = 0; i < 10; i++) img.setColorArgb(1 + i, 16, 0xFF000000 | mix(bottom, mark, .35f));
        for (int y = 0; y < 16; y++) for (int x = 0; x < 10; x++)
            if (K[y].charAt(x) == '#') img.setColorArgb(1 + x, 1 + y + 1, 0xFF000000 | mark);
        return img;
    }
}
