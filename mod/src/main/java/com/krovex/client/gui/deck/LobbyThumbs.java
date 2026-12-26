package com.krovex.client.gui.deck;

import com.krovex.client.features.Capes;
import com.krovex.client.features.Outfits;
import com.krovex.client.features.SkyCloth;
import com.krovex.client.gui.deck.LobbyCloset.Cloth;
import com.krovex.client.gui.deck.LobbyCloset.Look;
import com.krovex.client.gui.deck.LobbyPics.Px;
import com.krovex.client.sky.SkyPreset;
import com.krovex.client.sky.SkyPresetStore;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The small pictures on the Wardrobe page: capes, wings, hats, pets, trails, skies and whole figures. */
final class LobbyThumbs {
    private LobbyThumbs() {}

    static final String I_NONE = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18ZM5.7 5.7l12.6 12.6", I_WINGS = "M12 8c-3-4-8-4-10-3 0 5 2 9 6 10l4-2 4 2c4-1 6-5 6-10-2-1-7-1-10 3v5",
            I_HAT = "M3 18h18M6 18V7c3-1.500 9-1.500 12 0v11M6 14h12", I_PET = "M12 12c-3 0-5 3-5 5.500 0 3 3 2.500 5 2.500s5 .5 5-2.500c0-2.500-2-5.500-5-5.500ZM6 11.500a1.500 2 0 1 0 0-4 1.500 2 0 0 0 0 4ZM18 11.500a1.500 2 0 1 0 0-4 1.500 2 0 0 0 0 4ZM10 8a1.500 2 0 1 0 0-4 1.500 2 0 0 0 0 4ZM14 8a1.500 2 0 1 0 0-4 1.500 2 0 0 0 0 4Z",
            I_TRAIL = "M12 3l1.600 4.400L18 9l-4.400 1.600L12 15l-1.600-4.400L6 9l4.400-1.600zM18.500 15l.8 2.200 2.200.8-2.200.8-.8 2.200-.8-2.200-2.200-.8 2.200-.8zM5 15.500l.6 1.900 1.900.6-1.900.6L5 20.500l-.6-1.900-1.900-.6 1.900-.6z";

    /** The game's own particle picture and colour of each trail, in the order of {@link Outfits#TRAIL_KEYS}; colour 0 = the theme's. */
    private static final String[] PARTICLE = {null, "generic_7", "heart", "flame", "note", "glitter_7", "generic_5", "bubble", "cherry_4", "glow", "big_smoke_4"};
    private static final int[] PARTICLE_RGB = {0, 0, 0xFFFFFF, 0xFFFFFF, 0x7BE04B, 0xFFE9A8, 0xEAF6FF, 0xFFFFFF, 0xFFFFFF, 0xBDF3FF, 0xFFFFFF};

    // ------------------------------------------------------------------ skies

    /** The skies a "Your sky" cape can show: {kind in lower case, name}. */
    static final List<String[]> SKIES = skies();

    private static List<String[]> skies() {
        List<String[]> out = new ArrayList<>();
        for (SkyPreset p : SkyPresetStore.builtins()) {
            String kind = p.kind().name().toLowerCase(Locale.ROOT);
            if (SkyCloth.index(kind) >= 0) out.add(new String[] {kind, p.name()});      // newer skies are not on capes until the cape server knows them
        }
        return out;
    }

    /** The entry for a saved kind; also a short form ("aurora" for "aurora_ribbons"). The first sky when it is unknown. */
    static String[] sky(String kind) {
        for (String[] s : SKIES) if (s[0].equals(kind)) return s;
        for (String[] s : SKIES) if (kind != null && s[0].startsWith(kind)) return s;
        return SKIES.getFirst();
    }

    static Px skyPixels(String kind) { return LobbyPics.get("sky:" + sky(kind)[0], () -> readSky(kind)); }

    /** Not on the render thread. */
    private static Px readSky(String kind) throws java.io.IOException {
        return LobbyPics.png(LobbyThumbs.class.getResourceAsStream("/assets/krovex-client/textures/sky_preview/" + sky(kind)[0] + ".png"));
    }

    static void sky(String kind, float x, float y, float w, float h, float r) {
        if (!LobbyPics.draw("sky:" + sky(kind)[0], () -> readSky(kind), x, y, w, h, r)) DeckGfx.box(x, y, w, h, r, DeckControls.solid(LobbyKit.white(.08)), 0, 0);
    }

    // ------------------------------------------------------------------ cosmetics

    static boolean skyCape(int style) { return style >= 0 && style < Capes.KEYS.length && "sky".equals(Capes.KEYS[style]); }
    /** Whether something it wears has the theme colour (capes have their own key). */
    static boolean themed(Look l) { return l.wings() > 0 && "theme".equals(Outfits.WING_KEYS[l.wings()]) || l.pet() > 0 && "minik".equals(Outfits.PET_KEYS[l.pet()]); }
    static boolean skyWings(int style) { return style > 0 && style < Outfits.WING_KEYS.length && "sky".equals(Outfits.WING_KEYS[style]); }

    /** The cape hanging straight, as others see it; ({@code cx}, {@code cy}) = its middle. */
    static void cape(LobbyCloset c, int style, int colour, String sky, float cx, float cy, float h) {
        float w = h * 10 / 16, x = cx - w / 2, y = cy - h / 2;
        if (skyCape(style)) { sky(sky, x, y, w, h, 4); return; }
        Cloth cloth = c.cape(style, colour);
        if (cloth == null || !LobbyPics.draw(cloth.key(), () -> front(cloth.argb()), x, y, w, h, 4))
            DeckGfx.icon(LobbyKit.I_CAPE, cx - 11, cy - 11, 22, 1.7f, LobbyKit.MUTED);
    }

    /** The side of a cape picture that others see. */
    private static Px front(int[] cape) {
        int k = LobbyFigures.fine(cape), w = 10 * k, h = 16 * k;
        int[] out = new int[w * h];
        for (int y = 0; y < h; y++) System.arraycopy(cape, (y + k) * 64 * k + k, out, y * w, w);
        return new Px(w, h, out);
    }

    static void wings(LobbyCloset c, int style, String sky, float cx, float cy, float size) {
        boolean through = skyWings(style);
        picture("wings:" + style, String.valueOf(through ? sky(sky)[0] : "theme".equals(Outfits.WING_KEYS[style]) ? c.accent() : 0), I_WINGS,
                () -> LobbyFigures.wingsPicture(style, through ? readSky(sky) : null, 200, 200), cx, cy, size);
    }

    static void hat(LobbyCloset c, int style, float cx, float cy, float size) {
        picture("hat:" + style, "", I_HAT, () -> LobbyFigures.hatPicture(style, 160, 160), cx, cy, size);
    }

    static void pet(LobbyCloset c, int style, float cx, float cy, float size) {
        picture("pet:" + style, String.valueOf("minik".equals(Outfits.PET_KEYS[style]) ? c.accent() : 0), I_PET, () -> LobbyFigures.petPicture(style, 160, 160), cx, cy, size);
    }

    /** The last finished picture of a card. */
    private static final java.util.Map<String, String> LAST = new java.util.HashMap<>();

    /** While the picture in a new colour (RGB wave) is made, the one before stays. */
    private static boolean steady(String card, String colour, java.util.concurrent.Callable<Px> load, float x, float y, float size) {
        String key = card + ":" + colour, before = LAST.get(card);
        if (LobbyPics.draw(key, load, x, y, size, size, 0)) { LAST.put(card, key); return true; }
        return before != null && !before.equals(key) && LobbyPics.draw(before, null, x, y, size, size, 0);
    }

    private static void picture(String card, String colour, String icon, java.util.concurrent.Callable<Px> load, float cx, float cy, float size) {
        if (!steady(card, colour, load, cx - size / 2, cy - size / 2, size)) DeckGfx.icon(icon, cx - 11, cy - 11, 22, 1.7f, LobbyKit.MUTED);
    }

    /** Three of the trail's particles, getting smaller. */
    static void trail(LobbyCloset c, int style, float cx, float cy, float size) {
        String file = style > 0 && style < PARTICLE.length ? PARTICLE[style] : null;
        if (file == null) { DeckGfx.icon(I_TRAIL, cx - 11, cy - 11, 22, 1.7f, LobbyKit.MUTED); return; }
        int rgb = PARTICLE_RGB[style] == 0 ? c.accent() : PARTICLE_RGB[style];
        float[][] at = {{.16f, -.12f, .62f}, {-.20f, .16f, .42f}, {-.40f, .36f, .26f}};
        for (float[] a : at) {
            float s = size * a[2], x = cx + size * a[0] - s / 2, y = cy + size * a[1] - s / 2;
            steady("trail:" + file, String.valueOf(rgb), () -> tint(LobbyPics.png(LobbyThumbs.class.getResourceAsStream("/assets/minecraft/textures/particle/" + file + ".png")), rgb), x, y, s);
        }
    }

    /** Your own skin doing the emote. */
    static void emote(LobbyCloset c, int index, float cx, float cy, float size) {
        LobbyCloset.Me me = c.me();
        if (me == null || !LobbyPics.draw("emote:" + me.skin().key() + me.slim() + index, () -> LobbyFigures.emotePicture(me.skin().argb(), me.slim(), index, 260), cx - size / 2, cy - size / 2, size, size, 0))
            DeckGfx.icon(LobbyKit.I_SMILE, cx - 11, cy - 11, 22, 1.7f, LobbyKit.MUTED);
    }

    private static Px tint(Px p, int rgb) {
        int[] out = p.argb().clone();
        for (int i = 0; i < out.length; i++) {
            int c = out[i];
            out[i] = c & 0xFF000000 | (c >> 16 & 255) * (rgb >> 16 & 255) / 255 << 16 | (c >> 8 & 255) * (rgb >> 8 & 255) / 255 << 8 | (c & 255) * (rgb & 255) / 255;
        }
        return new Px(p.w(), p.h(), out);
    }

    // ------------------------------------------------------------------ figures

    /** A whole figure in the box, feet near its bottom. {@code look} = what it wears, or null for the skin alone. */
    static void person(LobbyCloset c, Cloth skin, boolean slim, Look look, float yaw, float x, float y, float w, float h) {
        if (skin == null) { silhouette(x, y, w, h); return; }
        Look l = look == null ? Look.NOTHING : look;
        boolean sky = skyCape(l.cape()) || skyWings(l.wings());
        Cloth cape = l.cape() < 0 || skyCape(l.cape()) ? null : c.cape(l.cape(), l.colour());
        if (l.cape() >= 0 && !skyCape(l.cape()) && cape == null) { silhouette(x, y, w, h); return; }
        String key = "fig:" + skin.key() + slim + "|" + (cape == null ? "" : cape.key()) + (sky ? sky(l.sky())[0] + l.cape() : "") + "|" + l.wings() + "|" + l.hat() + "|" + l.pet()
                + "|" + (themed(l) ? c.accent() : 0) + "|" + yaw + "|" + Math.round(w * 100 / h);
        int ph = 340, pw = Math.round(ph * w / h);
        if (!LobbyPics.draw(key, () -> {
            Px through = sky ? readSky(l.sky()) : null;
            int[] back = skyCape(l.cape()) ? skyCloth(through) : cape == null ? null : cape.argb();
            return LobbyFigures.person(new LobbyFigures.Wearing(skin.argb(), slim, back, l.wings(), l.hat(), l.pet(), through), yaw, pw, ph);
        }, x, y, w, h, 0)) silhouette(x, y, w, h);
    }

    private static void silhouette(float x, float y, float w, float h) {
        float s = Math.min(w, h) * .5f;
        DeckGfx.icon(LobbyKit.I_PERSON, x + (w - s) / 2, y + (h - s) / 2, s, 1.4f, LobbyKit.white(.16));
    }

    /** A cape picture cut out of a sky, 12 times as fine as other capes. */
    static int[] skyCloth(Px sky) {
        int k = 12;
        int[] out = new int[64 * k * 32 * k];
        for (int y = 0; y < 17 * k; y++) for (int x = 0; x < 22 * k; x++) {
            int qx = (int) ((.35 + .3 * (x % (11 * k)) / (10.0 * k)) * sky.w()), qy = Math.min(sky.h() - 1, (int) (.8 * Math.max(0, y - k) / (15.0 * k) * (sky.h() - 1)));
            out[y * 64 * k + x] = 0xFF000000 | sky.argb()[qy * sky.w() + qx];
        }
        return out;
    }
}
