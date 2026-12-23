package com.krovex.client.lobby;

import com.krovex.client.features.EmotePoses;
import com.krovex.client.features.Outfits;
import com.krovex.client.features.Pets;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.LoggerFactory;

/**
 * The wings, hats and pets as {@link Outfits} and {@link Pets} build them (coloured boxes in pixels: x0, y0, z0, x1, y1, z1,
 * colour bits), so the lobby always shows exactly what the game shows. Those lists are private there; this class opens them.
 */
final class LobbyShapes {
    private LobbyShapes() {}

    private static final MethodHandle WING, HAT, RIG;
    /** Per pet; the first one ("none") is null. */
    private static final MethodHandle[] PETS = new MethodHandle[Outfits.PET_KEYS.length];

    static {
        MethodHandle wing = null, hat = null, rig = null;
        try {
            MethodHandles.Lookup out = MethodHandles.privateLookupIn(Outfits.class, MethodHandles.lookup());
            try {                                            // with the sky of the "Your sky" wings
                wing = out.findStatic(Outfits.class, "wing", MethodType.methodType(void.class, int.class, int.class, List.class));
            } catch (NoSuchMethodException older) {
                wing = MethodHandles.dropArguments(
                        out.findStatic(Outfits.class, "wing", MethodType.methodType(void.class, int.class, List.class)), 1, int.class);
            }
            hat = out.findStatic(Outfits.class, "hat", MethodType.methodType(void.class, int.class, float.class, boolean.class, List.class));
            rig = MethodHandles.privateLookupIn(EmotePoses.Rig.class, MethodHandles.lookup())
                    .findConstructor(EmotePoses.Rig.class, MethodType.methodType(void.class));
            MethodHandles.Lookup pets = MethodHandles.privateLookupIn(Pets.class, MethodHandles.lookup());
            for (int i = 1; i < PETS.length; i++) {
                String name = Outfits.PET_KEYS[i].equals("minik") ? "miniK" : Outfits.PET_KEYS[i];
                try {
                    PETS[i] = pets.findStatic(Pets.class, name, MethodType.methodType(void.class, List.class, float.class));
                } catch (NoSuchMethodException still) {      // a pet that does not move by itself
                    PETS[i] = MethodHandles.dropArguments(
                            pets.findStatic(Pets.class, name, MethodType.methodType(void.class, List.class)), 1, float.class);
                }
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            LoggerFactory.getLogger("krovex-client").warn("Lobby: some cosmetics cannot be shown", e);
        }
        WING = wing;
        HAT = hat;
        RIG = rig;
    }

    /** One wing, reaching out along +x from the shoulder (the other one is its mirror image); {@code sky} for "Your sky". */
    static List<float[]> wing(int style, int sky) {
        List<float[]> out = new ArrayList<>();
        if (WING != null && style > 0) try { WING.invoke(style, sky, out); } catch (Throwable e) { out.clear(); }
        return out;
    }

    /** A hat in the head's space; {@code age} in game ticks (the halo turns). */
    static List<float[]> hat(int style, float age) {
        List<float[]> out = new ArrayList<>();
        if (HAT != null && style > 0) try { HAT.invoke(style, age, false, out); } catch (Throwable e) { out.clear(); }
        return out;
    }

    /** A pet: its seat is the origin, -z its face. */
    static List<float[]> pet(int pet, float age) {
        List<float[]> out = new ArrayList<>();
        if (pet > 0 && pet < PETS.length && PETS[pet] != null) try { PETS[pet].invoke(out, age); } catch (Throwable e) { out.clear(); }
        return out;
    }

    /** What the emotes write their pose into; null when emotes cannot be shown. */
    static EmotePoses.Rig rig() {
        if (RIG == null) return null;
        try { return (EmotePoses.Rig) RIG.invoke(); } catch (Throwable e) { return null; }
    }
}
