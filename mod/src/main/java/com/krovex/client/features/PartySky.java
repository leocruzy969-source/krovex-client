package com.krovex.client.features;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.sky.SkyPreset;
import com.krovex.client.sky.SkyPresetStore;
import com.krovex.client.sky.SkyRenderer;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Party sky: members who want it see the sky of the party leader. Your own sky settings are never changed, and your own sky
 * is back as soon as you leave or switch this off.
 * <p>
 * On the wire a sky is {@code KIND;colour;colour;speed;strength;moves}: the kind's name, its two colours as aarrggbb, speed
 * and strength in percent, 1 = it moves. Only the kinds this Krovex knows are shown, always with their own shipped name.
 * Pictures are never shared.
 */
public final class PartySky {
    private PartySky() {}

    private static final Pattern WIRE = Pattern.compile("[A-Z_]{3,40};[0-9a-f]{8};[0-9a-f]{8};\\d{1,3};\\d{1,3};[01]");
    /** So long your sky has to stay the same before the others see it: not every step of a slider is sent. */
    private static final long STILL_NS = 2_000_000_000L;

    /** You want to see the leader's sky (flag "partySky" on the capes module state, default off). */
    public static boolean on() { return Features.flag("capes", "partySky", false); }

    public static void set(boolean on) {
        var store = KrovexClientMod.moduleStateStore();
        if (store == null) return;
        store.stateFor("capes").setFlag("partySky", on);
        store.save();
    }

    private static String readFrom = "";
    private static SkyPreset read;

    /** The leader's sky while you are in a party and want it, else null. Cheap: asked several times a frame. */
    public static SkyPreset current() {
        SkyPreset sky = shared();
        return sky != null && on() ? sky : null;
    }

    /** For the pages where you pick your own sky: why it is not the one you see; "" = it is. */
    public static String note() { return current() == null ? "" : "You still see " + Party.leaderName() + "'s sky: Party sky is on"; }

    /** Its name for a page ("Aurora Ribbons"), "" = the leader shares none. */
    public static String name() {
        SkyPreset sky = shared();
        return sky == null ? "" : sky.name();
    }

    /** The sky the leader shares, made once and kept until they share another one. */
    private static SkyPreset shared() {
        String wire = Party.leaderSky();
        if (wire == null || wire.isEmpty()) return null;
        if (!wire.equals(readFrom)) {
            read = read(wire);
            readFrom = wire;
            calm();
        }
        return read;
    }

    /** "Reduce motion" is your own choice: the leader's sky is calm when yours of the same kind is. */
    private static void calm() {
        SkyPresetStore store = KrovexClientMod.skyPresetStore();
        if (read == null || store == null) return;
        read.setLowMotion(store.findById(read.id()).map(SkyPreset::lowMotion).orElse(false));
    }

    private static int ticks;
    private static String seen = "";
    private static long since;

    /** Every client tick while Friends is on (called from Friends.tick): leading = tell the server your sky. */
    static void tick() {
        if (++ticks % 10 != 0) return;
        calm();
        if (!Party.leading()) return;
        String mine = write(SkyRenderer.ownCustom());
        long now = System.nanoTime();
        if (!mine.equals(seen)) {
            seen = mine;
            since = now;
        } else if (now - since >= STILL_NS) {
            Party.shareSky(mine);                                // only sends when it is another one than last time
        }
    }

    /** A sky for the wire; "" = none to share (vanilla's, or a picture of your own). */
    public static String write(SkyPreset sky) {
        if (sky == null || !sky.supportsAnimationControls()) return "";
        int speed = Math.round(sky.animationSpeed() * 100), strength = Math.max(1, Math.round(sky.intensity() * 100));
        return String.format(Locale.ROOT, "%s;%08x;%08x;%d;%d;%d", sky.kind().name(), sky.primaryColorArgb(), sky.secondaryColorArgb(),
                speed, strength, sky.animationEnabled() ? 1 : 0);
    }

    /** The sky of a line from the server; null = none, damaged, or a kind this Krovex does not have. */
    public static SkyPreset read(String wire) {
        if (wire == null || !WIRE.matcher(wire).matches()) return null;
        String[] part = wire.split(";");
        for (SkyPreset sky : SkyPresetStore.builtins()) {
            if (!sky.supportsAnimationControls() || !sky.kind().name().equals(part[0])) continue;
            sky.setPrimaryColorArgb((int) Long.parseLong(part[1], 16));
            sky.setSecondaryColorArgb((int) Long.parseLong(part[2], 16));
            sky.setAnimationSpeed(Integer.parseInt(part[3]) / 100f);
            sky.setIntensity(Integer.parseInt(part[4]) / 100f);
            sky.setAnimationEnabled("1".equals(part[5]));
            return sky.intensity() > 0 ? sky : null;
        }
        return null;
    }
}
