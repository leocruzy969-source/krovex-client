package com.krovex.client.hud;

import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;

/**
 * Next to the mod VanillaHUD. It catches what is drawn for the Tab list and draws it again later, in a layer of its own above
 * Minecraft's. Only text in another font than Minecraft's is not caught and stays below, so our glass and the heads lay on top
 * of our names (0.1.343, 0.1.344). Its API has a switch for mods that draw an element themselves: then it leaves that one alone.
 */
final class VanillaHudMod {
    private VanillaHudMod() {}

    private static final boolean LOADED = FabricLoader.getInstance().isModLoaded("vanillahud");
    private static Method switchTo;
    private static boolean ours, broken;

    /**
     * In every frame: is the Tab list ours now? VanillaHUD hears it when that changes, and gets its list back when ours is off.
     * False = it cannot be told (a version without that switch), so its own list has to stay.
     */
    static boolean tabList(boolean mine) {
        if (!LOADED || !broken && mine == ours) return true;
        if (broken) return false;
        try {
            if (switchTo == null) switchTo = Class.forName("org.polyfrost.vanillahud.api.VanillaHudApi").getMethod("setDrawnAsVanilla", String.class, boolean.class);
            switchTo.invoke(null, "vanillahud-tab", mine);
            ours = mine;
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            broken = true;
            LoggerFactory.getLogger("krovex-client").warn("VanillaHUD cannot hand the Tab list over, it keeps its own: {}", e.toString());
            return false;
        }
    }
}
