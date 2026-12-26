package com.krovex.client.gui.kx;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.modules.ModuleDefinition;
import com.krovex.client.modules.ModuleRegistry;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One real KeyBinding per module ("Toggle <module>", unbound by default, listed in Controls under Krovex): pressing it
 * in game switches the module on or off. Storm Shader keeps its existing key. Rebinding happens in each module's
 * settings page, in the Keybinds tab, or in vanilla Controls: they are the same binding.
 */
public final class KxKeys {
    private KxKeys() {}

    private static final Map<String, KeyBinding> KEYS = new LinkedHashMap<>();

    public static void register(KeyBinding.Category category) {
        for (ModuleDefinition d : ModuleRegistry.all()) {
            if (d.id().equals("puddles")) continue;          // has its own key (PUDDLES_KEY) since 0.1.45
            if (d.id().equals("zoom")) continue;             // its key is the hold-to-zoom key (Zoom.KEY, U)
            if (d.id().equals("freelook")) continue;         // its key is the key you hold (Freelook.KEY, Left Alt)
            KEYS.put(d.id(), KeyBindingHelper.registerKeyBinding(new KeyBinding(
                    "key.krovex-client.module." + d.id(), InputUtil.Type.KEYSYM,
                    d.id().equals("screenshot-tools") ? GLFW.GLFW_KEY_F7 : GLFW.GLFW_KEY_UNKNOWN, category)));
        }
    }

    /** The binding that toggles {@code moduleId}. */
    public static KeyBinding binding(String moduleId) {
        if (moduleId.equals("puddles")) return KrovexClientMod.PUDDLES_KEY;
        if (moduleId.equals("zoom")) return com.krovex.client.features.Zoom.KEY;
        if (moduleId.equals("freelook")) return com.krovex.client.features.Freelook.KEY;
        return KEYS.get(moduleId);
    }

    public static Map<String, KeyBinding> all() { return KEYS; }

    /** Each client tick: a pressed module key flips that module. */
    public static void tick() {
        var store = KrovexClientMod.moduleStateStore();
        if (store == null) return;
        boolean changed = false;
        for (var e : KEYS.entrySet()) {
            while (e.getValue().wasPressed()) {
                var s = store.stateFor(e.getKey());
                s.setEnabled(!s.enabled());
                changed = true;
            }
        }
        if (changed) store.save();
    }
}
