package com.krovex.client.gui.deck;

import com.krovex.client.features.FriendChat;
import com.krovex.client.features.Party;
import com.krovex.client.features.Privacy;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.gui.deck.LobbyKit.Frame;
import com.krovex.client.gui.deck.LobbyKit.Look;
import com.krovex.client.gui.deck.LobbyNotes.Kind;
import com.krovex.client.gui.deck.LobbyNotes.Note;
import java.util.List;
import java.util.UUID;

/** The panel under the bell: friend requests, invites and unread messages, each with its answer right there. */
final class LobbyBell {
    private static final float W = 420, HEAD = 50, FOOT = 50, NOTHING = 176;

    /** The screen around the panel. */
    interface Host {
        void close();
        /** Opens Social; with a player, their conversation. */
        void social(UUID chat);
    }

    private final Host host;
    private final LobbyKit.Scroll scroll = new LobbyKit.Scroll();

    LobbyBell(Host host) { this.host = host; }

    boolean wheel(float mx, float my, float amount) { return scroll.wheel(mx, my, amount); }

    /** {@code right, top} = the panel's upper right corner. */
    void draw(Frame f, List<Note> notes, boolean friendsOn, float right, float top) {
        float content = 0;
        for (Note n : notes) content += height(n);
        float list = notes.isEmpty() ? NOTHING : Math.min(content, f.b() - 24 - top - HEAD - FOOT), h = HEAD + list + FOOT;
        float x = Math.max(f.l() + 8, right - W), y = top;
        LobbyKit.sheet(x, y, W, h, 18);
        DeckHits.add("lb:bell:bg", x, y, W, h, Cursor.ARROW, null);
        DeckType.draw(Style.L_HEAD, notes.isEmpty() ? "Requests and messages" : "Waiting for you", x + 18, y + 25, LobbyKit.WHITE);
        if (!notes.isEmpty()) {
            LobbyKit.divider(x + 1, y + HEAD - 1, W - 2);
            float ry = scroll.begin(x, y + HEAD, W, list);
            for (int i = 0; i < notes.size(); i++) {
                Note n = notes.get(i);
                float h1 = height(n);
                if (scroll.sees(ry, h1)) {
                    if (i > 0) LobbyKit.divider(x + 64, ry, W - 64 - 16);
                    row(n, x, ry);
                }
                ry += h1;
            }
            scroll.end(content);
        } else {
            LobbyKit.empty(LobbyKit.I_BELL, friendsOn ? "Nothing waiting" : "Friends is off", friendsOn ? "Friend requests, invites and messages show up here." : "Turn it on in Social to get requests, invites and messages.", x + W / 2, y + HEAD + 78, W - 80);
        }
        LobbyKit.divider(x + 1, y + h - FOOT, W - 2);
        LobbyKit.button("lb:bell:all", "Open Social", null, x + 8, y + h - FOOT + 8, W - 16, 34, Look.GHOST, () -> host.social(null));
    }

    private static float height(Note n) { return LobbyAsks.ROW + LobbyAsks.wordsH(n.words(), W - 64 - 16); }

    private void row(Note n, float x, float y) {
        String id = "lb:n:" + n.kind() + n.uuid();
        switch (n.kind()) {
            case CHAT -> chat(id, n, x, y);
            case REQUEST -> LobbyAsks.row(id, n.kind(), n.skin(), n.name(), n.line(), x, y, W, 16, "Accept", () -> {
                LobbyNotes.accept(n.uuid(), n.name());
                LobbyKit.toast("Accepted " + n.name(), n.skin(), n.name());
            }, LobbyKit.I_CLOSE, "Ignore", () -> {
                LobbyNotes.ignore(n.uuid());
                LobbyKit.toast("Request hidden. " + n.name() + " is not told.", n.skin(), n.name());
            }, () -> LobbySocial.askBlock(n.name(), n.skin(), () -> {
                Privacy.block(n.uuid(), n.name());
                LobbyNotes.changed();
            }));
            case PARTY -> LobbyAsks.row(id, n.kind(), n.skin(), n.name(), n.line(), x, y, W, 16, "Join", () -> {
                Party.accept(n.uuid());
                LobbyNotes.changed();
            }, LobbyKit.I_CLOSE, "No, thanks", () -> {
                Party.decline(n.uuid());
                LobbyNotes.changed();
            }, null);
            case SERVER -> LobbyAsks.row(id, n.kind(), n.skin(), n.name(), n.line(), x, y, W, 16, "Join", () -> {
                host.close();
                FriendChat.askJoin(n.address(), n.name(), true);
            }, LobbyKit.I_CHAT, "Open chat", () -> open(n), null);
            case LOBBY -> LobbyAsks.row(id, n.kind(), n.skin(), n.name(), n.line(), x, y, W, 16, "Visit", () -> {
                host.close();
                LobbyTogether.run(() -> LobbyTogether.visit(n.uuid(), n.name()));
            }, LobbyKit.I_CHAT, "Open chat", () -> open(n), null);
        }
        LobbyAsks.words(id, n.words(), x + 64, y + LobbyAsks.ROW, W - 64 - 16);
    }

    /** Unread messages: the newest one, how old it is and how many there are; a click opens the conversation. */
    private void chat(String id, Note n, float x, float y) {
        float hv = LobbyKit.hover(id), cy = y + LobbyAsks.ROW / 2, right = x + W - 16;
        if (hv > 0) DeckGfx.box(x + 8, y + 4, W - 16, LobbyAsks.ROW - 8, 12, DeckControls.solid(LobbyKit.white(.07 * hv)), 0, 0);
        DeckHits.add(id, x, y, W, LobbyAsks.ROW, Cursor.HAND, () -> open(n));
        LobbyAsks.face(Kind.CHAT, n.skin(), n.name(), x + 34, cy);
        String age = LobbyNotes.age(n.at());
        float aw = DeckType.width(Style.L_SMALL, age), tx = x + 64;
        DeckType.drawRight(Style.L_SMALL, age, right, cy - 9, LobbyKit.TEXT_2);
        LobbyKit.text(Style.L_ROW, n.name(), tx, cy - 9, right - aw - 10 - tx, LobbyKit.WHITE);
        if (n.count() > 0) LobbyKit.badge(n.count(), right - 8, cy + 10);
        LobbyKit.text(Style.L_SUB, n.line(), tx, cy + 10, right - 32 - tx, LobbyKit.TEXT_2);
    }

    private void open(Note n) {
        UUID id = LobbyNotes.uuid(n.uuid());
        if (id != null) host.social(id);
    }
}
