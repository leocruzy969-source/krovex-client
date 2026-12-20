package com.krovex.client.features.tiers;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.krovex.client.config.ConfigFiles;
import com.krovex.client.features.tiers.TierData.Profile;
import com.krovex.client.features.tiers.TierData.Result;
import com.krovex.client.features.tiers.TierData.Tier;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Asks the tier lists in the background and remembers the answers. The game thread only says who is around
 * ({@link #want}) and reads ({@link #get}). Every answer carries the player's id in the question and nothing else.
 *
 * <p>New tiers show fast in two ways: players near you are asked again as soon as the list allows it, and the lists that
 * publish their newest results are read every 20 seconds, which changes a tag without asking about that player at all.
 */
public final class TierService {
    private TierService() {}

    private static final long NEAR = 60_000, NEAR_UNRANKED = 120_000, TAB = 600_000, FEED = 20_000, STALE = 5_000;
    private static final long FRESH_RESULT = 15 * 60_000;                // a result younger than this beats an older answer
    private static final long KEEP = 7L * 86_400_000;
    private static final int MAX_MEMORY = 4096, MAX_DISK = 3000;

    private static final class Entry {
        volatile Profile profile;                                        // null = not on this list
        volatile boolean answered;
        volatile long at, next, seen;
        volatile boolean busy, rechecked;
    }

    private static final class Source {
        final TierList list;
        final Map<UUID, Entry> entries = new ConcurrentHashMap<>();
        final Map<UUID, Map<TierMode, Tier>> results = new ConcurrentHashMap<>();
        final AtomicInteger open = new AtomicInteger();
        volatile long nextAsk, pausedUntil, feedAt;
        volatile int fails;
        Source(TierList list) { this.list = list; }
    }

    private record Want(List<UUID> near, List<UUID> tab, Set<TierList> lists, long at) {}

    private static final Map<TierList, Source> SOURCES = new EnumMap<>(TierList.class);
    static { for (TierList l : TierList.values()) SOURCES.put(l, new Source(l)); }

    private static volatile Want want;
    private static volatile int version;
    private static volatile boolean dirty;
    private static Thread worker;
    private static boolean loaded;
    private static HttpClient http;
    private static Path file;
    /** Only the offline check sets this: another address instead of the real site. */
    static volatile java.util.function.UnaryOperator<String> address = s -> s;
    static volatile long speed = 1;

    /** Changes whenever an answer changed, so names built from the answers can be kept until then. */
    public static int version() { return version; }

    /** What this list says about the player; null = not on it, or not known yet. */
    public static Profile get(TierList list, UUID player) {
        Entry e = SOURCES.get(list).entries.get(player);
        return e == null ? null : e.profile;
    }

    /** Game thread, about twice a second while the module is on. Without it the worker stops by itself. */
    public static synchronized void want(List<UUID> near, List<UUID> tab, Set<TierList> lists, Path cache) {
        want = new Want(near, tab, lists.isEmpty() ? EnumSet.noneOf(TierList.class) : EnumSet.copyOf(lists), now());
        file = cache;
        if (worker != null) return;
        worker = new Thread(TierService::work, "Krovex tiers");
        worker.setDaemon(true);
        worker.start();
    }

    private static long now() { return System.currentTimeMillis(); }

    private static void work() {
        long saved = now();
        try {
            if (!loaded) { loaded = true; load(); }
            if (http == null) http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6)).followRedirects(HttpClient.Redirect.NORMAL).build();
            while (true) {
                Want w = want;
                synchronized (TierService.class) {
                    if (now() - want.at() > 5000) break;
                }
                for (TierList l : w.lists()) step(SOURCES.get(l), w);
                if (dirty && now() - saved > 60_000) { saved = now(); save(); }
                Thread.sleep(Math.max(5, 100 / speed));
            }
        } catch (InterruptedException ignored) {
        } catch (Throwable t) {
            LoggerFactory.getLogger("krovex-client").warn("Tier Tagger: the lookup stopped ({})", t.toString());
        } finally {
            if (dirty) save();
            synchronized (TierService.class) { worker = null; }
        }
    }

    // ------------------------------------------------------------------------------------------------ whom to ask

    private static void step(Source s, Want w) {
        long now = now();
        if (now < s.pausedUntil || now < s.nextAsk || s.open.get() >= 2) return;
        if (s.list.recent != null && now - s.feedAt >= FEED / speed && !(w.near().isEmpty() && w.tab().isEmpty())) {
            s.feedAt = now;
            ask(s, s.list.recent, null, null);
            return;
        }
        UUID next = pick(s, w, now);
        if (next == null) return;
        Entry e = s.entries.computeIfAbsent(next, k -> new Entry());
        e.busy = true;
        e.seen = now;
        String id = next.toString();
        ask(s, s.list.profile + (s.list.dashes ? id : id.replace("-", "")), next, e);
    }

    /** Players near you that were never asked, then the Tab list's, then the ones whose answer is old. */
    private static UUID pick(Source s, Want w, long now) {
        for (UUID u : w.near()) if (fresh(s.entries.get(u))) return u;
        for (UUID u : w.tab()) if (fresh(s.entries.get(u))) return u;
        UUID oldest = null;
        long best = Long.MAX_VALUE;
        for (UUID u : w.near()) {
            Entry e = s.entries.get(u);
            if (e == null) continue;
            e.seen = now;
            if (!e.busy && now >= e.next && e.at < best) { best = e.at; oldest = u; }
        }
        if (oldest != null) return oldest;
        for (UUID u : w.tab()) {
            Entry e = s.entries.get(u);
            if (e == null) continue;
            e.seen = now;
            if (!e.busy && now >= e.next && now - e.at >= TAB / speed && e.at < best) { best = e.at; oldest = u; }
        }
        return oldest;
    }

    private static boolean fresh(Entry e) { return e == null || !e.busy && !e.answered && e.next <= now(); }

    // ------------------------------------------------------------------------------------------------ asking

    private static void ask(Source s, String url, UUID player, Entry entry) {
        s.nextAsk = now() + s.list.gap / speed;
        s.open.incrementAndGet();
        HttpRequest r = HttpRequest.newBuilder(URI.create(address.apply(url))).timeout(Duration.ofSeconds(10))
                .header("User-Agent", "KrovexClient").header("Accept", "application/json").GET().build();
        http.sendAsync(r, HttpResponse.BodyHandlers.ofString()).whenComplete((a, problem) -> {
            try {
                if (problem != null) failed(s, entry, 0);
                else if (player == null) feed(s, a);
                else answer(s, player, entry, a);
            } catch (RuntimeException e) {
                failed(s, entry, 0);                                     // an answer that makes no sense
            } finally {
                if (entry != null) entry.busy = false;
                s.open.decrementAndGet();
            }
        });
    }

    private static void answer(Source s, UUID player, Entry e, HttpResponse<String> a) {
        int code = a.statusCode();
        if (code != 200 && code != 404 && code != 400) { limits(s, e, a); return; }
        Profile p = code == 200 ? TierData.profile(s.list, a.body()) : null;
        Map<TierMode, Tier> newer = s.results.get(player);
        if (newer != null) for (var n : newer.entrySet()) p = merge(p, n.getKey(), n.getValue());
        s.fails = 0;
        long now = now(), age = Math.max(0, maxAge(a)) * 1000;
        boolean stale = "STALE".equalsIgnoreCase(a.headers().firstValue("x-cache").orElse(""));
        boolean again = stale && !e.rechecked;                           // an old answer, and the list is making a new one
        e.rechecked = again;
        e.next = now + (again ? STALE : Math.max(p == null ? NEAR_UNRANKED : NEAR, age)) / speed;
        e.at = now;
        boolean changed = !e.answered || !java.util.Objects.equals(e.profile, p);
        e.answered = true;
        e.profile = p;
        if (changed) { version++; dirty = true; }
        else if (p != null) dirty = true;
        if (s.entries.size() > MAX_MEMORY) forget(s, now);
        budget(s, a);
    }

    private static void feed(Source s, HttpResponse<String> a) {
        if (a.statusCode() != 200) { limits(s, null, a); return; }
        long now = now();
        s.fails = 0;
        s.results.values().removeIf(m -> m.values().stream().allMatch(t -> now - t.attained() * 1000 > FRESH_RESULT));
        List<Result> list = TierData.results(a.body());
        for (int i = list.size() - 1; i >= 0; i--) {                     // oldest first, so the newest stays
            Result r = list.get(i);
            if (now - r.tier().attained() * 1000 > FRESH_RESULT) continue;
            s.results.computeIfAbsent(r.player(), k -> new ConcurrentHashMap<>()).put(r.mode(), r.tier());
            Entry e = s.entries.get(r.player());
            if (e == null || !e.answered) continue;
            Profile p = merge(e.profile, r.mode(), r.tier());
            if (!java.util.Objects.equals(p, e.profile)) { e.profile = p; version++; dirty = true; }
        }
        budget(s, a);
    }

    private static Profile merge(Profile p, TierMode mode, Tier result) {
        if (now() - result.attained() * 1000 > FRESH_RESULT) return p;
        if (p == null) return new Profile("", Map.of(mode, result));
        Tier has = p.tiers().get(mode);
        return has != null && has.attained() >= result.attained() ? p : p.with(mode, result);
    }

    // ------------------------------------------------------------------------------------------------ being polite

    private static void limits(Source s, Entry e, HttpResponse<?> a) {
        int code = a.statusCode();
        if (code == 429 || code == 503) {
            long wait = 60;
            try { wait = Math.clamp(Long.parseLong(a.headers().firstValue("Retry-After").orElse("60").trim()), 1, 3600); }
            catch (NumberFormatException ignored) { }
            s.pausedUntil = now() + wait * 1000 / speed;
            if (e != null) e.next = s.pausedUntil;
        } else failed(s, e, code == 401 || code == 403 ? 600_000 : 0);
    }

    /** 5, 10, 20 ... up to 300 seconds of rest for this list. */
    private static void failed(Source s, Entry e, long atLeast) {
        int n = Math.min(s.fails++, 6);
        s.pausedUntil = now() + Math.max(atLeast, Math.min(300_000, 5000L << n)) / speed;
        if (e != null) e.next = s.pausedUntil;
    }

    /** Nearly out of questions for this minute: wait for the next one. */
    private static void budget(Source s, HttpResponse<?> a) {
        long left = header(a, "x-ratelimit-remaining"), reset = header(a, "x-ratelimit-reset");
        if (left >= 0 && left < 10) s.pausedUntil = now() + Math.clamp(reset < 0 ? 60 : reset, 1, 120) * 1000 / speed;
    }

    private static long header(HttpResponse<?> a, String name) {
        try { return Long.parseLong(a.headers().firstValue(name).orElse("-1").trim()); }
        catch (NumberFormatException e) { return -1; }
    }

    private static final Pattern MAX_AGE = Pattern.compile("max-age=(\\d{1,6})");
    private static long maxAge(HttpResponse<?> a) {
        Matcher m = MAX_AGE.matcher(a.headers().firstValue("Cache-Control").orElse(""));
        if (!m.find()) return 0;
        // an answer a shared cache has kept for a while runs out sooner
        return Math.min(86_400, Long.parseLong(m.group(1)) - Math.max(0, header(a, "Age")));
    }

    private static void forget(Source s, long now) {
        s.entries.entrySet().stream().filter(x -> !x.getValue().busy && now - x.getValue().seen > 60_000)
                .sorted(java.util.Comparator.comparingLong(x -> x.getValue().seen)).limit(MAX_MEMORY / 4)
                .map(Map.Entry::getKey).toList().forEach(s.entries::remove);
    }

    // ------------------------------------------------------------------------------------------------ the small file

    private static void load() {
        try {
            if (!Files.exists(file)) return;
            JsonObject root = JsonParser.parseString(ConfigFiles.readText(file)).getAsJsonObject();
            long now = now();
            for (Source s : SOURCES.values()) {
                if (!(root.get(s.list.key) instanceof JsonObject players)) continue;
                for (var p : players.entrySet()) {
                    UUID id = TierData.uuid(p.getKey());
                    if (id == null || !(p.getValue() instanceof JsonObject o) || !(o.get("tiers") instanceof JsonObject t)) continue;
                    long at = o.get("at").getAsLong();
                    if (at > now || now - at > KEEP) continue;
                    Map<TierMode, Tier> tiers = new EnumMap<>(TierMode.class);
                    for (Map.Entry<String, JsonElement> e : t.entrySet()) {
                        TierMode m = TierMode.of(e.getKey());
                        Tier tier = TierData.tier(e.getValue().getAsString(), false, 0);
                        if (m != null && tier != null) tiers.put(m, tier);
                    }
                    if (tiers.isEmpty()) continue;
                    Entry e = new Entry();                               // shown at once, asked again as soon as it is seen
                    e.profile = new Profile(o.has("region") ? o.get("region").getAsString() : "", tiers);
                    e.at = e.seen = at;
                    s.entries.putIfAbsent(id, e);
                }
            }
            version++;
        } catch (Exception ignored) {
            // only a memory of old answers: the lists are asked again
        }
    }

    private static void save() {
        dirty = false;
        JsonObject root = new JsonObject();
        long now = now();
        for (Source s : SOURCES.values()) {
            JsonObject players = new JsonObject();
            s.entries.entrySet().stream().filter(x -> x.getValue().profile != null && now - x.getValue().at < KEEP)
                    .sorted(java.util.Comparator.comparingLong(x -> -x.getValue().at)).limit(MAX_DISK / TierList.values().length)
                    .forEach(x -> {
                        Profile p = x.getValue().profile;
                        if (p == null) return;
                        JsonObject o = new JsonObject(), t = new JsonObject();
                        o.addProperty("at", x.getValue().at);
                        if (!p.region().isEmpty()) o.addProperty("region", p.region());
                        p.tiers().forEach((m, tier) -> t.addProperty(m.label, tier.label()));
                        o.add("tiers", t);
                        players.add(x.getKey().toString(), o);
                    });
            if (!players.isEmpty()) root.add(s.list.key, players);
        }
        try { ConfigFiles.save(file, root.toString()); }
        catch (RuntimeException ignored) { }
    }
}
