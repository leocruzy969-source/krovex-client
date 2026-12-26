package com.krovex.client.gui.deck;

import static com.krovex.client.gui.deck.LobbyKit.*;

import com.krovex.client.features.Friends;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.lobby.live.LobbyLive;
import com.krovex.client.lobby.live.LobbyLive.Guest;
import com.krovex.client.lobby.live.LobbyLive.State;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.text.Text;

/**
 * Lobby together on the pages: what can be done with a friend's Lobby and with your own, the small bar in the Lobby while people
 * share it, and the list of who is there. {@link LobbyLive} does the work. Render thread.
 */
public final class LobbyTogether {
    private LobbyTogether() {}

    /** What friends see as your server while your Lobby is open for all of them. */
    public static final String PRESENCE = "Krovex Lobby";
    public static final String WALK_IN = "Friends can walk in", WALK_IN_TIP = "Off: only friends you invite can come into your Lobby";
    static final String INVITED = "Invited you to their Lobby";
    static final String I_HOME = "M3.500 11.500L12 4l8.500 7.500M6 9.500V20h12V9.500M10 20v-5.500h4V20";

    /** Can this friend be asked into your Lobby? INVITED = they got one a moment ago. */
    public enum Mine { NO, CAN, INVITED }

    /** {@code here} = they are in the Lobby you are in, {@code visit} = theirs is open for you, {@code asks} = they invited you by name. */
    public record Ways(boolean here, boolean visit, boolean asks, Mine mine) {}
    private static final Ways NONE = new Ways(false, false, false, Mine.NO);

    // the rows ask for every friend in every frame, so an answer is kept for a moment
    private static final Map<String, Ways> WAYS = new HashMap<>();
    private static long waysAt;

    public static Ways ways(String uuid, boolean mutual, boolean online) {
        long now = System.nanoTime();
        if (now - waysAt > 200_000_000L) { waysAt = now; WAYS.clear(); }
        return WAYS.computeIfAbsent(uuid, k -> {
            UUID id = LobbyNotes.uuid(k);
            if (id == null) return NONE;
            boolean here = guest(id) != null;
            if (here || !mutual) return new Ways(here, false, false, Mine.NO);
            boolean visit = LobbyLive.canVisit(id);
            return new Ways(false, visit, visit && LobbyLive.asksMe(id), !online || LobbyLive.visiting() ? Mine.NO : LobbyLive.invited(id) ? Mine.INVITED : Mine.CAN);
        });
    }

    /** They invited you by name and the invite still counts. */
    static boolean asks(String uuid, boolean mutual) { return mutual && ways(uuid, true, true).asks(); }

    private static Guest guest(UUID id) {
        if (state() != State.OFF) for (Guest g : LobbyLive.people()) if (g.uuid().equals(id)) return g;
        return null;
    }

    /** Somebody else in the Lobby you share. */
    static boolean here(UUID id) { Guest g = guest(id); return g != null && !g.you(); }

    /** What a friend does, when it has to do with a Lobby; else "". {@code server} = what they show as their server. */
    public static String line(String uuid, String server) {
        UUID id = state() == State.OFF ? null : LobbyNotes.uuid(uuid);
        Guest g = id == null ? null : guest(id);
        if (g != null) return LobbyLive.hosting() ? "In your Lobby" : g.host() ? "In their Lobby with you" : "In this Lobby with you";
        return PRESENCE.equals(server) ? "In their Lobby" : "";
    }

    static State state() { return LobbyLive.state(); }

    /** How many share the Lobby with you. */
    public static int others() { return Math.max(0, LobbyLive.people().size() - 1); }

    // ------------------------------------------------------------------ doing it; every answer is "" or why it does not work now

    /** Asks this friend into your Lobby; opens it when it is closed. */
    public static String invite(String uuid) {
        UUID id = LobbyNotes.uuid(uuid);
        String no = id == null ? "That did not work. Try again in a moment." : can();
        if (!no.isEmpty()) return no;
        LobbyLive.invite(id);                                       // says by itself when the invite is out, and asks before you leave a world
        return "";
    }

    /** Opens your own Lobby. */
    public static String open() {
        String no = can();
        if (no.isEmpty()) LobbyLive.open();
        return no;
    }

    /** Goes to this friend's Lobby. A world you are in asks by itself first. */
    public static String visit(String uuid, String name) {
        UUID id = LobbyNotes.uuid(uuid);
        String no = id == null ? "That did not work. Try again in a moment." : can();
        if (!no.isEmpty()) return no;
        if (LobbyLive.hosting() && others() > 0) question("Visit " + name + "'s Lobby?", "Your own Lobby closes for everybody who is in it.", "Visit", from -> { back(from); LobbyLive.visit(id, name); });
        else LobbyLive.visit(id, name);
        return "";
    }

    /** Closes your Lobby, or goes home from a friend's. */
    public static void leave() {
        changed();
        LobbyLive.leave();
    }

    public static void walkIn(boolean on) {
        changed();
        LobbyLive.walkIn(on);
    }

    private static void changed() {
        waysAt = 0;
        LobbyNotes.changed();
    }

    private static String can() {
        changed();
        String no = LobbyLive.missing();
        if (no.isEmpty()) forget();
        return no;
    }

    private static void back(Screen from) { MinecraftClient.getInstance().setScreen(from); }

    private static void question(String title, String line, String yes, Consumer<Screen> run) {
        MinecraftClient mc = MinecraftClient.getInstance();
        mc.send(() -> {
            Screen from = mc.currentScreen;                        // only now: the search box closes itself after a press
            mc.setScreen(new ConfirmScreen(ok -> { if (ok) run.accept(from); else back(from); }, Text.literal(title), Text.literal(line), Text.literal(yes), Text.literal("Cancel")));
        });
    }

    /** A button on a deck page: says at once why it does not work. */
    static void run(Supplier<String> what) {
        String no = what.get();
        if (!no.isEmpty()) toastFailed(no);
    }

    /** The same for a page of the Krovex menu and the search box. */
    public static void menu(Supplier<String> what) {
        String no = what.get();
        if (!no.isEmpty()) Kx.toastFailed(no);
    }

    /** The question before your open Lobby closes; with nobody else in it there is nothing to ask. */
    static void askLeave() {
        if (LobbyLive.hosting() && others() > 0) ask("Close your Lobby?", "Everybody who is here goes back to their own.", "Close", false, LobbyTogether::leave);
        else leave();
    }

    static void askRemove(UUID id, String name) {
        ask("Remove " + name + " from your Lobby?", "They can only come back when you invite them again.", "Remove", false, () -> remove(id));
    }

    /** Sends a guest out of your Lobby. */
    public static void remove(UUID id) {
        changed();
        GONE.put(id, System.nanoTime());
        LobbyLive.remove(id);
    }

    /** The entries of a friend's menu that belong to the Lobbies. */
    static void entries(List<Entry> l, String uuid, String name, boolean mutual, boolean online) {
        Ways w = ways(uuid, mutual, online);
        if (w.visit()) l.add(new Entry("Visit their Lobby", I_HOME, false, () -> run(() -> visit(uuid, name))));
        if (w.mine() != Mine.NO) l.add(w.mine() == Mine.CAN ? new Entry("Invite to my Lobby", I_HOME, false, () -> run(() -> invite(uuid)))
                : new Entry("Invited to my Lobby", I_HOME, false, () -> toast(name + " has your invite", LobbyNotes.skin(uuid), name)));
        if (w.here() && LobbyLive.hosting()) l.add(new Entry("Remove from my Lobby", I_CLOSE, false, () -> askRemove(LobbyNotes.uuid(uuid), name)));
    }

    // ------------------------------------------------------------------ what went wrong, who came and went

    private static final long KEEP = 12_000_000_000L;
    private static String trouble = "";
    private static long troubleAt;

    /** Every frame of a screen that shows Lobbies: a new line about what went wrong, once; else "". */
    public static String news() {
        String t = LobbyLive.trouble();
        if (t.isEmpty()) return "";
        LobbyLive.clearTrouble();
        waysAt = 0;
        trouble = t;
        troubleAt = System.nanoTime();
        return t;
    }

    /** The last such line, for a few seconds. */
    static String trouble() {
        if (!trouble.isEmpty() && System.nanoTime() - troubleAt > KEEP) trouble = "";
        return trouble;
    }

    static void forget() {
        trouble = "";
        LobbyLive.clearTrouble();
    }

    private static Map<UUID, String> seen;
    /** Whom you sent out yourself: that needs no note. */
    private static final Map<UUID, Long> GONE = new HashMap<>();

    /** Every frame of the Lobby: a short note when somebody comes or goes. */
    static void arrivals() {
        if (!LobbyLive.on()) { seen = null; return; }
        Map<UUID, String> now = new LinkedHashMap<>();
        for (Guest g : LobbyLive.people()) if (!g.you()) now.put(g.uuid(), g.name());
        Map<UUID, String> old = seen;
        if (old != null && old.keySet().equals(now.keySet())) return;
        seen = now;
        waysAt = 0;
        if (old == null) return;
        for (var e : now.entrySet()) if (!old.containsKey(e.getKey())) toast(e.getValue() + " came in", LobbyNotes.skin(e.getKey().toString()), e.getValue());
        for (var e : old.entrySet()) if (!now.containsKey(e.getKey())) {
            Long sent = GONE.remove(e.getKey());
            if (sent == null || System.nanoTime() - sent > 10_000_000_000L) toast(e.getValue() + " left", LobbyNotes.skin(e.getKey().toString()), e.getValue());
        }
    }

    // ------------------------------------------------------------------ words

    public static String title() {
        boolean on = LobbyLive.on();
        if (LobbyLive.visiting()) return (on ? "You are visiting " : "Going to ") + (LobbyLive.hostName().isEmpty() ? "a friend" : LobbyLive.hostName());
        return on ? "Your Lobby is open" : "Opening your Lobby";
    }

    public static String detail() {
        if (!LobbyLive.on()) return "One moment...";
        if (LobbyLive.visiting()) return count();
        return count() + (LobbyLive.walkIn() ? " \u00b7 friends can walk in" : " \u00b7 by invite only");
    }

    static String count() {
        int n = others();
        return n == 0 ? "Only you so far" : n + 1 + " here";
    }

    // ------------------------------------------------------------------ the bar in the Lobby

    private static final float BAR = 52;

    /** Does the bar show (then the line for an empty lobby does not)? */
    static boolean showing() { return state() != State.OFF || !trouble().isEmpty(); }

    /** Above the Play bar: whose Lobby this is, who is here, and the way out. */
    static void bar(LobbyShell shell, Frame f) {
        float x = f.bar().x(), y = f.bar().y() - BAR - 12, cy = y + BAR / 2;
        if (state() == State.OFF) {
            String t = fit(Style.L_ROW, trouble(), f.bar().w() - 100);
            float w = 50 + DeckType.width(Style.L_ROW, t) + 50;
            panel(x, y, w, BAR, BAR / 2);
            DeckHits.add("lb:tog", x, y, w, BAR, Cursor.ARROW, null);
            DeckGfx.icon(KrovexToast.I_WARN, x + 20, cy - 9, 18, 2, AMBER);
            DeckType.draw(Style.L_ROW, t, x + 48, cy, WHITE);
            icon("lb:togx", I_CLOSE, x + w - 26, cy, 32, "OK", false, 0, LobbyTogether::forget);
            return;
        }
        boolean on = LobbyLive.on(), host = LobbyLive.hosting();
        List<Guest> people = on ? LobbyLive.people() : List.of();
        String title = title(), detail = LobbyMatchHud.running() ? LobbyMatchHud.line() : detail(), out = !on ? "Cancel" : host ? "Close" : "Leave";
        int faces = Math.min(5, people.size());
        float tw = Math.min(300, Math.max(DeckType.width(Style.L_ROW, title), DeckType.width(Style.L_SUB, detail))), fw = faces == 0 ? 0 : 30 + (faces - 1) * 21 + 12 + 24 + 14, ow = buttonW(out, null), iw = on && host ? buttonW("Invite", I_PERSON_ADD) + 8 : 0, gw = on && host ? buttonW("Games", LobbyMatchHud.I_GAMES) + 8 : 0;
        float w = 58 + tw + 18 + fw + gw + iw + ow + 10;
        boolean words = w <= f.bar().w();                          // a narrow window: the two buttons keep only their icons
        if (!words && gw > 0) { w -= gw + iw - 100; gw = iw = 50; }
        panel(x, y, w, BAR, BAR / 2);
        DeckHits.add("lb:tog", x, y, w, BAR, Cursor.ARROW, null);
        sign(x + 28, cy, 34, on);
        text(Style.L_ROW, title, x + 56, cy - 9, tw, WHITE);
        text(Style.L_SUB, detail, x + 56, cy + 10, tw, TEXT_2);
        float ix = x + 56 + tw + 18;
        if (faces > 0) {
            float hv = Math.max(hover("lb:togp"), shell.pop() == LobbyShell.Pop.PEOPLE ? 1 : 0), left = ix;
            if (hv > 0) DeckGfx.box(left - 6, cy - 19, fw - 2, 38, 19, DeckControls.solid(white(.10 * hv)), 0, 0);
            faces(people, faces, left + 15, cy, 28);
            DeckGfx.icon(I_UP, left + fw - 34, cy - 7, 14, 2.1f, DeckTheme.lerp(TEXT_2, WHITE, hv));
            DeckHits.add("lb:togp", left - 6, cy - 19, fw - 2, 38, Cursor.HAND, () -> { if (shell.pop() == LobbyShell.Pop.PEOPLE) shell.close(); else shell.pop(LobbyShell.Pop.PEOPLE, x, y); });
            if (DeckHits.isTop("lb:togp") && shell.pop() == LobbyShell.Pop.NONE) tip("Who is here", left + fw / 2 - 6, cy + 19);
            ix += fw;
        }
        if (gw > 0) {
            button("lb:togg", words ? "Games" : "", LobbyMatchHud.I_GAMES, ix, cy - 17, gw - 8, 34, Look.GLASS, () -> { if (shell.pop() == LobbyShell.Pop.GAMES) shell.close(); else shell.pop(LobbyShell.Pop.GAMES, x, y); });
            if (!words && DeckHits.isTop("lb:togg")) tip("Games", ix + gw / 2 - 4, cy + 19);
            ix += gw;
        }
        if (iw > 0) button("lb:togi", words ? "Invite" : "", I_PERSON_ADD, ix, cy - 17, iw - 8, 34, Look.GLASS, () -> shell.social(true));
        if (iw > 0 && !words && DeckHits.isTop("lb:togi")) tip("Invite", ix + iw / 2 - 4, cy + 19);
        button("lb:togo", out, null, ix + iw, cy - 17, ow, 34, Look.GLASS, LobbyTogether::askLeave);
    }

    private static final String I_UP = "M5 15l7-7 7 7";

    /** The house: lit while people can come, dim while it is still opening. */
    private static void sign(float cx, float cy, float size, boolean on) {
        DeckGfx.box(cx - size / 2, cy - size / 2, size, size, size / 2, DeckControls.solid(on ? accent(.34) : white(.10)), on ? accent(.6) : white(.10), 0);
        float i = size * .53f;
        DeckGfx.icon(I_HOME, cx - i / 2, cy - i / 2 - .5f, i, 1.9f, on ? WHITE : TEXT_2);
        if (on) DeckGfx.box(cx + size * .30f - 5, cy + size * .30f - 5, 10, 10, 5, DeckControls.solid(GREEN), 0xFF10131F, 0);
    }

    /** The faces behind each other, the host in front; {@code x} = the first one's middle. */
    private static void faces(List<Guest> people, int n, float x, float cy, float size) {
        for (int i = n - 1; i >= 0; i--) {
            float cx = x + i * 21;
            DeckGfx.box(cx - size / 2 - 2, cy - size / 2 - 2, size + 4, size + 4, size / 2 + 2, DeckControls.solid(0xFF10131F), 0, 0);
            roundFace(skin(people.get(i)), people.get(i).name(), cx, cy, size, 0, 0);
        }
    }

    private static SkinTextures skin(Guest g) { return g.you() ? LobbySocial.me.get().skin() : LobbyNotes.skin(g.uuid().toString()); }

    // ------------------------------------------------------------------ who is here

    private static final float ROW = 46;

    /** The list over the bar in the Lobby, or null when it ended just now. */
    static boolean list(LobbyShell shell, Frame f, float x, float bottom) {
        if (!LobbyLive.on()) return false;
        float h = listH();
        list("lb:t", x, Math.max(f.t() + TOP, bottom - 8 - h), 400, u -> Friends.friend(u) != null, () -> { shell.close(); shell.social(true); }, shell::close);
        return true;
    }

    static float listH() { return 54 + LobbyLive.people().size() * ROW + 14 + (LobbyLive.hosting() ? 50 : 0) + 50; }

    /** Everybody in the Lobby, on a sheet; for the host with Remove, the switch and Invite. {@code invite} null = no such button. */
    static void list(String id, float x, float y, float w, Predicate<String> friend, Runnable invite, Runnable done) {
        List<Guest> people = LobbyLive.people();
        boolean host = LobbyLive.hosting();
        sheet(x, y, w, listH(), 16);
        DeckHits.add(id + "bg", x, y, w, listH(), Cursor.ARROW, null);
        String n = people.size() + (people.size() == 1 ? " person" : " people");
        DeckType.drawRight(Style.L_SUB, n, x + w - 20, y + 27, MUTED);
        text(Style.L_HEAD, host ? "Your Lobby" : LobbyLive.hostName() + "'s Lobby", x + 18, y + 27, w - 50 - DeckType.width(Style.L_SUB, n), WHITE);
        float ry = y + 50;
        for (Guest g : people) {
            String uuid = g.uuid().toString().replace("-", "");
            boolean known = g.you() || friend.test(uuid);
            float mid = ry + ROW / 2, right = x + w - 20;
            roundFace(skin(g), g.name(), x + 38, mid, 32, GREEN, 0);
            if (host && !g.you()) {
                float bw = buttonW("Remove", null) - 4;
                button(id + "r" + uuid, "Remove", null, right -= bw, mid - 15, bw, 30, Look.GLASS, () -> { done.run(); askRemove(g.uuid(), g.name()); });
                right -= 8;
            }
            if (!known) {
                icon(id + "a" + uuid, I_PERSON_ADD, right - 15, mid, 30, "Add as a friend", false, 0, () -> LobbyNotes.request(uuid, g.name()));
                right -= 34;
            }
            float room = right - 8 - (x + 68), nw = text(Style.L_ROW, g.name(), x + 68, mid - 8, room - 24, WHITE);
            if (g.host()) DeckGfx.icon(I_HOME, x + 68 + nw + 7, mid - 16, 15, 2, AMBER);
            text(Style.L_SUB, g.host() ? g.you() ? "You, this is your Lobby" : "This is their Lobby" : g.you() ? "You" : known ? "Your friend" : "Not on your friends list", x + 68, mid + 9, room, MUTED);
            ry += ROW;
        }
        ry += 5;
        divider(x + 14, ry, w - 28);
        ry += 4;
        if (host) {
            boolean on = LobbyLive.walkIn();
            LobbySocial.toggle(id + "walk", WALK_IN, on ? "All your friends can come in now" : "Only friends you invite can come in", on, true, x, ry, w, () -> walkIn(!on));
            ry += 50;
        }
        float bw = host && invite != null ? (w - 24 - 8) / 2 : w - 24;
        if (host && invite != null) button(id + "i", "Invite friends", I_PERSON_ADD, x + 12, ry + 5, bw, 36, Look.PRIMARY, invite);
        button(id + "o", host ? "Close Lobby" : "Leave", null, x + w - 12 - bw, ry + 5, bw, 36, Look.GLASS, () -> { done.run(); askLeave(); });
    }

    // ------------------------------------------------------------------ the card in the Social drawer

    /** Does the drawer have something to say about Lobbies? With nobody online the closed one is not worth a line. */
    static boolean card(boolean friendsOnline) { return showing() || friendsOnline; }

    /** Your Lobby (or the one you visit) as one row; {@code more} opens the list. Returns where the next thing starts. */
    static float card(float x, float y, float w, float h, Runnable more) {
        State s = state();
        boolean on = s == State.ON;
        float cy = y + h / 2, right = x + w - 14;
        LobbyKit.card(x, y, w, h, 14, on ? hover("so:lcard") : 0, false);
        if (on) {
            DeckHits.add("so:lcard", x, y, w, h, Cursor.HAND, more);
            icon("so:lm", I_MORE, right - 10, cy, 32, null, false, 0, more);
            right -= 34;
        }
        String out = s == State.OFF ? "Open" : !on ? "Cancel" : LobbyLive.hosting() ? "Close" : "Leave", bad = s == State.OFF ? trouble() : "";
        float bw = Math.max(64, buttonW(out, null) - 4);
        button("so:lb", out, null, right -= bw, cy - 16, bw, 32, s == State.OFF ? Look.PRIMARY : Look.GLASS, s == State.OFF ? () -> run(LobbyTogether::open) : LobbyTogether::askLeave);
        int n = on ? Math.min(5, LobbyLive.people().size()) : 0;
        float tx = x + 62;
        if (n > 1) {
            faces(LobbyLive.people(), n, x + 29, cy, 32);
            tx = x + 29 + (n - 1) * 21 + 29;
        } else sign(x + 32, cy, 36, on);
        float room = right - 10 - tx;
        text(Style.L_ROW, s == State.OFF ? "Your Lobby" : title(), tx, y + 20, room, WHITE);
        text(Style.L_SUB, s != State.OFF ? detail() : bad.isEmpty() ? "Open it and friends can walk around in it" : bad, tx, y + 39, room, bad.isEmpty() ? MUTED : 0xFFFCA5A5);
        return y + h + 8;
    }
}
