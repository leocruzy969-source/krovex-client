package com.krovex.client.gui.kx;

import com.krovex.client.KrovexConfigPaths;
import com.krovex.client.gui.kx.menu.KxMenuScreen;
import net.minecraft.client.MinecraftClient;

import java.nio.file.Files;
import java.util.List;

/**
 * Test aid only (needs config/krovex-client/perf-test.flag): on the title screen it opens the Krovex menu by itself,
 * walks every tab, closes and reopens it three times, while Kx.Perf logs every UI frame slower than 20 ms. No effect
 * without the flag file.
 */
public final class KxPerfTest {
    private KxPerfTest() {}

    private static final List<String> PAGES = List.of("Home", "Modules", "Sky", "Color Grading", "Keybinds", "Music",
            "HUD Editor", "Theme", "Profiles", "Textures", "Pack Maker", "Mods", "Screenshots", "Settings", "Contact", "About", "Profile");
    private static Boolean on;
    private static int tick, step = -1;

    public static void tick(MinecraftClient mc) {
        if (on == null) on = Files.exists(KrovexConfigPaths.configDir().resolve("perf-test.flag"));
        if (!on) return;
        tick++;
        if (step < 0) {
            if (mc.currentScreen instanceof com.krovex.client.gui.kx.screens.KxTitleScreen && !com.krovex.client.gui.kx.screens.KxIntro.active() && tick > 60) {
                step = 0;
                tick = 0;
                log("start");
            }
            return;
        }
        if (tick % 30 != 0) return;                                  // 1.5 s per step
        int n = step++;
        if (n == 0) { log("open menu (first time)"); mc.setScreen(KxMenuScreen.open(mc.currentScreen)); return; }
        if (n <= PAGES.size()) {
            if (mc.currentScreen instanceof KxMenuScreen m && n < PAGES.size()) { log("page " + PAGES.get(n)); m.go(PAGES.get(n)); }
            return;
        }
        int r = n - PAGES.size() - 1;                                // then close / reopen three times
        if (r < 6) {
            if (r % 2 == 0) { log("close menu"); mc.currentScreen.close(); }
            else { log("reopen menu"); mc.setScreen(KxMenuScreen.open(mc.currentScreen)); }
            return;
        }
        log("done");
        on = false;
    }

    private static void log(String s) { org.slf4j.LoggerFactory.getLogger("krovex-client").info("Krovex perf test: {}", s); }
}
