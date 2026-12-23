package com.krovex.client.gui.deck;

import com.krovex.client.features.StreamerMode;
import com.krovex.client.gui.deck.LobbyPics.Px;
import com.krovex.client.gui.kx.KxAccount;
import com.krovex.client.modules.ModuleRegistry;
import com.krovex.client.stats.KxStats;
import com.krovex.theme.json.Json;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.SkinTextures;

/** The numbers on the Profile page: Krovex's own play stats, and Minecraft's counters from your singleplayer worlds. */
final class LobbyStats {
    private LobbyStats() {}

    /** One line of a list. {@code picture} = key of its picture for LobbyPics, null = none. */
    record Place(String name, double seconds, String picture, Callable<Px> load) {}

    /** Minecraft's counters of all your worlds together. {@code cm} = walked, sprinted and sneaked. */
    record Worlds(long mined, String mostMined, long mobs, String mostMob, long jumps, long cm) {
        boolean any() { return mined + mobs + jumps + cm > 0; }
    }

    static final class Data {
        String name = "", account = "", usual = "", sky = "";
        boolean online;
        SkinTextures skin;
        double total, sp, mp, today, longest, session;
        /** The last seven days, today last: seconds and the day's short name. */
        final double[] week = new double[7];
        final String[] days = new String[7];
        int sessions, worlds, servers, streak, best, kills, deaths, lastKills, lastDeaths, packs;
        List<Place> worldList = List.of(), serverList = List.of(), modules = List.of(), skies = List.of();
        /** null = still being read. */
        Worlds counters;
    }

    // ------------------------------------------------------------------ the game

    static Data live() {
        Data d = new Data();
        Map<String, Object> s = KxStats.data();
        d.name = KxAccount.name();
        d.skin = KxAccount.skin();
        d.online = KxAccount.online();
        d.account = d.online ? "Microsoft account" : "Offline account";
        d.total = num(s, "total");
        d.longest = Math.max(num(s, "longest"), KxStats.sessionSeconds());
        d.session = KxStats.sessionSeconds();
        d.sessions = (int) num(s, "sessions");
        d.kills = (int) num(s, "kills");
        d.deaths = (int) num(s, "deaths");
        d.lastKills = KxStats.sessionKills();
        d.lastDeaths = KxStats.sessionDeaths();
        d.packs = (int) num(s, "packsMade");
        Map<String, Object> where = map(s, "where"), days = map(s, "days");
        d.sp = num(where, "sp");
        d.mp = num(where, "mp");
        LocalDate today = LocalDate.now();
        d.today = num(days, today.toString());
        for (int i = 0; i < 7; i++) {
            LocalDate day = today.minusDays(6 - i);
            d.week[i] = num(days, day.toString());
            d.days[i] = day.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.ENGLISH);
        }
        streak(d, days, today);
        d.worlds = map(s, "worlds").size();
        d.servers = map(s, "servers").size();

        Map<String, Path> worldIcons = new HashMap<>();
        for (LobbyGames.World w : LobbyGames.worlds()) if (w.icon() != null) worldIcons.putIfAbsent(w.name(), w.icon());
        Map<String, byte[]> serverIcons = new HashMap<>();
        for (LobbyGames.Server g : LobbyGames.servers()) if (g.icon() != null) serverIcons.putIfAbsent(g.name(), g.icon());
        d.worldList = places(map(s, "worlds"), n -> n, n -> worldIcons.containsKey(n) ? "stw|" + worldIcons.get(n) : null, n -> {
            Path p = worldIcons.get(n);
            return () -> LobbyPics.png(Files.newInputStream(p));
        });
        d.serverList = places(map(s, "servers"), StreamerMode::place, n -> serverIcons.containsKey(n) ? "sts|" + n + Arrays.hashCode(serverIcons.get(n)) : null, n -> {
            byte[] b = serverIcons.get(n);
            return () -> LobbyPics.png(b);
        });
        d.modules = places(map(s, "modules"), id -> { var m = ModuleRegistry.byId(id); return m == null ? id : m.displayName(); }, n -> null, n -> null);
        d.skies = places(map(s, "skies"), n -> n, n -> null, n -> null);
        d.sky = d.skies.isEmpty() ? "Vanilla" : d.skies.getFirst().name();
        List<Place> when = places(map(s, "timeOfDay"), n -> n, n -> null, n -> null);
        d.usual = when.isEmpty() ? "" : when.getFirst().name();
        d.counters = counters == null || !counters.isDone() ? null : counters.join();
        return d;
    }

    static void reset() { KxStats.reset(); }

    private static List<Place> places(Map<String, Object> m, Function<String, String> shown, Function<String, String> key, Function<String, Callable<Px>> load) {
        List<Place> l = new ArrayList<>();
        for (var e : m.entrySet()) if (e.getValue() instanceof Number n) l.add(new Place(shown.apply(e.getKey()), n.doubleValue(), key.apply(e.getKey()), load.apply(e.getKey())));
        l.sort(Comparator.comparingDouble(Place::seconds).reversed());
        return l;
    }

    /** Days in a row with any play, up to today (or yesterday while today has none yet), and the best run of the last 400 days. */
    private static void streak(Data d, Map<String, Object> days, LocalDate today) {
        int run = 0;
        for (LocalDate day = today.minusDays(400); !day.isAfter(today); day = day.plusDays(1)) {
            run = days.containsKey(day.toString()) ? run + 1 : 0;
            d.best = Math.max(d.best, run);
        }
        LocalDate day = days.containsKey(today.toString()) ? today : today.minusDays(1);
        for (; days.containsKey(day.toString()); day = day.minusDays(1)) d.streak++;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Map<String, Object> d, String key) { return d.get(key) instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of(); }
    private static double num(Map<String, Object> m, String k) { return m.get(k) instanceof Number n ? n.doubleValue() : 0; }

    // ------------------------------------------------------------------ Minecraft's own counters

    private static CompletableFuture<Worlds> counters;
    private static final int MAX_WORLDS = 200, MAX_FILE = 8 << 20;

    /** Adds up the stats file of every singleplayer world in the background (saves/&lt;world&gt;/stats/&lt;you&gt;.json; read only). */
    static void readCounters() {
        if (counters != null && !counters.isDone()) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        Path saves = mc.getLevelStorage().getSavesDirectory();
        String file = mc.getSession().getUuidOrNull() + ".json";
        CompletableFuture<Worlds> f = CompletableFuture.supplyAsync(() -> sum(saves, file));
        if (counters == null) counters = f;
        else f.thenRun(() -> mc.execute(() -> counters = f));                   // the old numbers stay until the new ones are there
    }

    static Worlds sum(Path saves, String file) {
        Map<String, Long> mined = new HashMap<>(), killed = new HashMap<>(), custom = new HashMap<>();
        try (DirectoryStream<Path> worlds = Files.newDirectoryStream(saves)) {
            int n = 0;
            for (Path w : worlds) {
                Path p = w.resolve("stats").resolve(file);
                if (++n > MAX_WORLDS) break;
                try {
                    if (!Files.isRegularFile(p) || Files.size(p) > MAX_FILE) continue;
                    Map<String, Object> s = map(Json.parseObject(Files.readString(p)), "stats");
                    add(mined, map(s, "minecraft:mined"));
                    add(killed, map(s, "minecraft:killed"));
                    add(custom, map(s, "minecraft:custom"));
                } catch (IOException | RuntimeException ignored) {
                    // one damaged file: the other worlds still count
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // no saves folder yet
        }
        long cm = 0;
        for (String k : List.of("walk_one_cm", "sprint_one_cm", "crouch_one_cm")) cm += custom.getOrDefault("minecraft:" + k, 0L);
        return new Worlds(total(mined), most(mined), custom.getOrDefault("minecraft:mob_kills", 0L), most(killed), custom.getOrDefault("minecraft:jump", 0L), cm);
    }

    private static void add(Map<String, Long> to, Map<String, Object> from) { from.forEach((k, v) -> { if (v instanceof Number n) to.merge(k, n.longValue(), Long::sum); }); }

    private static long total(Map<String, Long> m) {
        long t = 0;
        for (long v : m.values()) t += v;
        return t;
    }

    /** "minecraft:grass_block" that was counted most, as "grass block"; "" = none. */
    private static String most(Map<String, Long> m) {
        return m.entrySet().stream().max(Map.Entry.comparingByValue()).map(e -> e.getKey().substring(e.getKey().indexOf(':') + 1).replace('_', ' ')).orElse("");
    }

    // ------------------------------------------------------------------ words

    /** "85h 38m", "12m". */
    static String time(double seconds) {
        long m = Math.round(seconds / 60);
        return m < 60 ? m + "m" : m / 60 + "h " + m % 60 + "m";
    }

    static String number(long n) { return String.format(Locale.ENGLISH, "%,d", n); }

    static String distance(long cm) {
        return cm < 100_000 ? cm / 100 + " m" : String.format(Locale.ENGLISH, cm < 100_000_000 ? "%,.1f km" : "%,.0f km", cm / 100_000.0);
    }

    static String ratio(int kills, int deaths) {
        return deaths == 0 ? kills == 0 ? "-" : Integer.toString(kills) : String.format(Locale.ROOT, "%.2f", kills / (double) deaths);
    }
}
