package com.krovex.client.features.world;

import java.util.Set;

/** Who may join the hosted world. friends = every mutual friend, else only invited (uuids without dashes). */
public record Rules(boolean friends, Set<String> invited, int max) {
    public Rules {
        invited = invited == null ? Set.of() : Set.copyOf(invited);
        max = Math.max(1, Math.min(7, max));
    }
}
