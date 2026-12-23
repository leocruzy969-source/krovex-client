package com.krovex.client.gui.deck;

import com.mojang.datafixers.util.Pair;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.client.gui.screen.MessageScreen;
import net.minecraft.client.gui.screen.NoticeScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.world.CreateWorldScreen;
import net.minecraft.client.gui.screen.world.EditWorldScreen;
import net.minecraft.client.gui.screen.world.SymlinkWarningScreen;
import net.minecraft.client.toast.SystemToast;
import net.minecraft.client.world.GeneratorOptionsHolder;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.path.SymlinkValidationException;
import net.minecraft.world.level.LevelInfo;
import net.minecraft.world.level.storage.LevelStorage;
import net.minecraft.world.level.storage.LevelStorageException;
import net.minecraft.world.level.storage.LevelSummary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** The singleplayer worlds of the lobby: Minecraft's own list and everything its world screen can do with them. */
final class LobbySaves {
    private LobbySaves() {}

    private static final Logger LOG = LoggerFactory.getLogger("Krovex worlds");

    /** {@code note} = why it cannot be opened, or a warning; "" = nothing. {@code iconKey} changes with the picture. */
    record Detail(String mode, String version, String difficulty, boolean cheats, String note, String iconKey, boolean canEdit, boolean canRecreate, boolean canDelete) {}
    static final Detail NO_DETAIL = new Detail("", "", "", false, "", "", false, false, false);

    static volatile List<LobbyGames.World> worlds = List.of();
    static volatile boolean loaded;
    /** What went wrong reading the list, or null. */
    static volatile String problem;
    static volatile Map<String, Detail> details = Map.of();
    private static volatile Map<String, LevelSummary> summaries = Map.of();
    static final Map<String, CompletableFuture<String>> SIZES = new HashMap<>();
    private static int generation;
    private static long linesAt;

    static Detail detail(LobbyGames.World w) { return details.getOrDefault(w.id(), NO_DETAIL); }

    static void load() {
        MinecraftClient mc = MinecraftClient.getInstance();
        int mine = ++generation;
        LevelStorage storage = mc.getLevelStorage();
        CompletableFuture.supplyAsync(() -> {
            try { return storage.getLevelList(); }
            catch (LevelStorageException e) { throw new IllegalStateException(e.getMessageText().getString(), e); }
        }).thenCompose(storage::loadSummaries).thenApply(LobbySaves::read).whenComplete((r, bad) -> mc.execute(() -> {
            if (mine != generation) return;
            if (bad != null) {
                LOG.error("Couldn't read the worlds", bad);
                problem = "Minecraft could not read your saves folder";
            } else {
                problem = null;
                summaries = r.summaries();
                details = r.details();
                worlds = r.worlds();
            }
            SIZES.clear();
            loaded = true;
        }));
    }

    private record Read(List<LobbyGames.World> worlds, Map<String, Detail> details, Map<String, LevelSummary> summaries) {}

    private static Read read(List<LevelSummary> all) {
        List<LobbyGames.World> out = new ArrayList<>();
        Map<String, Detail> info = new HashMap<>();
        Map<String, LevelSummary> by = new HashMap<>();
        for (LevelSummary s : all.stream().sorted().toList()) {           // Minecraft's order: last played first
            String id = s.getName(), name = s.getDisplayName(), key = "";
            Path icon = s.getIconPath();
            try { key = icon == null ? "" : id + "|" + Files.getLastModifiedTime(icon).toMillis(); }
            catch (IOException e) { icon = null; }                          // no picture yet
            Detail d = describe(s, key);
            out.add(new LobbyGames.World(id, name == null || name.isBlank() ? id : name, line(d.mode(), s.getLastPlayed()), icon, s.getLastPlayed(), s.isSelectable()));
            info.put(id, d);
            by.put(id, s);
        }
        return new Read(List.copyOf(out), info, by);
    }

    private static Detail describe(LevelSummary s, String key) {
        if (s instanceof LevelSummary.SymlinkLevelSummary || s.getLevelInfo() == null)
            return new Detail("", "", "", false, s.getDetails().getString(), key, false, false, s.isDeletable());
        String note = s.isLocked() ? "Open in another Minecraft right now"
                : s.requiresConversion() ? "Made in a very old version: it has to be converted"
                : !s.isVersionAvailable() ? "This Minecraft can't open it"
                : s.wouldBeDowngraded() ? "Last played in a newer version"
                : s.isExperimental() ? "Uses experimental features" : "";
        return new Detail(s.isHardcore() ? "Hardcore" : s.getGameMode().getSimpleTranslatableName().getString(), s.getVersion().getString(),
                s.isHardcore() ? "Hard" : s.getLevelInfo().getDifficulty().getTranslatableName().getString(), s.hasCheats(), note, key, s.isEditable(), s.isRecreatable(), s.isDeletable());
    }

    private static String line(String mode, long played) {
        String when = played > 0 ? ago(System.currentTimeMillis() - played) : "";
        return mode.isEmpty() ? when : when.isEmpty() ? mode : mode + ", " + when;
    }

    /** "2 hours ago" stays true while the lobby is open. */
    static void tick() {
        long now = System.currentTimeMillis();
        if (now - linesAt < 30_000) return;
        linesAt = now;
        worlds = worlds.stream().map(w -> new LobbyGames.World(w.id(), w.name(), line(detail(w).mode(), w.lastPlayed()), w.icon(), w.lastPlayed(), w.canPlay())).toList();
    }

    static String ago(long ms) {
        long m = ms / 60_000;
        if (m < 1) return "just now";
        if (m < 60) return m + (m == 1 ? " minute ago" : " minutes ago");
        long h = m / 60;
        if (h < 24) return h + (h == 1 ? " hour ago" : " hours ago");
        long d = h / 24;
        if (d < 60) return d + (d == 1 ? " day ago" : " days ago");
        return d < 730 ? d / 30 + " months ago" : d / 365 + " years ago";
    }

    // ------------------------------------------------------------------ size on disk

    /** "128 MB", "..." while it is counted, "" when it cannot be read. */
    static String size(LobbyGames.World w) {
        CompletableFuture<String> f = SIZES.get(w.id());
        if (f == null) {
            Path dir = folder(w);
            f = dir == null ? CompletableFuture.completedFuture("") : CompletableFuture.supplyAsync(() -> count(dir));
            SIZES.put(w.id(), f);
        }
        return f.getNow("...");
    }

    private static String count(Path dir) {
        long[] sum = {0};
        try {
            Files.walkFileTree(dir, new SimpleFileVisitor<>() {
                @Override public FileVisitResult visitFile(Path file, BasicFileAttributes a) {
                    sum[0] += a.size();
                    return FileVisitResult.CONTINUE;
                }
                @Override public FileVisitResult visitFileFailed(Path file, IOException e) { return FileVisitResult.CONTINUE; }
            });
        } catch (IOException e) {
            return "";
        }
        return bytes(sum[0]);
    }

    static String bytes(long b) {
        double mb = b / 1048576.0;
        return mb < 1 ? "Under 1 MB" : mb < 1000 ? Math.round(mb) + " MB" : String.format(Locale.ROOT, "%.1f GB", mb / 1024);
    }

    private static Path folder(LobbyGames.World w) {
        MinecraftClient mc = MinecraftClient.getInstance();
        return mc == null ? null : mc.getLevelStorage().resolve(w.id());
    }

    // ------------------------------------------------------------------ what can be done with a world

    /** Minecraft's loader itself asks about old versions, experimental worlds and backups. */
    static void play(LobbyGames.World w) {
        MinecraftClient mc = MinecraftClient.getInstance();
        LevelSummary s = summaries.get(w.id());
        if (s == null) { LobbyKit.toastFailed("That world is gone"); load(); return; }
        Screen back = LobbyGames.home();
        if (s instanceof LevelSummary.SymlinkLevelSummary) { LobbyGames.open(SymlinkWarningScreen.world(() -> mc.setScreen(back))); return; }
        if (!s.isSelectable()) {
            String note = detail(w).note();
            LobbyKit.toastFailed(note.isEmpty() ? "This world can't be opened" : note);
            return;
        }
        mc.send(() -> mc.createIntegratedServerLoader().start(w.id(), () -> back(back)));
    }

    private static void back(Screen to) {
        load();
        MinecraftClient.getInstance().setScreen(to);
    }

    static void create() {
        MinecraftClient mc = MinecraftClient.getInstance();
        Screen back = LobbyGames.home();
        mc.send(() -> CreateWorldScreen.show(mc, () -> back(back)));
    }

    private static void reading(MinecraftClient mc) { mc.setScreenAndRender(new MessageScreen(Text.translatable("selectWorld.data_read"))); }

    /** Minecraft's Edit World screen: rename, backup, optimise, reset the picture. */
    static void edit(LobbyGames.World w) {
        MinecraftClient mc = MinecraftClient.getInstance();
        Screen back = LobbyGames.home();
        mc.send(() -> {
            reading(mc);
            LevelStorage.Session session;
            try {
                session = mc.getLevelStorage().createSession(w.id());
            } catch (IOException e) {
                failed(mc, w, e, back);
                return;
            } catch (SymlinkValidationException e) {
                mc.setScreen(SymlinkWarningScreen.world(() -> mc.setScreen(back)));
                return;
            }
            Screen edit;
            try {
                edit = EditWorldScreen.create(mc, session, changed -> {
                    session.tryClose();
                    back(back);
                });
            } catch (Exception e) {                     // damaged world data: several kinds of exceptions
                session.tryClose();
                failed(mc, w, e, back);
                return;
            }
            mc.setScreen(edit);
        });
    }

    private static void failed(MinecraftClient mc, LobbyGames.World w, Exception e, Screen back) {
        LOG.error("Couldn't open world {}", w.id(), e);
        KrovexToast.warn("world:" + w.id(), Text.translatable("selectWorld.access_failure").getString(), w.id(), () -> SystemToast.addWorldAccessFailureToast(mc, w.id()));
        back(back);
    }

    /** Makes a zip in the backups folder; Minecraft's own message says how it went. */
    static void backup(LobbyGames.World w) {
        MinecraftClient mc = MinecraftClient.getInstance();
        LobbyKit.toast("Making a backup...");
        CompletableFuture.supplyAsync(() -> {
            try (LevelStorage.Session session = mc.getLevelStorage().createSession(w.id())) {
                return session.createBackup();
            } catch (IOException | SymlinkValidationException | RuntimeException e) {
                LOG.error("Couldn't back up world {}", w.id(), e);
                return -1L;
            }
        }).thenAccept(size -> mc.execute(() -> {
            if (size < 0) LobbyKit.toastFailed("The backup didn't work");
            else LobbyKit.toast("Backup saved, " + bytes(size));
        }));
    }

    static void recreate(LobbyGames.World w) {
        MinecraftClient mc = MinecraftClient.getInstance();
        Screen back = LobbyGames.home();
        mc.send(() -> {
            reading(mc);
            try (LevelStorage.Session session = mc.getLevelStorage().createSession(w.id())) {
                Pair<LevelInfo, GeneratorOptionsHolder> old = mc.createIntegratedServerLoader().loadForRecreation(session);
                LevelInfo info = old.getFirst();
                GeneratorOptionsHolder options = old.getSecond();
                Path packs = CreateWorldScreen.copyDataPack(session.getDirectory(WorldSavePath.DATAPACKS), mc);
                options.initializeIndexedFeaturesLists();
                if (options.generatorOptions().isLegacyCustomizedType())
                    mc.setScreen(new ConfirmScreen(yes -> mc.setScreen(yes ? CreateWorldScreen.create(mc, () -> back(back), info, options, packs) : back),
                            Text.translatable("selectWorld.recreate.customized.title"), Text.translatable("selectWorld.recreate.customized.text"), ScreenTexts.PROCEED, ScreenTexts.CANCEL));
                else mc.setScreen(CreateWorldScreen.create(mc, () -> back(back), info, options, packs));
            } catch (SymlinkValidationException e) {
                mc.setScreen(SymlinkWarningScreen.world(() -> mc.setScreen(back)));
            } catch (Exception e) {
                LOG.error("Couldn't re-create world {}", w.id(), e);
                mc.setScreen(new NoticeScreen(() -> mc.setScreen(back), Text.translatable("selectWorld.recreate.error.title"), Text.translatable("selectWorld.recreate.error.text")));
            }
        });
    }

    static void openFolder(LobbyGames.World w) {
        Path dir = folder(w);
        if (dir != null) Util.getOperatingSystem().open(dir);
    }

    /** Deletes the world like Minecraft's world screen does (it does not go to the recycle bin). */
    static void delete(LobbyGames.World w) {
        MinecraftClient mc = MinecraftClient.getInstance();
        generation++;                                    // a list that is being read now still has it
        worlds = worlds.stream().filter(o -> !o.id().equals(w.id())).toList();
        CompletableFuture.supplyAsync(() -> {
            try (LevelStorage.Session session = mc.getLevelStorage().createSessionWithoutSymlinkCheck(w.id())) {
                session.deleteSessionLock();
                return true;
            } catch (IOException | RuntimeException e) {
                LOG.error("Couldn't delete world {}", w.id(), e);
                return false;
            }
        }).thenAccept(ok -> mc.execute(() -> {
            if (!ok) KrovexToast.warn("world:" + w.id(), Text.translatable("selectWorld.delete_failure").getString(), w.id(), () -> SystemToast.addWorldDeleteFailureToast(mc, w.id()));
            else LobbyKit.toast(w.name() + " was deleted");
            load();
        }));
    }
}
