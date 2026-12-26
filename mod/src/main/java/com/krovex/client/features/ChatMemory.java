package com.krovex.client.features;

import com.google.common.collect.MapMaker;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.hud.ChatHudLine;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.text.OrderedText;
import net.minecraft.util.Language;
import net.minecraft.util.WorldSavePath;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Better Chat: the chat does not forget. It holds far more than Minecraft's 100 messages, and what was said on a server or in
 * a world is there again when you come back to it in the same game run. Everything stays in memory: no file, nothing sent.
 * The hooks are in KrovexChatMemoryMixin (limits, laying out), KrovexChatLeaveMixin and KrovexChatResetMixin.
 */
public final class ChatMemory {
    private ChatMemory() {}

    private static final Logger LOG = LoggerFactory.getLogger("krovex-client");

    public static final String[] AMOUNTS = {"100", "500", "1000", "2000", "5000"};
    private static final int[] COUNTS = {100, 500, 1000, 2000, 5000};
    /** The setting's default: 2000. */
    public static final int DEFAULT = 3;
    private static final int PLACES = 5, SENT = 100;

    /** What one place said. {@code messages} newest first, {@code sent} oldest first (what the arrow keys bring back). */
    public record Kept(List<ChatHudLine> messages, List<String> sent, List<Object> removals) {}

    // ------------------------------------------------------------------ how much

    /** How many messages the chat may hold; {@code given} = what Minecraft (or another mod) allows, never less than that. */
    public static int messages(int given) {
        if (!ChatPlus.on()) return given;
        return Math.max(given, COUNTS[Math.clamp((int) Features.value(ChatPlus.ID, "remember", DEFAULT), 0, COUNTS.length - 1)]);
    }

    /** How many laid out lines: long messages take several. */
    public static int lines(int given) {
        int n = messages(given);
        return n <= given ? given : n * 4;
    }

    // ------------------------------------------------------------------ the last places

    private static final LinkedHashMap<String, Kept> KEPT = new LinkedHashMap<>();
    private static String place;
    private static boolean inside;                                       // the chat on screen belongs to place
    private static boolean emptied;                                      // the server you are joining asked for an empty chat

    private static boolean keeps() { return ChatPlus.on() && Features.flag(ChatPlus.ID, "keep", true); }

    /** Once at start. */
    static void register() {
        ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> {
            if (mc.isOnThread()) joined(mc, handler);
            else mc.execute(() -> joined(mc, handler));
        });
    }

    /** The server or world you are in, for this account; null = unknown, then nothing is kept. Never shown or logged. */
    private static String place(MinecraftClient mc, ClientPlayNetworkHandler handler) {
        String who = String.valueOf(mc.getSession().getUuidOrNull()) + '|';
        if (mc.isIntegratedServerRunning() && mc.getServer() != null)    // the folder: two worlds can have the same name
            return who + "sp:" + mc.getServer().getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize().getFileName();
        ServerInfo s = handler.getServerInfo();
        if (s == null) return null;
        if (s.isRealm()) return who + "realm:" + s.name;                 // a realm gets another address each time
        String address = ServerNotes.key(s.address);
        return address.isEmpty() ? null : who + "mp:" + address;
    }

    /** In a world: what was said here before goes back under the messages that are there already. */
    private static synchronized void joined(MinecraftClient mc, ClientPlayNetworkHandler handler) {
        try {
            place = place(mc, handler);
            inside = true;
            if (emptied && place != null) KEPT.remove(place);
            emptied = false;
            if (!keeps()) { KEPT.clear(); return; }
            Kept old = place == null ? null : KEPT.remove(place);
            if (old != null) ((ChatHudMemory) mc.inGameHud.getChatHud()).krovex$bring(old);
        } catch (RuntimeException e) {
            LOG.warn("Krovex could not bring the chat back: {}", e.toString());
        }
    }

    /** Minecraft is about to empty the chat because you leave (or the server sends you through its setup again). */
    public static synchronized void leaving(ChatHud hud) {
        if (!inside) return;
        inside = false;
        try {
            if (place == null || !keeps()) return;
            MinecraftClient.getInstance().getMessageHandler().processAll();   // messages held back by the Chat Delay option
            Kept now = ((ChatHudMemory) hud).krovex$keep();
            KEPT.remove(place);
            if (now.messages().isEmpty()) return;                          // a place that said nothing is not one of the five
            KEPT.put(place, now);
            while (KEPT.size() > PLACES) KEPT.remove(KEPT.keySet().iterator().next());
        } catch (RuntimeException e) {
            LOG.warn("Krovex could not keep the chat: {}", e.toString());
        }
    }

    /** The server itself asked for an empty chat while it sets you up: then it stays empty. Which place that is, is known when you are in. */
    public static synchronized void serverReset() { emptied = true; }

    /** What you sent before and what the list has now (at most 100, the newest ones, oldest first). */
    public static List<String> sent(List<String> before, List<String> now) {
        var known = new java.util.HashSet<>(before);
        List<String> out = new ArrayList<>(before);
        for (String s : now) if (!known.contains(s)) out.add(s);
        return out.size() <= SENT ? out : new ArrayList<>(out.subList(out.size() - SENT, out.size()));
    }

    // ------------------------------------------------------------------ the lines a message was cut into

    /** Cutting a message into lines is the slow part of laying the chat out, so it is done once per message and width. */
    private record Cut(int width, TextRenderer font, Language language, int options, List<OrderedText> lines) {}
    private static final Map<ChatHudLine, Cut> CUTS = new MapMaker().weakKeys().makeMap();

    public static List<OrderedText> cut(ChatHudLine line, TextRenderer font, int width, Supplier<List<OrderedText>> cutter) {
        if (!ChatPlus.on()) return cutter.get();
        var o = MinecraftClient.getInstance().options;
        Language language = Language.getInstance();                      // a new one after every resource reload
        int options = (o.getChatColors().getValue() ? 1 : 0) | (o.getForceUnicodeFont().getValue() ? 2 : 0);
        Cut c = CUTS.get(line);
        if (c == null || c.width() != width || c.font() != font || c.language() != language || c.options() != options)
            CUTS.put(line, c = new Cut(width, font, language, options, List.copyOf(cutter.get())));
        return new ArrayList<>(c.lines());
    }

    /** The lines this message has on the screen, or null. */
    public static List<OrderedText> known(ChatHudLine line) {
        Cut c = CUTS.get(line);
        return c == null ? null : c.lines();
    }

    /** Everything is cut again next time (the chat's size changed, or another mod asked for a fresh chat). */
    public static void forgetCuts() { CUTS.clear(); }
}
