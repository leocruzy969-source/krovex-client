package com.krovex.client.packmaker;

import com.krovex.theme.json.Json;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * A Pack Maker recipe: every setting of the web Pack Maker (design/pack-maker/web-pack-maker.html, DEF) with the same
 * keys, value types and defaults, in the same key order. PM1 codes ({@link #encode}) are byte-for-byte what the web
 * version makes for the same settings (JSON of the values that differ from DEF, in DEF order, UTF-8, base64), and
 * {@link #decode} / {@link #clean} accept exactly what the web version accepts, so codes work both ways.
 */
public final class Recipe {
    /** DEF, in the web version's key order. Numbers are Double, switches Boolean, choices String. */
    public static final Map<String, Object> DEF = new LinkedHashMap<>();
    static {
        Object[] d = {"logo", "", "type", "spearmace", "name", "", "desc", "", "c1", "#2b2b33", "c2", "#22d3ee", "two", false,
                "animated", false, "animStyle", "lace", "animSpeed", 2,
                "iSword", true, "iSpear", true, "iMace", true, "iAxe", true, "iPick", true, "iArmor", true, "iWorn", true, "iTotem", true,
                "iPearl", true, "iApple", true, "mats", "all", "handle", "wood", "edge", "tint",
                "fp", 62, "tp", 100, "hotbar", "clear", "outline", "gray", "sel", "white", "cross", "plus", "hearts", false, "xp", false,
                "inv", true, "chest", true,
                "sky", "stars", "skyRes", 256, "glint", true, "glintStyle", "soft", "glintPct", 135, "fire", "classic", "particles", true,
                "pumpkin", true, "rain", false,
                "art", "auto", "hint", 15, "blockLine", "pack", "lineW", 2.5, "ver", "75", "coverStyle", "classic", "iProj", true,
                "armorBar", false, "foodBar", false, "stations", true, "skyMove", 0,
                "snd_crit", "vanilla", "snd_strong", "vanilla", "snd_knock", "vanilla", "snd_sweep", "vanilla", "snd_hurt", "vanilla",
                "snd_totem", "vanilla", "snd_mace", "vanilla", "snd_ding", "vanilla", "iBow", true, "iCrossbow", true, "iTrident", true,
                "iArrow", true, "iElytra", true, "iCrystal", true, "iShovel", false, "iHoe", false, "iSteak", true,
                // Krovex only (after the web keys, so codes for the web settings stay the same; the web ignores these)
                "iShield", false, "iUtil", false, "buttons", "vanilla", "clearView", false, "splash", "",
                "snd_levelup", "vanilla", "snd_shield", "vanilla", "snd_pearl", "vanilla", "snd_bow", "vanilla", "snd_eat", "vanilla",
                // armor trim colours and Minecraft's text colour (since 0.1.312)
                "trims", "vanilla", "textTint", "vanilla",
                // Bedwars blocks: wool, terracotta and glass (since 0.1.314)
                "bedwars", "vanilla",
                // your skin as your totem: only the switch is kept, never the skin
                "totemSkin", false};
        for (int i = 0; i < d.length; i += 2) DEF.put((String) d[i], d[i + 1] instanceof Integer n ? (Object) n.doubleValue() : d[i + 1]);
    }

    public static final Pattern LOGO_RE = Pattern.compile("^data:image/(png|jpeg);base64,[A-Za-z0-9+/=]+$");

    /** The web's PRESETS (swatches and the Line colours): theme, c1, c2 (or null), sky. */
    public record Preset(String theme, String c1, String c2, String sky) { public boolean two() { return c2 != null; } }
    public static final List<Preset> PRESETS = List.of(
            new Preset("Rose", "#ff5d8f", null, "clouds"), new Preset("Violet", "#8b5cf6", null, "nebula"), new Preset("Gold", "#f5b83d", null, "clouds"),
            new Preset("Black", "#2b2b33", null, "stars"), new Preset("Gray", "#8d929c", null, "gradient"), new Preset("Nebula", "#7c3aed", "#22d3ee", "nebula"),
            new Preset("Crimson", "#d7263d", null, "gradient"), new Preset("Ocean", "#1e9be0", null, "clouds"), new Preset("Emerald", "#22b573", null, "clouds"),
            new Preset("Cherry", "#f4a7b9", null, "clouds"), new Preset("Ice", "#bfe6f5", null, "clouds"), new Preset("Sunset", "#ff7a3d", "#ff3d81", "gradient"));

    /** The web's TYPES: which item switches each pack type turns off. */
    public static final Map<String, List<String>> TYPE_OFF = Map.of("spearmace", List.of(), "sword", List.of("iSpear", "iMace"),
            "axe", List.of("iSpear", "iMace"), "crystal", List.of("iSpear", "iMace", "iAxe"), "mace", List.of("iSpear"), "survival", List.of());
    public static final Map<String, List<String>> TYPE_COVER = Map.of("spearmace", List.of("mace", "spear"), "sword", List.of("sword", "sword"),
            "axe", List.of("axe", "sword"), "crystal", List.of("totem"), "mace", List.of("mace"), "survival", List.of("pickaxe", "sword"));
    public static final List<String> ITEM_FLAGS = List.of("iSword", "iSpear", "iMace", "iAxe", "iPick", "iArmor", "iWorn", "iTotem", "iPearl", "iApple", "iSteak");
    public static final List<String> EXTRA_ON = List.of("iBow", "iCrossbow", "iTrident", "iArrow", "iElytra", "iCrystal", "iProj");

    public final Map<String, Object> v = new LinkedHashMap<>(DEF);

    public Recipe() {}

    public Recipe copy() { Recipe r = new Recipe(); r.v.putAll(v); return r; }

    // ------------------------------------------------------------------ typed access

    public String s(String k) { return v.get(k) instanceof String s ? s : String.valueOf(DEF.get(k)); }
    public boolean b(String k) { return v.get(k) instanceof Boolean b ? b : Boolean.TRUE.equals(DEF.get(k)); }
    public double n(String k) { return v.get(k) instanceof Number n ? n.doubleValue() : ((Number) DEF.get(k)).doubleValue(); }
    public int i(String k) { return (int) n(k); }
    public void set(String k, Object val) { v.put(k, val instanceof Integer n ? (Object) n.doubleValue() : val); }

    /** recipe().name: the trimmed name, or "My pack". */
    public String name() { String n = s("name").strip(); return n.isEmpty() ? "My pack" : n; }

    /** The web's fileName(r): the pack zip's file name. */
    public static String fileName(String name) {
        String n = name.replaceAll("[\\\\/:*?\"<>|]+", " ").replaceAll("\\s+", " ").strip();
        if (n.isEmpty() || n.equals(".") || n.equals("..")) n = "My pack";
        return n + ".zip";
    }

    public String fileName() { return fileName(name()); }

    /** Picking a pack type switches the item list like the web version (TYPES.off, the extra items back on). */
    public void setType(String type) {
        set("type", type);
        List<String> off = TYPE_OFF.getOrDefault(type, List.of());
        for (String f : ITEM_FLAGS) set(f, !off.contains(f));
        for (String f : EXTRA_ON) set(f, true);
    }

    // ------------------------------------------------------------------ PM1 codes

    /** recipeDiff(recipe()): the values that differ from DEF, in DEF order (the name as recipe() gives it). */
    public Map<String, Object> diff() {
        Map<String, Object> r = new LinkedHashMap<>(v);
        r.put("name", name());
        Map<String, Object> o = new LinkedHashMap<>();
        for (var e : DEF.entrySet()) {
            Object a = r.get(e.getKey()), d = e.getValue();
            if (!same(a, d)) o.put(e.getKey(), a);
        }
        return o;
    }

    private static boolean same(Object a, Object b) {
        if (a instanceof Number x && b instanceof Number y) return x.doubleValue() == y.doubleValue();
        return a != null && a.equals(b);
    }

    public String encode() {
        return "PM1:" + Base64.getEncoder().encodeToString(jsonCompact(diff()).getBytes(StandardCharsets.UTF_8));
    }

    public static Map<String, Object> decode(String code) {
        code = code == null ? "" : code.strip();
        if (!code.startsWith("PM1:")) throw new IllegalArgumentException("That is not a recipe code. Codes start with PM1:");
        Object o;
        try {
            byte[] raw = Base64.getDecoder().decode(code.substring(4).replaceAll("[\\t\\n\\f\\r ]", ""));
            String text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(raw)).toString();
            o = Json.parse(text);
        } catch (CharacterCodingException | RuntimeException e) {
            throw new IllegalArgumentException("That recipe code is damaged. Copy it again and paste the whole thing.");
        }
        return clean(o);
    }

    /** cleanRecipe(o): keeps the known keys whose value has the same type as the default; strings cut to 80. */
    public static Map<String, Object> clean(Object obj) {
        if (!(obj instanceof Map<?, ?> o)) throw new IllegalArgumentException("That recipe is empty.");
        Map<String, Object> out = new LinkedHashMap<>();
        for (var e : DEF.entrySet()) {
            String k = e.getKey();
            if (!o.containsKey(k)) continue;
            Object val = o.get(k), d = e.getValue();
            boolean sameType = d instanceof String ? val instanceof String : d instanceof Boolean ? val instanceof Boolean : val instanceof Number;
            if (!sameType) continue;
            if (k.equals("logo")) {
                String s = (String) val;
                if (s.length() < 300000 && LOGO_RE.matcher(s).matches()) out.put(k, s);
                continue;
            }
            if ((k.equals("c1") || k.equals("c2")) && !Px.isHex((String) val)) continue;
            if (val instanceof String s) out.put(k, s.length() > 80 ? s.substring(0, 80) : s);
            else if (val instanceof Number n) out.put(k, n.doubleValue());
            else out.put(k, val);
        }
        return out;
    }

    /**
     * applyRecipe: DEF overlaid with {@code o}. Values the web page's controls cannot hold are fixed like the browser
     * does: sliders clamp to their range and step, an unknown choice falls back to the default.
     */
    public static Recipe apply(Map<String, Object> o) {
        Recipe r = new Recipe();
        r.v.putAll(o);
        r.range("fp", 35, 100, 1);
        r.range("tp", 35, 100, 1);
        r.range("hint", 0, 50, 5);
        r.range("glintPct", 60, 200, 5);
        r.range("lineW", 1, 4, 0.5);
        for (var e : CHOICES.entrySet()) {
            Object val = r.v.get(e.getKey());
            String cur = val instanceof Number n ? (n.doubleValue() == Math.rint(n.doubleValue()) ? Long.toString((long) n.doubleValue()) : "?") : String.valueOf(val);
            boolean ok = false;
            for (String[] opt : e.getValue()) if (opt[0].equals(cur)) ok = true;
            if (!ok) r.v.put(e.getKey(), DEF.get(e.getKey()));
        }
        if (Px.isHex(r.s("c1"))) r.set("c1", r.s("c1").toLowerCase());
        if (Px.isHex(r.s("c2"))) r.set("c2", r.s("c2").toLowerCase());
        return r;
    }

    private void range(String k, double min, double max, double step) {
        double x = Math.clamp(n(k), min, max);
        x = Math.round((x - min) / step) * step + min;
        set(k, Math.clamp(x, min, max));
    }

    /** Every choice of the web page (value, label), in its order. Number choices hold their number as text. */
    public static final Map<String, String[][]> CHOICES = new LinkedHashMap<>();
    static {
        CHOICES.put("type", new String[][] {{"spearmace", "Spearmace"}, {"sword", "Sword"}, {"axe", "Axe"}, {"crystal", "Crystal"}, {"mace", "Mace"}, {"survival", "Survival"}});
        CHOICES.put("ver", new String[][] {{"75", "1.21.11"}, {"69", "1.21.9 to 1.21.11"}, {"46", "1.21.4 to 1.21.11"}});
        CHOICES.put("coverStyle", new String[][] {{"classic", "Classic"}, {"ring", "Ring"}, {"split", "Split"}});
        CHOICES.put("art", new String[][] {{"auto", "Real textures, recolored"}, {"builtin", "Built-in pixel art"}});
        CHOICES.put("mats", new String[][] {{"all", "Every material"}, {"top", "Diamond and netherite"}, {"netherite", "Netherite only"}});
        CHOICES.put("handle", new String[][] {{"wood", "Wood"}, {"dark", "Dark steel"}, {"white", "White"}, {"pack", "Pack colour"}});
        CHOICES.put("edge", new String[][] {{"tint", "Dark tint"}, {"black", "Black"}, {"light", "Light glow"}});
        CHOICES.put("animStyle", new String[][] {{"lace", "Lace and wisps"}, {"shimmer", "Shimmer sweep"}, {"pulse", "Pulse"}, {"sparkle", "Sparkle"}});
        CHOICES.put("animSpeed", new String[][] {{"1", "Fast"}, {"2", "Normal"}, {"4", "Slow"}});
        CHOICES.put("hotbar", new String[][] {{"clear", "See-through rounded"}, {"solid", "Dark rounded"}, {"vanilla", "Leave vanilla"}});
        CHOICES.put("outline", new String[][] {{"gray", "Light gray"}, {"white", "White"}, {"pack", "Pack colour"}});
        CHOICES.put("sel", new String[][] {{"white", "White"}, {"pack", "Pack colour"}});
        CHOICES.put("cross", new String[][] {{"plus", "Small plus"}, {"dot", "Dot"}, {"thin", "Thin cross with gap"}, {"ring", "Ring"}, {"x", "X"}, {"corners", "Corners"},
                {"square", "Square"}, {"vanilla", "Leave vanilla"}});
        CHOICES.put("sky", new String[][] {{"stars", "Starfield"}, {"clouds", "Soft clouds"}, {"nebula", "Nebula"}, {"gradient", "Plain gradient"}, {"aurora", "Aurora"}, {"sunset", "Sunset"},
                {"galaxy", "Galaxy"}, {"storm", "Storm"}, {"pastel", "Pastel"}, {"void", "Void"}, {"ocean", "Deep ocean"},
                {"off", "Leave vanilla"}});
        CHOICES.put("trims", new String[][] {{"vanilla", "Leave vanilla"}, {"pack", "Main colour"}, {"second", "Second colour"}});
        CHOICES.put("textTint", new String[][] {{"vanilla", "Leave white"}, {"light", "Light main colour"}, {"pack", "Main colour"},
                {"second", "Second colour"}});
        CHOICES.put("bedwars", new String[][] {{"vanilla", "Leave vanilla"}, {"clean", "Clean, team colours"},
                {"pack", "Clean, pack colour edge"}, {"second", "Clean, second colour edge"}});
        CHOICES.put("skyRes", new String[][] {{"256", "Standard"}, {"512", "High"}});
        CHOICES.put("skyMove", new String[][] {{"0", "Still"}, {"1", "Slow drift"}, {"4", "Fast drift"}});
        CHOICES.put("glintStyle", new String[][] {{"soft", "Soft glow"}, {"streak", "Streaks"}, {"vanilla", "Vanilla pattern"}, {"sparkle", "Sparkles"}, {"wave", "Waves"}});
        CHOICES.put("fire", new String[][] {{"classic", "Low fire, orange"}, {"pack", "Low fire, pack colour"}, {"off", "Leave vanilla"}});
        CHOICES.put("buttons", new String[][] {{"vanilla", "Leave vanilla"}, {"pack", "Pack colour"}, {"glass", "Dark glass"}});
        CHOICES.put("blockLine", new String[][] {{"pack", "Pack colour"}, {"white", "White"}, {"off", "Leave vanilla"}});
        for (String k : List.of("crit", "strong", "knock", "sweep", "hurt", "totem", "mace", "ding", "levelup", "shield", "pearl", "bow", "eat"))
            CHOICES.put("snd_" + k, new String[][] {{"vanilla", "Vanilla"}, {"mute", "Mute"}, {"file", "My .ogg file"}});
    }

    /** The label of the current choice of {@code k}. */
    public String label(String k) {
        String[][] opts = CHOICES.get(k);
        String cur = DEF.get(k) instanceof Number ? Long.toString(Math.round(n(k))) : s(k);
        if (opts != null) for (String[] o : opts) if (o[0].equals(cur)) return o[1];
        return cur;
    }

    /** Sets a choice from its option value text (numbers for the number choices). */
    public void choose(String k, String value) {
        if (DEF.get(k) instanceof Number) set(k, Double.parseDouble(value));
        else if (k.equals("type")) setType(value);
        else set(k, value);
    }

    public boolean chosen(String k, String value) {
        if (DEF.get(k) instanceof Number) return Math.round(n(k)) == Long.parseLong(value);
        return s(k).equals(value);
    }

    public String verLabel() { return label("ver"); }

    // ------------------------------------------------------------------ JSON exactly like JSON.stringify

    public static String jsonCompact(Object o) { StringBuilder b = new StringBuilder(); write(b, o, null, ""); return b.toString(); }

    /** JSON.stringify(o, null, 2). */
    public static String jsonPretty(Object o) { StringBuilder b = new StringBuilder(); write(b, o, "  ", ""); return b.toString(); }

    private static void write(StringBuilder b, Object o, String indent, String cur) {
        if (o == null) b.append("null");
        else if (o instanceof String s) str(b, s);
        else if (o instanceof Boolean x) b.append(x);
        else if (o instanceof Number n) b.append(num(n.doubleValue()));
        else if (o instanceof Map<?, ?> m) {
            if (m.isEmpty()) { b.append("{}"); return; }
            b.append('{');
            String in = indent == null ? null : cur + indent;
            boolean first = true;
            for (var e : m.entrySet()) {
                if (!first) b.append(',');
                first = false;
                if (in != null) b.append('\n').append(in);
                str(b, String.valueOf(e.getKey()));
                b.append(in != null ? ": " : ":");
                write(b, e.getValue(), indent, in == null ? cur : in);
            }
            if (in != null) b.append('\n').append(cur);
            b.append('}');
        } else if (o instanceof List<?> l) {
            if (l.isEmpty()) { b.append("[]"); return; }
            b.append('[');
            String in = indent == null ? null : cur + indent;
            for (int i = 0; i < l.size(); i++) {
                if (i > 0) b.append(',');
                if (in != null) b.append('\n').append(in);
                write(b, l.get(i), indent, in == null ? cur : in);
            }
            if (in != null) b.append('\n').append(cur);
            b.append(']');
        } else str(b, o.toString());
    }

    /** A JS number as JSON.stringify prints it (the values used here: integers and short decimals). */
    public static String num(double d) {
        if (Double.isNaN(d) || Double.isInfinite(d)) return "null";
        if (d == Math.rint(d) && Math.abs(d) < 1e21) return Long.toString((long) d);
        String s = Double.toString(d);
        if (s.contains("E")) s = new BigDecimal(s).toPlainString();
        return s;
    }

    /** (x).toFixed(digits) then unary +, as the web version does for model scales. */
    public static double fixed(double x, int digits) {
        return new BigDecimal(x).setScale(digits, RoundingMode.HALF_UP).doubleValue();
    }

    /** x.toFixed(digits) as text. */
    public static String fixedText(double x, int digits) {
        return new BigDecimal(x).setScale(digits, RoundingMode.HALF_UP).toPlainString();
    }

    private static void str(StringBuilder b, String s) {
        b.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\b' -> b.append("\\b");
                case '\f' -> b.append("\\f");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                default -> {
                    if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
                    else if (Character.isSurrogate(c)) {
                        boolean pair = Character.isHighSurrogate(c) && i + 1 < s.length() && Character.isLowSurrogate(s.charAt(i + 1));
                        if (pair) { b.append(c).append(s.charAt(++i)); }
                        else b.append(String.format("\\u%04x", (int) c));
                    } else b.append(c);
                }
            }
        }
        b.append('"');
    }

    /** A List helper for JSON building. */
    public static List<Object> list(Object... o) { return new ArrayList<>(List.of(o)); }

    /** A Map helper for JSON building (keys and values alternating, order kept). */
    public static Map<String, Object> obj(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }
}
