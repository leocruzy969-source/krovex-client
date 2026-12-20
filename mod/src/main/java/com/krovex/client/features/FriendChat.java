package com.krovex.client.features;

import com.krovex.client.gui.kx.Kx;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.toast.SystemToast;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.nbt.NbtString;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The game side of friend messages and party invites (the net layer is features/Friends):
 * ONE Friends.Listener for the whole game run (toasts, local chat lines), the client command /kmsg, and the join
 * flow. Nothing here talks to the game server: chat lines are added locally, /kmsg is a client command, the [Join]
 * link is a ClickEvent.Custom in the "krovex" namespace that ChatClicks hands to {@link #click}.
 * Joining never happens by itself: it always opens a question that shows the address first.
 */
public final class FriendChat {
    private FriendChat() {}

    private static final String JOIN = "friend_join";
    private static final long INVITE_MS = 5 * 60_000L;

    private record Invite(String name, long until) {}

    /** Addresses of invites received in this game run: the only ones the [Join] chat link accepts. */
    private static final Map<String, Invite> INVITES = new ConcurrentHashMap<>();
    /** Friends a /kmsg is on its way to (the answer is then shown in chat instead of the menu). */
    private static final Set<String> FROM_COMMAND = ConcurrentHashMap.newKeySet();

    private static String viewing;
    private static long viewingAt;
    private static String error = "", errorFriend = "";
    private static long errorAt;
    private static boolean registered;

    /** Local chat lines for friend messages and invites (flag "friendsChat" on the capes module state, default on). */
    public static boolean chatLines() { return Features.flag("capes", "friendsChat", true); }

    /** Called once at client start. */
    public static void register() {
        if (registered) return;
        registered = true;
        Friends.addListener(new Friends.Listener() {
            @Override public void message(Friends.Message m, boolean live) { if (live) incoming(m); }
            @Override public void invite(Friends.Message m, boolean live) { if (live) invited(m); }
            @Override public void sent(Friends.Message m) { delivered(m); }
            @Override public void sendFailed(String friendUuid, String reason) { failed(friendUuid, reason); }
        });
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) ->
                dispatcher.register(ClientCommandManager.literal("kmsg")
                        .then(ClientCommandManager.argument("friend", StringArgumentType.word())
                                .suggests((ctx, builder) -> {
                                    String typed = builder.getRemainingLowerCase();
                                    for (Friends.Friend f : Friends.friends())
                                        if (f.mutual() && f.name().toLowerCase(java.util.Locale.ROOT).startsWith(typed)) builder.suggest(f.name());
                                    return builder.buildFuture();
                                })
                                .then(ClientCommandManager.argument("text", StringArgumentType.greedyString())
                                        .executes(ctx -> command(ctx.getSource(),
                                                StringArgumentType.getString(ctx, "friend"), StringArgumentType.getString(ctx, "text")))))));
    }

    private static int command(net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource src, String name, String text) {
        if (!Friends.on()) { src.sendError(Text.literal("Krovex friends is off. Turn it on in the Krovex menu, Friends.")); return 0; }
        Friends.Friend f = Friends.friendByName(name);
        if (f == null) {
            src.sendError(Text.literal(Friends.loaded() ? "You have no Krovex friend called " + name + "."
                    : "Your friends list has not loaded yet. Try again in a moment."));
            return 0;
        }
        if (!f.mutual()) { src.sendError(Text.literal(f.name() + " has not added you back yet.")); return 0; }
        if (text.isBlank()) return 0;
        FROM_COMMAND.add(f.uuid());
        Friends.sendText(f.uuid(), text);
        return 1;
    }

    // ------------------------------------------------------------------------------------------------ page hooks

    /** The Friends page calls this every frame while a conversation is on screen (no toast / chat line for it then). */
    public static void viewing(String friendUuid) {
        viewing = friendUuid;
        viewingAt = System.nanoTime();
    }

    private static boolean onScreen(String friendUuid) {
        return friendUuid != null && friendUuid.equals(viewing) && System.nanoTime() - viewingAt < 1_000_000_000L
                && MinecraftClient.getInstance().currentScreen != null;
    }

    /** The last send error for this friend if it is younger than 6 s, else "". */
    public static String errorFor(String friendUuid) {
        if (error.isEmpty() || !errorFriend.equals(friendUuid) || System.nanoTime() - errorAt > 6_000_000_000L) return "";
        return error;
    }

    /** Unread friend messages for the sidebar badge (0 while friends is off). */
    public static int unread() { return Friends.on() ? Friends.unreadTotal() : 0; }

    // ------------------------------------------------------------------------------------------------ listener

    private static String nameOf(Friends.Message m) {
        if (m.name() != null && !m.name().isEmpty()) return m.name();
        Friends.Friend f = Friends.friend(m.friend());
        return f == null ? "A friend" : f.name();
    }

    private static String cut(String s, int max) {
        return s.codePointCount(0, s.length()) <= max ? s : s.substring(0, s.offsetByCodePoints(0, max)) + "...";
    }

    private static void incoming(Friends.Message m) {
        if (onScreen(m.friend())) return;
        String name = nameOf(m);
        if (Friends.notifyOnline()) toast(name, cut(m.text(), 90));
        if (chatLines()) chat(prefix().append(Text.literal(name + ": ").formatted(Formatting.WHITE))
                .append(Text.literal(m.text()).formatted(Formatting.GRAY)));
    }

    private static void invited(Friends.Message m) {
        String address = m.text();
        if (!joinable(address)) return;
        String name = nameOf(m);
        long now = System.currentTimeMillis();
        INVITES.values().removeIf(i -> i.until() < now);
        INVITES.put(address, new Invite(name, now + INVITE_MS));
        if (Friends.notifyOnline()) toast(name + " invited you", "Join " + StreamerMode.address(address) + " from chat or the Friends page");
        if (chatLines()) {
            MutableText join = Text.literal("[Join]").formatted(Formatting.GREEN).styled(s -> s
                    .withClickEvent(new ClickEvent.Custom(Identifier.of("krovex", JOIN), Optional.of(NbtString.of(address))))
                    .withHoverEvent(new HoverEvent.ShowText(Text.literal("Join " + StreamerMode.address(address) + " (asks first)"))));
            chat(prefix().append(Text.literal(name + " invited you to " + StreamerMode.address(address) + " ").formatted(Formatting.WHITE)).append(join));
        }
    }

    private static void delivered(Friends.Message m) {
        if (!FROM_COMMAND.remove(m.friend()) || m.invite()) return;
        Friends.Friend f = Friends.friend(m.friend());
        chat(prefix().append(Text.literal("To " + (f == null ? "friend" : f.name()) + ": ").formatted(Formatting.WHITE))
                .append(Text.literal(m.text()).formatted(Formatting.GRAY)));
    }

    private static void failed(String friendUuid, String reason) {
        if (FROM_COMMAND.remove(friendUuid)) {
            chat(prefix().append(Text.literal(reason).formatted(Formatting.RED)));
            return;
        }
        error = reason == null ? "" : reason;
        errorFriend = friendUuid == null ? "" : friendUuid;
        errorAt = System.nanoTime();
        Kx.toast(error);
    }

    private static MutableText prefix() {
        return Text.empty().append(Text.literal("[Krovex] ").formatted(Formatting.LIGHT_PURPLE));
    }

    /** A line only this player sees (never sent anywhere). Skipped outside a world: there is no chat to read then. */
    private static void chat(Text line) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null || mc.inGameHud == null) return;
        mc.inGameHud.getChatHud().addMessage(line);
    }

    private static void toast(String title, String line) {
        MinecraftClient mc = MinecraftClient.getInstance();
        SystemToast.show(mc.getToastManager(), SystemToast.Type.PERIODIC_NOTIFICATION, Text.literal(title), Text.literal(line));
    }

    // ------------------------------------------------------------------------------------------------ joining

    /** An address Krovex is willing to offer a Join for. */
    public static boolean joinable(String address) {
        return address != null && !address.isEmpty() && Friends.validAddress(address) && ServerAddress.isValid(address);
    }

    /** A krovex:friend_join click from chat (see ChatClicks). Returns false when the click is not ours. */
    public static boolean click(String what, String address) {
        if (!JOIN.equals(what)) return false;
        Invite inv = address == null ? null : INVITES.get(address);
        MinecraftClient mc = MinecraftClient.getInstance();
        if (inv == null || inv.until() < System.currentTimeMillis()) {
            if (address != null) INVITES.remove(address);
            mc.inGameHud.setOverlayMessage(Text.literal("That invite has run out. Ask your friend for a new one."), false);
            return true;
        }
        askJoin(address, inv.name(), true);
        return true;
    }

    /**
     * Opens the question "Join [address]?" (the address is always shown; inside a world it says you will leave it).
     * Only Yes connects. who = the friend's name ("" = unknown), invited = they sent an invite (else they just play there).
     */
    public static void askJoin(String address, String who, boolean invited) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (!joinable(address)) { Kx.toast("That server address can't be joined."); return; }
        Screen from = mc.currentScreen instanceof ChatScreen ? null : mc.currentScreen;
        boolean inWorld = mc.world != null;
        String why = who == null || who.isEmpty() ? "" : invited ? who + " invited you to this server. " : who + " is playing on this server. ";
        String leave = !inWorld ? "" : mc.isInSingleplayer() ? "You will leave the world you are in now."
                : "You will leave the server you are on now.";
        mc.setScreen(new ConfirmScreen(yes -> {
            if (!yes) { mc.setScreen(from); return; }
            connect(address);
        }, Text.literal("Join " + StreamerMode.address(address) + "?"), Text.literal((why + leave).trim()),
                Text.literal("Join"), Text.literal("Cancel")));
    }

    private static boolean launcherJoinChecked;

    /**
     * The launcher's Friends card writes config/krovex-client/join-on-start.txt (one server address) right before it
     * starts the game. Read once, on the first title screen: deleted at once, ignored when older than 10 minutes.
     */
    public static void tickLauncherJoin(MinecraftClient mc) {
        if (launcherJoinChecked || mc.world != null || mc.getOverlay() != null
                || !(mc.currentScreen instanceof TitleScreen || mc.currentScreen instanceof com.krovex.client.gui.kx.screens.KxTitleScreen)) return;
        launcherJoinChecked = true;
        try {
            java.nio.file.Path file = com.krovex.client.KrovexConfigPaths.configDir().resolve("join-on-start.txt");
            if (!java.nio.file.Files.isRegularFile(file)) return;
            long age = System.currentTimeMillis() - java.nio.file.Files.getLastModifiedTime(file).toMillis();
            String address = java.nio.file.Files.readString(file, java.nio.charset.StandardCharsets.UTF_8).trim();
            java.nio.file.Files.deleteIfExists(file);
            if (age < 0 || age > 600_000L || !address.matches("[A-Za-z0-9._\\-:\\[\\]]{1,255}") || !joinable(address)) return;
            connect(address);
        } catch (java.io.IOException | RuntimeException ignored) {
            // no join: the title screen stays
        }
    }

    private static void connect(String address) {
        MinecraftClient mc = MinecraftClient.getInstance();
        try {
            // same call as the pause menu's Disconnect button; it ends on the title / multiplayer screen
            if (mc.world != null) mc.disconnect(ClientWorld.QUITTING_MULTIPLAYER_TEXT);
            Screen back = mc.currentScreen == null || mc.currentScreen instanceof ConfirmScreen ? new TitleScreen() : mc.currentScreen;
            ConnectScreen.connect(back, mc, ServerAddress.parse(address),
                    new ServerInfo(address, address, ServerInfo.ServerType.OTHER), false, null);
        } catch (RuntimeException e) {
            if (mc.world == null) mc.setScreen(new TitleScreen());
        }
    }
}
