package com.krovex.client.gui.deck;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.menu.KxMenuScreen;
import com.krovex.client.mods.ModAdder;
import com.krovex.client.mods.ModCatalog;
import com.krovex.client.mods.ModEntry;
import com.krovex.client.mods.ModMenuBridge;
import com.krovex.client.mods.ModText;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ConfirmLinkScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.util.Util;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Connects the Mod Menu page to the running game. Files are read and copied on a thread of its own. */
final class DeckModsLive implements DeckMods.Host {
    private static final Logger LOG = LoggerFactory.getLogger("krovex-client");
    private static final long POLL_MS = 3000;
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Krovex mod list");
        t.setDaemon(true);
        return t;
    });

    private long polledAt;
    /** When the mods folder last changed, as of the last reading. */
    private volatile long folderAt;

    @Override
    public void refresh() {
        polledAt = Util.getMeasuringTimeMs();
        WORK.execute(this::read);
    }

    private void read() {
        try {
            folderAt = changed();
            List<ModEntry> mods = ModCatalog.scan();
            Map<String, ModEntry.Update> updates = ModMenuBridge.updates();
            MinecraftClient.getInstance().execute(() -> {
                boolean modMenu = ModMenuBridge.installed();
                for (ModEntry m : mods) {
                    if (m.state != ModEntry.State.ON) continue;
                    m.settings = m.krovex() || ModMenuBridge.hasSettings(m.id);
                    m.update = updates.get(m.id);
                }
                DeckMods.set(mods, modMenu);
            });
        } catch (RuntimeException e) {
            LOG.warn("Krovex could not read the mod list", e);
        }
    }

    private static long changed() {
        try {
            return Files.getLastModifiedTime(ModCatalog.folder()).toMillis();
        } catch (IOException e) {
            return 0;
        }
    }

    /** Mod Menu finds updates while the game runs, and files can be put in the folder by hand. */
    @Override
    public void poll() {
        long now = Util.getMeasuringTimeMs();
        List<ModEntry> mods = DeckMods.mods();
        if (mods == null || now - polledAt < POLL_MS) return;
        polledAt = now;
        WORK.execute(() -> {
            if (changed() != folderAt) { read(); return; }
            Map<String, ModEntry.Update> updates = ModMenuBridge.updates();
            MinecraftClient.getInstance().execute(() -> {
                boolean any = false;
                for (ModEntry m : mods) {
                    ModEntry.Update u = m.state == ModEntry.State.ON ? updates.get(m.id) : null;
                    if (!Objects.equals(u, m.update)) { m.update = u; any = true; }
                }
                if (any) DeckMods.touched();
            });
        });
    }

    @Override
    public void settings(ModEntry m) {
        MinecraftClient mc = MinecraftClient.getInstance();
        Screen here = mc.currentScreen;
        if (m.krovex()) {
            if (here instanceof KxMenuScreen menu) menu.go("Settings");
            return;
        }
        Screen s = ModMenuBridge.settings(m.id, here);
        if (s != null) mc.setScreen(s);
        else Kx.toastFailed("The settings of " + m.name + " could not be opened");
    }

    /** Through Minecraft's own "open this link?" question. */
    @Override
    public void link(String url) {
        URI u = ModText.web(url);
        if (u != null) ConfirmLinkScreen.open(MinecraftClient.getInstance().currentScreen, u, false);
    }

    @Override
    public void folder() {
        Path dir = ModCatalog.folder();
        try {
            Files.createDirectories(dir);
            Util.getOperatingSystem().open(dir);
        } catch (IOException | RuntimeException e) {
            Kx.toastFailed("Could not open the folder");
        }
    }

    @Override
    public void original() {
        MinecraftClient mc = MinecraftClient.getInstance();
        Screen s = ModMenuBridge.original(mc.currentScreen);
        if (s != null) mc.setScreen(s);
        else Kx.toastFailed("That screen could not be opened");
    }

    @Override
    public void add(List<Path> files) {
        DeckMods.adding = true;
        WORK.execute(() -> {
            List<ModAdder.Result> done;
            try {
                done = ModAdder.add(files);
            } catch (RuntimeException e) {
                LOG.warn("Krovex could not add the dropped files", e);
                done = List.of(new ModAdder.Result(false, "The files could not be read."));
            }
            List<ModAdder.Result> show = done;
            MinecraftClient.getInstance().execute(() -> {
                DeckMods.adding = false;
                DeckMods.results = show;
            });
            read();
        });
    }
}
