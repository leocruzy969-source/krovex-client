package com.krovex.client.gui.kx.menu;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.mods.InstalledModInfo;
import com.krovex.client.mods.InstalledModScanner;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Mods (Main.dc.html isList for Mods): Krovex Client, then every installed mod (name, version, Details), and
 * "Open mods folder". Kept from the old tab: search, "Show: needs other mods" filter, and the Mod Menu bridge (per-mod
 * Settings and Open Mod Menu, only when Mod Menu is installed).
 */
final class ModsPage implements Page {
    private List<InstalledModInfo> installed = List.of();
    private String query = "";
    private boolean onlyDeps;
    private final Map<String, Boolean> hasSettings = new HashMap<>();
    private String details;

    @Override public void shown() { installed = new InstalledModScanner().scan(); }

    private static boolean modMenu() { return FabricLoader.getInstance().isModLoaded("modmenu"); }

    private boolean settingsFor(String id) {
        return hasSettings.computeIfAbsent(id, k -> {
            try { return Boolean.TRUE.equals(Class.forName("com.terraformersmc.modmenu.ModMenu").getMethod("hasConfigScreen", String.class).invoke(null, k)); }
            catch (ReflectiveOperationException | RuntimeException e) { return false; }
        });
    }

    private static void open(Screen s) { if (s != null) MinecraftClient.getInstance().setScreen(s); }

    @Override
    public void draw(KxMenuScreen menu, float x, float y, float w, float h, float t) {
        if (installed.isEmpty()) shown();
        query = Kx.field("mods-search", query, "Search mods", x, y, 300, 44, 22, null, 40);
        float fx = x + 300 + 10;
        if (Ui.tabPill("mods-deps", "Needs other mods", fx, y, 44, onlyDeps)) onlyDeps = !onlyDeps;
        if (modMenu()) {
            float mw = Ui.pillW("Open Mod Menu");
            if (Ui.smallPill("mods-modmenu", "Open Mod Menu", x + w - mw, y, mw, 44)) {
                try { open((Screen) Class.forName("com.terraformersmc.modmenu.gui.ModsScreen").getConstructor(Screen.class).newInstance(menu)); }
                catch (ReflectiveOperationException | RuntimeException e) { Kx.toast("Mod Menu could not be opened"); }
            }
        }
        String q = query.toLowerCase(Locale.ROOT);
        List<InstalledModInfo> mods = installed.stream()
                .filter(ModsPage::topLevel)
                .filter(m -> !onlyDeps || !m.dependsOnModIds().isEmpty())
                .filter(m -> m.name().toLowerCase(Locale.ROOT).contains(q) || m.modId().contains(q))
                .sorted((a, b) -> Boolean.compare(b.isKrovexClient(), a.isKrovexClient())).toList();
        float ly = y + 44 + 12, lh = y + h - ly, rh = 70;
        long others = installed.stream().filter(ModsPage::topLevel).filter(m -> !m.isKrovexClient() && !m.modId().equals("fabric-api")).count();
        float off = Kx.beginScroll("mods-list", x - 4, ly - 4, w + 8, lh + 8, (mods.size() + 1) * (rh + 12) + (others == 0 ? 220 : 0) + 8);
        float ry = ly - off;
        for (int i = 0; i < mods.size(); i++) {
            InstalledModInfo m = mods.get(i);
            Kx.enter(t - Math.min(i * .045f, .6f), .5f, 12, .97f, x + w / 2, ry + rh / 2);
            Kx.glass(x, ry, w, rh, 22);
            String desc = m.isKrovexClient() ? "Mod " + m.version() : m.modId().equals("fabric-api") ? "Required library · " + m.version()
                    : (m.compatibleWithCurrentMinecraft() ? "" : "May not fit Minecraft 1.21.11 · ") + m.version()
                    + (m.dependsOnModIds().isEmpty() ? "" : " · needs " + String.join(", ", m.dependsOnModIds()));
            Kx.text(Kx.fit(m.name(), w - 320, 15, 800), x + 18, ry + rh / 2 - 18, 15, 800, 0xFFFFFFFF);
            Kx.text(Kx.fit(desc, w - 320, Kx.sz(13), 500), x + 18, ry + rh / 2 + 2, Kx.sz(13), 500, Kx.SUB);
            float bx = x + w - 18;
            float dw = Ui.pillW("Details");
            bx -= dw;
            if (Ui.smallPill("mods-d-" + m.modId(), "Details", bx, ry + (rh - 44) / 2, dw, 44)) details = details != null && details.equals(m.modId()) ? null : m.modId();
            if (modMenu() && settingsFor(m.modId())) {
                float sw = Ui.pillW("Settings");
                bx -= 8 + sw;
                if (Ui.smallPill("mods-s-" + m.modId(), "Settings", bx, ry + (rh - 44) / 2, sw, 44)) {
                    try { open((Screen) Class.forName("com.terraformersmc.modmenu.ModMenu").getMethod("getConfigScreen", String.class, Screen.class).invoke(null, m.modId(), menu)); }
                    catch (ReflectiveOperationException | RuntimeException e) { Kx.toast("That mod's settings could not be opened"); }
                }
            }
            Kx.endEnter();
            ry += rh + 12;
            if (m.modId().equals(details)) {
                var meta = FabricLoader.getInstance().getModContainer(m.modId()).map(c -> c.getMetadata()).orElse(null);
                String text = meta == null ? "" : meta.getDescription() + (meta.getAuthors().isEmpty() ? "" : "\nBy " + String.join(", ", meta.getAuthors().stream().map(p -> p.getName()).toList()));
                float dh = 30 + Math.min(4, Kx.wrap(text, w - 36, Kx.sz(13), 500).size()) * Kx.sz(13) * 1.45f;
                Kx.box(x + 12, ry - 6, w - 24, dh, 16, Kx.solid(0x8C1A0B3D), 1, 0x33FFFFFF);
                Kx.para(text.isBlank() ? "No description." : text, x + 24, ry + 6, w - 48, Kx.sz(13), 500, Kx.SUB, 1.45f);
                ry += dh + 6;
            }
        }
        if (others == 0 && q.isEmpty()) {
            if (Ui.state("mods-empty", "Mods · empty", false, "No other mods found", "Only Krovex is installed in this instance.", "Open mods folder", x + w / 2, ry + 100, 420))
                openFolder();
            ry += 220;
        }
        if (Ui.buttonRow("mods-folder", "Open mods folder", "Add Fabric mods here", "Open", x, ry, w, rh)) openFolder();
        Kx.endScroll();
    }

    /** Only mods the player installed: not the pieces bundled inside another mod (Fabric API's modules, libraries). */
    private static boolean topLevel(InstalledModInfo m) {
        if (m.modId().equals("minecraft") || m.modId().equals("java") || m.modId().equals("fabricloader")) return false;
        return FabricLoader.getInstance().getModContainer(m.modId()).map(c -> c.getContainingMod().isEmpty()).orElse(true);
    }

    private static void openFolder() {
        Path dir = FabricLoader.getInstance().getGameDir().resolve("mods");
        try { Files.createDirectories(dir); net.minecraft.util.Util.getOperatingSystem().open(dir); }
        catch (Exception e) { Kx.toast("Could not open the folder"); }
    }
}
