package com.krovex.client.features;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.account.Accounts;
import com.krovex.client.config.ConfigFiles;
import com.krovex.theme.json.Json;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Util;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What you wear, shared with the launcher and between instances: {@code <krovex home>/cosmetics.json}. Whoever changed
 * something last wins. The file is read at start and again when it was touched, and written only when you change a
 * cosmetic in the game. It holds cosmetic keys only: no account data, no sharing switch.
 * <pre>{"v": 1, "changed": 1766400000000, "by": "game", "cape": "custom-8a4fff", "wings": null, "hat": "crown", "pet": null,
 *  "trail": null, "sky": "aurora_ribbons"}</pre>
 * null = nothing worn there; a key this version does not know changes nothing.
 */
public final class CosmeticsFile {
    private CosmeticsFile() {}

    /** The keys of what is worn; null = nothing there. */
    record Worn(String cape, String wings, String hat, String pet, String trail, String sky) {}

    /** What the file says. {@code has} tells a null (off) from a key that is not there or not known (leave it). */
    record Said(long changed, Map<String, String> has) {}

    private static final int SECOND = 20, LOOK_EVERY = 3 * SECOND;
    private static final String NAME = "cosmetics.json";

    private static Path file;
    private static int ticks;
    /** The file was looked at once, so what is worn now is what to compare with. */
    private static volatile boolean ready;
    private static volatile boolean looking;
    /** Only used while {@link #looking}: the file's time when it was read last. */
    private static long seen = Long.MIN_VALUE;
    /** "changed" of the newest version taken over from the file or written to it. */
    private static long applied;
    /** Worn when the file and the game last agreed, and a second ago. */
    private static Worn agreed, before;

    /** Every client tick, after the shipped default setup of a new instance was put on. */
    public static void tick(MinecraftClient client) {
        if (KrovexClientMod.moduleStateStore() == null) return;
        if (file == null) file = Accounts.home(client.runDirectory.toPath()).resolve(NAME);
        if (ticks % LOOK_EVERY == 0) look(client);
        if (ready && ticks % SECOND == 0) compare();
        ticks++;
    }

    /** The game closes: a change of the last second counts too. */
    public static void stop() {
        if (ready && file != null && !worn().equals(agreed)) write(worn());
    }

    /** A change is written once it stood still for a second: a dragged colour is one change. */
    private static void compare() {
        Worn now = worn();
        if (!now.equals(agreed) && now.equals(before)) write(now);
        before = now;
    }

    private static void write(Worn now) {
        agreed = now;
        applied = Math.max(System.currentTimeMillis(), applied + 1);
        ConfigFiles.save(file, text(now, applied, "game"));
    }

    // ------------------------------------------------------------------ reading

    private static void look(MinecraftClient client) {
        if (looking) return;
        looking = true;
        Path from = file;
        Util.getIoWorkerExecutor().execute(() -> {
            Said said = null;
            try {
                long at = Files.getLastModifiedTime(from).toMillis();
                if (at != seen) {
                    said = parse(Files.readString(from));
                    seen = at;
                }
            } catch (NoSuchFileException e) {
                seen = Long.MIN_VALUE;                       // nobody has changed anything yet
            } catch (IOException | RuntimeException e) {
                // in use by the launcher right now, or damaged: looked at again in a moment
            }
            Said got = said;
            client.execute(() -> {
                try {
                    if (got != null && newer(got.changed, applied)) take(got);
                } catch (RuntimeException e) {
                    LoggerFactory.getLogger("krovex-client").warn("Krovex: {} could not be used", NAME, e);
                } finally {
                    if (!ready) agreed = before = worn();
                    ready = true;
                    looking = false;
                }
            });
        });
    }

    static boolean newer(long changed, long applied) { return changed > applied; }

    /** Puts on what the file says. */
    private static void take(Said s) {
        applied = s.changed;
        // changed here in the last second, not written yet: that is newer still
        if (ready && !worn().equals(agreed)) return;
        var store = KrovexClientMod.moduleStateStore();
        var state = store.stateFor("capes");
        Worn was = worn();
        Map<String, String> h = s.has;
        if (h.containsKey("sky")) state.setValue("sky", SkyCloth.index(h.get("sky")));
        if (h.containsKey("cape")) {
            String cape = h.get("cape");
            if (cape == null) state.setEnabled(false);       // the module = a cape is worn; wings, hat and pet do not need it
            else {
                int style = Capes.styleOf(cape), sky = Capes.skyOf(style);
                boolean own = cape.startsWith("custom-");
                if (own) state.setValue("capecolour", style & 0xFFFFFF);
                else if (sky >= 0) state.setValue("sky", sky);
                state.setValue("cape", own ? Capes.CUSTOM : sky >= 0 ? Capes.SKY : style);
                state.setEnabled(true);
            }
        }
        if (h.containsKey("wings")) state.setValue("wings", Outfits.indexOf(Outfits.WING_KEYS, h.get("wings")));
        if (h.containsKey("hat")) state.setValue("hat", Outfits.indexOf(Outfits.HAT_KEYS, h.get("hat")));
        if (h.containsKey("pet")) state.setValue("pet", Outfits.indexOf(Outfits.PET_KEYS, h.get("pet")));
        if (h.containsKey("trail")) state.setValue("trail", Outfits.indexOf(Outfits.TRAIL_KEYS, h.get("trail")));
        agreed = before = worn();
        if (!agreed.equals(was)) store.save();
    }

    private static Worn worn() {
        return new Worn(Features.on("capes") ? Capes.wireName() : null, key(Outfits.WING_KEYS, Outfits.myWings()), key(Outfits.HAT_KEYS, Outfits.myHat()),
                key(Outfits.PET_KEYS, Outfits.myPet()), key(Outfits.TRAIL_KEYS, Outfits.myTrail()), Capes.skyKind());
    }

    private static String key(String[] keys, int i) { return i == 0 ? null : keys[i]; }

    // ------------------------------------------------------------------ the text

    static String text(Worn w, long changed, String by) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("v", 1);
        m.put("changed", changed);
        m.put("by", by);
        m.put("cape", w.cape);
        m.put("wings", w.wings);
        m.put("hat", w.hat);
        m.put("pet", w.pet);
        m.put("trail", w.trail);
        m.put("sky", w.sky);
        return Json.write(m, true);
    }

    /** Throws when it is no JSON object. */
    static Said parse(String text) {
        Map<String, Object> m = Json.parseObject(text);
        Map<String, String> has = new LinkedHashMap<>();
        for (String slot : new String[] {"cape", "wings", "hat", "pet", "trail", "sky"}) {
            if (!m.containsKey(slot)) continue;
            Object v = m.get(slot);
            if (v == null) { if (!slot.equals("sky")) has.put(slot, null); }
            else if (v instanceof String key && known(slot, key)) has.put(slot, key);
        }
        return new Said(m.get("changed") instanceof Number n ? n.longValue() : 0, has);
    }

    private static boolean known(String slot, String key) {
        return switch (slot) {
            case "cape" -> Capes.styleOf(key) >= 0;
            case "wings" -> Outfits.indexOf(Outfits.WING_KEYS, key) > 0;
            case "hat" -> Outfits.indexOf(Outfits.HAT_KEYS, key) > 0;
            case "pet" -> Outfits.indexOf(Outfits.PET_KEYS, key) > 0;
            case "trail" -> Outfits.indexOf(Outfits.TRAIL_KEYS, key) > 0;
            default -> SkyCloth.index(key) >= 0;
        };
    }
}
