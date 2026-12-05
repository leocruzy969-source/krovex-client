package com.krovex.client.modules;

import java.util.List;

/**
 * The fixed catalog of built-in Krovex modules from the original spec's HUD/overlay
 * list. "Built-in Krovex modules" are deliberately a separate concept from
 * "installed mods" (the Mods tab's Fabric JARs) -- toggling one of these never
 * touches the mods directory, and the Mods tab must never list these as if they
 * were installed JARs, per spec: "clearly distinguish Krovex's own built-in
 * modules from separately installed mods."
 */
public final class ModuleRegistry {

    private static final List<ModuleDefinition> ALL = List.of(
            new ModuleDefinition("fps-counter", "FPS Counter", ModuleCategory.HUD, "Current frames per second.", true),
            new ModuleDefinition("ping", "Ping Counter", ModuleCategory.HUD, "Server latency in milliseconds.", true),
            new ModuleDefinition("coordinates", "Coordinates", ModuleCategory.HUD, "Player X/Y/Z position.", true),
            new ModuleDefinition("keystrokes", "Keystrokes", ModuleCategory.HUD, "WASD + mouse-button display.", true),
            new ModuleDefinition("cps-counter", "CPS Counter", ModuleCategory.COMBAT, "Clicks per second.", true),
            new ModuleDefinition("player-ping", "Player Ping Display", ModuleCategory.HUD,
                    "Shows the head, name and ping of the player you just hit.", true),
            new ModuleDefinition("potion-timers", "Potion Timers", ModuleCategory.HUD, "Remaining duration of active effects.", true),
            new ModuleDefinition("clear-inventory", "Clear Inventory", ModuleCategory.RENDERING,
                    "See-through inventories, chests and containers: no panel, just your items on soft dark slots.", false),
            new ModuleDefinition("particle-controls", "Particle Controls", ModuleCategory.RENDERING, "Reduce or hide distracting particle effects.", true),
            new ModuleDefinition("equipped-item-indicator", "Equipped Item Indicator", ModuleCategory.COMBAT,
                    "Durability + attack-cooldown for spear/mace PvP.", true),
            new ModuleDefinition("motion-controls", "Motion Controls", ModuleCategory.RENDERING,
                    "Turn off camera bob, hurt shake, sprint FOV change and the portal wobble.", true),
            new ModuleDefinition("weather-audio", "Weather Audio", ModuleCategory.RENDERING,
                    "Separate volume for rain and thunder, without ducking other sounds.", true),
            new ModuleDefinition("dynamic-hud", "Dynamic HUD", ModuleCategory.HUD,
                    "HUD widgets fade out when nothing changes and fade back in on activity.", true),
            new ModuleDefinition("keybind-conflicts", "Keybind Conflicts", ModuleCategory.HUD,
                    "Asks before you bind a Krovex key that another mod or the game already uses.", true),
            new ModuleDefinition("puddles", "Storm Shader", ModuleCategory.RENDERING,
                    "Reflective puddles, haze, glow and a moody colour grade. Puddles mirror the sky, including your Krovex sky.", true),
            new ModuleDefinition("player-outline", "Player Outline", ModuleCategory.RENDERING,
                    "A glowing outline around your own player model in your theme colour (visible in third person).", true),
            new ModuleDefinition("block-outline", "Block Outline", ModuleCategory.RENDERING,
                    "A thicker, cleaner outline in your theme colour on the block you are looking at.", true),
            new ModuleDefinition("small-held-items", "Small Held Items", ModuleCategory.RENDERING,
                    "Smaller held items and tools in your hand. Switching it on or off reloads resources once.", false),
            new ModuleDefinition("background-fps", "Background FPS Limit", ModuleCategory.RENDERING,
                    "Caps the frame rate while the game window is not in focus.", true),
            new ModuleDefinition("auto-update", "Auto-update", ModuleCategory.UTILITY,
                    "Keeps a Krovex mod jar you installed yourself up to date: a signed new version is downloaded and installs when you close the game.", false),
            new ModuleDefinition("discord-rpc", "Discord Rich Presence", ModuleCategory.UTILITY,
                    "Shows Krovex Client with the purple K logo on your Discord profile while you play.", true),
            new ModuleDefinition("zoom", "Zoom", ModuleCategory.UTILITY,
                    "Hold U to zoom in. Scroll while zooming to zoom further or less.", true),
            new ModuleDefinition("custom-crosshair", "Custom Crosshair", ModuleCategory.RENDERING,
                    "Pick a crosshair shape, colour and size, or draw your own pixel by pixel.", true),
            new ModuleDefinition("armor-status", "Armor Status", ModuleCategory.HUD,
                    "Your armor pieces with how much durability each one has left.", true),
            new ModuleDefinition("toggle-sprint", "Toggle Sprint", ModuleCategory.UTILITY,
                    "Tap sprint (or sneak) once to keep it on, tap again to stop. Shows a small label.", true),
            new ModuleDefinition("chat-plus", "Better Chat", ModuleCategory.UTILITY,
                    "Timestamps, repeated messages stacked as x2 / x3, new lines fade in, tinted background, right-click to copy.", true),
            new ModuleDefinition("own-nametag", "Own Nametag", ModuleCategory.RENDERING,
                    "Shows your own nametag above your head in third person (F5).", true),
            new ModuleDefinition("hit-colour", "Hit Colour", ModuleCategory.RENDERING,
                    "Changes the red flash on a mob or player you hit to your theme colour, or another colour.", true),
            new ModuleDefinition("screenshot-tools", "Screenshot Tools", ModuleCategory.UTILITY,
                    "After F2: a preview card, and Copy / Open / Delete / Folder buttons in chat.", true),
            new ModuleDefinition("waypoints", "Waypoints", ModuleCategory.UTILITY,
                    "Press B to mark a spot; a Death point is added when you die. Shows the name and distance on screen.", true),
            new ModuleDefinition("item-counter", "Item Counter", ModuleCategory.HUD,
                    "How many pearls, wind charges, totems, golden apples, arrows and potions you have.", true),
            new ModuleDefinition("better-tab", "Better Tab List", ModuleCategory.UTILITY,
                    "Ping in milliseconds with colours in the Tab player list.", true),
            new ModuleDefinition("scoreboard", "Scoreboard", ModuleCategory.HUD,
                    "Resize and move the sidebar scoreboard, hide its red numbers and change its background.", true),
            new ModuleDefinition("freelook", "Freelook", ModuleCategory.UTILITY,
                    "Hold Left Alt to look around your player while you keep moving the same way. Some servers do not allow it.", true),
            new ModuleDefinition("capes", "Krovex Capes", ModuleCategory.RENDERING,
                    "Wear a Krovex cape. Other Krovex players see it too (needs a Microsoft account).", true),
            new ModuleDefinition("low-fire", "Low Fire", ModuleCategory.RENDERING,
                    "Lowers the fire on your screen while you burn, so you can still see. Height and see-through amount.", true),
            new ModuleDefinition("shield-size", "Shield Size", ModuleCategory.RENDERING,
                    "Makes the shield in your hand smaller or bigger, also while you block.", true),
            new ModuleDefinition("totem-size", "Totem Size", ModuleCategory.RENDERING,
                    "Makes the totem that pops up on your screen when one saves you smaller or bigger.", true),
            new ModuleDefinition("hitboxes", "Coloured Hitboxes", ModuleCategory.RENDERING,
                    "Shows the hitboxes of players, mobs and items in your theme colour or another colour.", true),
            new ModuleDefinition("clock", "Clock", ModuleCategory.HUD, "The real time on your HUD, 24-hour or 12-hour.", true),
            new ModuleDefinition("saturation", "Saturation", ModuleCategory.HUD,
                    "Your hidden food saturation as a yellow outline on the hunger bar, or as a HUD chip.", true),
            new ModuleDefinition("borderless-fullscreen", "Borderless Fullscreen", ModuleCategory.UTILITY,
                    "Fullscreen (F11) as a window without a frame: the mouse stays visible with overlays like Medal, and alt-tab is instant.", true)
    );

    private ModuleRegistry() {}

    public static List<ModuleDefinition> all() { return ALL; }

    public static ModuleDefinition byId(String id) {
        return ALL.stream().filter(m -> m.id().equals(id)).findFirst().orElse(null);
    }
}
