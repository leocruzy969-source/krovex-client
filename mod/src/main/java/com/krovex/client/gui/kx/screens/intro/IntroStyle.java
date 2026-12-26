package com.krovex.client.gui.kx.screens.intro;

import com.krovex.client.gui.kx.KxPrefs;

/** Which loading screen plays when the game starts (KxPrefs.introStyle). The first three are films made in Blender, Classic is the drawn ring (KxIntro). */
public final class IntroStyle {
    private IntroStyle() {}

    /** Saved in ui-settings.json and the folder names of the films (assets/krovex-client/intro/KEY): never rename one, only append. */
    public static final String[] KEYS = {"gate", "blocks", "mace", "classic"};
    public static final String[] LABELS = {"Night Gate", "Forged", "Mace Strike", "Classic"};
    public static final String DEFAULT = "gate", CLASSIC = "classic";

    public static boolean valid(String key) { return java.util.Arrays.asList(KEYS).contains(key); }

    public static int choice() { return Math.max(0, java.util.Arrays.asList(KEYS).indexOf(KxPrefs.get().introStyle)); }

    public static void setChoice(int i) {
        KxPrefs p = KxPrefs.get();
        p.introStyle = KEYS[Math.clamp(i, 0, KEYS.length - 1)];
        p.save();
    }
}
