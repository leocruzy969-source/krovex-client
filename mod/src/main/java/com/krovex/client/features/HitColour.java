package com.krovex.client.features;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;

/**
 * Hit Colour module. The flash on a hurt mob or player comes from the game's 16 x 16 "entity colour overlay" texture: its
 * top 8 rows are the hurt colour (vanilla 0xB2FF0000, red at 70%). This rewrites those rows with the chosen colour and
 * strength whenever the setting changes, and puts vanilla's red back when the module is switched off. No mixin needed.
 */
public final class HitColour {
    private HitColour() {}

    /** "Custom" is appended last (ModuleColour): saved indices never move. Shared by Hit Colour, Hitboxes, Block Overlay, Enchant Glint. */
    public static final String[] NAMES = ModuleColour.withCustom("Theme", "Red", "Orange", "Yellow", "Green", "Cyan", "Blue", "Pink", "White");
    private static final int[] RGB = {-1, 0xFF0000, 0xFF7A1A, 0xFFE03B, 0x3BFF6E, 0x3BE8FF, 0x3B6BFF, 0xFF4FC3, 0xFFFFFF};
    private static final int VANILLA = 0xB2FF0000;

    /** The RGB of colour {@code i} in NAMES (index 0 = Theme has no fixed colour and gives white here). */
    public static int rgb(int i) {
        return i <= 0 || i >= RGB.length ? 0xFFFFFF : RGB[i];
    }

    /**
     * Colour {@code i} of NAMES for module {@code moduleId}: 0 = the (bright) theme accent, the last entry = the module's
     * custom colour, otherwise the fixed colour. RGB, no alpha.
     */
    public static int colourFor(String moduleId, int i) {
        i = Math.clamp(i, 0, NAMES.length - 1);
        if (ModuleColour.isCustom(NAMES, i)) return ModuleColour.custom(moduleId);
        return RGB[i] < 0 ? Features.accentBright() & 0xFFFFFF : RGB[i];
    }
    private static int applied = VANILLA;
    private static java.lang.reflect.Field textureField;

    public static void tick(MinecraftClient client) {
        if (client.gameRenderer == null) return;
        int want = VANILLA;
        if (Features.on("hit-colour")) {
            int rgb = colourFor("hit-colour", (int) Math.round(Features.value("hit-colour", "colour", 0)));
            int a = Math.round((float) Math.clamp(Features.value("hit-colour", "strength", .7), .1, 1) * 255);
            want = a << 24 | rgb;
        }
        if (want == applied) return;
        try {
            NativeImageBackedTexture texture = texture(client.gameRenderer.getOverlayTexture());
            NativeImage image = texture == null ? null : texture.getImage();
            if (image == null) return;
            for (int y = 0; y < 8; y++) for (int x = 0; x < 16; x++) image.setColorArgb(x, y, want);
            texture.upload();
            applied = want;
        } catch (RuntimeException | ReflectiveOperationException e) {
            applied = want;               // don't retry every tick
        }
    }

    /** True while the armor of a hurt entity is being drawn (set by KrovexArmorHitMixin). */
    public static boolean armorHurt;

    /**
     * Armor is drawn with a pipeline that ignores the hurt overlay (NO_OVERLAY), so the flash is applied by tinting the
     * armor's colour toward the hit colour instead.
     */
    public static int armorTint(int argb) {
        if (!armorHurt || !Features.on("hit-colour")) return argb;
        int rgb = colourFor("hit-colour", (int) Math.round(Features.value("hit-colour", "colour", 0)));
        float s = (float) Math.clamp(Features.value("hit-colour", "strength", .7), .1, 1) * .8f;
        int out = argb & 0xFF000000;
        for (int sh = 0; sh <= 16; sh += 8) {
            float t = (rgb >> sh & 0xFF) / 255f, ch = (argb >> sh & 0xFF) / 255f;
            out |= Math.round(Math.clamp(ch * (1 - s * (1 - t)), 0f, 1f) * 255) << sh;
        }
        return out;
    }

    private static NativeImageBackedTexture texture(OverlayTexture overlay) throws ReflectiveOperationException {
        if (textureField == null) {
            for (var f : OverlayTexture.class.getDeclaredFields()) {
                if (NativeImageBackedTexture.class.isAssignableFrom(f.getType())) { f.setAccessible(true); textureField = f; break; }
            }
            if (textureField == null) return null;
        }
        return (NativeImageBackedTexture) textureField.get(overlay);
    }
}
