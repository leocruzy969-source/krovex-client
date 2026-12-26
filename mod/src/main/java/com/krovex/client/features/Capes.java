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
 * Krovex cape server (CapeSync), so Krovex players see each other's capes. Style 12 (CUSTOM) is a custom colour
 * (module value "capecolour"); it is shared as "custom-rrggbb". Style 25 (SKY) shows a Krovex sky (module value "sky",
 * see SkyCloth); it is shared as "sky-" + the sky's name. Style 26 (FIRE) and 27 (CAT) are pictures in
 * textures/capes: a loop of blue fire whose end has see-through gaps, and a kitten 8 times as fine as the other capes.
 */
public final class Capes {
    private Capes() {}

    /** Append only: saved settings store the index. Index 12 (CUSTOM) is the custom-colour cape. */
    public static final String[] NAMES = {"Krovex Purple", "Theme colour", "Midnight", "Aurora", "Ember", "Monochrome",
            "Sunset", "Ocean", "Forest", "Galaxy", "Stripes", "Gold", "Custom colour",
            "Nightfall", "Sakura", "Obsidian", "Arctic", "Neon", "Royal",
            "Starfall", "Flow", "Pulse",
            "Plasma", "Lava Lamp", "Voltage",
            "Your sky",
            "Fire Cape", "Cat Cape"};
    /** The names the cape server stores (same order as NAMES). The custom cape travels as "custom-rrggbb". */
    public static final String[] KEYS = {"purple", "theme", "midnight", "aurora", "ember", "mono",
            "sunset", "ocean", "forest", "galaxy", "stripes", "gold", "custom",
            "nightfall", "sakura", "obsidian", "arctic", "neon", "royal",
            "starfall", "flow", "pulse",
            "plasma", "lavalamp", "voltage",
            "sky",
            "fire", "cat"};
    /**
     * Animated capes (Starfall, Flow, Pulse, then the shader capes): styles FIRST_ANIMATED .. SKY - 1. Each has
     * ONE texture that is repainted in place ANIM_FPS (shader capes SHADER_FPS) times a second, and only while something
     * asks for it (a player wearing it is drawn, or the Cosmetics page shows its card). Every player wearing one shares
     * that texture, so others' animate too.
     */
    public static final int FIRST_ANIMATED = 19;
    /** "Shader" capes (Plasma, Lava Lamp, Voltage): animated capes whose whole surface is a moving, glowing pattern. */
    public static final int FIRST_SHADER = 22;
    /** Index of the "Your sky" cape. Fixed: capes added later come after it. */
    public static final int SKY = 25;
    /** The Fire Cape: FIRE_FRAMES pictures of 10 x 16 side by side, FIRE_FPS a second, see-through between the flames. */
    public static final int FIRE = 26;
    private static final int FIRE_FPS = 16, FIRE_FRAMES = 32;
    /** The Cat Cape: one picture of the outside, CAT_FINE times as fine as a normal cape. */
    public static final int CAT = 27;
    private static final int CAT_FINE = 8;
    /** Colour under the see-through pixels: shown by anything that draws capes solid (elytra, cape mods). */
    private static final int UNDER_FIRE = 0x07204F;
    /** The last pixel of a cape sheet with real holes. Other capes are always solid, also where their file is see-through. */
    private static final int HOLES = 0x00F1AE01;
    private static int[] fire;
    /** Another player's sky cape as a style number: SKY_FLAG | index into SkyCloth.KINDS (never saved, never an index). */
    public static final int SKY_FLAG = 0x2000000;
    private static final int ANIM_FPS = 10;
    private static final int SHADER_FPS = 20;
    private static final NativeImageBackedTexture[] ANIM = new NativeImageBackedTexture[SKY - FIRST_ANIMATED + 1];
    private static final long[] ANIM_FRAME = new long[SKY - FIRST_ANIMATED + 1];
    // the elytra picture's shape, kept so animated capes do not open the resource 30 times a second
    private static int[] elytraShape;
    private static long elytraRead;
    /** Index of the custom-colour cape (colour = module value "capecolour" on "capes"). Fixed: capes after it were appended later. */
    public static final int CUSTOM = 12;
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

    /** The sky your "Your sky" cape and wings show: a name from SkyCloth.KINDS, e.g. "aurora_ribbons" (module value "sky"). */
    public static String skyKind() { return SkyCloth.KINDS[mySky()]; }

    /** Picks that sky and saves it; a name that is not a Krovex sky changes nothing. */
    public static void skyKind(String kind) {
        int i = SkyCloth.index(kind);
        var store = com.krovex.client.KrovexClientMod.moduleStateStore();
        if (i < 0 || store == null || i == mySky()) return;
        store.stateFor("capes").setValue("sky", i);
        store.save();
    }

    /** The same as an index into SkyCloth.KINDS. */
    public static int mySky() { return (int) Math.clamp(Math.round(Features.value("capes", "sky", SkyCloth.DEFAULT)), 0, SkyCloth.KINDS.length - 1); }

    /** The sky a style shows (index into SkyCloth.KINDS), -1 for the other capes. */
    public static int skyOf(int style) {
        if (style == SKY) return mySky();
        int kind = style < 0 || (style & SKY_FLAG) == 0 ? -1 : style & 0xFFFF;
        return kind < SkyCloth.KINDS.length ? kind : -1;
    }

    /** What a style is called on a page: also for other players' custom and sky capes; "None" for no cape. */
    public static String nameOf(int style) {
        int sky = skyOf(style);
        if (sky >= 0) return "Sky: " + SkyCloth.name(sky);
        if (style >= 0 && (style & CUSTOM_FLAG) != 0) return NAMES[CUSTOM];
        return style >= 0 && style < NAMES.length ? NAMES[style] : "None";
    }

    /** The name the cape server gets for your cape. */
    public static String wireName() {
        int style = myStyle();
        return style == CUSTOM ? String.format("custom-%06x", myColour()) : style == SKY ? "sky-" + skyKind() : KEYS[style];
    }

    /**
     * The style number for a cape name from the server: an index into KEYS, CUSTOM_FLAG | rgb for "custom-rrggbb",
     * SKY_FLAG | sky for "sky-name", -1 for anything else (unknown names and skies are ignored).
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
        if (key.startsWith("sky")) {
            int sky = key.startsWith("sky-") ? SkyCloth.index(key.substring(4)) : -1;
            return sky < 0 ? -1 : SKY_FLAG | sky;
        }
        for (int i = 0; i < KEYS.length; i++) if (KEYS[i].equals(key)) return i;
        return -1;
    }

    /** Your own cape (module on). */
    public static SkinTextures apply(SkinTextures skin) {
        if (!Features.on("capes")) return skin;
        return apply(skin, myStyle());
    }

    /** {@code skin} with Krovex cape {@code style} (an index, CUSTOM_FLAG | rgb or SKY_FLAG | sky). */
    public static SkinTextures apply(SkinTextures skin, int style) {
        if (style < 0) return skin;
        Identifier id = texture(style);
        if (id == null) return skin;
        AssetInfo.TextureAssetInfo asset = new AssetInfo.TextureAssetInfo(id, id);
        return new SkinTextures(skin.body(), asset, asset, skin.model(), skin.secure());   // elytra wears it too
    }

    /**
     * The cape texture for {@code style} (64 x 32; outside face at 1,1, inside at 12,1, each 10 x 16); null if it
     * could not be made. {@code style} = index into NAMES (CUSTOM = your own colour), CUSTOM_FLAG | rgb or SKY_FLAG | sky.
     * The sky capes' picture is 1024 x 512 (the same layout, 16 times as fine) and repainted up to 12 times a second.
     */
    public static Identifier texture(int style) {
        if (skyOf(style) >= 0) return SkyCloth.texture(skyOf(style), style == SKY);
        if (style == CUSTOM) return ownCustom();
        if ((style & CUSTOM_FLAG) != 0) return otherCustom(style & 0xFFFFFF);
        if (style < 0 || style >= NAMES.length) return null;
        if (animated(style)) return animatedTexture(style);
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

    /** True for the animated capes (Starfall, Flow, Pulse, the shader capes and Fire). */
    public static boolean animated(int style) { return style >= FIRST_ANIMATED && style < SKY || style == FIRE; }

    /** Whether this cape texture has holes one must see through (the Fire Cape): it cannot be drawn solid. */
    public static boolean seeThrough(Identifier cape) { return cape.getPath().equals("capes/cape_anim_" + FIRE); }

    /** The same for the pixels of a cape sheet. */
    public static boolean seeThrough(int[] argb, int w, int h) { return w == 64 && h == 32 && argb[w * h - 1] == HOLES; }

    /**
     * An animated cape: one texture per style, repainted in place (same image, re-uploaded) when the frame number moves
     * on. Asked for every time a player wearing it is drawn, so it only animates while one is in view.
     */
    private static Identifier animatedTexture(int style) {
        int k = style == FIRE ? SKY - FIRST_ANIMATED : style - FIRST_ANIMATED;
        Identifier id = Identifier.of("krovex-client", "capes/cape_anim_" + style);
        int fps = style == FIRE ? FIRE_FPS : style >= FIRST_SHADER ? SHADER_FPS : ANIM_FPS;
        long frame = System.nanoTime() / (1_000_000_000L / fps);
        boolean render = RenderSystem.isOnRenderThread();
        if (ANIM[k] != null && (frame == ANIM_FRAME[k] || !render)) return id;
        if (!render) return null;
        try {
            float t = (float) ((frame % 1_000_000L) / (double) fps);
            if (ANIM[k] == null) {
                ANIM[k] = new NativeImageBackedTexture(() -> "krovex_cape_anim", draw(style, 0, t));
                MinecraftClient.getInstance().getTextureManager().registerTexture(id, ANIM[k]);
            } else {
                NativeImage into = ANIM[k].getImage();
                if (into == null) return id;
                paint(into, style, 0, t);
                ANIM[k].upload();
            }
            ANIM_FRAME[k] = frame;
            return id;
        } catch (RuntimeException e) {
            return ANIM[k] != null ? id : null;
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

    private static NativeImage draw(int style, int accent) { return draw(style, accent, 0); }

    /** A new 64 x 32 cape picture; {@code t} = seconds into the animation (animated capes only). */
    private static NativeImage draw(int style, int accent, float t) {
        int k = style == CAT ? CAT_FINE : 1;
        NativeImage img = new NativeImage(64 * k, 32 * k, true);
        try {
            if (style == CAT) cat(img);
            else paint(img, style, accent, t);
        } catch (RuntimeException e) {
            img.close();
            throw e;
        }
        return img;
    }

    /** Paints cape {@code style} over every pixel of {@code img} (64 x 32). */
    private static void paint(NativeImage img, int style, int accent, float time) {
        if (style == FIRE) { fire(img, Math.floorMod(Math.round(time * FIRE_FPS), FIRE_FRAMES)); return; }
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
            case 13 -> { top = 0x171A2C; bottom = 0x0B0D16; mark = 0xC4B5FD; }                 // nightfall
            case 14 -> { top = 0xFF9EC4; bottom = 0x5A1A3A; mark = 0xFFF0F6; }                 // sakura
            case 15 -> { top = 0x0E0E10; bottom = 0x1E0E0E; mark = 0xFF3B30; }                 // obsidian
            case 16 -> { top = 0xEEF9FF; bottom = 0x74C6FF; mark = 0x0E1722; }                 // arctic
            case 17 -> { top = 0x140A1C; bottom = 0x060208; mark = 0xFF3DDB; }                 // neon
            case 18 -> { top = 0x1E3A8A; bottom = 0x0A1433; mark = 0xFFC53D; }                 // royal
            case 19 -> { top = 0x0B1236; bottom = 0x1C0B36; mark = 0xFFD98A; }                 // starfall
            case 20 -> { top = 0xFF4FD8; bottom = 0x3D1A8A; mark = 0xFFFFFF; }                 // flow (the gradient is replaced)
            case 21 -> {                                                                       // pulse: the K glows
                float p = .5f + .5f * (float) Math.sin(time * 2 * Math.PI * .7);
                top = mix(0x24104F, 0x3A1A78, p);
                bottom = 0x0A0618;
                mark = mix(0xB98CFF, 0xFFFFFF, p);
            }
            case 22 -> { top = 0x6A1BD6; bottom = 0x1A0638; mark = 0xFFFFFF; }                 // plasma (pattern replaces it)
            case 23 -> { top = 0x2A0612; bottom = 0x4A0C0A; mark = 0xFFF1D6; }                 // lava lamp
            case 24 -> { top = 0x0A1030; bottom = 0x02040E; mark = 0xE6FDFF; }                 // voltage
            default -> { top = 0xC4B5FD; bottom = 0x4C1D95; mark = 0xFFFFFF; }
        }
        float pulse = .5f + .5f * (float) Math.sin(time * 2 * Math.PI * .7);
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
            if (style == 13) {                                                                 // violet glow line + sparse stars
                c = mix(c, 0xA78BFA, (float) Math.max(0, 1 - Math.abs(y - 13) / 2.5) * .4f);
                if (rnd.nextInt(22) == 0) c = mix(c, 0xDFE4F5, .5f);
            }
            if (style == 14) {                                                                 // petals
                int r = rnd.nextInt(9);
                if (r == 0) c = mix(c, 0xFFD6E8, .55f);
                else if (r == 1) c = mix(c, 0x8C2E4A, .3f);
            }
            if (style == 15) {                                                                 // red glow from below + slash
                c = mix(c, 0xFF3B30, t * t * .45f);
                if (x >= 1 && x <= 10 && y >= 1 && y <= 16 && Math.abs((x - y * 0.6) - 3) < 0.8) c = mix(c, 0x8C1A14, .55f);   // dark slash, under the K
            }
            if (style == 16) {                                                                 // frost sheen + specks
                c = mix(c, 0xFFFFFF, (float) Math.max(0, Math.sin((x + y) * .9)) * .25f);
                if (rnd.nextInt(10) == 0) c = mix(c, 0xA8E6FF, .4f);
            }
            if (style == 17 && y % 3 == 0) c = mix(c, 0xFF3DDB, .22f);                         // scanlines
            if (style == 18) c = mix(c, 0x3B5BC8, (float) Math.max(0, Math.sin((x - y) * .8)) * .15f);     // sheen
            if (style == 19) c = starfall(c, x, y, time, rnd.nextInt(16));
            if (style == 20) {                                                                 // colours flowing diagonally
                float hue = (float) (x * .035 + y * .045 - time * .18);
                c = hsv(hue - (float) Math.floor(hue), .72f, .97f - .38f * t);
                c = mix(c, 0xFFFFFF, (float) Math.max(0, Math.sin((x + y) * .5 - time * 3.2)) * .12f);
            }
            if (style == 21) {                                                                 // light from behind the K
                float dx = (x - 5.5f) / 6f, dy = (y - 8f) / 9f;
                c = mix(c, 0x8A4FFF, Math.max(0, 1 - (float) Math.sqrt(dx * dx + dy * dy)) * (.12f + .3f * pulse));
            }
            if (style >= FIRST_SHADER) c = shader(style, x, y, time);
            img.setColorArgb(x, y, 0xFF000000 | c);
        }
        // The outside face (what players behind you see) is the 10 x 16 region at (1,1), read upright from behind; it
        // gets a thin light hem and the K. The inside face (12,1) faces your back: plain and a little darker, no K
        // (a K there showed mirrored / upside down whenever the cape flipped up).
        for (int y = 1; y <= 16; y++) for (int x = 12; x < 22; x++) img.setColorArgb(x, y, 0xFF000000 | mix(img.getColorArgb(x, y) & 0xFFFFFF, 0, .25f));
        for (int i = 0; i < 10; i++) img.setColorArgb(1 + i, 16, 0xFF000000 | mix(bottom, mark, .35f));
        int trim = style == 11 ? 0xFF7A5200 : style == 17 ? 0xFF8A1F78 : style == 18 ? 0xFF9C7A22 : 0;   // dimmer than the K so it stands out
        if (trim != 0) {                                                                       // trim round the face (gold / neon / royal)
            for (int i = 0; i < 10; i++) { img.setColorArgb(1 + i, 1, trim); img.setColorArgb(1 + i, 16, trim); }
            for (int y = 1; y <= 16; y++) { img.setColorArgb(1, y, trim); img.setColorArgb(10, y, trim); }
        }
        if (style == 21) {                                                                     // Pulse: a glow round the K
            for (int y = 0; y < 16; y++) for (int x = 0; x < 10; x++) {
                if (K[y].charAt(x) == '#') continue;
                int near = 9;
                for (int ky = Math.max(0, y - 2); ky <= Math.min(15, y + 2); ky++)
                    for (int kx = Math.max(0, x - 2); kx <= Math.min(9, x + 2); kx++)
                        if (K[ky].charAt(kx) == '#') near = Math.min(near, Math.max(Math.abs(kx - x), Math.abs(ky - y)));
                if (near > 2 || y + 2 > 16) continue;
                float k = near == 1 ? .22f + .5f * pulse : .08f + .24f * pulse;
                int px = 1 + x, py = 2 + y;
                img.setColorArgb(px, py, 0xFF000000 | mix(img.getColorArgb(px, py) & 0xFFFFFF, 0xB78CFF, k));
            }
        }
        if (style >= FIRST_SHADER) {                                                           // shader capes: a dark rim keeps the K readable
            for (int y = 0; y < 16; y++) for (int x = 0; x < 10; x++) {
                if (K[y].charAt(x) == '#' || y + 2 > 16) continue;
                boolean near = false;
                for (int ky = Math.max(0, y - 1); ky <= Math.min(15, y + 1) && !near; ky++)
                    for (int kx = Math.max(0, x - 1); kx <= Math.min(9, x + 1); kx++)
                        if (K[ky].charAt(kx) == '#') { near = true; break; }
                if (!near) continue;
                int px = 1 + x, py = 2 + y;
                img.setColorArgb(px, py, 0xFF000000 | mix(img.getColorArgb(px, py) & 0xFFFFFF, style == 23 ? 0x1E0306 : 0x000000, .55f));
            }
        }
        for (int y = 0; y < 16; y++) for (int x = 0; x < 10; x++)
            if (K[y].charAt(x) == '#') img.setColorArgb(1 + x, 1 + y + 1, 0xFF000000 | mark);
        elytra(img, 1);
    }

    /** One picture of the Fire Cape on the sheet; both sides, the edges and the rim have the same holes. */
    private static void fire(NativeImage img, int frame) {
        if (fire == null) fire = picture("fire", FIRE_FRAMES * 10, 16);
        for (int y = 0; y < 32; y++) for (int x = 0; x < 64; x++) img.setColorArgb(x, y, 0xFF000000 | UNDER_FIRE);
        for (int y = 0; y < 16; y++) for (int x = 0; x < 10; x++) {
            int p = fire[y * FIRE_FRAMES * 10 + frame * 10 + x];
            int c = p >>> 24 < 128 ? UNDER_FIRE : p | 0xFF000000;
            img.setColorArgb(1 + x, 1 + y, c);
            img.setColorArgb(21 - x, 1 + y, c >>> 24 == 0 ? c : 0xFF000000 | mix(c & 0xFFFFFF, 0, .25f));       // the inside, seen from the other way
            if (x == 0) img.setColorArgb(0, 1 + y, c);
            if (x == 9) img.setColorArgb(11, 1 + y, c);
            if (y == 0) img.setColorArgb(1 + x, 0, c);
            if (y == 15) img.setColorArgb(11 + x, 0, UNDER_FIRE);                                                // no flat rim under the tips
        }
        elytra(img, 1);
        img.setColorArgb(63, 31, HOLES);
    }

    /** The Cat Cape: its picture outside, the same pink cloth inside and round the edges. */
    private static void cat(NativeImage img) {
        int k = CAT_FINE, w = 10 * k, h = 16 * k;
        int[] cat = picture("cat", w, h);
        for (int y = 0; y < 32 * k; y++) for (int x = 0; x < 64 * k; x++) img.setColorArgb(x, y, 0xFF000000 | cloth(x, y));
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            img.setColorArgb(k + x, k + y, 0xFF000000 | cat[y * w + x]);
            img.setColorArgb(12 * k + x, k + y, 0xFF000000 | mix(cloth(x, y), 0, .22f));
        }
        elytra(img, k);
    }

    /** The cat's cloth: dusty pink with thin light stripes. */
    private static int cloth(int x, int y) { return Math.floorMod(x + y, 14) < 2 ? 0xEFD3CF : 0xE3BEBA; }

    /** The pixels (ARGB) of textures/capes/{@code name}.png; anything but a {@code w} x {@code h} picture is an error (no cape then). */
    private static int[] picture(String name, int w, int h) {
        try (java.io.InputStream in = Capes.class.getResourceAsStream("/assets/krovex-client/textures/capes/" + name + ".png");
             NativeImage p = NativeImage.read(java.util.Objects.requireNonNull(in, name))) {
            if (p.getWidth() != w || p.getHeight() != h) throw new IllegalStateException("cape picture " + name);
            return p.copyPixelsArgb();
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Starfall: faint fixed stars that twinkle, and shooting stars falling down the cape (two layers, slow and fast),
     * each with a short tail. Wraps every 16 px so the cape face (16 high) loops without a seam.
     */
    private static int starfall(int c, int x, int y, float time, int r) {
        if (r == 0) c = mix(c, 0xC9D6FF, .2f + .25f * (float) (.5 + .5 * Math.sin(time * 3 + x * 1.7 + y)));
        int fy = Math.floorMod(y - 1, 16);
        for (int layer = 0; layer < 2; layer++) {
            int h = x * 374761393 + layer * 668265263 + 12345;
            h = (h ^ (h >>> 13)) * 1274126177;
            h ^= h >>> 16;
            if (Math.floorMod(h, layer == 0 ? 2 : 3) != 0) continue;           // half / a third of the columns
            float speed = layer == 0 ? 2.2f + (h >>> 8 & 7) * .15f : 4.5f + (h >>> 12 & 7) * .3f;
            float head = ((h >>> 4 & 15) + time * speed) % 16f;
            float d = head - fy;
            if (d < 0) d += 16;                                               // how far above the head this pixel is
            float v = d < 1 ? 1 : Math.max(0, 1 - (d - 1) / (layer == 0 ? 1.8f : 3.2f)) * .55f;
            if (v > 0) c = mix(c, layer == 0 ? 0xBFD0FF : 0xFFFFFF, v * (layer == 0 ? .6f : .95f));
        }
        return c;
    }

    /**
     * The shader capes: one colour per sheet pixel, from smooth functions of position and time (no random noise), so
     * the surface flows like a live shader. Coordinates are taken per cape face (outside face x 1..10, inside face
     * x 12..21, both y 1..16) so the pattern sits on each face, not across the whole 64 px sheet.
     */
    static int shader(int style, int x, int y, float time) {
        double lx = x >= 12 && x < 23 ? x - 11 : x;                     // inside face: same pattern as the outside one
        double ly = y;
        double t = time;
        switch (style) {
            case 22 -> {                                                   // Plasma: interfering waves, violet to pink to cyan
                double u = lx / 5.0, v = ly / 5.0;
                double cx = 1.1 + Math.sin(t * .53) * 1.2, cy = 1.7 + Math.cos(t * .41) * 1.6;
                double a = Math.sin(u * 1.4 + t * 1.15) + Math.sin(v * 1.2 - t * .9)
                        + Math.sin((u + v) * 1.05 + t * .7)
                        + Math.sin(Math.sqrt((u - cx) * (u - cx) + (v - cy) * (v - cy)) * 2.6 - t * 1.7);
                double n = a * .125 + .5;                                  // 0..1
                double ph = n * 1.6 + t * .07;                             // the palette drifts slowly too
                ph -= Math.floor(ph);
                int c = ramp(ph, new int[] {0x1A0638, 0x5B16C9, 0xD62AD0, 0xFF5FA8, 0x3DD8FF, 0x2A3BD9, 0x1A0638});
                double glow = smooth(.78, 1.0, n);                         // hot crests
                return mix(c, 0xFFF2FF, (float) (glow * .55));
            }
            case 23 -> {                                                   // Lava Lamp: blobs rising through dark red wax
                double f = 0;
                for (int i = 0; i < 6; i++) {
                    double speed = 1.3 + i * .37;
                    double bx = 5.5 + Math.sin(t * (.35 + i * .07) + i * 2.1) * (2.4 + (i & 1));
                    double rise = (t * speed + i * 4.7) % 24.0;
                    double by = 19 - rise;                                 // from below the hem to above the top
                    double r = 1.6 + (i % 3) * .42 + Math.sin(t * .9 + i) * .2;
                    double dx = lx - bx, dy = (ly - by) * .85;
                    f += r * r / (dx * dx + dy * dy + .3);
                }
                double h = Math.clamp((ly - 1) / 16.0, 0, 1);
                int bg = mix(0x22040E, 0x4A0B08, (float) h);
                bg = mix(bg, 0xA8200E, (float) (smooth(.25, 1.05, f) * .6));      // glow round the blobs
                double body = smooth(1.0, 1.4, f);                         // soft blob edge
                int blob = mix(0xFF5A14, 0xFFD25A, (float) Math.clamp((f - 1.1) / 2.2, 0, 1));
                blob = mix(blob, 0xFFF4C8, (float) smooth(3.0, 6.0, f));   // white-hot cores
                return mix(bg, blob, (float) body);
            }
            default -> {                                                   // Voltage: neon wave lines rising, a pulse sweeping down
                double h = Math.clamp((ly - 1) / 16.0, 0, 1);
                int c = mix(0x0A1238, 0x03050F, (float) h);
                double pulseY = (t * 8.0) % 26.0 - 4.0;
                double band = Math.exp(-(ly - pulseY) * (ly - pulseY) / 5.0);
                c = mix(c, 0x1A36C8, (float) (band * .35));
                double scroll = t * 2.2;                                   // the lines drift up the cape
                int[] hues = {0x3DE7FF, 0x4F6BFF, 0xC85CFF};
                for (int k = -1; k < 6; k++) {
                    double base = k * 4.0 + 2.0 - (scroll % 4.0);
                    int line = Math.floorMod(k + (int) Math.floor(scroll / 4.0), 3);
                    double y0 = base + Math.sin(lx * .85 - t * 4.6 + line * 2.1) * 1.1
                            + Math.sin(lx * 1.9 + t * 7.3 + line) * .3;
                    double d = Math.abs(ly - y0);
                    double amp = .75 + .25 * Math.sin(t * 9.0 + line * 1.7) + band * .4;
                    c = add(c, hues[line], (Math.exp(-d * 1.2) * .35 + Math.exp(-d * d * 2.2) * 1.15) * amp);
                }
                return c;
            }
        }
    }

    /** {@code c} + {@code k} x {@code light}, per channel, capped at 255 (light adds up like a glow). */
    private static int add(int c, int light, double k) {
        int r = (int) Math.min(255, ((c >> 16) & 255) + ((light >> 16) & 255) * k);
        int g = (int) Math.min(255, ((c >> 8) & 255) + ((light >> 8) & 255) * k);
        int b = (int) Math.min(255, (c & 255) + (light & 255) * k);
        return r << 16 | g << 8 | b;
    }

    /** Hermite step from 0 at {@code a} to 1 at {@code b}. */
    private static double smooth(double a, double b, double x) {
        double k = Math.clamp((x - a) / (b - a), 0, 1);
        return k * k * (3 - 2 * k);
    }

    /** Colour at {@code p} (0..1) along evenly spaced stops. */
    private static int ramp(double p, int[] stops) {
        double s = Math.clamp(p, 0, 1) * (stops.length - 1);
        int i = Math.min(stops.length - 2, (int) s);
        double k = s - i;
        k = k * k * (3 - 2 * k);
        return mix(stops[i], stops[i + 1], (float) k);
    }

    /** Hue 0-1, saturation, value to 0xRRGGBB. */
    private static int hsv(float h, float s, float v) {
        float r = Math.abs(h * 6 - 3) - 1, g = 2 - Math.abs(h * 6 - 2), b = 2 - Math.abs(h * 6 - 4);
        r = v * (1 - s + s * Math.clamp(r, 0, 1));
        g = v * (1 - s + s * Math.clamp(g, 0, 1));
        b = v * (1 - s + s * Math.clamp(b, 0, 1));
        return Math.round(r * 255) << 16 | Math.round(g * 255) << 8 | Math.round(b * 255);
    }

    /**
     * The elytra part of the cape sheet (10 x 20 x 2 box at 22,0), like a vanilla cape has it: the wing shape and feather
     * shading come from the game's elytra picture (its see-through pixels stay see-through), the colours and the design
     * from the cape's outside face. Without it the whole box was filled, so the wings showed as two solid slabs.
     */
    private static void elytra(NativeImage img, int k) {
        int[] shape = elytraShape();
        if (shape == null) return;                                         // no elytra picture: the plain cape colours stay
        int brightest = 1;
        for (int p : shape) if ((p >>> 24) > 0) brightest = Math.max(brightest, lum(p));
        for (int y = 0; y < 22; y++) for (int x = 22; x < 46; x++) {
            int p = shape[y * 24 + x - 22];
            if ((p >>> 24) == 0) { fill(img, x * k, y * k, k, 0); continue; }
            // the column of the cape face this pixel takes: the two 10-wide wing faces show the whole design
            int cx = x >= 36 ? x - 36 : x >= 34 ? 9 : x >= 24 ? x - 24 : 0;
            int cy = y < 2 ? 0 : (y - 2) * 16 / 20;
            float shade = 0.65f + 0.35f * lum(p) / brightest;
            for (int j = 0; j < k; j++) for (int i = 0; i < k; i++) {              // finer capes keep their detail
                int fy = k == 1 ? cy : ((y < 2 ? 0 : y - 2) * k + j) * 16 / 20;
                int colour = img.getColorArgb((1 + cx) * k + i, k == 1 ? 1 + cy : k + fy) & 0xFFFFFF;
                img.setColorArgb(x * k + i, y * k + j, 0xFF000000 | mix(0x000000, colour, shade));
            }
        }
    }

    private static void fill(NativeImage img, int x, int y, int k, int argb) {
        for (int j = 0; j < k; j++) for (int i = 0; i < k; i++) img.setColorArgb(x + i, y + j, argb);
    }

    /**
     * The elytra area (24 x 22 at 22,0) of the game's elytra picture, read again at most every 20 s (resource packs can
     * change it; animated capes repaint 10 times a second and should not open the file each time). Null = no picture.
     */
    static int[] elytraShape() {
        long now = System.nanoTime();
        if (elytraRead != 0 && now - elytraRead < 20_000_000_000L) return elytraShape;
        elytraRead = now;
        int[] got = null;
        Identifier wings = Identifier.of("minecraft", "textures/entity/equipment/wings/elytra.png");
        try (java.io.InputStream in = MinecraftClient.getInstance().getResourceManager().open(wings);
             NativeImage shape = NativeImage.read(in)) {
            int sx = shape.getWidth() / 64, sy = shape.getHeight() / 32;   // high-resolution resource packs
            if (sx >= 1 && sy >= 1) {
                got = new int[24 * 22];
                for (int y = 0; y < 22; y++) for (int x = 22; x < 46; x++) got[y * 24 + x - 22] = shape.getColorArgb(x * sx, y * sy);
            }
        } catch (java.io.IOException | RuntimeException e) {
            got = null;
        }
        elytraShape = got;
        return got;
    }

    private static int lum(int argb) {
        return (((argb >> 16) & 255) * 299 + ((argb >> 8) & 255) * 587 + (argb & 255) * 114) / 1000;
    }
}
