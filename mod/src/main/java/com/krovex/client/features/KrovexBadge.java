package com.krovex.client.features;

import net.minecraft.text.Text;

import java.util.UUID;

/**
 * Krovex Badge module (default on): a small bold "K" in the theme colour in front of the names of players who use
 * Krovex, above their heads and in the Tab list. Your own Tab-list name gets it too (you use Krovex). "Uses Krovex" = the
 * Krovex cape server returned an outfit for them (CapeSync.isKrovexUser), or they are a mutual Krovex friend: that takes
 * Krovex on both sides, so it needs no answer from the server. Friends have both marks, "star K name": the green star is
 * FriendHighlight's and has its own switch. Flags: "nametag" (default on), "tab" (default on).
 */
public final class KrovexBadge {
    private KrovexBadge() {}

    public static final String ID = "krovex-badge";

    public static boolean on() { return Features.on(ID); }

    public static boolean nametag(UUID id) { return on() && Features.flag(ID, "nametag", true) && other(id); }

    public static boolean tab(UUID id) { return on() && Features.flag(ID, "tab", true) && (self(id) || other(id)); }

    private static boolean self(UUID id) {
        var p = net.minecraft.client.MinecraftClient.getInstance().player;
        return id != null && p != null && id.equals(p.getUuid());
    }

    /** A Krovex user who is not you. */
    private static boolean other(UUID id) {
        return id != null && !self(id) && (CapeSync.isKrovexUser(id) || FriendHighlight.mutual(id));
    }

    /** The name with the badge in front (once). Goes on before the friend star, which then stands in front of it. */
    public static Text mark(Text name) {
        if (name == null || marked(name)) return name;
        int colour = Features.accent() & 0xFFFFFF;
        return Text.empty()
                .append(Text.literal("K").styled(s -> s.withColor(colour).withBold(true)))
                .append(Text.literal(" "))
                .append(name);
    }

    private static boolean marked(Text name) {
        var parts = name.getSiblings();
        return parts.size() == 3 && parts.get(0).getStyle().isBold() && "K".equals(parts.get(0).getString()) && " ".equals(parts.get(1).getString());
    }
}
