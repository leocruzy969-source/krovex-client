package com.krovex.launcher.ui;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Which launcher build is running. The same UI source ships in the public build (Microsoft sign-in required) and in
 * the offline test build. Only the offline build's {@code GameLauncher} class mentions {@code createOffline}, so its
 * bytes tell the two apart. Any error means "public" (the safe behaviour).
 */
public final class LauncherVariant {
    private static volatile Boolean offline;

    private LauncherVariant() {}

    /** True in the offline test build, false in the public build (and whenever the check fails). */
    public static boolean offline() {
        Boolean value = offline;
        if (value == null) {
            value = detect();
            offline = value;
        }
        return value;
    }

    private static boolean detect() {
        try (InputStream in = LauncherVariant.class.getResourceAsStream("/com/krovex/launcher/launch/GameLauncher.class")) {
            if (in == null) return false;
            byte[] data = in.readAllBytes();
            byte[] needle = "createOffline".getBytes(StandardCharsets.US_ASCII);
            outer:
            for (int i = 0; i + needle.length <= data.length; i++) {
                for (int j = 0; j < needle.length; j++) {
                    if (data[i + j] != needle[j]) continue outer;
                }
                return true;
            }
            return false;
        } catch (Exception | LinkageError error) {
            return false;
        }
    }
}
