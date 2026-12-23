package com.krovex.client.mods;

import com.krovex.client.mods.ModEntry.Update;
import java.net.URI;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/**
 * What the mod "Mod Menu" (modmenu, by its own authors) can tell when the player has it: which mods have a settings screen,
 * and which have an update. All by reflection, so nothing breaks without it or when it changes. Its update check is its own;
 * Krovex asks nobody.
 */
public final class ModMenuBridge {
    private ModMenuBridge() {}

    private static final String MAIN = "com.terraformersmc.modmenu.ModMenu";

    public static boolean installed() { return FabricLoader.getInstance().isModLoaded("modmenu"); }

    /** Render thread: Mod Menu asks the mods themselves. */
    public static boolean hasSettings(String id) {
        if (!installed()) return false;
        try {
            return Boolean.TRUE.equals(Class.forName(MAIN).getMethod("hasConfigScreen", String.class).invoke(null, id));
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            return false;
        }
    }

    /** The mod's own settings screen, or null when it cannot be opened. */
    public static Screen settings(String id, Screen parent) {
        try {
            return (Screen) Class.forName(MAIN).getMethod("getConfigScreen", String.class, Screen.class).invoke(null, id, parent);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            return null;
        }
    }

    /** Mod Menu's own list, or null. */
    public static Screen original(Screen parent) {
        try {
            return (Screen) Class.forName("com.terraformersmc.modmenu.gui.ModsScreen").getConstructor(Screen.class).newInstance(parent);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            return null;
        }
    }

    /** Updates Mod Menu has found so far, by mod id. */
    public static Map<String, Update> updates() {
        Map<String, Update> out = new HashMap<>();
        if (!installed()) return out;
        try {
            Class<?> mod = Class.forName("com.terraformersmc.modmenu.util.mod.Mod"), info = Class.forName("com.terraformersmc.modmenu.api.UpdateInfo");
            Map<?, ?> all = (Map<?, ?>) Class.forName(MAIN).getField("MODS").get(null);
            for (var e : new HashMap<>(all).entrySet()) {
                if (!Boolean.TRUE.equals(mod.getMethod("hasUpdate").invoke(e.getValue()))) continue;
                Object u = mod.getMethod("getUpdateInfo").invoke(e.getValue());
                if (u == null) continue;
                URI page = ModText.web((String) info.getMethod("getDownloadLink").invoke(u));
                if (page != null) out.put(String.valueOf(e.getKey()), new Update(version(info, u), place(page), page.toString()));
            }
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            // another version of Mod Menu: no marks
        }
        return out;
    }

    /** The new version's number; other update checkers only have a sentence, which then is used as it is ("" when none). */
    private static String version(Class<?> info, Object u) {
        try {
            return ModText.line((String) u.getClass().getMethod("versionNumber").invoke(u));
        } catch (ReflectiveOperationException | RuntimeException e) {
            try {
                return info.getMethod("getUpdateMessage").invoke(u) instanceof Text t ? ModText.line(t.getString()) : "";
            } catch (ReflectiveOperationException | RuntimeException x) {
                return "";
            }
        }
    }

    private static String place(URI page) {
        String h = page.getHost().toLowerCase(java.util.Locale.ROOT);
        return h.endsWith("modrinth.com") ? "Modrinth" : h.endsWith("curseforge.com") ? "CurseForge" : h.endsWith("github.com") ? "GitHub" : h;
    }
}
