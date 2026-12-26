package com.krovex.client.features;

import com.krovex.client.config.ConfigFiles;
import com.krovex.client.gui.deck.KrovexToast;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.client.MinecraftClient;

/**
 * The cards "Krz wants to be your friend" (with what they wrote, if they did) and "Krz accepted your friend request". The server only sends the lists
 * as they are now, so each new list is compared with the last one. What was seen is kept per account in config/krovex-client/friends-read-seen.txt
 * ("friends-read" keeps it out of Export Modpack): requests that came while the game was closed are told once, in one card.
 */
final class FriendNews {
    private FriendNews() {}

    /** People you removed are remembered: they may still have you on their list, which looks like a request. */
    private static final int KEEP_REMOVED = 300, KEEP_ACCOUNTS = 20;

    /**
     * What one account saw last. {@code friends} = everybody on your list, {@code asked} = the requests, {@code removed} = no card for them,
     * {@code wrote} = the newest message request (their ids only go up).
     */
    record Seen(Set<String> friends, Set<String> asked, Set<String> removed, long wrote) {}
    /**
     * {@code asked} = new requests, {@code waiting} = all of them (only for the first list), {@code accepted} = they said yes to yours,
     * {@code wrote} = requests with a new message.
     */
    record Found(List<Friends.Request> asked, List<Friends.Request> waiting, List<Friends.Friend> accepted, List<Friends.Request> wrote) {}

    /** Cards for friend requests (flag "friendsAskNotify", default on). */
    static boolean notifyAsked() { return Features.flag("capes", "friendsAskNotify", true); }
    /** Cards for what somebody writes with their request (flag "friendsRequestNotify", default on). */
    static boolean notifyWrote() { return Features.flag("capes", "friendsRequestNotify", true); }

    /** null = the next list is the first one since the start, an account switch or Friends being off. */
    private static Seen seen;
    /** The last list: friend -> did they add you too. */
    private static Map<String, Boolean> mutual = Map.of();
    /** Told in this run of the game, so somebody who asks again and again gets one card. */
    private static final Set<String> TOLD = new HashSet<>();
    private static final Queue<Runnable> CARDS = new ConcurrentLinkedQueue<>();

    /** The next list only sets the baseline again. */
    static synchronized void reset() {
        seen = null;
        mutual = Map.of();
        CARDS.clear();
    }

    /** A new list from the server, for the account {@code me}. Not on the render thread (it may read and write the file). */
    static synchronized Found list(String me, List<Friends.Friend> friends, List<Friends.Request> requests) {
        boolean first = seen == null;
        Seen before = first ? read(me) : seen;
        Seen now = after(before, friends, requests);
        Found found = found(first, me, before, now, mutual, friends, requests);
        Map<String, Boolean> m = new HashMap<>();
        for (Friends.Friend f : friends) m.put(f.uuid(), f.mutual());
        mutual = m;
        seen = now;
        if (!now.equals(before)) write(me, now);
        cards(found);
        return found;
    }

    private static Seen after(Seen before, List<Friends.Friend> friends, List<Friends.Request> requests) {
        long wrote = before == null ? 0 : before.wrote;
        for (Friends.Request x : requests) wrote = Math.max(wrote, newest(x));
        Set<String> f = new LinkedHashSet<>(), q = new LinkedHashSet<>(), gone = new LinkedHashSet<>();
        for (Friends.Friend x : friends) f.add(x.uuid());
        for (Friends.Request x : requests) q.add(x.uuid());
        if (before != null) {
            gone.addAll(before.removed);
            gone.addAll(before.friends);           // on your list then and not now: you took them off, here or in the launcher
            gone.removeAll(f);
        }
        while (gone.size() > KEEP_REMOVED) gone.remove(gone.iterator().next());
        return new Seen(f, q, gone, wrote);
    }

    private static long newest(Friends.Request r) { return r.messages().isEmpty() ? 0 : r.messages().getLast().id(); }

    private static Found found(boolean first, String me, Seen before, Seen now, Map<String, Boolean> mutual, List<Friends.Friend> friends, List<Friends.Request> requests) {
        List<Friends.Request> asked = new ArrayList<>(), waiting = new ArrayList<>(), wrote = new ArrayList<>();
        List<Friends.Friend> accepted = new ArrayList<>();
        if (before == null) return new Found(asked, waiting, accepted, wrote);          // nothing is known about this account yet: all of it may be old
        for (Friends.Request r : requests) {
            if (now.removed.contains(r.uuid()) || FriendRequests.ignored(r.uuid())) continue;
            waiting.add(r);
            if (newest(r) > before.wrote) wrote.add(r);
            if (!before.asked.contains(r.uuid()) && TOLD.add(me + " asked " + r.uuid())) asked.add(r);
        }
        if (!first) for (Friends.Friend f : friends)
            if (f.mutual() && Boolean.FALSE.equals(mutual.get(f.uuid())) && TOLD.add(me + " accepted " + f.uuid())) accepted.add(f);
        return new Found(asked, first ? waiting : List.of(), accepted, wrote);
    }

    // ------------------------------------------------------------------------------------------------ the cards

    private static void cards(Found n) {
        List<Friends.Request> wrote = new ArrayList<>(notifyWrote() ? n.wrote : List.of());
        if (!n.asked.isEmpty() && notifyAsked()) {
            List<Friends.Request> l = new ArrayList<>(n.asked);
            boolean count = n.waiting.size() > 1;                                // the first list: one card for all, the new ones in front
            if (count) for (Friends.Request r : n.waiting) if (!l.contains(r)) l.add(r);
            Friends.Request one = l.get(0);
            String title = count ? n.waiting.size() + " friend requests waiting"
                    : l.size() == 1 ? one.name() + " wants to be your friend" : names(l.stream().map(Friends.Request::name).toList()) + " want to be your friends";
            String offline = l.size() == 1 && one.offline() ? "Offline account. " : "";
            List<KrovexToast.Who> who = l.stream().map(r -> new KrovexToast.Who(r.uuid(), r.name())).toList();
            String text = l.size() == 1 && wrote.remove(one) ? offline + words(one) : "";       // one card tells both
            CARDS.add(() -> KrovexToast.request(who, title, text.isEmpty() ? offline + "Click to answer" : text, text.isEmpty() ? offline + "Answer on the Friends page" : text));
        }
        if (wrote.size() > 2) {
            String title = wrote.size() + " message requests", from = "From " + names(wrote.stream().map(Friends.Request::name).toList());
            List<KrovexToast.Who> who = wrote.stream().map(r -> new KrovexToast.Who(r.uuid(), r.name())).toList();
            CARDS.add(() -> KrovexToast.request(who, title, from, from));
        } else for (Friends.Request r : wrote) {
            String text = (r.offline() ? "Offline account. " : "") + words(r);
            CARDS.add(() -> KrovexToast.request(List.of(new KrovexToast.Who(r.uuid(), r.name())), "Message request from " + r.name(), text, text));
        }
        if (!n.accepted.isEmpty()) {
            List<Friends.Friend> l = List.copyOf(n.accepted);
            String title = names(l.stream().map(Friends.Friend::name).toList()) + " accepted your friend request" + (l.size() == 1 ? "" : "s");
            List<KrovexToast.Who> who = l.stream().map(f -> new KrovexToast.Who(f.uuid(), f.name())).toList();
            CARDS.add(() -> KrovexToast.friends(who, KrovexToast.Mark.ACCEPTED, title, l.size() == 1 ? "Click to say hello" : "Click to see your friends", "You are friends now"));
        }
    }

    /** Every client tick: the cards come up once there is something to see them on, not under the loading screen or the intro. */
    static void tick(MinecraftClient mc) {
        if (CARDS.isEmpty() || mc.getOverlay() != null || mc.world == null && mc.currentScreen == null || com.krovex.client.gui.kx.screens.KxIntro.active()) return;
        for (Runnable r; (r = CARDS.poll()) != null; ) r.run();
    }

    /** The last thing they wrote, short enough for a card. */
    private static String words(Friends.Request r) {
        String s = r.messages().getLast().text();
        return s.codePointCount(0, s.length()) <= 90 ? s : s.substring(0, s.offsetByCodePoints(0, 90)) + "...";
    }

    private static String names(List<String> l) {
        return l.size() == 1 ? l.get(0) : l.size() == 2 ? l.get(0) + " and " + l.get(1) : l.get(0) + " and " + (l.size() - 1) + " more";
    }

    // ------------------------------------------------------------------------------------------------ the file

    // One line per account: "<your uuid> <friends> <requests> <removed> <newest message request>", the three each a list of ids with commas,
    // "-" = none. The number is missing in files from before 0.1.348.
    private static Path file() { return com.krovex.client.KrovexConfigPaths.configDir().resolve("friends-read-seen.txt"); }

    private static Seen read(String me) {
        try {
            if (!Files.isRegularFile(file())) return null;
            for (String line : ConfigFiles.readText(file()).lines().toList()) {
                String[] p = line.trim().split(" ");
                if ((p.length == 4 || p.length == 5 && p[4].matches("[0-9]{1,18}")) && p[0].equals(me))
                    return new Seen(ids(p[1]), ids(p[2]), ids(p[3]), p.length == 5 ? Long.parseLong(p[4]) : 0);
            }
        } catch (java.io.IOException e) {
            ConfigFiles.keepBroken(file(), e);
        }
        return null;
    }

    /** Everything about this account was deleted: its line too. */
    static synchronized void forget(String me) {
        reset();
        TOLD.removeIf(t -> t.startsWith(me + " "));
        if (Files.isRegularFile(file())) write(me, null);
    }

    /** {@code s} null = takes the line out. */
    private static void write(String me, Seen s) {
        ArrayDeque<String> lines = new ArrayDeque<>();
        try {
            if (Files.isRegularFile(file()))
                for (String line : ConfigFiles.readText(file()).lines().toList())
                    if (!line.isBlank() && !line.startsWith(me + " ")) lines.add(line.trim());
        } catch (java.io.IOException e) {
            ConfigFiles.keepBroken(file(), e);
        }
        while (lines.size() >= KEEP_ACCOUNTS) lines.removeFirst();
        if (s != null) lines.add(me + " " + text(s.friends) + " " + text(s.asked) + " " + text(s.removed) + " " + s.wrote);
        ConfigFiles.save(file(), lines.isEmpty() ? "" : String.join("\n", lines) + "\n");
    }

    private static Set<String> ids(String s) { return s.equals("-") ? new LinkedHashSet<>() : new LinkedHashSet<>(Arrays.asList(s.split(","))); }
    private static String text(Set<String> s) { return s.isEmpty() ? "-" : String.join(",", s); }
}
