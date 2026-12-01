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
    public static void schedule(boolean hadConfig) { pending = !hadConfig; }

    /** Called every client tick; applies once, after the game options (keybinds) exist. */
    public static void tick(MinecraftClient client) {
        if (!pending || client.options == null) return;
        pending = false;
        try (InputStream in = DefaultSetup.class.getResourceAsStream("/assets/krovex-client/default-setup.json")) {
            if (in == null) return;
            Map<String, Object> snap = Json.parseObject(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            var themes = KrovexClientMod.themeStore();
            if (themes != null && themes.findById(THEME_ID).isEmpty()) {
                themes.save(ThemePresets.krovexPurple().toBuilder().id(THEME_ID).name("Krovex Purple (edited)")
                        .fontFamily("Poppins").builtin(false).build());
            }
            KxSnapshot.apply(snap);
        } catch (Exception error) {
            org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Default setup could not be applied", error);
        }
    }
}
