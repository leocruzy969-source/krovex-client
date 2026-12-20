package com.krovex.client.features.tiers;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What the tier lists answer, read into one shape. Plain Java, so it can be checked against saved answers. */
public final class TierData {
    private TierData() {}

    /** level 1 (best) to 5; place 0 = high, 1 = mid (only PvPHQ has it), 2 = low; attained = unix seconds, 0 when unknown. */
    public record Tier(int level, int place, boolean retired, long attained) {
        /** Smaller is better. */
        public int rank() { return level * 3 + place; }
        public String label() { return (retired ? "R" : "") + (place == 0 ? "HT" : place == 1 ? "MT" : "LT") + level; }
    }

    public record Profile(String region, Map<TierMode, Tier> tiers) {
        /** The best tier; one that is still active goes before a retired one. Null when there is none to show. */
        public Map.Entry<TierMode, Tier> best(boolean retired) {
            Map.Entry<TierMode, Tier> best = null;
            for (var e : tiers.entrySet()) {
                Tier t = e.getValue();
                if (t.retired() && !retired) continue;
                if (best == null || score(t) < score(best.getValue())) best = e;
            }
            return best;
        }
        private static int score(Tier t) { return t.rank() + (t.retired() ? 100 : 0); }

        Profile with(TierMode mode, Tier tier) {
            Map<TierMode, Tier> m = new EnumMap<>(TierMode.class);
            m.putAll(tiers);
            m.put(mode, tier);
            return new Profile(region, m);
        }
    }

    /** One result from a list's newest results. */
    public record Result(UUID player, TierMode mode, Tier tier) {}

    private static final Pattern LABEL = Pattern.compile("(R?)([HML])T([1-5])");

    /** "LT3", "RHT1", "MT2"; null for anything else. */
    public static Tier tier(String label, boolean retired, long attained) {
        Matcher m = LABEL.matcher(label == null ? "" : label.trim().toUpperCase(java.util.Locale.ROOT));
        if (!m.matches()) return null;
        int place = m.group(2).equals("H") ? 0 : m.group(2).equals("M") ? 1 : 2;
        return new Tier(m.group(3).charAt(0) - '0', place, retired || !m.group(1).isEmpty(), attained);
    }

    /** A list's answer about one player; null when the player is not on it. Throws when the answer makes no sense. */
    public static Profile profile(TierList list, String body) {
        if (body == null || body.isBlank()) return null;                 // NovaTiers: an empty answer = not on the list
        JsonElement root = JsonParser.parseString(body);
        if (root.isJsonNull()) return null;
        JsonObject o = root.getAsJsonObject();
        Map<TierMode, Tier> tiers = new EnumMap<>(TierMode.class);
        switch (list) {
            case NOVATIERS -> {
                JsonObject retired = object(o, "retiredTiers");
                JsonObject t = object(o, "tiers");
                if (t != null) for (var e : t.entrySet())
                    put(tiers, e.getKey(), tier(string(e.getValue()), retired != null && bool(retired.get(e.getKey())), 0));
            }
            case PVPHQ -> {
                if (o.get("ranked") instanceof JsonArray a) for (JsonElement e : a) {
                    if (!(e instanceof JsonObject r) || bool(r.get("unranked"))) continue;
                    put(tiers, string(r.get("gametype")), tier(string(r.get("tier")), bool(r.get("retired")), 0));
                }
            }
            default -> {
                JsonObject r = object(o, "rankings");
                if (r != null) for (var e : r.entrySet())
                    if (e.getValue() instanceof JsonObject v) put(tiers, e.getKey(), numbers(v.get("tier"), v.get("pos"), bool(v.get("retired")), v.get("attained")));
            }
        }
        String region = string(o.get("region"));
        return tiers.isEmpty() ? null : new Profile(region == null ? "" : region.replaceAll("[^A-Za-z]", ""), tiers);
    }

    /** MCTiers and SubTiers: the newest results, newest first. */
    public static List<Result> results(String body) {
        List<Result> out = new ArrayList<>();
        for (JsonElement e : JsonParser.parseString(body).getAsJsonArray()) {
            if (!(e instanceof JsonObject o) || !(o.get("player") instanceof JsonObject p)) continue;
            UUID id = uuid(string(p.get("uuid")));
            TierMode mode = TierMode.of(string(o.get("gamemode")));
            Tier t = numbers(o.get("result_tier"), o.get("result_pos"), false, o.get("at"));
            if (id != null && mode != null && t != null) out.add(new Result(id, mode, t));
        }
        return out;
    }

    private static void put(Map<TierMode, Tier> tiers, String slug, Tier t) {
        TierMode m = TierMode.of(slug);
        if (m == null || t == null) return;
        Tier old = tiers.get(m);                                         // two names for one gamemode: the better one
        if (old == null || t.rank() < old.rank()) tiers.put(m, t);
    }

    private static Tier numbers(JsonElement tier, JsonElement pos, boolean retired, JsonElement attained) {
        int level = (int) number(tier);
        if (level < 1 || level > 5) return null;
        return new Tier(level, number(pos) == 0 ? 0 : 2, retired, Math.max(0, number(attained)));
    }

    private static long number(JsonElement e) {
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber() ? e.getAsLong() : -1;
    }
    private static boolean bool(JsonElement e) { return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isBoolean() && e.getAsBoolean(); }
    private static String string(JsonElement e) { return e != null && e.isJsonPrimitive() ? e.getAsString() : null; }
    private static JsonObject object(JsonObject o, String key) { return o.get(key) instanceof JsonObject x ? x : null; }

    static UUID uuid(String s) {
        if (s == null) return null;
        String h = s.replace("-", "");
        if (!h.matches("[0-9a-fA-F]{32}")) return null;
        return new UUID(Long.parseUnsignedLong(h.substring(0, 16), 16), Long.parseUnsignedLong(h.substring(16), 16));
    }
}
