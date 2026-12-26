package com.krovex.client.hud;

/** Tiny marker for "a HUD edit session is in progress on this profile", and what the two HUD editors share. */
public final class HudEditSession {
    private static HudProfile activeEditTarget;

    private HudEditSession() {}

    public static void begin(HudProfile profile) { activeEditTarget = profile; }
    public static HudProfile activeTarget() { return activeEditTarget; }
    public static boolean isActive() { return activeEditTarget != null; }
    public static void end() { activeEditTarget = null; }

    /** 1 = undo (Ctrl+Z), 2 = redo (Ctrl+Y or Ctrl+Shift+Z), 0 = something else. Goes by the letter on the key (QWERTZ, AZERTY, Dvorak). */
    public static int shortcut(int key, int modifiers) {
        boolean ctrl = (modifiers & net.minecraft.client.input.SystemKeycodes.CTRL_MOD) != 0;   // Cmd on a Mac, never the Windows key
        if (!ctrl || (modifiers & org.lwjgl.glfw.GLFW.GLFW_MOD_ALT) != 0) return 0;
        String letter = key < 39 || key > 96 && key < 161 || key > 162 ? null : org.lwjgl.glfw.GLFW.glfwGetKeyName(key, 0);
        if (letter == null || letter.length() != 1 || letter.charAt(0) > 127) letter = Character.toString((char) key);   // no Latin letter there
        return switch (Character.toLowerCase(letter.charAt(0))) {
            case 'z' -> (modifiers & org.lwjgl.glfw.GLFW.GLFW_MOD_SHIFT) != 0 ? 2 : 1;
            case 'y' -> 2;
            default -> 0;
        };
    }

    /** What an element is called in the editors. */
    public static String name(String id) {
        return switch (id) {
            case "music-widget" -> "Music pill";
            case "hud-lyrics" -> "Music card";
            default -> {
                var def = com.krovex.client.modules.ModuleRegistry.byId(id);
                yield def == null ? id : def.displayName();
            }
        };
    }
}
