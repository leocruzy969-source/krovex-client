package com.krovex.client.features;

import com.google.common.collect.MapMaker;
import com.krovex.client.mixin.ChatHudAccess;
import com.krovex.client.mixin.ChatHudRefresh;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.hud.ChatHudLine;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.util.InputUtil;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;
import org.joml.Matrix3x2fc;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Better Chat: which messages are on screen (tabs, search, hidden words), your name standing out, and the peek key. The
 * game keeps every message; a message that should not be shown is only left out when its lines are laid out
 * (ChatHud.addVisibleMessage), so changing the view is one refresh of the chat.
 */
public final class ChatView {
    private ChatView() {}

    public enum Tab {
        ALL("All"), PLAYERS("Players"), SERVER("Server"), MENTIONS("Mentions"), FRIENDS("Friends");
        public final String label;
        Tab(String label) { this.label = label; }
    }

    /** What Krovex knows about one message. {@code quiet} = can't name you; {@code words} = the words {@code mention} is about. */
    private record Meta(boolean player, boolean friend, boolean join, boolean mention, boolean mine, String plain, boolean quiet, int words) {
        Meta again() { return new Meta(player, friend, join, !quiet && names(plain), mine, plain, quiet, ChatWords.version()); }
        static boolean names(String plain) {
            Pattern p = ChatWords.marked(MinecraftClient.getInstance().getSession().getUsername());
            return p != null && p.matcher(plain).find();
        }
    }

    private static final Map<ChatHudLine, Meta> KNOWN = new MapMaker().weakKeys().makeMap();
    private static final Map<OrderedText, Boolean> MENTIONED = new MapMaker().weakKeys().makeMap();
    private static Meta pending;

    private static Tab tab = Tab.ALL;
    private static String query = "";
    private static final boolean[] unread = new boolean[Tab.values().length];
    private static int at = -1;                                          // the search hit you jumped to, 0 = newest

    // ------------------------------------------------------------------------------------------------ settings

    public static boolean tabs() { return ChatPlus.on() && Features.flag(ChatPlus.ID, "tabs", true); }
    public static boolean search() { return ChatPlus.on() && Features.flag(ChatPlus.ID, "search", true); }
    public static boolean filter() { return ChatPlus.on() && Features.flag(ChatPlus.ID, "filter", true); }
    public static boolean hidesJoins() { return ChatPlus.on() && Features.flag(ChatPlus.ID, "joinleave", false); }
    public static boolean symbols() { return ChatPlus.on() && Features.flag(ChatPlus.ID, "emoji", true); }
    public static boolean names() { return ChatPlus.on() && Features.flag(ChatPlus.ID, "names", true); }
    private static boolean mentions() { return ChatPlus.on() && Features.flag(ChatPlus.ID, "mention", true); }

    // ------------------------------------------------------------------------------------------------ a new message

    /** A message on its way into the chat, before Krovex adds the time to it. */
    public static void incoming(Text message) {
        pending = look(message, message.getString(), ChatHeads.signedSender == null ? null : ChatHeads.signedSender.id());
        Meta m = pending;
        if (!passes(m)) return;
        if (m.mention() && tab != Tab.MENTIONS) unread[Tab.MENTIONS.ordinal()] = true;
        if (m.friend() && tab != Tab.FRIENDS) unread[Tab.FRIENDS.ordinal()] = true;
        if (tab != Tab.ALL && !inTab(m, tab)) unread[(m.player() ? Tab.PLAYERS : Tab.SERVER).ordinal()] = true;
        if (m.mention() && mentions() && Features.flag(ChatPlus.ID, "mentionsound", false)) sound();
    }

    private static long lastSound;
    private static void sound() {
        long now = System.currentTimeMillis();
        if (now - lastSound < 1500) return;
        lastSound = now;
        MinecraftClient.getInstance().getSoundManager().play(PositionedSoundInstance.ui(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, 1.3f, .35f));
    }

    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{3,16}");
    private static final String[] ENDS = {": ", "> ", " \u00bb ", " \u27a4 ", " \u279c ", " \u2192 ", " -> "};
    private static final Pattern JOINED = Pattern.compile("(?:\\[[^\\]]{1,24}] ?)*\\W{0,6}[A-Za-z0-9_]{3,16} (?:has )?(?:joined|left|quit|disconnected|connected)(?: the (?:game|server|lobby))?\\W{0,4}"
            + "|\\W{0,2}[+-]\\W{1,3}(?:\\[[^\\]]{1,24}] ?)*[A-Za-z0-9_]{3,16}\\W{0,2}", Pattern.CASE_INSENSITIVE);
    private static final Pattern TIME = Pattern.compile("^\\[\\d{2}:\\d{2}(?::\\d{2})?] ");

    private static Meta look(Text message, String plain, UUID signed) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (plain.length() > 600) plain = plain.substring(0, 600);
        String key = message.getContent() instanceof TranslatableTextContent t ? t.getKey() : "";
        boolean join = key.startsWith("multiplayer.player.joined") || key.startsWith("multiplayer.player.left");
        UUID sender = signed;
        boolean friend = false;
        if (sender == null && !join) {
            PlayerListEntry e = sender(mc, plain);
            if (e != null) sender = e.getProfile().id();
            else if (JOINED.matcher(plain.trim()).matches()) join = true;
        }
        boolean ours = plain.startsWith("[Krovex] ");                    // FriendChat's lines; only this game writes them
        if (Friends.on()) friend = ours || sender != null && Friends.friend(sender.toString()) != null;
        boolean mine = sender != null && mc.player != null && sender.equals(mc.player.getUuid()) || ours && plain.startsWith("[Krovex] To ");
        boolean quiet = mine || join || key.startsWith("death.");
        return new Meta(sender != null || friend, friend, join, !quiet && Meta.names(plain), mine, plain.toLowerCase(Locale.ROOT), quiet, ChatWords.version());
    }

    /** "[Admin] Steve: hi" -> Steve, when Steve is on the Tab list. */
    private static PlayerListEntry sender(MinecraftClient mc, String plain) {
        if (mc.getNetworkHandler() == null) return null;
        int end = -1;
        for (String s : ENDS) {
            int i = plain.indexOf(s);
            if (i > 0 && (end < 0 || i < end)) end = i;
        }
        if (end < 0 || end > 64) return null;
        PlayerListEntry found = null;
        Matcher m = NAME.matcher(plain.substring(0, end));
        while (m.find()) {
            PlayerListEntry e = mc.getNetworkHandler().getPlayerListEntry(m.group());
            if (e != null) found = e;
        }
        return found;
    }

    private static Meta meta(ChatHudLine line) {
        Meta m = KNOWN.get(line);
        if (m == null) {                                                 // from before the module was switched on
            String plain = TIME.matcher(ChatHeads.stripPlain(line.content().getString())).replaceFirst("");
            KNOWN.put(line, m = look(line.content(), plain, null));
        } else if (m.words() != ChatWords.version()) KNOWN.put(line, m = m.again());
        return m;
    }

    // ------------------------------------------------------------------------------------------------ what is shown

    /** Whether this message gets lines in the chat. Called for every message when the chat is laid out again. */
    public static boolean allow(ChatHudLine line) {
        Meta now = pending;
        pending = null;
        if (!ChatPlus.on()) return true;
        if (now != null) KNOWN.put(line, now);
        layout++;
        return shown(line);
    }

    /** Whether a message has lines in the chat as it is now. */
    public static boolean shown(ChatHudLine line) {
        if (!ChatPlus.on()) return true;
        Meta m = meta(line);
        if (!passes(m)) return false;
        if (!narrowed()) return true;
        return inTab(m, tab) && (query.isEmpty() || m.plain().contains(query));
    }

    private static boolean passes(Meta m) {
        if (m.join() && hidesJoins()) return false;
        if (m.mine() || !filter()) return true;
        Pattern p = ChatWords.hidden();
        return p == null || !p.matcher(m.plain()).find();
    }

    private static boolean inTab(Meta m, Tab t) {
        return switch (t) {
            case ALL -> true;
            case PLAYERS -> m.player();
            case SERVER -> !m.player();
            case MENTIONS -> m.mention();
            case FRIENDS -> m.friend();
        };
    }

    /** The lines a message was cut into, so your name can be marked in them. */
    public static void laidOut(ChatHudLine line, List<OrderedText> lines) {
        if (!mentions() || lines.isEmpty() || !meta(line).mention()) return;
        for (OrderedText t : lines) MENTIONED.put(t, true);
    }

    /** A tab or a search is on (only while the Krovex chat is open). */
    public static boolean narrowed() { return tab != Tab.ALL || !query.isEmpty(); }
    public static Tab tab() { return tab; }
    public static String query() { return query; }
    public static boolean unread(Tab t) { return unread[t.ordinal()]; }

    public static void show(Tab t) {
        unread[t.ordinal()] = false;
        if (tab == t) return;
        tab = t;
        at = -1;
        refresh();
    }

    public static void find(String text) {
        String q = text.toLowerCase(Locale.ROOT).trim();
        if (q.equals(query)) return;
        query = q;
        at = -1;
        refresh();
    }

    /** The chat closed: next time it starts on all messages again. */
    public static void closed() {
        boolean was = narrowed();
        tab = Tab.ALL;
        query = "";
        at = -1;
        unread[Tab.PLAYERS.ordinal()] = unread[Tab.SERVER.ordinal()] = false;
        if (was) refresh();
    }

    static void refresh() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.inGameHud == null) return;
        ChatHud hud = mc.inGameHud.getChatHud();
        pending = null;
        hud.resetScroll();                                               // laying out while scrolled would scroll on
        ((ChatHudRefresh) hud).krovex$refresh();
    }

    // ------------------------------------------------------------------------------------------------ stepping through hits

    private static int layout, startsFor = -1, startsSize;
    private static int[] starts = {};

    /** The chat was laid out differently. */
    public static void changed() { layout++; }

    /** First line (lowest place) of every message on screen, newest first; counted again only when the lines changed. */
    private static int[] messages(List<ChatHudLine.Visible> lines) {
        if (startsFor == layout && startsSize == lines.size()) return starts;
        int n = 0;
        int[] out = new int[lines.size()];
        for (int i = 0; i < out.length; i++) if (lines.get(i).endOfEntry()) out[n++] = i;
        startsFor = layout;
        startsSize = lines.size();
        return starts = java.util.Arrays.copyOf(out, n);
    }

    private static List<ChatHudLine.Visible> lines() { return ((ChatHudAccess) MinecraftClient.getInstance().inGameHud.getChatHud()).krovex$visible(); }

    public static int hits() { return messages(lines()).length; }

    /** 1 = the newest hit; 0 = none picked yet. */
    public static int hit() { return at + 1; }

    /** {@code step} 1 = the next older hit, -1 = the next newer one. */
    public static void jump(int step) {
        int[] found = messages(lines());
        if (found.length == 0) { at = -1; return; }
        at = at < 0 ? (step > 0 ? 0 : found.length - 1) : Math.floorMod(at + step, found.length);
        ChatHud hud = MinecraftClient.getInstance().inGameHud.getChatHud();
        int line = found[at], scrolled = ((ChatHudAccess) hud).krovex$scrolled(), rows = hud.getVisibleLineCount();
        if (line < scrolled || line >= scrolled + rows - 1) hud.scroll(line - rows / 2 - scrolled);
    }

    /** True for the lines of the hit you jumped to. */
    private static boolean picked(OrderedText text) {
        if (at < 0 || query.isEmpty()) return false;
        List<ChatHudLine.Visible> lines = lines();
        int[] found = messages(lines);
        if (at >= found.length) return false;
        for (int i = found[at], end = at + 1 < found.length ? found[at + 1] : lines.size(); i < end; i++) if (lines.get(i).content() == text) return true;
        return false;
    }

    // ------------------------------------------------------------------------------------------------ marks behind the text

    private record Marks(long key, float[] spans, boolean row) {}
    private static final Map<OrderedText, Marks> MARKS = new MapMaker().weakKeys().makeMap();

    /**
     * Before a chat line is drawn at {@code y} (chat units): a soft band behind a message that names you, and a stronger
     * one behind the name or the words you searched. {@code drawn} = the line as it will be drawn (Krovex font, face).
     */
    public static void marks(DrawContext context, Matrix3x2fc pose, int y, float opacity, OrderedText line, OrderedText drawn) {
        boolean open = !query.isEmpty(), named = !MENTIONED.isEmpty() && MENTIONED.containsKey(line);
        if (!open && !named || opacity < .02f) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        long key = ChatWords.version() * 31L + query.hashCode() * 131L + (line == drawn ? 1 : 0) + com.krovex.client.gui.KrovexFontRegistry.activeFamily().hashCode() * 17L;
        Marks m = MARKS.get(line);
        if (m == null || m.key() != key) MARKS.put(line, m = measure(mc, key, drawn, named));
        boolean picked = open && picked(line);
        if (m.spans().length == 0 && !m.row() && !picked) return;
        double spacing = mc.options.getChatLineSpacing().getValue();
        int top = (int) Math.floor(y - 1 - 5 * spacing), bottom = (int) Math.ceil(y + 8 + 4 * spacing);
        int accent = Features.accent() & 0xFFFFFF;
        var matrices = context.getMatrices();
        matrices.pushMatrix();
        if (pose != null) matrices.mul(pose);
        if (m.row() || picked) {
            int right = (int) Math.ceil(ChatHud.getWidth(mc.options.getChatWidth().getValue()) / mc.options.getChatScale().getValue()) + 4;
            context.fill(-4, top, right, bottom, alpha(picked ? .34f : .2f, opacity) | accent);
        }
        for (int i = 0; i < m.spans().length; i += 2)
            context.fill((int) Math.floor(m.spans()[i]) - 1, top, (int) Math.ceil(m.spans()[i + 1]) + 1, bottom, alpha(.5f, opacity) | accent);
        matrices.popMatrix();
    }

    private static int alpha(float a, float opacity) { return Math.round(255 * a * Math.clamp(opacity, 0, 1)) << 24; }

    private static Marks measure(MinecraftClient mc, long key, OrderedText drawn, boolean named) {
        StringBuilder b = new StringBuilder();
        List<Integer> starts = new ArrayList<>();                        // where each character of the line begins in b
        drawn.accept((i, style, cp) -> { starts.add(b.length()); b.appendCodePoint(cp); return true; });
        String text = b.toString();
        List<int[]> found = new ArrayList<>();
        if (!query.isEmpty()) {
            String low = text.toLowerCase(Locale.ROOT);
            if (low.length() == text.length())
                for (int i = low.indexOf(query); i >= 0; i = low.indexOf(query, i + query.length())) found.add(new int[] {i, i + query.length()});
        } else if (named) {
            Pattern p = ChatWords.marked(mc.getSession().getUsername());
            Matcher m = p == null ? null : p.matcher(text);
            while (m != null && m.find()) found.add(new int[] {m.start(), m.end()});
        }
        float[] spans = new float[found.size() * 2];
        for (int i = 0; i < found.size(); i++) {
            spans[i * 2] = width(mc, drawn, starts, found.get(i)[0]);
            spans[i * 2 + 1] = width(mc, drawn, starts, found.get(i)[1]);
        }
        return new Marks(key, spans, named);
    }

    /** Width of the line up to place {@code end} of its text. */
    private static float width(MinecraftClient mc, OrderedText drawn, List<Integer> starts, int end) {
        int[] n = {0};
        OrderedText part = visitor -> {
            n[0] = 0;
            return drawn.accept((i, style, cp) -> {
                int place = n[0]++;
                return place < starts.size() && starts.get(place) >= end || visitor.accept(i, style, cp);
            });
        };
        return mc.textRenderer.getWidth(part);
    }

    // ------------------------------------------------------------------------------------------------ peek

    public static KeyBinding PEEK;
    private static boolean peeked;
    private static String shownFor = "";

    static void register() {
        ChatWords.load();
        PEEK = net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.krovex-client.chat-peek", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_J, Waypoints.KEY.getCategory()));
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(ChatView::tick);
    }

    /** The peek key is held in the game: the chat is shown as tall as when it is open, and you keep moving. */
    public static boolean peeking() {
        MinecraftClient mc = MinecraftClient.getInstance();
        return PEEK != null && PEEK.isPressed() && mc.currentScreen == null && mc.player != null
                && ChatPlus.on() && Features.flag(ChatPlus.ID, "peek", true);
    }

    /** The wheel while peeking; true when it was used. */
    public static boolean scroll(double amount) {
        if (amount == 0 || !peeking()) return false;
        MinecraftClient mc = MinecraftClient.getInstance();
        mc.inGameHud.getChatHud().scroll((int) Math.signum(amount) * (mc.isShiftPressed() ? 1 : 4));
        return true;
    }

    private static void tick(MinecraftClient mc) {
        if (mc.inGameHud == null) return;
        boolean peek = peeking();
        if (peeked && !peek && mc.currentScreen == null) mc.inGameHud.getChatHud().resetScroll();
        peeked = peek;
        // a switch or a word changed: show or hide the messages it is about
        String now = ChatPlus.on() + " " + filter() + hidesJoins() + mentions() + ChatWords.version();
        if (now.equals(shownFor)) return;
        boolean first = shownFor.isEmpty();
        shownFor = now;
        if (!first) { MENTIONED.clear(); MARKS.clear(); refresh(); }
    }
}
