package com.krovex.client.hud;

import java.util.Objects;

/**
 * Decides when the scoreboard title switches the HUD layout. Pure logic: it is asked about twice a second and answers with
 * a layout name, or null for "leave it". It only ever acts on a CHANGE (another layout's word shows up, or the word goes
 * away), and only once that held for two checks in a row, so a blinking title or a server change does not flicker the
 * HUD. What the player picks himself always stays until the next change.
 */
public final class HudAutoPick {
    private String acted, seen;                        // the layout the title asked for: last acted on, last seen
    private String config;

    /**
     * @param plainTitle the title through {@link HudLayout#plain}, "" for no scoreboard or no world
     * @param back       the layout to go back to (see {@link HudProfileStore#autoReturn}), or null
     * @return the layout to use now, or null
     */
    public String check(HudProfile profile, String plainTitle, String back) {
        if (!profile.name().equals(config)) {          // another config: its own layouts, start over
            config = profile.name();
            acted = seen = null;
        }
        String wanted = profile.layoutForTitle(plainTitle);
        boolean steady = Objects.equals(wanted, seen);
        seen = wanted;
        // acted is null and nothing wanted, but a layout to go back to is stored: the game was closed during a match
        if (!steady || Objects.equals(wanted, acted) && !(wanted == null && back != null)) return null;
        acted = wanted;
        String to = wanted != null ? wanted : back;
        return to == null || profile.findLayout(to) == null ? null : to;
    }

    /** A layout got another name: that is not a change of the scoreboard. */
    public void renamed(String from, String to) {
        if (from.equals(acted)) acted = to;
        if (from.equals(seen)) seen = to;
    }

    public void reset() { acted = seen = config = null; }
}
