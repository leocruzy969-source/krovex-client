package com.krovex.client.gui.kx;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.features.KeybindConflicts;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;

import java.util.List;

/**
 * Keybind capture for the glass screens: click the key button, press a key; Escape clears the binding. With the
 * Keybind Conflicts module on, a key that is already used elsewhere asks first (existing behaviour), and every shared
 * key is shown with the amber warning in the Keybinds tab.
 */
public final class KxBind {
    private KxBind() {}

    private static KeyBinding capturing;
    private static String label;

    public static boolean capturing() { return capturing != null; }
    public static boolean capturing(KeyBinding b) { return capturing == b; }

    public static void start(KeyBinding binding, String name) { capturing = binding; label = name; }
    public static void cancel() { capturing = null; }

    /** The screen forwards key presses here first; returns true when the press was used. */
    public static boolean key(int keyCode) {
        if (capturing == null) return false;
        KeyBinding b = capturing;
        capturing = null;
        if (keyCode == 256) { set(b, InputUtil.UNKNOWN_KEY); Kx.toast(label + " key cleared"); return true; }
        InputUtil.Key key = InputUtil.Type.KEYSYM.createFromCode(keyCode);
        List<KeyBinding> others = KeybindConflicts.allUsing(key, b);
        boolean ask = !others.isEmpty() && KrovexClientMod.moduleStateStore() != null
                && KrovexClientMod.moduleStateStore().stateFor("keybind-conflicts").enabled();
        if (ask) {
            String names = String.join(", ", others.stream().map(KeybindConflicts::describe).toList());
            Kx.confirm("Are you sure you want to use " + key.getLocalizedText().getString() + "?",
                    label + " would share this key with " + names + ". Both would happen when you press it.",
                    "Use it anyway", () -> { set(b, key); Kx.toast(label + " bound to " + key.getLocalizedText().getString()); });
            return true;
        }
        set(b, key);
        Kx.toast(label + " bound to " + key.getLocalizedText().getString());
        return true;
    }

    static void set(KeyBinding b, InputUtil.Key key) {
        b.setBoundKey(key);
        KeyBinding.updateKeysByCode();
        MinecraftClient.getInstance().options.write();
    }

    /** Puts a binding back to its default key. */
    public static void reset(KeyBinding b) { set(b, b.getDefaultKey()); }

    public static String name(KeyBinding b) {
        if (b == null || b.isUnbound()) return "No key";
        return b.getBoundKeyLocalizedText().getString();
    }

    /** The Krovex menu key as words for hints ("Right Shift" by default), or "" when no key is set. */
    public static String menuKey() {
        KeyBinding b = com.krovex.client.KrovexClientMod.KROVEX_MENU_KEY;
        return b == null || b.isUnbound() ? "" : name(b);
    }

    /** Short label of the Krovex menu key for the small key chips: "R-SHIFT" for the default key. */
    public static String menuChip() {
        KeyBinding b = com.krovex.client.KrovexClientMod.KROVEX_MENU_KEY;
        if (b == null || b.isUnbound()) return "NO KEY";
        String id = b.getBoundKeyTranslationKey();
        if ("key.keyboard.right.shift".equals(id)) return "R-SHIFT";
        if ("key.keyboard.left.shift".equals(id)) return "L-SHIFT";
        String label = name(b).toUpperCase(java.util.Locale.ROOT);
        return label.length() > 10 ? label.substring(0, 10) : label;
    }
}
