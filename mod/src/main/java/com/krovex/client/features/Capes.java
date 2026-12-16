package com.krovex.client.features;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.util.AssetInfo;
import net.minecraft.util.Identifier;

/**
 * Krovex Capes: capes drawn in code (64 x 32, the vanilla cape layout) put on players through their skin textures
 * (KrovexCapeMixin on getSkin). Your own cape comes from your setting; other Krovex players' capes come from the
 * Krovex cape server (CapeSync), so Krovex players see each other's capes. The last style is a custom colour
 * (module value "capecolour"); it is shared as "custom-rrggbb".
 */
public final class Capes {
    private Capes() {}

    /** Append only: saved settings store the index. The last entry is the custom-colour cape. */
    public static final String[] NAMES = {"Krovex Purple", "Theme colour", "Midnight", "Aurora", "Ember", "Monochrome",
            "Sunset", "Ocean", "Forest", "Galaxy", "Stripes", "Gold", "Custom colour"};
    /** The names the cape server stores (same order as NAMES). The custom cape travels as "custom-rrggbb". */
    public static final String[] KEYS = {"purple", "theme", "midnight", "aurora", "ember", "mono",
            "sunset", "ocean", "forest", "galaxy", "stripes", "gold", "custom"};
    /** Index of the custom-colour cape (colour = module value "capecolour" on "capes"). */
    public static final int CUSTOM = KEYS.length - 1;
    public static final int DEFAULT_COLOUR = 0x8A4FFF;
    /** Another player's custom cape as a style number: CUSTOM_FLAG | 0xRRGGBB (never saved, never an index). */
    public static final int CUSTOM_FLAG = 0x1000000;
    private static final int CUSTOM_CACHE = 64;
    private static final long DESTROY_AFTER_NS = 5_000_000_000L;
    private static final java.util.Map<String, Identifier> TEXTURES = new java.util.HashMap<>();
    // other players' custom colours: rgb -> texture, least recently used first (render thread only)
    private static final java.util.LinkedHashMap<Integer, Identifier> CUSTOM_TEXTURES = new java.util.LinkedHashMap<>(32, .75f, true);
    // evicted textures wait here a few seconds so nothing drawn this frame still points at them
    private static final java.util.ArrayList<Object[]> DOOMED = new java.util.ArrayList<>();
    private static final Identifier OWN_ID = Identifier.of("krovex-client", "capes/cape_custom_own");
    private static NativeImageBackedTexture ownTexture;
    private static int ownColour = -1;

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

    /** Your custom cape colour, 0xRRGGBB. */
    public static int myColour() { return (int) Math.round(Features.value("capes", "capecolour", DEFAULT_COLOUR)) & 0xFFFFFF; }

    /** The name the cape server gets for your cape. */
    public static String wireName() {
        int style = myStyle();
        return style == CUSTOM ? String.format("custom-%06x", myColour()) : KEYS[style];
    }

    /**
     * The style number for a cape name from the server: an index into KEYS, CUSTOM_FLAG | rgb for "custom-rrggbb",
     * -1 for anything else (unknown names are ignored).
     */
    public static int styleOf(String key) {
        if (key == null) return -1;
        if (key.startsWith("custom")) {
            if (key.length() != 13 || key.charAt(6) != '-') return -1;
            int rgb = 0;
            for (int i = 7; i < 13; i++) {
                int d = Character.digit(key.charAt(i), 16);
                if (d < 0 || Character.isUpperCase(key.charAt(i))) return -1;
                rgb = rgb << 4 | d;
            }
            return CUSTOM_FLAG | rgb;
        }
        for (int i = 0; i < KEYS.length; i++) if (KEYS[i].equals(key)) return i;
        return -1;
    }

    /** Your own cape (module on). */
    public static SkinTextures apply(SkinTextures skin) {
        if (!Features.on("capes")) return skin;
        return apply(skin, myStyle());
    }

    /** {@code skin} with Krovex cape {@code style} (an index, or CUSTOM_FLAG | rgb). */
    public static SkinTextures apply(SkinTextures skin, int style) {
        if (style < 0) return skin;
        Identifier id = texture(style);
        if (id == null) return skin;
        AssetInfo.TextureAssetInfo asset = new AssetInfo.TextureAssetInfo(id, id);
        return new SkinTextures(skin.body(), asset, asset, skin.model(), skin.secure());   // elytra wears it too
    }

    /**
     * The cape texture for {@code style} (64 x 32; outside face at 1,1, inside at 12,1, each 10 x 16); null if it
     * could not be made. {@code style} = index into NAMES (CUSTOM = your own colour) or CUSTOM_FLAG | rgb.
     */
    public static Identifier texture(int style) {
        if (style == CUSTOM) return ownCustom();
        if ((style & CUSTOM_FLAG) != 0) return otherCustom(style & 0xFFFFFF);
        if (style < 0 || style >= NAMES.length) return null;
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

    /** Your own custom cape: ONE texture, repainted in place when the colour changes (dragging the picker makes no new textures). */
    private static Identifier ownCustom() {
        int colour = myColour();
        if (ownTexture != null && (colour == ownColour || !RenderSystem.isOnRenderThread())) return OWN_ID;
        if (!RenderSystem.isOnRenderThread()) return null;
        try {
            NativeImage img = draw(CUSTOM, colour);
            if (ownTexture == null) {
                ownTexture = new NativeImageBackedTexture(() -> "krovex_cape_custom", img);
                MinecraftClient.getInstance().getTextureManager().registerTexture(OWN_ID, ownTexture);
            } else {
                NativeImage into = ownTexture.getImage();
                if (into == null) { img.close(); return OWN_ID; }
                into.copyFrom(img);
                img.close();
                ownTexture.upload();
            }
            ownColour = colour;
            return OWN_ID;
        } catch (RuntimeException e) {
            return ownTexture != null ? OWN_ID : null;
        }
    }

    /** Another player's custom cape: one cached texture per colour, at most CUSTOM_CACHE of them. */
    private static Identifier otherCustom(int rgb) {
        if (!RenderSystem.isOnRenderThread()) return null;          // textures are only made / freed on the render thread
        var tm = MinecraftClient.getInstance().getTextureManager();
        long now = System.nanoTime();
        try {
            for (var it = DOOMED.iterator(); it.hasNext(); ) {
                Object[] d = it.next();
                if (now - (Long) d[1] > DESTROY_AFTER_NS) { tm.destroyTexture((Identifier) d[0]); it.remove(); }
            }
            Identifier have = CUSTOM_TEXTURES.get(rgb);
            if (have != null) return have;
            Identifier id = Identifier.of("krovex-client", String.format("capes/cape_c_%06x", rgb));
            DOOMED.removeIf(d -> id.equals(d[0]));                  // back in use: registering replaces the old one
            tm.registerTexture(id, new NativeImageBackedTexture(() -> "krovex_cape_custom", draw(CUSTOM, rgb)));
            CUSTOM_TEXTURES.put(rgb, id);
            while (CUSTOM_TEXTURES.size() > CUSTOM_CACHE) {
                var it = CUSTOM_TEXTURES.entrySet().iterator();
                Identifier old = it.next().getValue();
                it.remove();
                DOOMED.add(new Object[] {old, now});
            }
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
            case 6 -> { top = 0xFF9A3D; bottom = 0xE0407F; mark = 0xFFF6E6; }                  // sunset
            case 7 -> { top = 0x2EC4B6; bottom = 0x0B2A6B; mark = 0xE6FFFB; }                  // ocean
            case 8 -> { top = 0x6FCF5A; bottom = 0x0F3D1E; mark = 0xF2FFE8; }                  // forest
            case 9 -> { top = 0x2A0F4F; bottom = 0x05030F; mark = 0xFFFFFF; }                  // galaxy
            case 10 -> { top = 0x8A4FFF; bottom = 0x6D34E0; mark = 0xFFFFFF; }                 // stripes
            case 11 -> { top = 0xFFE27A; bottom = 0xC8920F; mark = 0x5A3A00; }                 // gold
            case 12 -> {                                                                       // custom: accent = the colour
                int lum = (((accent >> 16) & 255) * 299 + ((accent >> 8) & 255) * 587 + (accent & 255) * 114) / 1000;
                top = mix(accent, 0xFFFFFF, .18f);
                bottom = mix(accent, 0x000000, .5f);
                mark = lum > 170 ? 0x111111 : 0xFFFFFF;
            }
            default -> { top = 0xC4B5FD; bottom = 0x4C1D95; mark = 0xFFFFFF; }
        }
        NativeImage img = new NativeImage(64, 32, true);
        java.util.Random rnd = new java.util.Random(style * 31L + 7);
        for (int y = 0; y < 32; y++) for (int x = 0; x < 64; x++) {
            float t = Math.min(1f, Math.max(0f, (y - 1) / 16f));
            int c = mix(top, bottom, t);
            if (style == 2 && rnd.nextInt(14) == 0) c = mix(c, 0xFFFFFF, .7f);                 // stars
            if (style == 3) c = mix(c, 0x7CFFCB, (float) Math.max(0, Math.sin((x + y * .6) * .7)) * .25f);
            if (style == 6) c = mix(c, 0xFFE08A, (float) Math.max(0, 1 - Math.abs(y - 5) / 2.5) * .35f);   // sun band
            if (style == 7) c = mix(c, 0xB8FFF4, (float) Math.max(0, Math.sin(y * 1.25 + Math.sin(x * .9) * 1.2)) * .22f);
            if (style == 8) {                                                                  // leaves
                int r = rnd.nextInt(6);
                if (r == 0) c = mix(c, 0xB6F09A, .35f);
                else if (r == 1) c = mix(c, 0x0A2A14, .35f);
            }
            if (style == 9) {                                                                  // nebula + stars
                c = mix(c, 0xB44CFF, (float) Math.max(0, Math.sin(x * .55 + y * .35)) * .3f);
                int r = rnd.nextInt(12);
                if (r == 0) c = mix(c, 0xFFFFFF, .85f);
                else if (r == 1) c = mix(c, 0xFF9BE8, .45f);
            }
            if (style == 10 && Math.floorMod(x + y, 6) < 3) c = mix(0x241353, 0x12082E, t);    // diagonal bands
            if (style == 11) c = mix(c, 0xFFF6C8, (float) Math.max(0, Math.sin((x - y) * .8)) * .3f);       // sheen
            img.setColorArgb(x, y, 0xFF000000 | c);
        }
        // The outside face (what players behind you see) is the 10 x 16 region at (1,1), read upright from behind; it
        // gets a thin light hem and the K. The inside face (12,1) faces your back: plain and a little darker, no K
        // (a K there showed mirrored / upside down whenever the cape flipped up).
        for (int y = 1; y <= 16; y++) for (int x = 12; x < 22; x++) img.setColorArgb(x, y, 0xFF000000 | mix(img.getColorArgb(x, y) & 0xFFFFFF, 0, .25f));
        for (int i = 0; i < 10; i++) img.setColorArgb(1 + i, 16, 0xFF000000 | mix(bottom, mark, .35f));
        if (style == 11) {                                                                     // darker trim round the face
            for (int i = 0; i < 10; i++) { img.setColorArgb(1 + i, 1, 0xFF7A5200); img.setColorArgb(1 + i, 16, 0xFF7A5200); }
            for (int y = 1; y <= 16; y++) { img.setColorArgb(1, y, 0xFF7A5200); img.setColorArgb(10, y, 0xFF7A5200); }
        }
        for (int y = 0; y < 16; y++) for (int x = 0; x < 10; x++)
            if (K[y].charAt(x) == '#') img.setColorArgb(1 + x, 1 + y + 1, 0xFF000000 | mark);
        elytra(img);
        return img;
    }

    /**
     * The elytra part of the cape sheet (10 x 20 x 2 box at 22,0), like a vanilla cape has it: the wing shape and feather
     * shading come from the game's elytra picture (its see-through pixels stay see-through), the colours and the design
     * from the cape's outside face. Without it the whole box was filled, so the wings showed as two solid slabs.
     */
    private static void elytra(NativeImage img) {
        Identifier wings = Identifier.of("minecraft", "textures/entity/equipment/wings/elytra.png");
        try (java.io.InputStream in = MinecraftClient.getInstance().getResourceManager().open(wings);
             NativeImage shape = NativeImage.read(in)) {
            int sx = shape.getWidth() / 64, sy = shape.getHeight() / 32;   // high-resolution resource packs
            if (sx < 1 || sy < 1) return;
            int brightest = 1;
            for (int y = 0; y < 22; y++) for (int x = 22; x < 46; x++) {
                int p = shape.getColorArgb(x * sx, y * sy);
                if ((p >>> 24) > 0) brightest = Math.max(brightest, lum(p));
            }
            for (int y = 0; y < 22; y++) for (int x = 22; x < 46; x++) {
                int p = shape.getColorArgb(x * sx, y * sy);
                if ((p >>> 24) == 0) { img.setColorArgb(x, y, 0); continue; }
                // the column of the cape face this pixel takes: the two 10-wide wing faces show the whole design
                int cx = x >= 36 ? x - 36 : x >= 34 ? 9 : x >= 24 ? x - 24 : 0;
                int cy = y < 2 ? 0 : (y - 2) * 16 / 20;
                int colour = img.getColorArgb(1 + cx, 1 + cy) & 0xFFFFFF;
                float shade = 0.65f + 0.35f * lum(p) / brightest;
                img.setColorArgb(x, y, 0xFF000000 | mix(0x000000, colour, shade));
            }
        } catch (java.io.IOException | RuntimeException e) {
            // no elytra picture: the plain cape colours stay
        }
    }

    private static int lum(int argb) {
        return (((argb >> 16) & 255) * 299 + ((argb >> 8) & 255) * 587 + (argb & 255) * 114) / 1000;
    }
}
