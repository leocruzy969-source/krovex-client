package com.krovex.client.gui.kx.screens.pause;

import com.krovex.client.gui.kx.screens.KxHost;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.PressableWidget;

import java.lang.reflect.Method;
import java.util.List;

/**
 * The Essential row of the new pause screen. Essential (mod id "essential", checked in its fabric.mod.json) has no single
 * "Essential" button on its pause screen: its side bar has Social, Pictures, Wardrobe and Settings, and the Settings
 * button (gg.essential.gui.menu.RightSideBarNew) opens {@code McEssentialConfig.INSTANCE.gui()} through
 * {@code GuiUtil.INSTANCE.openScreen(Screen)} - the same screen Mod Menu's "configure" opens (gg.essential.compatibility
 * .ModMenuCompat). This calls exactly that, by reflection only (no compile-time dependency, no hard class refs). If that
 * fails it presses an Essential-added widget of the pause screen, if there is one; otherwise it does nothing.
 */
public final class EssentialCompat {
    private EssentialCompat() {}

    private static Boolean loaded;

    /** True when Essential is installed (its real mod id is "essential"). */
    public static boolean loaded() {
        if (loaded == null) loaded = FabricLoader.getInstance().isModLoaded("essential");
        return loaded;
    }

    /** Opens Essential's menu from {@code pause}. Must run outside a Kx frame (use KxHost.later). */
    public static void open(Screen pause) {
        if (!loaded()) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        try {
            Class<?> cfg = Class.forName("gg.essential.config.McEssentialConfig");
            Object instance = cfg.getField("INSTANCE").get(null);
            Object gui = cfg.getMethod("gui").invoke(instance);
            if (gui instanceof Screen screen) {
                try {
                    Class<?> util = Class.forName("gg.essential.util.GuiUtil");
                    Object u = util.getField("INSTANCE").get(null);
                    Method m = util.getMethod("openScreen", Screen.class);
                    m.invoke(u, screen);
                } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
                    mc.setScreen(screen);
                }
                return;
            }
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
            // Essential changed: fall back to one of its own widgets on the pause screen
        }
        ClickableWidget w = essentialWidget(KxHost.widgets(pause));
        if (w instanceof PressableWidget p && w.active && w.visible) {
            try { p.onPress(new net.minecraft.client.input.KeyInput(257, 0, 0)); } catch (RuntimeException ignored) { }
        }
    }

    /** A real (not placeholder) widget that Essential added to the pause screen, or null. */
    static ClickableWidget essentialWidget(List<ClickableWidget> widgets) {
        for (ClickableWidget w : widgets) {
            if (!(w instanceof PressableWidget) || !w.visible) continue;
            String label = w.getMessage().getString();
            if (label.matches("<[A-Za-z0-9_.:-]+>")) continue;
            if (w.getClass().getName().startsWith("gg.essential") || label.toLowerCase(java.util.Locale.ROOT).contains("essential")) return w;
        }
        return null;
    }
}
