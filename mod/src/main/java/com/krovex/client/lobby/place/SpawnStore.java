package com.krovex.client.lobby.place;

import com.krovex.client.KrovexConfigPaths;
import com.krovex.client.config.ConfigFiles;
import com.krovex.client.features.ServerNotes;
import com.krovex.theme.json.Json;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;
import net.minecraft.util.Formatting;

/**
 * The saved spawns: {@code config/krovex-client/lobby-servers/index.json}, one {@code <id>.spawn} ({@link SpawnSnap}) and one
 * {@code <id>.png} (card picture) per server. They stay on this PC. Any thread; the index is kept in memory, so
 * {@link #find} is quick enough for every frame.
 */
public final class SpawnStore {
    private SpawnStore() {}

    /** The most servers; the one that was not used for the longest time goes first. */
    public static final int MOST = 24;

    /** {@code saved, used} = clock times in ms; {@code again} = catch it anew on the next join. */
    public record Entry(String id, String name, String address, long saved, long used, boolean again) {}

    private static final Pattern ID = Pattern.compile("[0-9a-f]{16}");

    private static Map<String, Entry> entries;
    /** Held while a file is written or read (some 0.1 s), taken before the lock of the class; the render thread waits for neither. */
    private static final Object FILES = new Object();
    /** What the index file has to say; null = it says so already. */
    private static String unwritten;
    /** Neither the index nor its copy could be read: then nobody knows which files are left over. */
    private static boolean lost;

    private static Path folder() { return KrovexConfigPaths.configDir().resolve("lobby-servers"); }
    private static Path index() { return folder().resolve("index.json"); }
    /** The index once more: without it all the saved spawns would be lost. */
    private static Path spare() { return folder().resolve("index-copy.json"); }
    private static Path file(String id) { return folder().resolve(id + ".spawn"); }
    public static Path picture(String id) { return folder().resolve(id + ".png"); }

    /** The same for every way to write one address: 16 letters and digits that do not show it. */
    public static String id(String address) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(ServerNotes.key(address).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(h, 0, 8);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static synchronized Map<String, Entry> entries() {
        if (entries != null) return entries;
        entries = new LinkedHashMap<>();
        if (!Files.exists(index())) return entries;
        lost = !read(index()) && !(Files.exists(spare()) && read(spare()));
        return entries;
    }

    private static boolean read(Path index) {
        try {
            for (var e : Json.parseObject(ConfigFiles.readText(index)).entrySet())
                if (e.getValue() instanceof Map<?, ?> m && ID.matcher(e.getKey()).matches() && m.get("address") instanceof String && Files.exists(file(e.getKey())))
                    entries.put(e.getKey(), new Entry(e.getKey(), String.valueOf(m.get("name")), String.valueOf(m.get("address")), time(m.get("saved")), time(m.get("used")), Boolean.TRUE.equals(m.get("again"))));
            return true;
        } catch (IOException | RuntimeException e) {
            ConfigFiles.keepBroken(index, e);
            return false;
        }
    }

    private static long time(Object o) { return o instanceof Number n ? n.longValue() : 0; }

    private static void put(Entry e) {
        entries().put(e.id(), e);
        changed();
    }

    private static void changed() {
        Map<String, Object> all = new LinkedHashMap<>();
        for (Entry e : entries().values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", e.name());
            m.put("address", e.address());
            m.put("saved", e.saved());
            m.put("used", e.used());
            m.put("again", e.again());
            all.put(e.id(), m);
        }
        unwritten = Json.write(all, true);
    }

    /** Brings the index file up to date. Not on the render thread. */
    private static void write() {
        synchronized (FILES) {
            String now;
            synchronized (SpawnStore.class) {
                now = unwritten;
                unwritten = null;
            }
            if (now == null) return;
            ConfigFiles.save(index(), now);
            ConfigFiles.save(spare(), now);
        }
    }

    public static synchronized List<Entry> all() { return new ArrayList<>(entries().values()); }
    /** Null = nothing saved for this id. */
    public static synchronized Entry find(String id) { return entries().get(id); }

    /** Should the spawn be caught on this join? */
    public static synchronized boolean wanted(String address) {
        Entry e = entries().get(id(address));
        return e == null || e.again();
    }

    /** Is this what is saved already? Not on the game's threads. */
    static boolean same(String id, SpawnSnap snap) {
        try {
            SpawnSnap old = load(id);
            return old != null && old.sizeX == snap.sizeX && old.sizeZ == snap.sizeZ && Arrays.equals(old.blocks, snap.blocks) && Arrays.equals(old.palette, snap.palette);
        } catch (IOException e) {
            return false;                                          // it cannot be read any more: high time for a new one
        }
    }

    /** "Refresh on next join" on or off. Not on the render thread. */
    public static void again(String id, boolean on) {
        synchronized (SpawnStore.class) {
            Entry e = entries().get(id);
            if (e != null) put(new Entry(id, e.name(), e.address(), e.saved(), e.used(), on));
        }
        write();
    }

    /** The place was shown in the lobby. Any thread: the file is written on another one. */
    public static void used(String id) {
        synchronized (SpawnStore.class) {
            Entry e = entries().get(id);
            if (e == null) return;
            put(new Entry(id, e.name(), e.address(), e.saved(), System.currentTimeMillis(), e.again()));
        }
        CompletableFuture.runAsync(SpawnStore::write);
    }

    /** Saves a complete catch in place of the one before; the old one stays when this throws. Not on the game's threads. */
    public static void save(String name, String address, SpawnSnap snap) throws IOException {
        String id = id(address);
        synchronized (FILES) {
            Files.createDirectories(folder());
            Path half = folder().resolve(id + ".new");
            try {
                snap.write(Files.newOutputStream(half));
                Files.move(half, file(id), StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(half);
            }
            Files.deleteIfExists(picture(id));
            synchronized (SpawnStore.class) {
                long now = System.currentTimeMillis();
                put(new Entry(id, Formatting.strip(name), address, now, now, false));
                while (entries().size() > MOST) entries().remove(entries().values().stream().filter(e -> !e.id().equals(id)).min(Comparator.comparingLong(Entry::used)).orElseThrow().id());
                changed();
            }
            write();
            sweep();
        }
    }

    /** Files nobody knows any more: from a game that was closed while saving, or that were in use when their place was deleted. */
    private static void sweep() {
        if (lost || ConfigFiles.leftAlone(index())) return;        // the index could not be read this time, so nothing is known
        try (var files = Files.list(folder())) {
            for (Path f : files.toList()) {
                String n = f.getFileName().toString();
                int dot = n.lastIndexOf('.');
                if (dot == 16 && ID.matcher(n.substring(0, dot)).matches() && (n.endsWith(".new") || find(n.substring(0, dot)) == null)) Files.deleteIfExists(f);
            }
        } catch (IOException ignored) { }                          // next time
    }

    /** Null when there is none. Not on the render thread. */
    public static SpawnSnap load(String id) throws IOException {
        if (find(id) == null) return null;
        synchronized (FILES) {
            return Files.exists(file(id)) ? SpawnSnap.read(Files.newInputStream(file(id))) : null;
        }
    }

    /** Not on the render thread. */
    public static void delete(String id) {
        synchronized (SpawnStore.class) {
            if (entries().remove(id) == null) return;
            changed();
        }
        synchronized (FILES) {
            write();
            try {
                Files.deleteIfExists(file(id));
                Files.deleteIfExists(picture(id));
            } catch (IOException ignored) { }               // still in use: it is not in the index any more, and swept later
        }
    }
}
