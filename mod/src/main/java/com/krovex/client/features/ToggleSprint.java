package com.krovex.client.features;

import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;

/**
 * Toggle Sprint module: a tap of the sprint key keeps sprint held until the next tap (same for sneak when "Toggle sneak"
 * is on). It works by holding the game's own key binding down every tick, so the game sees a normal held key. When the
 * game's own "Sprint: Toggle" / "Sneak: Toggle" accessibility option is on, that one is left in charge.
 */
public final class ToggleSprint {
    private ToggleSprint() {}

    private static boolean sprint, sneak, forcedSprint, forcedSneak;

    public static boolean sprinting() { return sprint; }
    public static boolean sneaking() { return sneak; }

    public static void tick(MinecraftClient client) {
        if (client.options == null) return;
        boolean on = Features.on("toggle-sprint") && client.player != null;
        boolean doSprint = on && Features.flag("toggle-sprint", "sprint", true) && !client.options.getSprintToggled().getValue();
        boolean doSneak = on && Features.flag("toggle-sprint", "sneak", false) && !client.options.getSneakToggled().getValue();
        KeyBinding sprintKey = client.options.sprintKey, sneakKey = client.options.sneakKey;

        if (doSprint && client.currentScreen == null) while (sprintKey.wasPressed()) sprint = !sprint;
        if (!doSprint) sprint = false;
        if (doSneak && client.currentScreen == null) while (sneakKey.wasPressed()) sneak = !sneak;
        if (!doSneak) sneak = false;
        // flying in creative: a toggled sneak would sink you, so it pauses while flying
        boolean flying = client.player != null && client.player.getAbilities().flying;

        forcedSprint = apply(client, sprintKey, sprint, forcedSprint);
        forcedSneak = apply(client, sneakKey, sneak && !flying, forcedSneak);
    }

    /** Holds {@code key} down while {@code want}; on release puts it back to the real physical key state. */
    private static boolean apply(MinecraftClient client, KeyBinding key, boolean want, boolean wasForced) {
        if (want) {
            key.setPressed(true);
            return true;
        }
        if (wasForced) key.setPressed(physicallyDown(client, key));
        return false;
    }

    private static boolean physicallyDown(MinecraftClient client, KeyBinding key) {
        try {
            InputUtil.Key bound = KeyBindingHelper.getBoundKeyOf(key);
            if (bound.getCategory() != InputUtil.Type.KEYSYM || bound.getCode() < 0) return false;
            return InputUtil.isKeyPressed(client.getWindow(), bound.getCode());
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** The label text, or null when nothing is toggled. */
    public static String label() {
        if (sprint && sneak) return "SPRINT + SNEAK";
        if (sprint) return "SPRINTING";
        if (sneak) return "SNEAKING";
        return null;
    }
}
