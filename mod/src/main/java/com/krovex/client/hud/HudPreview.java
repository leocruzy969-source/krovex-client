package com.krovex.client.hud;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.gui.kx.Kx;
import net.minecraft.client.MinecraftClient;

import java.util.Optional;

/**
 * Draws the real redesigned HUD modules inside a Krovex menu page (Modules settings preview, HUD Editor stage), at any
 * place and scale in the page's design units. Sample values are used where the game has none (no effects, no song).
 */
public final class HudPreview {
    private HudPreview() {}

    private static final MusicHud MUSIC = new MusicHud();

    /** The module's size in HUD design px, or null when it has no HUD drawing (or nothing to show here). */
    public static float[] size(String id) {
        Glass.preview = new float[] {0, 0, 1};
        Glass.previewMeasure = true;
        try {
            return run(id) ? new float[] {Glass.lastW, Glass.lastH} : null;
        } finally {
            Glass.preview = null;
            Glass.previewMeasure = false;
        }
    }

    private static HudElementLayout as;

    /** The size {@code id} has with the settings of {@code layout} (a HUD layout that is not in use). */
    public static float[] size(String id, HudElementLayout layout) {
        as = layout;
        try { return size(id); } finally { as = null; }
    }

    public static boolean draw(String id, float x, float y, float scale, HudElementLayout layout) {
        as = layout;
        try { return draw(id, x, y, scale); } finally { as = null; }
    }

    /** Draws module {@code id} with its top-left at (x, y) in page design units, {@code scale} page units per HUD px. */
    public static boolean draw(String id, float x, float y, float scale) {
        Glass.preview = new float[] {x, y, scale};
        try { return run(id); } finally { Glass.preview = null; }
    }

    /** Page design units per HUD design px for a module shown on a stage {@code stageW} wide that stands for the screen. */
    public static float stageScale(float stageW, float layoutScale) {
        int guiW = MinecraftClient.getInstance().getWindow().getScaledWidth();
        return .5f * layoutScale * stageW / Math.max(1, guiW);
    }

    /** Page design units per GUI pixel on that stage. */
    public static float stageUnit(float stageW) { return 2 * stageScale(stageW, 1); }

    private static boolean run(String id) {
        var client = MinecraftClient.getInstance();
        var c = Kx.c;
        if (c == null) return false;
        var theme = KrovexClientMod.themeStore().getActiveTheme();
        int synced = com.krovex.client.features.Features.themeAccent(theme.accentColor());
        if (synced != theme.accentColor()) theme = theme.toBuilder().accentColor(synced).build();
        Glass.theme(theme);
        Glass.accent = com.krovex.client.features.ModuleColour.accent(id, Glass.accent);   // the module's own colour, if picked
        HudElementLayout layout = as != null ? as : KrovexClientMod.hudProfileStore().active().layoutFor(id);
        boolean music = id.equals("music-widget") || id.equals("hud-lyrics");      // these two see to it themselves
        if (!music) HudContrast.begin(id, false);
        Object r;
        try {
        r = switch (id) {
            case "fps-counter" -> HudWidgets.chip(c, layout, id, HudWidgets.BOLT, Integer.toString(Math.max(1, client.getCurrentFps())), "FPS");
            case "ping" -> HudWidgets.chip(c, layout, id, HudWidgets.BARS, "42", "MS");
            case "coordinates" -> HudWidgets.chip(c, layout, id, HudWidgets.PIN, client.player == null ? "128 · 64 · -302"
                    : Math.round(client.player.getX()) + " · " + Math.round(client.player.getY()) + " · " + Math.round(client.player.getZ()), "XYZ");
            case "cps-counter" -> HudWidgets.chip(c, layout, id, HudWidgets.CURSOR, "7", "CPS");
            case "player-ping" -> HudWidgets.playerPing(c, client, layout, true);
            case "potion-timers" -> HudWidgets.potions(c, client, layout, true);
            case "equipped-item-indicator" -> HudWidgets.heldItem(c, client, layout, true, KrovexHudOverlay.setting(id, 1) != 0);
            case "armor-status" -> HudWidgets.armor(c, client, layout, true);
            case "item-counter" -> HudWidgets.items(c, client, layout, true);
            case "inventory-hud" -> InventoryHud.draw(c, client, layout, true);
            case "toggle-sprint" -> HudWidgets.sprint(c, layout, true);
            case "clock" -> HudWidgets.clock(c, layout);
            case "party-hud" -> HudWidgets.party(c, client, layout, true);
            case "saturation" -> HudWidgets.saturation(c, client, layout, true);
            case "combo-counter" -> CombatWidgets.combo(c, layout, true);
            case "totem-pops" -> CombatWidgets.pops(c, layout, true);
            case "reach-display" -> CombatWidgets.reach(c, layout, true);
            case "direction-hud" -> CombatWidgets.direction(c, client, layout, true);
            case "server-info" -> CombatWidgets.server(c, client, layout, true);
            case "keystrokes" -> InputHud.full() ? InputHud.drawFull(c, client, layout, 4, 0) : InputHud.drawCompact(c, client, layout);
            case "music-widget" -> MUSIC.pill(c, client, layout, Optional.empty(), true);
            case "hud-lyrics" -> MUSIC.card(c, layout, null, MusicHud.SAMPLE, System.currentTimeMillis() % 16_000, true);
            default -> null;
        };
        } finally { if (!music) HudContrast.end(id, null, false); }
        return r != null;
    }
}
