package com.krovex.client.features;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.KrovexConfigPaths;
import com.krovex.client.config.ConfigFiles;
import com.krovex.theme.json.Json;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Saved outfits: named sets of what you wear (cape + its custom colour, the sky of "Your sky", wings, hat, pet, trail), worn again with one
 * click on the Cosmetics page. Personal: stored only in {@code config/krovex-client/saved-outfits.json}, never in a
 * shared config (KxSnapshot only captures module states and the stores it names) and never in Export Modpack (the
 * launcher's exporter skips "saved-outfits").
 * <p>
 * Everything is stored by cosmetic KEY, not by list index, so a reordered or removed cosmetic never puts on the wrong
 * thing: an unknown key is worn as "none". File format:
 * <pre>{"outfits": [{"name": "PvP", "cape": "purple", "capeColour": "8a4fff", "sky": "aurora_ribbons", "wings": "angel",
 *   "hat": "none", "pet": "duck", "trail": "none"}]}</pre>
 * {@code cape} "none" = no cape (the cape module off). Outfits saved before "sky" existed keep the sky you have.
 */
public final class SavedOutfits {
    private SavedOutfits() {}

    public static final int MAX = 12;
    public static final int MAX_NAME = 24;

    public record Outfit(String name, String cape, int capeColour, String sky, String wings, String hat, String pet, String trail) {}

    private static List<Outfit> outfits;

    private static Path file() { return KrovexConfigPaths.configDir().resolve("saved-outfits.json"); }

    /** The saved outfits (a copy). */
    public static synchronized List<Outfit> all() { return List.copyOf(data()); }

    public static synchronized boolean full() { return data().size() >= MAX; }

    /** Saves what you wear now as a new outfit; false when there are already {@link #MAX}. */
    public static synchronized boolean saveCurrent() {
        if (data().size() >= MAX) return false;
        data().add(current(freeName()));
        save();
        return true;
    }

    public static synchronized void rename(int i, String name) {
        if (i < 0 || i >= data().size()) return;
        String n = clean(name);
        if (n.isEmpty()) return;
        Outfit o = data().get(i);
        if (n.equals(o.name())) return;
        data().set(i, new Outfit(n, o.cape(), o.capeColour(), o.sky(), o.wings(), o.hat(), o.pet(), o.trail()));
        save();
    }

    public static synchronized void delete(int i) {
        if (i < 0 || i >= data().size()) return;
        data().remove(i);
        save();
    }

    /**
     * Puts the outfit on: every value is set in one go on the calling (game / render) thread and the module store is
     * saved once. CapeSync sends an outfit only after it has stood still for 1.2 s, so this is ONE update to the cape
     * server.
     */
    public static synchronized void wear(int i) {
        if (i < 0 || i >= data().size()) return;
        var store = KrovexClientMod.moduleStateStore();
        if (store == null) return;
        Outfit o = data().get(i);
        var s = store.stateFor("capes");
        int cape = capeIndex(o.cape());
        if (cape < 0) s.setEnabled(false);
        else {
            s.setValue("cape", cape);
            s.setEnabled(true);
        }
        s.setValue("capecolour", o.capeColour() & 0xFFFFFF);
        int sky = SkyCloth.index(o.sky());
        if (sky >= 0) s.setValue("sky", sky);
        s.setValue("wings", Outfits.indexOf(Outfits.WING_KEYS, o.wings()));
        s.setValue("hat", Outfits.indexOf(Outfits.HAT_KEYS, o.hat()));
        s.setValue("pet", Outfits.indexOf(Outfits.PET_KEYS, o.pet()));
        s.setValue("trail", Outfits.indexOf(Outfits.TRAIL_KEYS, o.trail()));
        store.save();
    }

    /** True when you wear exactly this outfit now (unknown keys count as none). */
    public static synchronized boolean wearing(int i) {
        if (i < 0 || i >= data().size()) return false;
        Outfit o = data().get(i), now = current(o.name());
        int c = capeIndex(o.cape());
        String cape = c < 0 ? "none" : Capes.KEYS[c];
        boolean skyShown = c == Capes.SKY || Outfits.indexOf(Outfits.WING_KEYS, o.wings()) == Outfits.WING_SKY;
        return cape.equals(now.cape()) && (!skyShown || o.sky().isEmpty() || o.sky().equals(now.sky())) && (c != Capes.CUSTOM || o.capeColour() == now.capeColour())
                && key(Outfits.WING_KEYS, o.wings()).equals(now.wings()) && key(Outfits.HAT_KEYS, o.hat()).equals(now.hat())
                && key(Outfits.PET_KEYS, o.pet()).equals(now.pet()) && key(Outfits.TRAIL_KEYS, o.trail()).equals(now.trail());
    }

    /** Display name of a cape key ("None" for none / unknown). */
    public static String capeName(String key) {
        int c = capeIndex(key);
        return c < 0 ? "None" : Capes.NAMES[c];
    }

    /** Index into Capes.KEYS, -1 = none or a cape this version does not have. */
    public static int capeIndex(String key) {
        if (key == null) return -1;
        for (int i = 0; i < Capes.KEYS.length; i++) if (Capes.KEYS[i].equals(key)) return i;
        return -1;
    }

    // ------------------------------------------------------------------------------------------------ internals

    private static Outfit current(String name) {
        boolean capeOn = Features.on("capes");
        String cape = capeOn ? Capes.KEYS[Capes.myStyle()] : "none";
        return new Outfit(name, cape, Capes.myColour(), Capes.skyKind(), Outfits.WING_KEYS[Outfits.myWings()] == null ? "none" : Outfits.WING_KEYS[Outfits.myWings()],
                Outfits.HAT_KEYS[Outfits.myHat()] == null ? "none" : Outfits.HAT_KEYS[Outfits.myHat()],
                Outfits.PET_KEYS[Outfits.myPet()], Outfits.TRAIL_KEYS[Outfits.myTrail()]);
    }

    /** The stored key as it is worn: a known key, else "none". */
    private static String key(String[] keys, String k) {
        int i = Outfits.indexOf(keys, k);
        return i == 0 || keys[i] == null ? "none" : keys[i];
    }

    private static String freeName() {
        for (int n = 1; ; n++) {
            String name = "Outfit " + n;
            boolean taken = false;
            for (Outfit o : data()) if (o.name().equalsIgnoreCase(name)) { taken = true; break; }
            if (!taken) return name;
        }
    }

    private static String clean(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        s.codePoints().filter(cp -> !Character.isISOControl(cp) && cp != '\u00a7').forEach(b::appendCodePoint);
        String t = b.toString().replaceAll("\\s+", " ").trim();
        if (t.codePointCount(0, t.length()) > MAX_NAME) t = t.substring(0, t.offsetByCodePoints(0, MAX_NAME)).trim();
        return t;
    }

    private static List<Outfit> data() {
        if (outfits != null) return outfits;
        outfits = new ArrayList<>();
        try {
            if (Files.exists(file())) {
                Map<String, Object> raw = Json.parseObject(ConfigFiles.readText(file()));
                if (raw.get("outfits") instanceof List<?> list) {
                    for (Object e : list) {
                        if (!(e instanceof Map<?, ?> m) || outfits.size() >= MAX) continue;
                        String name = clean(str(m.get("name")));
                        if (name.isEmpty()) name = "Outfit " + (outfits.size() + 1);
                        int colour;
                        try { colour = Integer.parseInt(str(m.get("capeColour")).replace("#", ""), 16) & 0xFFFFFF; }
                        catch (NumberFormatException ex) { colour = Capes.DEFAULT_COLOUR; }
                        outfits.add(new Outfit(name, keyOr(m.get("cape")), colour, str(m.get("sky")), keyOr(m.get("wings")), keyOr(m.get("hat")),
                                keyOr(m.get("pet")), keyOr(m.get("trail"))));
                    }
                }
            }
        } catch (IOException | RuntimeException e) {     // unreadable: no outfits for now, the file itself is kept
            ConfigFiles.keepBroken(file(), e);
            outfits = new ArrayList<>();
        }
        return outfits;
    }

    private static String str(Object o) { return o instanceof String s ? s : ""; }

    private static String keyOr(Object o) {
        String s = str(o).trim();
        return s.isEmpty() ? "none" : s;
    }

    private static void save() {
        List<Object> list = new ArrayList<>();
        for (Outfit o : data()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", o.name());
            m.put("cape", o.cape());
            m.put("capeColour", String.format("%06x", o.capeColour() & 0xFFFFFF));
            m.put("sky", o.sky());
            m.put("wings", o.wings());
            m.put("hat", o.hat());
            m.put("pet", o.pet());
            m.put("trail", o.trail());
            list.add(m);
        }
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("outfits", list);
        ConfigFiles.save(file(), Json.write(root, true));
    }
}
