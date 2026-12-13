package com.krovex.client.features;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.component.type.ProfileComponent;
import net.minecraft.text.Text;
import net.minecraft.text.object.PlayerTextObjectContents;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Chat Heads module: a player's face in front of their chat messages. It uses the game's own "player head" text piece
 * (the one servers can send since 1.21.9), added to the message when it enters the chat: the game then draws, wraps
 * and scrolls it like any other character, in the normal chat and in the Krovex chat, open or closed.
 * Who wrote it: for real player chat the game tells us (KrovexChatSenderMixin); for chat that servers send as plain
 * text, the last name before the first ": ", "> " or similar separator that is on the tab list ("[Admin] Steve: hi" -> Steve);
 * other server lines ("Steve joined the game") show the first tab-list name in them, when that setting is on.
 */
public final class ChatHeads {
    private ChatHeads() {}

    public static final String ID = "chat-heads";
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{3,16}");
    private static final String[] SEPARATORS = {": ", "> ", " » ", " ➤ ", " ➜ ", " → ", " -> "};
    /** What "[Name head] " looks like when a message with a head is turned back into plain text (copy, logs). */
    public static final Pattern PLAIN_PREFIX = Pattern.compile("^\\[[A-Za-z0-9_]{1,16} head\\] |^\\[unknown player head\\] ");

    /** The sender of the signed chat message being added right now (set by the mixin), else null. */
    public static GameProfile signedSender;

    /** {@code shown} with the sender's head in front; {@code original} is the message as the server sent it. */
    public static Text decorate(Text shown, Text original) {
        if (shown == null || original == null || !Features.on(ID)) return shown;
        try {
            MinecraftClient mc = MinecraftClient.getInstance();
            ClientPlayNetworkHandler handler = mc.getNetworkHandler();
            if (handler == null) return shown;
            GameProfile profile = null;
            if (signedSender != null) {
                PlayerListEntry entry = handler.getPlayerListEntry(signedSender.id());
                profile = entry != null ? entry.getProfile() : signedSender;
            } else {
                PlayerListEntry entry = find(handler, original.getString());
                if (entry != null) profile = entry.getProfile();
            }
            if (profile == null) return shown;
            Text head = Text.object(new PlayerTextObjectContents(ProfileComponent.ofStatic(profile), Features.flag(ID, "hat", true)));
            return Text.empty().append(head).append(" ").append(shown);
        } catch (RuntimeException e) {
            return shown;
        }
    }

    private static PlayerListEntry find(ClientPlayNetworkHandler handler, String plain) {
        if (plain == null || plain.isEmpty()) return null;
        if (plain.length() > 256) plain = plain.substring(0, 256);
        int end = -1;
        for (String separator : SEPARATORS) {
            int i = plain.indexOf(separator);
            if (i >= 0 && (end < 0 || i < end)) end = i;
        }
        boolean chat = end > 0 && end <= 64;
        if (!chat && !Features.flag(ID, "system", true)) return null;
        Matcher m = NAME.matcher(chat ? plain.substring(0, end) : plain);
        PlayerListEntry found = null;
        int tried = 0;
        while (m.find() && tried++ < 24) {
            PlayerListEntry entry = handler.getPlayerListEntry(m.group());
            if (entry == null) continue;
            found = entry;
            if (!chat) break;         // server text: the first player named; chat: the last name before the separator
        }
        return found;
    }

    /** Plain text of a chat message without the "[Name head] " a head turns into. */
    public static String stripPlain(String plain) {
        if (plain == null) return null;
        String s = PLAIN_PREFIX.matcher(plain).replaceFirst("");
        if (!s.isEmpty() && s.charAt(0) == 0xFFFC) s = s.substring(s.length() > 1 && s.charAt(1) == ' ' ? 2 : 1);   // the head's own character
        return s;
    }
}
