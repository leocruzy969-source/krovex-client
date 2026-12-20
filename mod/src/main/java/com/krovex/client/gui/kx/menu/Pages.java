package com.krovex.client.gui.kx.menu;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.gui.KrovexMenuScreen;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.Kx.Pill;
import net.minecraft.client.MinecraftClient;

/** Page factory and the small shared actions pages use (module switches, profile cycling, jumps). */
public final class Pages {
    private Pages() {}

    public static Page create(String name) {
        return switch (name) {
            case "Modules" -> new ModulesPage();
            case "Keybinds" -> new KeybindsPage();
            case "Settings" -> new SettingsPage();
            case "Theme" -> new ThemePage();
            case "Color Grading" -> new GradingPage();
            case "Music" -> new MusicPage();
            case "Sky" -> new SkyPage();
            case "Profile" -> new ProfilePage();
            case "Cosmetics" -> new CosmeticsPage();
            case "Textures" -> new TexturesPage();
            case "Shaders" -> new ShadersPage();
            case "Friends" -> new FriendsPage();
            case "Pack Maker" -> new PackMakerPage();
            case "Mods" -> new ModsPage();
            case "Screenshots" -> new ScreenshotsPage();
            case "HUD Editor" -> new HudEditorPage();
            case "Profiles" -> new ProfilesPage();
            case "Contact" -> new InfoPages.Contact();
            case "About" -> new InfoPages.About();
            default -> new ClassicPage(name);
        };
    }

    /** Opens a module's settings page (stage C fills this in). */
    public static void openModule(KxMenuScreen menu, String moduleId) {
        if (menu.showModuleCard(moduleId)) return;
        if (menu.pageFor0("Modules") instanceof ModuleOpener o) o.openModule(moduleId);
    }

    /** Selects a sky preset (stage D fills this in). */
    public static void pickSky(String presetId) {
        var store = KrovexClientMod.skyPresetStore();
        if (store == null) return;
        store.setActive(presetId);
        store.setEnabled(true);
        store.save();
    }

    /** The Sky page filter a preset belongs to: Calm, Night, Storm or Vivid. */
    public static String skyTag(com.krovex.client.sky.SkyPreset preset) { return SkyPage.tag(preset); }

    /** Makes a base + accent the menu theme and saves it (what the Theme page does on a click). */
    public static void useLook(Kx.Look look) {
        com.krovex.client.gui.kx.KxPrefs.get().accentRgb = -1;
        ThemePage.apply(look, true);
    }

    interface ModuleOpener { void openModule(String id); }

    /** The key bound to a module, or "No key". */
    public static String keyName(String moduleId) {
        var key = com.krovex.client.gui.kx.KxKeys.binding(moduleId);
        if (key == null || key.isUnbound()) return "No key";
        return key.getBoundKeyLocalizedText().getString();
    }

    public static void setModule(String id, boolean on) {
        var store = KrovexClientMod.moduleStateStore();
        store.stateFor(id).setEnabled(on);
        store.save();
    }

    static String activeProfileName() {
        var p = KrovexClientMod.hudProfileStore();
        return p == null ? "PvP" : p.active().name();
    }

    static void cycleProfile() {
        var store = KrovexClientMod.hudProfileStore();
        if (store == null) return;
        var all = store.all();
        int i = 0;
        for (int j = 0; j < all.size(); j++) if (all.get(j).name().equals(store.active().name())) i = j;
        com.krovex.client.gui.kx.KxProfiles.switchTo(all.get((i + 1) % all.size()).name());
    }

    /** Placeholder while a page is rebuilt: the classic page still works, opened from here and returning here. */
    static final class ClassicPage implements Page {
        private final String name;
        ClassicPage(String name) { this.name = name; }

        @Override
        public void draw(KxMenuScreen menu, float x, float y, float w, float h, float t) {
            Kx.enter(t, .5f, 12, .97f, x + w / 2, y + 90);
            Kx.glass(x, y, w, 180, 22);
            Kx.head(name, x + 22, y + 20, 15, 500, 0xFFFFFFFF);
            if (name.equals("Profile") || name.equals("Keybinds") || name.equals("HUD Editor")) {
                Kx.para("This page is being built.", x + 22, y + 46, w - 44, Kx.sz(14), 500, Kx.SUB, 1.5f);
                Kx.endEnter();
                return;
            }
            Kx.para("This page is moving into the new menu. Until then, open it in the classic Krovex menu: everything there works, and closing it brings you back here.",
                    x + 22, y + 46, w - 44, Kx.sz(14), 500, Kx.SUB, 1.5f);
            if (Kx.pill("classic-" + name, "Open " + name, x + 22, y + 180 - 22 - 44, Kx.textW("Open " + name, 14, 700) + 40, 44, Pill.PRIMARY))
                MinecraftClient.getInstance().setScreen(KrovexMenuScreen.classic(name, menu));
            Kx.endEnter();
        }
    }
}
