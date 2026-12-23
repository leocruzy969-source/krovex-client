package com.krovex.client.features;

import net.minecraft.text.Text;

import java.util.UUID;

/**
 * Friend highlight: mutual Krovex friends get a green star and a green name in the Tab list and above their heads.
 * Name parts that already have a colour (ranks, teams, the K of the Krovex Badge) keep it, so the star is what always shows.
 * On while Friends is on and the "friendsHighlight" flag of the capes module state is on (default).
 */
public final class FriendHighlight {
    private FriendHighlight() {}

    public static final int COLOUR = 0x4ADE80;
    private static final String STAR = "\u2605 ";

    public static boolean flag() { return Features.flag("capes", "friendsHighlight", true); }

    public static boolean isFriend(UUID id) { return flag() && mutual(id); }

    /** A friend on both sides, whatever the highlight switch says. */
    static boolean mutual(UUID id) {
        if (id == null || !Friends.on()) return false;
        Friends.Friend f = Friends.friend(id.toString());
        return f != null && f.mutual();
    }

    /** The name with the friend star in front; uncoloured text turns green. */
    public static Text mark(Text name) {
        if (name == null) return null;
        if (!name.getSiblings().isEmpty() && STAR.equals(name.getSiblings().getFirst().getString())) return name;     // has it
        return Text.empty()
                .append(Text.literal(STAR).styled(s -> s.withColor(COLOUR)))
                .append(name.copy().styled(s -> s.getColor() == null ? s.withColor(COLOUR) : s));
    }
}
