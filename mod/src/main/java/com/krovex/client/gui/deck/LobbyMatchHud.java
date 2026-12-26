package com.krovex.client.gui.deck;

import static com.krovex.client.gui.deck.LobbyKit.*;

import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.lobby.LobbyStage;
import com.krovex.client.lobby.games.LobbyMatch;
import com.krovex.client.lobby.games.LobbyMatch.Row;
import com.krovex.client.lobby.games.Match;
import com.krovex.client.lobby.games.Match.Kind;
import com.krovex.client.lobby.games.Match.Phase;
import com.krovex.client.lobby.live.LobbyLive;
import java.util.List;
import java.util.Locale;
import net.minecraft.entity.player.SkinTextures;

/**
 * The games of the shared Lobby on the screen: the list to pick one from, the countdown, the score on the right, "You are it!"
 * and the card with the winner. {@link LobbyMatch} does the work; nothing here decides anything. Render thread.
 */
final class LobbyMatchHud {
    private LobbyMatchHud() {}

    static final String I_GAMES = "M7.500 7h9a4.500 4.500 0 0 1 4.400 5.400l-.9 4.300a2.300 2.300 0 0 1-4 1l-1.800-2.200H9.800L8 17.700a2.300 2.300 0 0 1-4-1l-.9-4.300A4.500 4.500 0 0 1 7.500 7zM8 10v3M6.500 11.500h3M15.500 10.500h.01M17.500 12.500h.01";
    private static final String I_SNOW = "M12 3v18M4.200 7.500l15.600 9M19.800 7.500l-15.600 9M9.500 4.500L12 7l2.500-2.500M9.500 19.500L12 17l2.500 2.500", I_FLAG = "M6 21V4h12l-3 4 3 4H6", I_STOP = "M7 7h10v10H7z";
    private static final String[] DIGIT = {"M9 6.500L12.500 4v16", "M7.500 8a4.500 4.500 0 0 1 9-.3c0 4.300-9 7.800-9 12.300h9.200", "M7.500 6.200C8.500 4.800 10 4 12 4c2.600 0 4.500 1.500 4.500 3.800S14.600 11.500 11.500 11.500c3.300 0 5.500 1.600 5.500 4.200S14.800 20 12 20c-2.300 0-4-.8-5-2.400"};
    /** Dark writing on amber. */
    private static final int INK = 0xFF1C1404;
    private static final float ROW = 32, W = 236;

    static String name(Kind k) { return switch (k) { case SNOW -> "Snowball fight"; case TAG -> "Tag"; case RACE -> "Race"; }; }
    private static String icon(Kind k) { return switch (k) { case SNOW -> I_SNOW; case TAG -> I_WAVE; case RACE -> I_FLAG; }; }
    private static String rule(Kind k) {
        return switch (k) {
            case SNOW -> "Hit the others with snowballs. Most hits wins.";
            case TAG -> "One player is it. Touch someone to pass it on.";
            case RACE -> "Run through every ring in order. First to finish wins.";
        };
    }

    private static LobbyMatch match() { return LobbyMatch.get(); }

    /** A game counts down or runs. */
    static boolean running() { Phase p = match().phase(); return p == Phase.READY || p == Phase.RUN; }

    /** What runs, for the bar; else "". */
    static String line() { return !running() ? "" : switch (match().kind()) { case SNOW -> "In a snowball fight"; case TAG -> "Playing tag"; case RACE -> "Running a race"; }; }

    // ------------------------------------------------------------------ picking one (host)

    static float pickH() { return 54 + 3 * 62 + 6 + (running() || !match().whyNot().isEmpty() ? 48 : 0); }

    /** The three games on a sheet; {@code bottom} = the top of the bar it belongs to. */
    static void pick(LobbyShell shell, Frame f, float x, float bottom) {
        LobbyMatch m = match();
        boolean run = running();
        String no = run ? "" : m.whyNot();
        float w = 420, h = pickH(), y = Math.max(f.t() + TOP, bottom - 8 - h);
        x = Math.max(f.l() + 8, Math.min(x, f.r() - 8 - w));
        sheet(x, y, w, h, 16);
        DeckHits.add("lb:gmbg", x, y, w, h, Cursor.ARROW, null);
        text(Style.L_HEAD, "Play a game", x + 18, y + 27, WHITE);
        DeckType.drawRight(Style.L_SUB, "Everybody here joins in", x + w - 20, y + 27, MUTED);
        float ry = y + 50;
        for (Kind k : Kind.values()) {
            String id = "lb:gm" + k.word();
            boolean can = !run && no.isEmpty(), on = run && m.kind() == k;
            if (!can && !on) DeckGfx.pushAlpha(.5f);
            card(x + 10, ry, w - 20, 56, 13, can ? hover(id) : 0, on);
            tile(x + 19, ry + 9, 38, 11);
            DeckGfx.icon(icon(k), x + 28, ry + 18, 20, 1.9f, WHITE);
            text(Style.L_ROW, name(k), x + 69, ry + 19, w - 100, WHITE);
            text(Style.L_SUB, rule(k), x + 69, ry + 38, w - 96, TEXT_2);
            if (!can && !on) DeckGfx.popAlpha();
            DeckHits.add(id, x + 10, ry, w - 20, 56, can ? Cursor.HAND : Cursor.ARROW, can ? () -> { shell.close(); start(k); } : null);
            ry += 62;
        }
        if (run) {
            text(Style.L_SUB, name(m.kind()) + " is running", x + 20, ry + 20, w - 150, TEXT_2);
            float bw = buttonW("Stop the game", null);
            button("lb:gmstop", "Stop the game", null, x + w - 12 - bw, ry + 3, bw, 34, Look.GLASS, () -> { shell.close(); m.stop(); });
        } else if (!no.isEmpty()) {
            DeckGfx.icon(KrovexToast.I_WARN, x + 19, ry + 12, 16, 2, AMBER);
            text(Style.L_SUB, no, x + 44, ry + 20, w - 62, WHITE);
        }
    }

    private static void start(Kind k) {
        String no = match().whyNot();                              // somebody may have left since the list was drawn
        if (no.isEmpty()) {
            match().start(k);
            if (!running()) no = k == Kind.RACE ? "There is no room for a race here." : "That did not work. Try again in a moment.";
        }
        if (!no.isEmpty()) toastFailed(no);
    }

    // ------------------------------------------------------------------ over the Lobby

    private static Phase was = Phase.NONE;
    /** When this was drawn last, when the word Go came, when the result came. */
    private static long seenAt, goAt, overAt;
    private static boolean closed;

    private static Phase told = Phase.NONE;

    /** Every frame on every page: a guest who looks at something else hears that a game starts. */
    static void news(boolean away) {
        LobbyMatch m = match();
        Phase p = m.phase();
        if (p == told) return;
        told = p;
        if (p == Phase.READY && away && !m.host()) toast((LobbyLive.hostName().isEmpty() ? "The host" : LobbyLive.hostName()) + " starts a game: " + name(m.kind()));
    }

    /** Every frame while the Lobby itself is on screen. */
    static void draw(LobbyShell shell, Frame f) {
        LobbyMatch m = match();
        Phase p = m.phase();
        long now = System.nanoTime();
        if (p != was) {
            boolean here = now - seenAt < 500_000_000L;            // not when one comes back from another page in the middle of it
            goAt = p == Phase.RUN && was == Phase.READY && here ? now : 0;
            if (p == Phase.OVER) { overAt = now; closed = false; }
            was = p;
        }
        seenAt = now;
        if (p == Phase.NONE) return;
        float cx = (shell.left() + shell.right()) / 2, go = goAt == 0 ? 99 : (now - goAt) / 1e9f;
        if (p == Phase.OVER) {
            float age = (now - overAt) / 1e9f;
            if (!closed && age < 6 && !m.rows().isEmpty()) result(m, f, cx, age);
            return;
        }
        float px = score(m, f, shell.right(), p);
        if (p == Phase.READY) ready(m, f, cx);
        else {
            if (go < 1) {
                DeckGfx.pushAlpha(DeckAnim.reduced() ? 1 : 1 - DeckAnim.out(Math.clamp((go - .6f) / .4f, 0, 1)));
                disc(cx, middle(f), 1);
                DeckType.drawCentre(Style.L_HUGE, "Go!", cx, middle(f), WHITE);
                DeckGfx.popAlpha();
            }
            hint(m, f, shell.left(), px, go);
            float[] ring = m.kind() == Kind.RACE ? LobbyStage.get().nextRing() : null;
            if (ring != null) ring(f, shell.left(), px, shell.right(), ring);
        }
    }

    private static float middle(Frame f) { return f.t() + f.h() * .29f; }

    /** The round glass behind the number; {@code beat} 0..1 = how strongly it shines now. */
    private static void disc(float cx, float cy, float beat) {
        DeckGfx.glow(cx, cy, 300, accent(.20 + .30 * beat));
        sheet(cx - 74, cy - 74, 148, 148, 74);
        DeckGfx.ring(cx - 68, cy - 68, 136, 136, 68, accent(.35 + .6 * beat));
    }

    private static void ready(LobbyMatch m, Frame f, float cx) {
        double left = Math.max(0, m.left());
        float cy = middle(f), beat = DeckAnim.reduced() ? .5f : (float) (left - Math.floor(left));
        int n = Math.max(1, (int) Math.ceil(left));
        disc(cx, cy, beat);
        if (n <= 3) DeckGfx.icon(DIGIT[n - 1], cx - 48, cy - 48, 96, 2.7f, WHITE);
        else {
            DeckGfx.icon(icon(m.kind()), cx - 22, cy - 36, 44, 1.8f, WHITE);
            DeckType.drawCentre(Style.L_HEAD, "Get ready", cx, cy + 32, WHITE);
        }
        String t = name(m.kind()), r = rule(m.kind());
        float w = Math.max(DeckType.width(Style.L_HEAD, t), DeckType.width(Style.L_SUB, r)) + 44, y = cy + 90;
        sheet(cx - w / 2, y, w, 60, 18);                           // names of people may stand behind it
        DeckType.drawCentre(Style.L_HEAD, t, cx, y + 21, WHITE);
        DeckType.drawCentre(Style.L_SUB, r, cx, y + 42, TEXT_2);
    }

    /** Where the next ring is: a small mark over it, also when a house hides it; outside the picture a sign at the edge where one has to look. */
    private static void ring(Frame f, float l, float r, float edge, float[] at) {
        int side = Math.round(at[0]);
        if (side == 0) {
            if (at[3] < 3.5f) return;                              // right in front of you
            String t = Math.round(at[3]) + " m";
            float s = DeckGfx.s(), w = DeckType.width(Style.L_SUB_B, t) + 34, x = Math.clamp((at[1] - DeckGfx.physX(0)) / s, l + w / 2, Math.max(l + w / 2, r - 12 - w / 2)), y = Math.clamp((at[2] - DeckGfx.physY(0)) / s - 16, f.t() + TOP + 110, f.bar().y() - 90);
            DeckGfx.box(x - w / 2, y - 12, w, 24, 12, DeckControls.solid(0xB805060C), DeckTheme.a(AMBER, .7), 0);
            DeckGfx.icon(I_DOWN, x - w / 2 + 8, y - 6, 13, 2.8f, AMBER);
            DeckType.draw(Style.L_SUB_B, t, x - w / 2 + 25, y, WHITE);
            return;
        }
        float w = 46 + DeckType.width(Style.L_ROW, "Next ring") + 18, h = 40, x = side < 0 ? l + 6 : edge - 6 - w, cy = f.t() + f.h() * .62f;   // below the longest score list
        panel(x, cy - h / 2, w, h, h / 2);
        DeckGfx.icon(side < 0 ? I_BACK : I_NEXT, side < 0 ? x + 16 : x + w - 36, cy - 10, 20, 2.6f, AMBER);
        DeckType.draw(Style.L_ROW, "Next ring", side < 0 ? x + 44 : x + 20, cy, WHITE);
    }

    /** The line at the top: you are it, or what to do in the first seconds. Lies between {@code l} and {@code r}. */
    private static void hint(LobbyMatch m, Frame f, float l, float r, float go) {
        boolean it = m.kind() == Kind.TAG && m.youAreIt();
        String t = "";
        if (go < 1) t = "";                                        // the word Go stands there
        else if (it) t = "You are it! Touch someone to pass it on";
        else if (m.kind() == Kind.RACE && done(m)) t = "You made it! Wait for the others";
        else if (go < 7) t = switch (m.kind()) {
            case SNOW -> "Click a player to throw a snowball";
            case TAG -> itName(m).isEmpty() ? "Run away! Shift makes you faster" : itName(m) + " is it. Hold Shift to run";
            case RACE -> "To the bright ring! Hold Shift to run";
        };
        float a = ease("lb:gmhint", !t.isEmpty(), 180);
        if (t.isEmpty()) return;
        Style st = it ? Style.L_HEAD : Style.L_ROW;
        t = fit(st, t, Math.max(60, r - l - 80));
        float w = 52 + DeckType.width(st, t) + 20, h = it ? 44 : 38, x = Math.clamp((l + r) / 2 - w / 2, l, Math.max(l, r - 12 - w)), y = f.t() + TOP + 52, cy = y + h / 2;     // the short notes come above it
        DeckGfx.pushAlpha(a);
        if (it) {
            DeckGfx.shadow(x, y, w, h, h / 2, 0, 6, 26, DeckTheme.a(AMBER, .55));
            DeckGfx.box(x, y, w, h, h / 2, DeckControls.solid(AMBER), 0x55FFFFFF, 0x55FFFFFF);
        } else panel(x, y, w, h, h / 2);
        DeckGfx.icon(icon(m.kind()), x + 18, cy - 10, 20, 2, it ? INK : WHITE);
        DeckType.draw(st, t, x + 47, cy, it ? INK : WHITE);
        DeckGfx.popAlpha();
    }

    private static boolean done(LobbyMatch m) { for (Row r : m.rows()) if (r.you()) return r.done(); return false; }
    private static String itName(LobbyMatch m) { for (Row r : m.rows()) if (r.it() && !r.you()) return r.name(); return ""; }

    // ------------------------------------------------------------------ the score

    /** The list at the right edge; returns its left edge. */
    private static float score(LobbyMatch m, Frame f, float right, Phase p) {
        List<Row> rows = m.rows();
        boolean host = m.host(), race = m.kind() == Kind.RACE;
        float x = right - W - 6, y = f.t() + TOP + 10, foot = host ? 46 : 8, head = race && m.gates() > 0 ? 76 : 60;
        int room = Math.max(1, (int) ((f.bar().y() - 78 - y - head - foot) / ROW)), n = Math.min(Math.min(8, room), rows.size());
        float h = head + n * ROW + foot;
        panel(x, y, W, h, 18);
        DeckHits.add("lb:gs", x, y, W, h, Cursor.ARROW, null);
        tile(x + 12, y + 12, 34, 10);
        DeckGfx.icon(icon(m.kind()), x + 20, y + 20, 18, 1.9f, WHITE);
        boolean soon = p == Phase.RUN && m.left() <= 10;
        String time = p == Phase.READY ? "" : clock(m.left());
        float tw = time.isEmpty() ? 0 : DeckType.width(Style.L_HEAD, "0:00") + 6;
        text(Style.L_ROW, name(m.kind()), x + 55, y + 21, W - 55 - 16 - tw, WHITE);
        text(Style.L_SMALL, p == Phase.READY ? "Starts in a moment" : rows.size() + (rows.size() == 1 ? " player" : " players"), x + 55, y + 38, W - 55 - 16 - tw, MUTED);
        if (!time.isEmpty()) DeckType.drawRight(Style.L_HEAD, time, x + W - 16, y + 29, soon ? RED : WHITE);
        if (head > 60) {                                           // how far you are in the race
            float bw = W - 28, k = Math.clamp(m.gate() / (float) m.gates(), 0, 1);
            text(Style.L_SMALL, done(m) ? "All " + m.gates() + " rings done" : "Next ring: " + Math.min(m.gate() + 1, m.gates()) + " of " + m.gates(), x + 14, y + 57, TEXT_2);
            DeckGfx.box(x + 14, y + 67, bw, 4, 2, DeckControls.solid(white(.12)), 0, 0);
            if (k > 0) DeckGfx.box(x + 14, y + 67, Math.max(4, bw * k), 4, 2, DeckControls.solid(accent()), 0, 0);
        }
        float ry = y + head;
        for (int i = 0; i < n; i++, ry += ROW) line(m, shown(rows, i, n), x + 6, ry, W - 12, true);
        if (host) button("lb:gsstop", "Stop the game", I_STOP, x + 10, ry + 6, W - 20, 32, Look.GLASS, m::stop);
        return x;
    }

    /** The {@code i}-th line of {@code n}: when not all fit, the last one is always you. */
    private static Row shown(List<Row> rows, int i, int n) {
        if (i == n - 1 && n < rows.size()) for (int k = n; k < rows.size(); k++) if (rows.get(k).you()) return rows.get(k);
        return rows.get(i);
    }

    private static void line(LobbyMatch m, Row r, float x, float y, float w, boolean live) {
        float cy = y + ROW / 2;
        boolean it = live && r.it() && m.kind() == Kind.TAG;
        if (it) DeckGfx.box(x, y + 1, w, ROW - 2, 10, DeckControls.solid(DeckTheme.a(AMBER, .20)), DeckTheme.a(AMBER, .55), 0);
        else if (r.you()) DeckGfx.box(x, y + 1, w, ROW - 2, 10, DeckControls.solid(accent(.20)), 0, 0);
        roundFace(skin(r), r.name(), x + 19, cy, 22, 0, 0);
        String v = value(m, r);
        float right = x + w - 11, vw = DeckType.width(Style.L_ROW, v);
        DeckType.drawRight(Style.L_ROW, v, right, cy, r.done() ? GREEN : WHITE);
        right -= vw + 8;
        if (it) {
            float bw = DeckType.width(Style.L_TINY, "IT") + 12;
            DeckGfx.box(right - bw, cy - 8, bw, 16, 8, DeckControls.solid(AMBER), 0, 0);
            DeckType.drawCentre(Style.L_TINY, "IT", right - bw / 2, cy, INK);
            right -= bw + 6;
        }
        text(Style.L_ROW, r.you() ? "You" : r.name(), x + 37, cy, right - x - 37, r.you() || it ? WHITE : TEXT_2);
    }

    /** What stands behind a name. */
    private static String value(LobbyMatch m, Row r) {
        return switch (m.kind()) {
            case SNOW -> Integer.toString(r.points());
            case TAG -> r.points() + " s";
            case RACE -> r.done() ? time(r.time()) : m.gates() > 0 ? r.points() + "/" + m.gates() : Integer.toString(r.points());
        };
    }

    private static String clock(double s) { int t = (int) Math.ceil(Math.max(0, s)); return t / 60 + (t % 60 < 10 ? ":0" : ":") + t % 60; }
    private static String time(float s) { int t = Math.max(0, Math.round(s * 10)); return String.format(Locale.ROOT, "%d:%02d.%d", t / 600, t / 10 % 60, t % 10); }

    private static SkinTextures skin(Row r) { return r.you() ? LobbySocial.me.get().skin() : LobbyNotes.skin(r.who().toString()); }

    // ------------------------------------------------------------------ the result

    private static void result(LobbyMatch m, Frame f, float cx, float age) {
        List<Row> rows = m.rows();
        if (rows.isEmpty()) return;
        Row win = m.winner();
        boolean again = m.host() && m.whyNot().isEmpty();
        float w = 360, head = win == null ? 80 : 158, foot = again ? 58 : 14;
        int room = Math.max(1, (int) ((f.bar().y() - 78 - f.t() - TOP - head - foot) / ROW)), n = Math.min(Math.min(5, room), rows.size());
        float h = head + n * ROW + foot, x = cx - w / 2, y = Math.max(f.t() + TOP, f.t() + f.h() * .40f - h / 2), in = DeckAnim.reduced() ? 1 : DeckAnim.out(Math.clamp(age / .3f, 0, 1));
        DeckGfx.pushAlpha(DeckAnim.reduced() ? 1 : in * Math.clamp((6 - age) / .35f, 0, 1));
        DeckGfx.pushOffset(0, 14 * (1 - in));
        sheet(x, y, w, h, 20);
        DeckHits.add("lb:gr", x, y, w, h, Cursor.ARROW, null);
        LobbyKit.icon("lb:grx", I_CLOSE, x + w - 24, y + 24, 30, null, false, 0, () -> closed = true);
        float ty = y + 32;
        if (win != null) {
            DeckGfx.glow(cx, y + 58, 170, DeckTheme.a(AMBER, .38));
            DeckGfx.box(cx - 33, y + 25, 66, 66, 33, DeckControls.solid(AMBER), 0, 0);
            roundFace(skin(win), win.name(), cx, y + 58, 60, 0, 0);
            DeckGfx.icon(I_CROWN, cx - 13, y + 5, 26, 2.2f, AMBER);
            ty = y + 111;
        }
        DeckType.drawCentre(Style.L_TITLE, fit(Style.L_TITLE, win == null ? nobody(m, rows, w - 40) : win.you() ? "You win!" : win.name() + " wins!", w - 40), cx, ty, WHITE);
        DeckType.drawCentre(Style.L_SUB, name(m.kind()) + (win == null ? "" : " \u00b7 " + words(m.kind(), win)), cx, ty + 24, TEXT_2);
        float ry = y + head;
        for (int i = 0; i < n; i++, ry += ROW) line(m, shown(rows, i, n), x + 14, ry, w - 28, false);
        if (again) button("lb:gragain", "Play again", I_REFRESH, x + 14, ry + 10, w - 28, 36, Look.PRIMARY, () -> { Kind k = m.kind(); closed = true; start(k); });
        DeckGfx.popOffset();
        DeckGfx.popAlpha();
    }

    /** Why there is no single winner. */
    private static String nobody(LobbyMatch m, List<Row> rows, float room) {
        if (m.reason() == Match.STOPPED) return "The game was stopped";
        if (m.reason() == Match.TOO_FEW) return "Not enough players left";
        int top = rows.get(0).points(), n = 0;
        while (n < rows.size() && rows.get(n).points() == top) n++;
        if (top <= 0) return "Nobody won";
        if (n < 2 || n == rows.size()) return "It's a draw";
        if (n == 2) {
            Row a = rows.get(rows.get(1).you() ? 1 : 0), b = rows.get(rows.get(1).you() ? 0 : 1);
            String t = (a.you() ? "You" : a.name()) + " and " + b.name() + " win!";
            if (DeckType.width(Style.L_TITLE, t) <= room) return t;
        }
        return n + " players win!";
    }

    private static String words(Kind k, Row r) {
        return switch (k) {
            case SNOW -> r.points() == 1 ? "1 hit" : r.points() + " hits";
            case TAG -> r.points() == 1 ? "Safe for 1 second" : "Safe for " + r.points() + " seconds";
            case RACE -> r.done() ? time(r.time()) : r.points() == 1 ? "1 ring" : r.points() + " rings";
        };
    }
}
