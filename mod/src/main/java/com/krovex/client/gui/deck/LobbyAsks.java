package com.krovex.client.gui.deck;

import static com.krovex.client.gui.deck.LobbyKit.*;

import com.krovex.client.features.FriendWorld;
import com.krovex.client.features.Friends.Message;
import com.krovex.client.features.StreamerMode;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.gui.deck.LobbyFriends.Act;
import com.krovex.client.gui.deck.LobbyFriends.Asker;
import com.krovex.client.gui.deck.LobbyFriends.Data;
import com.krovex.client.gui.deck.LobbyFriends.Pal;
import com.krovex.client.gui.deck.LobbyFriends.With;
import com.krovex.client.gui.deck.LobbyNotes.Kind;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.entity.player.SkinTextures;

/**
 * The card on top of the Social drawer with everything that waits for an answer: party invites, server invites and friend
 * requests (with what they wrote), one row each. The bell's list is made of the same rows ({@link #row}, {@link #words}).
 */
final class LobbyAsks {
    private LobbyAsks() {}

    static final float ROW = 58;
    private static final float MORE = 36, BELOW = 10;
    /** More than this many are folded, so the friends under them stay in sight. */
    private static final int FEW = 3;
    private static boolean all;

    /** {@code no} null = there is nothing to refuse (a server invite just runs out). {@code words, block} only for a friend request. */
    private record Ask(Kind kind, String uuid, SkinTextures skin, String name, String line, List<Message> words, Runnable yes, Runnable no, Runnable block) {
        String id() { return "so:w" + (kind == Kind.PARTY ? 'p' : kind == Kind.LOBBY ? 'l' : kind == Kind.SERVER ? 's' : 'r') + uuid; }
    }

    private static int waiting(Data d) {
        int n = d.requests.size();
        for (Pal p : d.friends) n += (p.party() == With.ASKED ? 1 : 0) + (p.invited() ? 1 : 0) + (LobbyTogether.asks(p.uuid(), p.mutual()) ? 1 : 0);
        return n;
    }

    private static List<Ask> asks(Data d, Act act) {
        List<Ask> l = new ArrayList<>();
        for (Pal p : d.friends) if (p.party() == With.ASKED)
            l.add(new Ask(Kind.PARTY, p.uuid(), p.skin(), p.name(), LobbyNotes.PARTY_LINE, List.of(), () -> act.acceptParty(p.uuid()), () -> act.declineParty(p.uuid()), null));
        for (Pal p : d.friends) if (p.invited())
            l.add(new Ask(Kind.SERVER, p.uuid(), p.skin(), p.name(), FriendWorld.isKey(p.join()) ? LobbyNotes.WORLD_LINE : LobbyNotes.serverLine(StreamerMode.address(p.join())), List.of(), () -> act.join(p.join(), p.name(), true), null, null));
        for (Pal p : d.friends) if (LobbyTogether.asks(p.uuid(), p.mutual()))
            l.add(new Ask(Kind.LOBBY, p.uuid(), p.skin(), p.name(), LobbyTogether.INVITED, List.of(), () -> LobbyTogether.run(() -> LobbyTogether.visit(p.uuid(), p.name())), null, null));
        for (Asker a : d.requests)
            l.add(new Ask(Kind.REQUEST, a.uuid(), a.skin(), a.name(), LobbyNotes.requestLine(a.offlineAccount()), a.messages(),
                    () -> { act.add(a.uuid()); toast("Accepted " + a.name(), a.skin(), a.name()); }, () -> { act.ignore(a.uuid()); toast("Request hidden. " + a.name() + " is not told.", a.skin(), a.name()); },
                    () -> LobbySocial.askBlock(a.name(), a.skin(), () -> act.block(a.uuid(), a.name()))));
        return l;
    }

    /** Folding away one row would only put a line in its place: so it starts at two. */
    private static int shown(int n) { return all || n <= FEW + 1 ? n : FEW; }

    /** Draws them from {@code y} down (inside the drawer's scrolling list); returns where the next thing starts. */
    static float draw(Data d, Act act, float x, float y, float w) {
        int n = waiting(d);
        if (n == 0) return y;
        if (n <= FEW + 1) all = false;
        List<Ask> asks = asks(d, act);
        int show = shown(n);
        float h = n > FEW + 1 ? MORE : 0;
        for (int i = 0; i < show; i++) h += ROW + wordsH(asks.get(i).words, w - 62 - 14);
        card(x, y, w, h, 16, 0, false);
        float ry = y;
        for (int i = 0; i < show; i++) {
            Ask a = asks.get(i);
            boolean request = a.kind == Kind.REQUEST;
            if (i > 0) divider(x + 62, ry, w - 62 - 14);
            row(a.id(), a.kind, a.skin, a.name, a.line, x, ry, w, 14, request ? "Accept" : a.kind == Kind.LOBBY ? "Visit" : "Join", a.yes, a.no == null ? null : I_CLOSE, request ? "Ignore" : "No, thanks", a.no, a.block);
            ry += ROW + words(a.id(), a.words, x + 62, ry + ROW, w - 62 - 14);
        }
        if (n > FEW + 1) {
            String id = "so:wmore", s = all ? "Show less" : "Show " + (n - show) + " more";
            float hv = hover(id), cy = ry + MORE / 2, tw = DeckType.width(Style.L_SUB_B, s), sx = x + (w - tw - 20) / 2;
            divider(x + 14, ry, w - 28);
            int ink = DeckTheme.lerp(TEXT_2, WHITE, hv);
            DeckType.draw(Style.L_SUB_B, s, sx, cy, ink);
            DeckGfx.icon(all ? I_UP : I_DOWN, sx + tw + 8, cy - 6, 12, 2.2f, ink);
            DeckHits.add(id, x, ry, w, MORE, Cursor.HAND, () -> all = !all);
        }
        return y + h + BELOW;
    }

    private static final String I_UP = "M5 15l7-7 7 7";

    /**
     * One thing that waits: face with a small sign of what it is, name, line, and on the right the answer: {@code yes} as a button,
     * before it {@code no} as a bare icon ({@code noIcon} null = there is none) and Block ({@code onBlock} null = not here). {@code pad} = room inside both ends.
     */
    static void row(String id, Kind kind, SkinTextures skin, String name, String line, float x, float y, float w, float pad, String yes, Runnable onYes, String noIcon, String noTip, Runnable onNo, Runnable onBlock) {
        float cy = y + ROW / 2, right = x + w - pad;
        face(kind, skin, name, x + pad + 18, cy);
        float bw = 78;                                             // the same for every word, so the answers stand in columns
        right -= bw;
        button(id + "y", yes, null, right, cy - 15, bw, 30, Look.PRIMARY, onYes);
        if (noIcon != null) {
            icon(id + "n", noIcon, right - 8 - 15, cy, 30, noTip, false, 0, onNo);
            right -= 38;
        }
        if (onBlock != null) {
            icon(id + "b", I_BLOCK, right - (noIcon == null ? 8 : 0) - 15, cy, 30, "Block", false, 0, onBlock);
            right -= 32;
        }
        float tx = x + pad + 48, room = right - 10 - tx;
        text(Style.L_ROW, name, tx, cy - 9, room, WHITE);
        text(Style.L_SUB, line, tx, cy + 10, room, TEXT_2);
    }

    // ------------------------------------------------------------------ what they wrote

    private static final float LINE = 17, GAP = 5;
    /** Longer messages show this many lines until they are clicked. */
    private static final int LINES = 3;
    private static final Set<Long> OPEN = new HashSet<>();
    private static final Map<String, List<String>> WRAPPED = new HashMap<>();

    /** The lines of one message as they are shown now; wrapped only once. */
    private static List<String> lines(Message m, float w) {
        if (WRAPPED.size() > 60) WRAPPED.clear();
        List<String> l = WRAPPED.computeIfAbsent(w + "|" + m.text(), k -> LobbyChat.wrap(Style.L_SUB, m.text(), w));
        if (l.size() <= LINES || OPEN.contains(m.id())) return l;
        List<String> few = new ArrayList<>(l.subList(0, LINES - 1));
        few.add(fit(Style.L_SUB, l.get(LINES - 1) + " " + l.get(LINES), w));
        return few;
    }

    /** How high {@link #words} will be. */
    static float wordsH(List<Message> words, float w) {
        float h = 0;
        for (Message m : words) h += lines(m, w - 22).size() * LINE + 12 + GAP;
        return h == 0 ? 0 : h + 6;
    }

    /** The messages somebody sent with a request, as bubbles under their row; a click shows all of a long one. Returns how high they are. */
    static float words(String id, List<Message> words, float x, float y, float w) {
        float by = y;
        for (Message m : words) {
            List<String> l = lines(m, w - 22);
            float bw = 0, bh = l.size() * LINE + 12;
            for (String s : l) bw = Math.max(bw, DeckType.width(Style.L_SUB, s));
            boolean more = l.size() == LINES && WRAPPED.get(w - 22 + "|" + m.text()).size() > LINES;
            String hit = id + "m" + m.id();
            float hv = more ? hover(hit) : 0;
            DeckGfx.box(x, by, bw + 22, bh, 12, DeckControls.solid(white(.08 + .05 * hv)), white(.06), 0);
            for (int i = 0; i < l.size(); i++) DeckType.draw(Style.L_SUB, l.get(i), x + 11, by + 6 + LINE * (i + .5f), WHITE);
            if (more) DeckHits.add(hit, x, by, bw + 22, bh, Cursor.HAND, () -> OPEN.add(m.id()));
            by += bh + GAP;
        }
        return wordsH(words, w);
    }

    /** A round face; in its corner a small accent sign: a crown (party), a globe (server), a house (Lobby), a person (request). */
    static void face(Kind kind, SkinTextures skin, String name, float cx, float cy) {
        roundFace(skin, name, cx, cy, 36, 0, 0);
        if (kind == Kind.CHAT) return;
        float bx = cx + 13, by = cy + 12;
        DeckGfx.box(bx - 10, by - 10, 20, 20, 10, DeckControls.solid(0xFF10131F), 0, 0);
        DeckGfx.box(bx - 8, by - 8, 16, 16, 8, DeckControls.solid(accent()), 0, 0);
        DeckGfx.icon(kind == Kind.PARTY ? I_CROWN : kind == Kind.SERVER ? I_GLOBE : kind == Kind.LOBBY ? LobbyTogether.I_HOME : I_PERSON, bx - 5, by - 5, 10, 2.6f, DeckPauseKit.onAccent());
    }
}
