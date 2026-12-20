package com.krovex.client.features;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.menu.ModuleSpecs;
import com.krovex.client.modules.ModuleState;
import com.krovex.client.visuals.GameView;
import com.krovex.client.visuals.SpritePaint;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.util.Identifier;

import java.util.Arrays;
import java.util.List;

/**
 * Heart and Hunger Colours. The heart and food pictures are repainted inside the game's GUI atlas ({@link SpritePaint}), so
 * half, blinking and hardcore icons, resource packs and every mod that draws the normal hearts keep working. Only the
 * coloured pixels change: dark edges stay dark and the white shine stays white. Poison, wither and frozen hearts and the
 * Hunger effect's food are other pictures and are never touched.
 */
public final class HeartColours {
    private HeartColours() {}

    public static final String ID = "heart-hunger";

    /** The line under the module's preview. */
    public static final String NOTE = "Poison, wither and frozen hearts and the Hunger effect keep their own look, so you can still tell them apart. "
            + "Works with resource packs. With the Saturation module on, its outline is drawn over the coloured hunger bar.";

    /** Saved as an index: never reorder. */
    private static final String[] COLOURS = ModuleColour.withCustom("Theme", "Red", "Pink", "Purple", "Blue", "Cyan", "Green", "Yellow", "Orange", "White", "Black");
    private static final int[] RGB = {-1, 0xFF1313, 0xFF5FB8, 0xA24BFF, 0x3B6BFF, 0x27D8F5, 0x35E05A, 0xFFDC2E, 0xFF8A1F, 0xF2F2F2, 0x2A2A30};

    private static final String[] KINDS = {"full", "full_blinking", "half", "half_blinking",
            "hardcore_full", "hardcore_full_blinking", "hardcore_half", "hardcore_half_blinking"};
    private static final Identifier[][] SETS = {hearts(""), hearts("absorbing_"),
            {Identifier.ofVanilla("hud/food_full"), Identifier.ofVanilla("hud/food_half")}};
    private static final int HEART = 0, ABSORB = 1, FOOD = 2, ORIGINAL = -1;
    private static final int[] applied = {ORIGINAL, ORIGINAL, ORIGINAL};
    private static Object stamp;
    private static boolean failed;

    private static Identifier[] hearts(String prefix) {
        Identifier[] out = new Identifier[KINDS.length];
        for (int i = 0; i < out.length; i++) out[i] = Identifier.ofVanilla("hud/heart/" + prefix + KINDS[i]);
        return out;
    }

    /** The module's settings, in order. */
    public static void controls(List<ModuleSpecs.Control> l) {
        l.add(new ModuleSpecs.Flag("Colour the hearts", "hearts", true));
        l.add(new ModuleSpecs.Pick("Heart colour", "heartcolour", COLOURS));
        l.add(new ModuleSpecs.CustomColour("heartcustom", "heartcolour", COLOURS.length - 1));
        l.add(new ModuleSpecs.Flag("Colour by health (green to red)", "byhealth", false));
        l.add(new ModuleSpecs.Flag("Also colour absorption hearts", "absorb", false));
        l.add(new ModuleSpecs.Flag("Colour the hunger bar", "hunger", true));
        l.add(new ModuleSpecs.Pick("Hunger colour", "foodcolour", COLOURS));
        l.add(new ModuleSpecs.CustomColour("foodcustom", "foodcolour", COLOURS.length - 1));
        l.add(new ModuleSpecs.Flag("Saturation outline in a matching colour", "matchsat", true));
    }

    /** Once at start (after the keys of the modules). */
    public static void register() {
    }

    private static int colour(String key, String custom) {
        int i = (int) Math.clamp(Math.round(Features.value(ID, key, 0)), 0, COLOURS.length - 1);
        if (ModuleColour.isCustom(COLOURS, i)) return (int) Math.round(Features.value(ID, custom, ModuleColour.DEF)) & 0xFFFFFF;
        return RGB[i] < 0 ? Features.accent() & 0xFFFFFF : RGB[i];
    }

    private static int foodColour() { return colour("foodcolour", "foodcustom"); }

    /** The colour of the Saturation module's outline on the hunger bar: {@code normal} unless it should match the hunger colour. */
    public static int saturationOutline(int normal) {
        if (failed || applied[FOOD] == ORIGINAL || !Features.on(ID) || !Features.flag(ID, "matchsat", true)) return normal;
        int c = foodColour();
        float light = ((c >> 16 & 255) * .3f + (c >> 8 & 255) * .59f + (c & 255) * .11f) / 255f;
        // always clearly apart from the food itself: lighter on normal colours, darker on very light ones
        return 0xFF000000 | (light < .72f ? PreviewKit.mix(c, 0xFFFFFF, .6f) : PreviewKit.mix(c, 0x000000, .55f));
    }

    /** Every client tick, also in menus. */
    public static void tick(MinecraftClient client) {
        if (failed) return;
        boolean on = Features.on(ID) && client.player != null;
        if (!on && applied[HEART] == ORIGINAL && applied[ABSORB] == ORIGINAL && applied[FOOD] == ORIGINAL) return;
        try {
            SpriteAtlasTexture atlas = SpritePaint.atlas(SpritePaint.GUI);
            if (atlas == null) return;
            Object now = SpritePaint.stamp(atlas);
            if (now != stamp) {                              // the atlas was rebuilt: the originals are back
                stamp = now;
                Arrays.fill(applied, ORIGINAL);
            }
            int heart = ORIGINAL, absorb = ORIGINAL, food = ORIGINAL;
            if (on && Features.flag(ID, "hearts", true)) {
                heart = colour("heartcolour", "heartcustom");
                if (Features.flag(ID, "byhealth", false)) {
                    float k = Math.clamp(client.player.getHealth() / Math.max(1f, client.player.getMaxHealth()), 0f, 1f);
                    heart = java.awt.Color.HSBtoRGB(k / 3f, .88f, .96f);
                }
                heart &= 0xFCFCFC;                           // RGB wave: not a repaint for every tiny step
                if (Features.flag(ID, "absorb", false)) absorb = PreviewKit.mix(heart, 0xFFFFFF, .45f);
            }
            if (on && Features.flag(ID, "hunger", true)) food = foodColour() & 0xFCFCFC;
            apply(atlas, HEART, heart);
            apply(atlas, ABSORB, absorb);
            apply(atlas, FOOD, food);
        } catch (ReflectiveOperationException | RuntimeException e) {
            failed = true;
            org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Heart and hunger colours disabled", e);
        }
    }

    private static void apply(SpriteAtlasTexture atlas, int set, int rgb) throws ReflectiveOperationException {
        if (applied[set] == rgb) return;
        for (Identifier id : SETS[set]) {
            Sprite sprite = SpritePaint.sprite(atlas, id);
            if (sprite == null) continue;
            if (rgb == ORIGINAL) { SpritePaint.restore(atlas, sprite); continue; }
            try (NativeImage image = recolour(SpritePaint.original(sprite), rgb)) {
                SpritePaint.write(atlas, sprite, new NativeImage[] {image});
            }
        }
        applied[set] = rgb;
    }

    /** A copy with its coloured pixels in {@code rgb}: shading kept, grey and white pixels (shine, bone) mostly as they are. */
    private static NativeImage recolour(NativeImage in, int rgb) {
        int w = in.getWidth(), h = in.getHeight();
        float brightest = .01f, richest = 0;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int p = in.getColorArgb(x, y);
            if (p >>> 24 == 0) continue;
            float s = saturation(p);
            richest = Math.max(richest, s);
            if (s > .3f) brightest = Math.max(brightest, value(p));
        }
        boolean grey = richest < .15f;                       // a black and white pack: colour all of it
        if (grey || brightest < .05f) brightest = 1;
        NativeImage out = new NativeImage(w, h, false);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int p = in.getColorArgb(x, y);
            if (p >>> 24 == 0) { out.setColorArgb(x, y, 0); continue; }
            float v = value(p), tint = grey ? 1 : (float) Math.min(1, Math.pow(saturation(p) / .5f, 1.3));
            int coloured = PreviewKit.mix(0, rgb, Math.min(1, v / brightest));
            int plain = Math.round(v * 255) * 0x010101;
            out.setColorArgb(x, y, p & 0xFF000000 | PreviewKit.mix(plain, coloured, tint));
        }
        return out;
    }

    private static float value(int p) { return Math.max(p >> 16 & 255, Math.max(p >> 8 & 255, p & 255)) / 255f; }

    private static float saturation(int p) {
        float hi = value(p), lo = Math.min(p >> 16 & 255, Math.min(p >> 8 & 255, p & 255)) / 255f;
        return hi <= 0 ? 0 : (hi - lo) / hi;
    }

    /** The preview box in the module's settings (only in a world; Kx units; clipped). */
    public static void preview(ModuleState s, float x, float y, float w, float h) {
        GameView.fill(x, y, w, h, 2.2f);
        Kx.rectRaw(x, y, w, h, 0, 0x59000000);
        MinecraftClient mc = MinecraftClient.getInstance();
        DrawContext c = Kx.c;
        var m = PreviewKit.at(x + w * .1f, y + h * .54f, Kx.px(w * .8f) / 81f);      // a bar of ten icons is 81 GUI pixels wide
        // sample bars made of the game's own pictures, so this is exactly what the HUD shows
        for (int i = 0; i < 10; i++) {
            icon(c, "hud/heart/container", i * 8, -13);
            if (i < 9) icon(c, i == 8 ? "hud/heart/half" : "hud/heart/full", i * 8, -13);
            if (i < 3) {
                icon(c, "hud/heart/container", i * 8, -23);
                icon(c, i == 2 ? "hud/heart/absorbing_half" : "hud/heart/absorbing_full", i * 8, -23);
            }
            int fx = 81 - i * 8 - 9;
            icon(c, "hud/food_empty", fx, 4);
            if (i < 9) icon(c, i == 8 ? "hud/food_half" : "hud/food_full", fx, 4);
        }
        if (Features.on("saturation") && Features.value("saturation", "style", 0) != 1 && mc.player != null) {
            float saturation = mc.player.getHungerManager().getSaturationLevel();
            SaturationBar.draw(c, saturation <= 0 ? 9 : saturation, 4, 81);
        }
        m.popMatrix();
        if (!s.enabled()) PreviewKit.note("Module is off", x, y);
    }

    private static void icon(DrawContext c, String path, int x, int y) {
        c.drawGuiTexture(RenderPipelines.GUI_TEXTURED, Identifier.ofVanilla(path), x, y, 9, 9);
    }
}
