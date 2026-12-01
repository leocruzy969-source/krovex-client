package com.krovex.client.gui.kx;

import java.util.Locale;

/**
 * Packs that other mods manage themselves (Bauloo Styles downloads and ships its own "style" packs). They are never
 * listed in the Krovex Textures tab or the Krovex Resource Packs screen; they stay enabled / disabled untouched.
 */
public final class KxPacks {
    private KxPacks() {}

    private static final String[] MOD_MANAGED = {"bauloo"};

    /** True when any of the pack's id, name or description marks it as mod-managed. Null parts are ignored. */
    public static boolean modManaged(String... parts) {
        for (String p : parts) {
            if (p == null) continue;
            String lower = p.toLowerCase(Locale.ROOT);
            for (String marker : MOD_MANAGED) if (lower.contains(marker)) return true;
        }
        return false;
    }
}
