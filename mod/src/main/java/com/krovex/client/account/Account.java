package com.krovex.client.account;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** One entry of the account list. {@code id} and {@code uuid} are as the launcher stores them (uuid without dashes). */
public record Account(String id, String name, String uuid, String skinUrl, boolean offline) {

    /** The player id, also for an entry without a usable one. */
    public UUID playerId() {
        UUID u = parse(uuid);
        return u != null ? u : UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
    }

    /** "7d4853a8cb26..." or a normal UUID; null when it is neither. */
    public static UUID parse(String s) {
        if (s == null) return null;
        s = s.trim();
        if (s.matches("[0-9a-fA-F]{32}")) s = s.replaceFirst("(.{8})(.{4})(.{4})(.{4})(.{12})", "$1-$2-$3-$4-$5");
        try { return UUID.fromString(s); } catch (IllegalArgumentException e) { return null; }
    }
}
