package com.krovex.client.gui.deck;

import com.krovex.client.features.Friends;
import com.krovex.client.features.Friends.Message;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.MinecraftClient;

/**
 * Messages you wrote that the server has not confirmed yet, so they stand in the conversation at once, and one that did not
 * arrive is not lost: it stays with "Try again". In memory only. Render thread.
 */
final class LobbyOutbox {
    private LobbyOutbox() {}

    /** Longer than any answer takes. */
    private static final long LOST_NS = 40_000_000_000L;

    private static final class Out {
        final String to, text;
        final long no;
        /** The newest message of the conversation when it was sent: its own copy from the server is newer. */
        long after, sentAt = System.nanoTime(), time = System.currentTimeMillis();
        boolean failed;
        /** Why it failed, in words for the player. */
        String why = "";
        Out(String to, String text, long no) { this.to = to; this.text = text; this.no = no; }
    }

    private static final List<Out> OUT = new ArrayList<>();
    private static long numbers;
    private static UUID account;
    private static boolean listening;

    /** What {@link LobbyChat} reads from the number of a message: below 0 = one of these. */
    static boolean waiting(long id) { return id < 0; }
    static boolean failed(long id) { return id < 0 && (id & 1) != 0; }

    static String why(long id) {
        Out o = find(id);
        return o == null ? "" : o.why;
    }

    static void send(String to, String text) {
        String t = text.strip();
        if (t.isEmpty()) return;
        own();
        listen();
        Out o = new Out(to, t, ++numbers);
        o.after = newest(Friends.conversation(to));
        OUT.add(o);
        Friends.sendText(to, t);
    }

    /** Sends one that failed again, as the newest. */
    static void again(long id) {
        Out o = find(id);
        if (o == null || !o.failed) return;
        OUT.remove(o);
        send(o.to, o.text);
    }

    static void drop(long id) {
        Out o = find(id);
        if (o != null && o.failed) OUT.remove(o);
    }

    private static Out find(long id) {
        for (Out o : OUT) if (o.no == -id / 2) return o;
        return null;
    }

    /** How many are on their way to this player. */
    static int underway(String to) {
        int n = 0;
        for (Out o : OUT) if (!o.failed && o.to.equals(to)) n++;
        return n;
    }

    /** The conversation with what is still on its way at its end. */
    static List<Message> with(String friend, List<Message> talk) {
        if (OUT.isEmpty()) return talk;
        if (!own()) return talk;
        List<Message> all = null;
        Set<Long> used = null;
        for (int i = 0; i < OUT.size(); i++) {
            Out o = OUT.get(i);
            if (!o.to.equals(friend)) continue;
            if (all == null) { all = new ArrayList<>(talk); used = new HashSet<>(); }
            if (arrived(o, talk, used)) { OUT.remove(i--); continue; }
            if (!o.failed && System.nanoTime() - o.sentAt > LOST_NS) {
                o.failed = true;
                o.why = "The Krovex server did not answer.";
            }
            all.add(new Message(o.failed ? -2 * o.no - 1 : -2 * o.no, friend, "", true, false, o.text, o.time));
        }
        return all == null ? talk : all;
    }

    /** The list of new messages can bring your own before its answer does. */
    private static boolean arrived(Out o, List<Message> talk, Set<Long> used) {
        for (Message m : talk) if (m.mine() && !m.invite() && m.id() > o.after && m.text().equals(o.text) && used.add(m.id())) return true;
        return false;
    }

    private static long newest(List<Message> talk) {
        long id = 0;
        for (Message m : talk) id = Math.max(id, m.id());
        return id;
    }

    /** Another account is in use now: these are not its messages. False = nothing is left. */
    private static boolean own() {
        UUID me = MinecraftClient.getInstance().getSession().getUuidOrNull();
        if (!Objects.equals(me, account)) OUT.clear();
        account = me;
        return !OUT.isEmpty();
    }

    private static void listen() {
        if (listening) return;
        listening = true;
        Friends.addListener(new Friends.Listener() {
            @Override public void sent(Message m) {
                if (m.invite()) return;
                Out o = match(m.friend(), m.text());
                if (o == null) return;
                OUT.remove(o);
                for (Out x : OUT) if (x.to.equals(o.to) && x.text.equals(o.text)) x.after = Math.max(x.after, m.id());        // it cannot stand for a second one with the same words
            }

            @Override public void sendFailed(String friend, String reason) {
                Out o = match(friend, null);
                if (o == null) return;
                o.failed = true;
                o.why = reason;
            }
        });
    }

    /** The oldest that is on its way to this friend, one with these words first. */
    private static Out match(String friend, String text) {
        Out first = null;
        for (Out o : OUT) {
            if (o.failed || !o.to.equals(friend)) continue;
            if (o.text.equals(text)) return o;
            if (first == null) first = o;
        }
        return first;
    }
}
