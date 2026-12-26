package com.krovex.client.gui.deck;

import static com.krovex.client.gui.deck.LobbyKit.*;

import com.krovex.client.features.Friends.Message;
import com.krovex.client.features.StreamerMode;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.MinecraftClient;

/** The bubbles of one conversation: laid out when something changed, scrolled from the newest message up. */
final class LobbyChat {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT), DAY = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH);
    private static final float LINE = 18, PAD = 8, SIDE = 18, INVITE_W = 288, INVITE_H = 64;
    /** Messages closer together than this are one block with one time under it. */
    private static final long TOGETHER = 5 * 60_000L;

    /**
     * {@code line} = words between two hairlines (a new day, "New") and nothing else. {@code time} = when it was sent, {@code last} = the end of
     * its block, where the time is written. {@code y} = distance from the top of the conversation.
     */
    private record Row(String line, boolean mine, List<String> lines, String text, float w, float h, String time, boolean last, boolean invite, long id, float y) {}

    interface Join { void press(String address); }

    private final List<Row> rows = new ArrayList<>();
    private String of = "";
    private long drawn, lastId;
    private float width, total;
    /** The first message you had not read when the conversation opened (0 = none), and how many came while you read older ones. */
    private long firstNew;
    private int missed;
    /** How far the view is above the newest message. */
    private final DeckAnim.Smooth up = new DeckAnim.Smooth(0);
    private float x, y, w, h;

    private static String freshOf = "";
    private static int fresh;

    /** This conversation comes on screen now with so many unread messages: the "New" line goes above them. */
    static void opened(String uuid, int unread) { freshOf = uuid; fresh = unread; }

    void newest() { up.target = 0; }

    boolean wheel(float mx, float my, float amount) {
        if (mx < x || my < y || mx >= x + w || my >= y + h) return false;
        up.target = Math.clamp(up.target + amount * 56, 0, Math.max(0, total - h));
        return true;
    }

    /** {@code first} = what is written there before the first message. {@code live} = the invite (its address) that can still be joined, "" = none. */
    void draw(String uuid, String name, String first, List<Message> list, String live, float x, float y, float w, float h, Join join) {
        this.x = x; this.y = y; this.w = w; this.h = h;
        layout(uuid, list, Math.min(440, w * .68f));
        if (rows.isEmpty()) {
            empty(I_CHAT, "No messages yet", first, x + w / 2, y + h / 2, w - 80);
            return;
        }
        up.target = Math.clamp(up.target, 0, Math.max(0, total - h));
        if (up.target < 1) missed = 0;
        DeckGfx.clip(x, y, w, h);
        DeckHits.pushClip(x, y, w, h);
        float top = y + h - total + up.step(240);
        long joinable = 0;
        for (Row r : rows) if (r.invite && !r.mine && r.text.equals(live)) joinable = r.id;
        for (Row r : rows) {
            float ry = top + r.y;
            if (ry > y + h || ry + r.h + 24 < y) continue;
            if (r.line != null) line(r, ry);
            else if (r.invite) invite(r, ry, name, r.id == joinable, join);
            else bubble(r, ry);
        }
        DeckHits.popClip();
        DeckGfx.unclip();
        if (total <= h) return;
        float bar = Math.max(28, h * h / total);
        DeckGfx.box(x + w - 7, y + (h - bar) * (1 - Math.clamp(up.value / (total - h), 0, 1)), 4, bar, 2, DeckControls.solid(white(.24)), 0, 0);
        float down = ease("chat:down#on", up.target > 60, 180);
        if (down < .02f) return;
        DeckGfx.pushAlpha(down);
        float dx = x + w - SIDE - 17;                                                 // not over the Join button of an invite
        DeckGfx.box(dx - 17, y + h - 43, 34, 34, 17, DeckControls.solid(0xF2141722), 0, 0);        // messages pass under it
        roundButton("chat:down", I_DOWN, dx, y + h - 26, 34, null, false, up.target > 60 ? this::newest : null);
        if (missed > 0) badge(missed, dx + 13, y + h - 39);
        DeckGfx.popAlpha();
    }

    /** A new day, or where the unread messages begin. */
    private void line(Row r, float ry) {
        boolean unread = r.id > 0;
        float tw = DeckType.width(Style.L_SMALL, r.line), cy = ry + r.h / 2, cx = x + w / 2, half = tw / 2 + 12, from = x + SIDE, to = x + w - SIDE;
        int ink = unread ? accent(.55) : white(.09);
        DeckGfx.rect(from, cy, cx - half - from, 1, ink);
        DeckGfx.rect(cx + half, cy, to - cx - half, 1, ink);
        DeckType.drawCentre(Style.L_SMALL, r.line, cx, cy, unread ? DeckTheme.lerp(accent(), WHITE, .45f) : MUTED);
    }

    private void bubble(Row r, float ry) {
        boolean waits = LobbyOutbox.waiting(r.id), failed = LobbyOutbox.failed(r.id);
        float bx = r.mine ? x + w - SIDE - r.w : x + SIDE, under = ry + r.h + 11;
        String id = "chat:m" + r.id, copy = id + "c";
        boolean over = DeckHits.isTop(id) || DeckHits.isTop(copy);
        float side = 74, sx = r.mine ? bx - side : bx + r.w;
        // the bubble and the room beside it, where the time and the copy button come up
        DeckHits.add(id, Math.min(bx, sx), ry, r.w + side, r.h, Cursor.ARROW, null);
        if (failed) DeckGfx.box(bx, ry, r.w, r.h, 14, DeckControls.solid(DeckTheme.a(RED, .12)), DeckTheme.a(RED, .55), 0);
        else {
            if (waits) DeckGfx.pushAlpha(.62f);
            DeckGfx.box(bx, ry, r.w, r.h, 14, r.mine ? primaryFill() : DeckControls.solid(white(.09)), r.mine ? 0 : white(.07), 0);
            if (r.mine) DeckGfx.box(bx, ry, r.w, r.h, 14, DeckControls.solid(0x38000000), 0, 0);     // the accent of a button is too light to read lines on
        }
        int ink = r.mine && !failed ? DeckPauseKit.onAccent() : WHITE;
        for (int i = 0; i < r.lines.size(); i++) DeckType.draw(Style.L_FIELD, r.lines.get(i), bx + 13, ry + PAD + LINE * (i + .5f), ink);
        if (waits && !failed) DeckGfx.popAlpha();

        float hv = ease(id + "#in", over, 130);
        if (hv > .02f) {
            float ic = r.mine ? bx - 20 : bx + r.w + 20, cy = ry + Math.min(r.h, 34) / 2;
            DeckGfx.pushAlpha(hv);
            icon(copy, I_COPY, ic, cy, 26, null, false, 0, () -> {
                MinecraftClient.getInstance().keyboard.setClipboard(r.text);
                toast("Copied");
            });
            if (!r.last && !waits) {
                if (r.mine) DeckType.drawRight(Style.L_SMALL, r.time, ic - 17, cy, MUTED);
                else DeckType.draw(Style.L_SMALL, r.time, ic + 17, cy, MUTED);
            }
            DeckGfx.popAlpha();
        }
        if (failed) {
            float right = link("chat:del" + r.id, "Delete", bx + r.w - 4, under, () -> LobbyOutbox.drop(r.id));
            right = link("chat:again" + r.id, "Try again", right - 12, under, () -> LobbyOutbox.again(r.id));
            DeckType.drawRight(Style.L_SMALL, "Not sent", right - 12, under, 0xFFFCA5A5);
            if (over && !LobbyOutbox.why(r.id).isEmpty()) tip(LobbyOutbox.why(r.id), bx + r.w / 2, ry - 36);
        } else if (waits) DeckType.drawRight(Style.L_SMALL, "Sending...", bx + r.w - 4, under, MUTED);
        else time(r, bx, under);
    }

    private static void time(Row r, float bx, float cy) {
        if (!r.last) return;
        if (r.mine) DeckType.drawRight(Style.L_SMALL, r.time, bx + r.w - 4, cy, MUTED);
        else DeckType.draw(Style.L_SMALL, r.time, bx + 4, cy, MUTED);
    }

    /** Small words one can click, ending at {@code right}; returns where they start. */
    private static float link(String id, String s, float right, float cy, Runnable press) {
        float tw = DeckType.width(Style.L_SMALL, s), hv = hover(id);
        DeckType.drawRight(Style.L_SMALL, s, right, cy, DeckTheme.lerp(TEXT_2, WHITE, hv));
        DeckGfx.rect(right - tw, cy + 6, tw, 1, white(.25 + .5 * hv));
        DeckHits.add(id, right - tw - 4, cy - 9, tw + 8, 18, Cursor.HAND, press);
        return right - tw;
    }

    private void invite(Row r, float ry, String name, boolean live, Join join) {
        float bx = r.mine ? x + w - SIDE - r.w : x + SIDE, cy = ry + r.h / 2, right = bx + r.w - 12;
        card(bx, ry, r.w, r.h, 14, 0, false);
        if (!live) DeckGfx.pushAlpha(.7f);
        tile(bx + 12, cy - 20, 40, 11);
        DeckGfx.icon(I_GLOBE, bx + 22, cy - 10, 20, 1.8f, WHITE);
        if (live) {
            float bw = buttonW("Join", null);
            right -= bw;
            button("chat:join" + r.id, "Join", null, right, cy - 15, bw, 30, Look.PRIMARY, () -> join.press(r.text));
            right -= 10;
        } else if (!r.mine) {
            DeckType.drawRight(Style.L_SUB, "Ended", right - 2, cy, MUTED);
            right -= DeckType.width(Style.L_SUB, "Ended") + 12;
        }
        text(Style.L_SUB, r.mine ? "You invited " + name : "Come and play on", bx + 62, cy - 10, right - bx - 62, TEXT_2);
        text(Style.L_ROW, StreamerMode.address(r.text), bx + 62, cy + 9, right - bx - 62, WHITE);
        if (!live) DeckGfx.popAlpha();
        time(r, bx, ry + r.h + 11);
    }

    // ------------------------------------------------------------------ layout

    private void layout(String uuid, List<Message> list, float maxW) {
        long now = 17;
        for (Message m : list) now = now * 31 + m.id();
        boolean same = uuid.equals(of) && !uuid.equals(freshOf);                       // opened again = from the start
        if (same && now == drawn && maxW == width) return;
        List<Message> l = List.copyOf(list);                                          // the list lives on another thread
        if (!same) {
            firstNew = freshOf.equals(uuid) ? firstUnread(l, fresh) : 0;
            freshOf = "";
            missed = 0;
            lastId = 0;
        } else for (Message m : l) {
            if (m.id() <= lastId && m.id() >= 0) continue;
            if (m.mine()) firstNew = 0;                                              // you answered: nothing is new any more
            else if (up.target > 1) missed++;
        }
        for (Message m : l) lastId = Math.max(lastId, m.id());
        boolean start = !same || rows.isEmpty() || maxW != width;
        of = uuid; drawn = now; width = maxW;
        float before = total;
        rows.clear();
        total = 8;
        ZoneId zone = ZoneId.systemDefault();
        LocalDate today = LocalDate.now(zone), day = null;
        float newAt = -1;
        for (int i = 0; i < l.size(); i++) {
            Message m = l.get(i), next = i + 1 < l.size() ? l.get(i + 1) : null;
            var at = Instant.ofEpochMilli(m.at()).atZone(zone);
            if (!at.toLocalDate().equals(day)) {
                day = at.toLocalDate();
                line(day.equals(today) ? "Today" : day.equals(today.minusDays(1)) ? "Yesterday" : DAY.format(day), 0);
            }
            if (m.id() == firstNew && firstNew > 0) {
                Row above = rows.getLast();
                boolean dayToo = above.line != null;                                    // one line for both
                if (dayToo) { rows.removeLast(); total = above.y; }
                newAt = total;
                line(dayToo ? above.line + " \u00b7 New" : "New", m.id());
            }
            boolean block = next != null && next.mine() == m.mine() && next.at() - m.at() < TOGETHER && next.id() != firstNew && !LobbyOutbox.waiting(m.id())
                    && day.equals(Instant.ofEpochMilli(next.at()).atZone(zone).toLocalDate());
            List<String> lines = m.invite() ? List.of() : wrap(Style.L_FIELD, m.text(), maxW - 26);
            float bw = INVITE_W;
            if (!m.invite()) { bw = 0; for (String s : lines) bw = Math.max(bw, DeckType.width(Style.L_FIELD, s)); bw += 26; }
            Row r = new Row(null, m.mine(), lines, m.text(), bw, m.invite() ? INVITE_H : lines.size() * LINE + 2 * PAD, TIME.format(at), !block, m.invite(), m.id(), total);
            rows.add(r);
            total += r.h + (block ? 4 : 30);
        }
        if (start) up.snap(newAt < 0 ? 0 : Math.max(0, total - h - newAt));           // more unread than fit: start where they begin
        else if (up.target > 1) up.snap(up.value + total - before);                   // reading older ones: what you read stays where it is
        else up.value += total - before;                                              // the new one pushes the others up softly
    }

    private void line(String s, long id) {
        rows.add(new Row(s, false, List.of(), "", 0, 30, "", false, false, id, total));
        total += 36;
    }

    private static long firstUnread(List<Message> l, int n) {
        long id = 0;
        for (int i = l.size() - 1; i >= 0 && n > 0; i--) if (!l.get(i).mine()) { id = l.get(i).id(); n--; }
        return id;
    }

    /** DeckType.wrap breaks at spaces only: one very long word is cut into pieces. */
    static List<String> wrap(Style st, String s, float maxW) {
        List<String> out = new ArrayList<>();
        for (String l : DeckType.wrap(st, s, maxW)) {
            while (l.length() > 1 && DeckType.width(st, l) > maxW) {
                int n = l.length() - 1;
                while (n > 1 && DeckType.width(st, l.substring(0, n)) > maxW) n--;
                if (n > 1 && Character.isHighSurrogate(l.charAt(n - 1))) n--;
                out.add(l.substring(0, n));
                l = l.substring(n);
            }
            out.add(l);
        }
        return out;
    }
}
