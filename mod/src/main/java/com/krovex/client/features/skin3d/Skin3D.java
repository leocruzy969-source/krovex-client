package com.krovex.client.features.skin3d;

import com.krovex.client.features.Features;
import net.fabricmc.loader.api.FabricLoader;

/** The second layer of a skin as little blocks, one for every skin pixel, instead of a flat shell. Picture only. */
public final class Skin3D {
    private Skin3D() {}

    public static final String ID = "3d-skin";
    /** Switches: which parts, whose, where. */
    public static final String HEAD = "head", BODY = "body", ARMS = "arms", LEGS = "legs", HAND = "hand", HEADS = "heads", ONLY_ME = "onlyme";
    /** Sliders: how far the blocks stand out (skin pixels), and how many blocks away the flat layer comes back. */
    public static final String HEAD_SIZE = "headsize", SIZE = "size", DISTANCE = "distance";
    public static final double HEAD_SIZE_DEFAULT = .7, HEAD_SIZE_MIN = .3, HEAD_SIZE_MAX = 1.2;
    public static final double SIZE_DEFAULT = .4, SIZE_MIN = .2, SIZE_MAX = .7;
    public static final double DISTANCE_DEFAULT = 20, DISTANCE_MIN = 6, DISTANCE_MAX = 64;

    /** Another mod already does this: then this module does nothing (see OtherMods). */
    private static final boolean TAKEN = FabricLoader.getInstance().isModLoaded("skinlayers3d");

    public static boolean taken() { return TAKEN; }
    public static boolean on() { return !TAKEN && !broken && Features.on(ID); }

    private static boolean broken;

    public static boolean broken() { return broken; }

    /** Something went wrong while drawing: flat layers for the rest of this session, one line in the log. */
    public static void fail(Throwable why) {
        if (broken) return;
        broken = true;
        org.slf4j.LoggerFactory.getLogger("krovex-client").warn("3D Skin disabled, skins are flat again", why);
    }
}
