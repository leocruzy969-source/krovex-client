package com.krovex.client.gui.deck;

import static com.krovex.client.gui.deck.LobbyKit.*;

import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.gui.deck.LobbyStats.Data;
import com.krovex.client.gui.deck.LobbyStats.Place;
import com.krovex.client.lobby.LobbyStage;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/** One wide sheet: your play time, this week as a line, and below it totals, worlds and servers (or modules and skies). Everything stays on this PC. */
final class LobbyProfile implements LobbyPage {
    private static final float WIDE = 1200, HIGH = 780, PAD = 34, ROW = 46, BETWEEN = 52, TOTAL = 34, DOT = 3.5f, LOW = 2;

    private final Supplier<Data> source;
    private Data d = new Data();
    private long at;
    /** The second column: false = worlds, true = modules. The third: false = servers, true = skies. */
    boolean used, skies;
    private final Scroll left = new Scroll(), middle = new Scroll(), right = new Scroll();
    /** The line and the bars grow once when the page opens. */
    private final DeckAnim.Smooth grow = new DeckAnim.Smooth(0);

    LobbyProfile() { this(LobbyStats::live); }
    LobbyProfile(Supplier<Data> source) { this.source = source; }

    @Override public LobbyStage.View view() { return LobbyStage.View.PAGE; }

    @Override public void show(boolean on) {
        at = 0;
        grow.snap(0);
        if (on) LobbyStats.readCounters();
    }

    @Override public boolean wheel(float mx, float my, float amount) { return left.wheel(mx, my, amount) || middle.wheel(mx, my, amount) || right.wheel(mx, my, amount); }

    @Override public void draw(Frame f) {
        long now = System.nanoTime();
        if (at == 0 || now - at > 1_000_000_000L) { at = now; d = source.get(); }
        grow.to(1, 1300);
        float w = Math.min(WIDE, f.page().w()), h = Math.min(HIGH, f.page().h()), x = f.page().cx() - w / 2, y = f.page().b() - h;
        float in = DeckAnim.reduced() ? 1 : DeckAnim.out(Math.clamp(f.age() / .5f, 0, 1));
        DeckGfx.pushAlpha(in);
        DeckGfx.pushOffset(0, 46 * (1 - in));
        panel(x, y, w, h, 24);
        DeckHits.add("pf:sheet", x, y, w, h, Cursor.ARROW, null);
        float ix = x + PAD, iw = w - 2 * PAD, time = 304;
        head(x, y, w);
        time(ix, y + 98, time);
        week(ix + time + BETWEEN, y + 98, iw - time - BETWEEN);
        divider(ix, y + 256, iw);
        facts(ix, y + 281, iw);
        divider(ix, y + 306, iw);
        columns(ix, y + 324, iw, y + h);
        DeckGfx.popOffset();
        DeckGfx.popAlpha();
    }

    // ------------------------------------------------------------------ who, and all your time

    private void head(float x, float y, float w) {
        float cy = y + 44, nx = title("pf:back", "", x + 26, cy, () -> { if (LobbyShell.get() != null) LobbyShell.get().go(LobbyShell.PLAY); });
        roundFace(d.skin, d.name, nx + 20, cy, 40, d.online ? GREEN : 0, 0);
        text(Style.L_TITLE, d.name, nx + 54, cy - 8, w * .5f, WHITE);
        text(Style.L_SUB, d.account, nx + 54, cy + 13, w * .5f, MUTED);
        float rx = x + w - 40;
        icon("pf:more", I_MORE, rx, cy, 32, null, false, 0, () -> menu(rx + 16, cy + 20, List.of(new Entry("Reset play stats", I_TRASH, true, () ->
                ask("Reset your play stats?", "Play time, sessions, kills and deaths start from zero. Your settings and worlds are not touched. This can not be undone.", "Reset", true, () -> {
                    LobbyStats.reset();
                    at = 0;
                    toast("Play stats reset");
                })))));
        DeckType.drawRight(Style.L_SUB, "Saved only on this PC", rx - 24, cy, MUTED);
    }

    /** The big number, and how much of it was in worlds and on servers. */
    private void time(float x, float y, float w) {
        text(Style.L_SUB, "Play time", x, y, MUTED);
        text(Style.L_HUGE, LobbyStats.time(d.total), x - 2, y + 40, w, WHITE);
        if (d.total < 60) { text(Style.L_SUB, "Play a bit and your time shows up here", x, y + 84, w, TEXT_2); return; }
        double sum = Math.max(1, d.sp + d.mp);
        // a few minutes still show as a dot; nothing at all leaves the whole bar to the other one
        float gap = d.sp > 0 && d.mp > 0 ? 3 : 0, a = d.sp <= 0 ? 0 : d.mp <= 0 ? w : Math.clamp((float) ((w - gap) * d.sp / sum), 6, w - gap - 6);
        if (a > 0) DeckGfx.box(x, y + 80, a, 6, 3, DeckControls.solid(accent()), 0, 0);
        if (a < w) DeckGfx.box(x + a + gap, y + 80, w - a - gap, 6, 3, DeckControls.solid(d.sp + d.mp > 0 ? accent(.38) : white(.09)), 0, 0);
        float lx = legend(accent(), LobbyStats.time(d.sp), "in worlds", x, y + 106);
        legend(accent(.38), LobbyStats.time(d.mp), "on servers", lx + 18, y + 106);
    }

    private static float legend(int colour, String value, String what, float x, float cy) {
        dot(x + 3.5f, cy, colour);
        text(Style.L_SUB_B, value, x + 13, cy, WHITE);
        float vx = x + 13 + DeckType.width(Style.L_SUB_B, value) + 5;
        text(Style.L_SUB, what, vx, cy, MUTED);
        return vx + DeckType.width(Style.L_SUB, what);
    }

    // ------------------------------------------------------------------ this week

    private void week(float x, float y, float w) {
        double sum = 0, max = 1;
        for (double v : d.week) { sum += v; max = Math.max(max, v); }
        text(Style.L_SUB, "This week", x, y, MUTED);
        text(Style.L_HEAD, LobbyStats.time(sum), x + DeckType.width(Style.L_SUB, "This week") + 9, y - .5f, WHITE);
        DeckType.drawRight(Style.L_SUB, LobbyStats.time(sum / 7) + " a day", x + w, y, TEXT_2);

        float side = 24, gx = x + side, gw = w - 2 * side, top = y + 24, gh = 86, step = gw / 6;
        double[] part = new double[7];
        for (int i = 0; i < 7; i++) part[i] = Math.round(d.week[i] / max * 500) / 500.0;
        divider(x, top + gh, w);
        DeckGfx.clip(gx - 4, top - 8, (gw + 8) * grow.value, gh + 10);
        line(part, gx, top, gw, gh);
        DeckGfx.unclip();

        DeckHits.add("pf:week", x, top - 6, w, gh + 44, Cursor.ARROW, null);
        int near = DeckHits.isTop("pf:week") ? Math.clamp(Math.round((DeckGfx.mouseX() - gx) / step), 0, 6) : -1;
        for (int i = 0; i < 7; i++) {
            float cx = gx + step * i, cy = top + DOT + (float) (1 - part[i]) * (gh - DOT - LOW);
            boolean today = i == 6, on = i == near;
            float show = Math.clamp((grow.value * 6.6f - i) * 3, 0, 1), hv = ease("pf:d" + i, on, 140);
            if (hv > 0) DeckGfx.rect(cx - .5f, cy, 1, top + gh - cy, white(.28 * hv));
            DeckGfx.pushAlpha(show);
            float r = (today ? 5 : DOT) + 1.5f * hv;
            DeckGfx.box(cx - r - 2.5f, cy - r - 2.5f, 2 * r + 5, 2 * r + 5, r + 2.5f, DeckControls.solid(0xFF10121C), 0, 0);
            DeckGfx.box(cx - r, cy - r, 2 * r, 2 * r, r, DeckControls.solid(today || on ? WHITE : accent()), 0, 0);
            DeckGfx.popAlpha();
            boolean none = d.week[i] < 30;
            DeckType.drawCentre(Style.L_SUB_B, today ? "Today" : d.days[i] == null ? "" : d.days[i], cx, top + gh + 17, today || on ? WHITE : TEXT_2);
            DeckType.drawCentre(Style.L_SMALL, none ? "-" : LobbyStats.time(d.week[i]), cx, top + gh + 33, on ? WHITE : MUTED);
        }
    }

    /**
     * The line through the seven days (0..1 each) and the soft light below it, as one white picture that takes the accent when
     * it is drawn. Between two days it never goes above the higher or below the lower one.
     */
    private static void line(double[] v, float x, float y, float w, float h) {
        StringBuilder key = new StringBuilder("pf:line");
        for (double p : v) key.append(':').append(Math.round(p * 500));
        float s = DeckGfx.s(), pad = DOT;
        DeckGfx.image(key.toString(), x - pad, y, w + 2 * pad, h, accent(), false, (pw, ph) -> {
            double[] slope = slopes(v);
            int[] px = new int[pw * ph];
            double edge = pad * s, step = (pw - 2 * edge) / 6, base = ph - LOW * s, room = base - edge, thick = 1.25 * s;
            for (int i = 0; i < pw; i++) {
                double at = Math.clamp((i + .5 - edge) / step, 0, 6);
                int k = Math.min(5, (int) at);
                double t = at - k, t2 = t * t, t3 = t2 * t;
                double val = (2 * t3 - 3 * t2 + 1) * v[k] + (t3 - 2 * t2 + t) * slope[k] + (3 * t2 - 2 * t3) * v[k + 1] + (t3 - t2) * slope[k + 1];
                double rise = ((6 * t2 - 6 * t) * v[k] + (3 * t2 - 4 * t + 1) * slope[k] + (6 * t - 6 * t2) * v[k + 1] + (3 * t2 - 2 * t) * slope[k + 1]) * room / step;
                double line = base - val * room, flat = 1 / Math.sqrt(1 + rise * rise);
                boolean out = i + .5 < edge || i + .5 > pw - edge;          // the room for half a dot at both ends
                double soft = Math.clamp(Math.min(at, 6 - at) * 20, 0, 1), light = .34 * soft * soft * (3 - 2 * soft);   // begins and ends at the outer dots, with a soft edge
                for (int j = 0; j < ph; j++) {
                    double off = j + .5 - line, a = Math.clamp(thick + .5 - Math.abs(off) * flat, 0, 1);
                    if (off > 0) a = Math.max(a, light * Math.pow(1 - (j + .5) / ph, 1.2));
                    if (!out && a > 0) px[j * pw + i] = (int) Math.round(a * 255) << 24 | 0xFFFFFF;
                }
            }
            return px;
        });
    }

    /** How steep the line is at each day: flat at a high or low point, so it never swings past one. */
    private static double[] slopes(double[] v) {
        int n = v.length;
        double[] m = new double[n];
        for (int i = 1; i < n - 1; i++) {
            double a = v[i] - v[i - 1], b = v[i + 1] - v[i];
            m[i] = a * b <= 0 ? 0 : 2 * a * b / (a + b);
        }
        m[0] = v[1] - v[0];
        m[n - 1] = v[n - 1] - v[n - 2];
        return m;
    }

    private void facts(float x, float cy, float w) {
        String[][] all = {{Integer.toString(d.sessions), d.sessions == 1 ? "session" : "sessions"}, {Integer.toString(d.worlds), d.worlds == 1 ? "world" : "worlds"},
                {Integer.toString(d.servers), d.servers == 1 ? "server" : "servers"}, {d.sessions == 0 ? "-" : LobbyStats.time(d.total / d.sessions), "average session"},
                {LobbyStats.time(d.longest), "longest session"}, {d.streak + (d.streak == 1 ? " day" : " days"), "in a row, best " + d.best}};
        float used = 0;
        for (String[] s : all) used += DeckType.width(Style.L_HEAD, s[0]) + 6 + DeckType.width(Style.L_SUB, s[1]);
        float gap = Math.max(10, (w - used) / (all.length - 1));
        for (String[] s : all) {
            float a = DeckType.width(Style.L_HEAD, s[0]);
            DeckType.draw(Style.L_HEAD, s[0], x, cy, WHITE);
            DeckType.draw(Style.L_SUB, s[1], x + a + 6, cy + 1, MUTED);
            x += a + 6 + DeckType.width(Style.L_SUB, s[1]) + gap;
        }
    }

    // ------------------------------------------------------------------ the three columns

    private void columns(float x, float y, float w, float bottom) {
        float cw = (w - 2 * BETWEEN) / 3, second = x + cw + BETWEEN, third = second + cw + BETWEEN;
        DeckGfx.rect(second - BETWEEN / 2, y + 2, 1, bottom - y - 28, white(.08));
        DeckGfx.rect(third - BETWEEN / 2, y + 2, 1, bottom - y - 28, white(.08));
        text(Style.L_HEAD, "Totals", x, y + 12, WHITE);
        totals(x, y + 34, cw, bottom);
        heads("pf:h2", "Worlds", "Modules", used, second, y + 12, k -> { used = k == 1; middle.top(); });
        if (used) list(middle, d.modules, I_SLIDERS, "No modules yet", "Modules you play with show up here.", second, y + 34, cw, bottom);
        else list(middle, d.worldList, I_WORLD, "No worlds yet", "Worlds you play show up here.", second, y + 34, cw, bottom);
        heads("pf:h3", "Servers", "Skies", skies, third, y + 12, k -> { skies = k == 1; right.top(); });
        if (skies) list(right, d.skies, I_PICTURE, "No Krovex sky yet", "Skies you play under show up here.", third, y + 34, cw, bottom);
        else list(right, d.serverList, I_GLOBE, "No servers yet", "Servers you play on show up here.", third, y + 34, cw, bottom);
    }

    /** Two words as a column's head: the open one is white, a click on the other one changes the list below. */
    private static void heads(String id, String a, String b, boolean second, float x, float cy, IntConsumer pick) {
        for (int i = 0; i < 2; i++) {
            int k = i;
            String s = i == 0 ? a : b, hit = id + i;
            boolean on = second == (i == 1);
            float w = DeckType.width(Style.L_HEAD, s);
            DeckType.draw(Style.L_HEAD, s, x, cy, on ? WHITE : DeckTheme.lerp(0xFF737788, WHITE, hover(hit)));
            DeckHits.add(hit, x - 6, cy - 14, w + 12, 28, on ? Cursor.ARROW : Cursor.HAND, on ? null : () -> pick.accept(k));
            x += w + 16;
        }
    }

    private void list(Scroll s, List<Place> l, String icon, String none, String how, float x, float y, float w, float bottom) {
        float h = bottom - 12 - y;
        if (l.isEmpty()) { empty(icon, none, how, x + w / 2, y + h / 2 + 8, w - 20); return; }
        double max = Math.max(1, l.getFirst().seconds());
        float top = s.begin(x - 4, y, w + 18, h);
        for (int i = 0; i < l.size(); i++) {
            float ry = top + i * ROW;
            if (!s.sees(ry, ROW)) continue;
            Place p = l.get(i);
            if (p.picture() == null || !LobbyPics.draw(p.picture(), p.load(), x, ry + 6, 32, 32, 8)) {
                tile(x, ry + 6, 32, 8);
                DeckGfx.icon(icon, x + 8, ry + 14, 16, 1.8f, TEXT_2);
            }
            String t = LobbyStats.time(p.seconds());
            float tx = x + 44, tw = w - 44;
            DeckType.drawRight(Style.L_SUB, t, x + w, ry + 15, TEXT_2);
            text(Style.L_ROW, p.name(), tx, ry + 15, tw - DeckType.width(Style.L_SUB, t) - 10, WHITE);
            DeckGfx.box(tx, ry + 30, tw, 4, 2, DeckControls.solid(white(.09)), 0, 0);
            DeckGfx.box(tx, ry + 30, Math.max(4, (float) (tw * p.seconds() / max) * grow.value), 4, 2, DeckControls.solid(accent(i == 0 ? 1 : .62)), 0, 0);
        }
        s.end(l.size() * ROW + 4);
    }

    private void totals(float x, float y, float w, float bottom) {
        float top = left.begin(x - 4, y, w + 18, bottom - 12 - y), ry = top, rx = x + w;
        boolean now = d.session > 0, last = d.lastKills + d.lastDeaths > 0;
        String when = now ? " this session" : " last session";
        ry = total("Kills", last ? d.lastKills + when : "Players you beat", LobbyStats.number(d.kills), x, ry, rx);
        ry = total("Deaths", last ? d.lastDeaths + when : "", LobbyStats.number(d.deaths), x, ry, rx);
        ry = total("K/D", last ? LobbyStats.ratio(d.lastKills, d.lastDeaths) + when : "", LobbyStats.ratio(d.kills, d.deaths), x, ry, rx);
        if (now) ry = total("This session", "", LobbyStats.time(d.session), x, ry, rx);
        var c = d.counters;
        if (c != null && c.any()) {
            ry = total("Blocks mined", c.mostMined().isEmpty() ? "" : "mostly " + c.mostMined(), LobbyStats.number(c.mined()), x, ry, rx);
            ry = total("Mobs killed", c.mostMob().isEmpty() ? "" : "mostly " + c.mostMob(), LobbyStats.number(c.mobs()), x, ry, rx);
            ry = total("Distance walked", "", LobbyStats.distance(c.cm()), x, ry, rx);
            ry = total("Jumps", "", LobbyStats.number(c.jumps()), x, ry, rx);
        }
        if (!d.usual.isEmpty()) ry = total("You mostly play", "", d.usual, x, ry, rx);
        ry = total("Favourite sky", "", d.sky, x, ry, rx);
        if (d.packs > 0) ry = total("Packs made", "", LobbyStats.number(d.packs), x, ry, rx);
        if (c != null && c.any()) {
            text(Style.L_SMALL, "Blocks, mobs, distance and jumps: your own worlds", x, ry + 14, w, MUTED);
            ry += 26;
        }
        left.end(ry - top);
    }

    private static float total(String name, String note, String value, float x, float y, float right) {
        float cy = y + TOTAL / 2, vw = Math.min(150, DeckType.width(Style.L_ROW, value));
        DeckType.drawRight(Style.L_ROW, fit(Style.L_ROW, value, 150), right, cy, WHITE);
        float nx = x + text(Style.L_SUB_B, name, x, cy, right - x - vw - 12, TEXT_2) + 8, room = right - vw - 14 - nx;
        if (!note.isEmpty() && room > 30) text(Style.L_SUB, note, nx, cy, room, MUTED);
        divider(x, y + TOTAL, right - x);
        return y + TOTAL + 1;
    }
}
