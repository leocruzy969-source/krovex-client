package com.krovex.client.gui.kx;

import com.krovex.client.KrovexClientMod;
import com.krovex.theme.ThemePresets;
import com.krovex.theme.json.Json;
import net.minecraft.client.MinecraftClient;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * The shipped default setup: the author's own settings (modules + options + HUD opacity, PvP HUD layout, sky, menu theme,
 * HUD theme, Color Grading), stored as a settings snapshot in {@code assets/krovex-client/default-setup.json} and applied
 * ONCE on a brand-new instance (no modules.json before this start), through the same code as a pasted share code.
 * Existing installs are never touched.
 */
public final class DefaultSetup {
    /** The author's HUD theme: Krovex Purple with the Poppins font. */
    static final String THEME_ID = "custom-builtin-krovex-purple";

    private static boolean pending;

    private DefaultSetup() {}

    /** Called from onInitializeClient with whether a Krovex config existed before this start. */
    private static boolean cleaned;

    public static void schedule(boolean hadConfig) { pending = !hadConfig; }

    /** Called every client tick; applies once, after the game options (keybinds) exist. */
    public static void tick(MinecraftClient client) {
        if (!cleaned) { cleaned = true; com.krovex.client.gui.kx.menu.ThemePage.cleanUpEdited(); }
        if (!pending || client.options == null) return;
        pending = false;
        try (InputStream in = DefaultSetup.class.getResourceAsStream("/assets/krovex-client/default-setup.json")) {
            if (in == null) return;
            Map<String, Object> snap = Json.parseObject(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            var themes = KrovexClientMod.themeStore();
            KxSnapshot.apply(snap);
            // the author's HUD look = the Krovex Purple preset itself + Poppins as the picked font (no "(edited)" copy)
            if (themes != null) themes.setActiveThemeId(ThemePresets.krovexPurple().id());
            KxPrefs p = KxPrefs.get();
            p.hudFont = "Poppins";
            p.save();
            com.krovex.client.gui.KrovexFontRegistry.invalidate();
        } catch (Exception error) {
            org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Default setup could not be applied", error);
        }
    }
}
