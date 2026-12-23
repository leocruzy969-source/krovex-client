package com.krovex.client.gui.deck;

import com.krovex.client.gui.deck.DeckGfx.Grad;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import net.minecraft.entity.player.SkinTextures;

import java.util.ArrayList;
import java.util.List;

import static com.krovex.client.gui.deck.DeckPauseKit.P_ICON;
import static com.krovex.client.gui.deck.DeckPauseKit.P_MUTED;
import static com.krovex.client.gui.deck.DeckPauseKit.P_TEXT;
import static com.krovex.client.gui.deck.DeckPauseKit.P_TEXT_2;
import static com.krovex.client.gui.deck.DeckPauseKit.RED_FILL;
import static com.krovex.client.gui.deck.DeckPauseKit.RED_LINE;
import static com.krovex.client.gui.deck.DeckPauseKit.RED_TEXT;

/**
 * The account window's picture ({@link com.krovex.client.gui.kx.screens.KxAccountsScreen} decides what is in it): one panel
 * of dark glass, your player on the left, your accounts and connections on the right. What to show and what a click
 * does come in a new {@link View} every frame. {@link #back} draws the panel, then the screen draws the 3D player where
 * {@link #figure} says, then {@link #front} draws the question on top. Design px of the deck frame.
 */
public final class DeckAccounts {
    /** Colour of the line under a name. */
    public enum Tone { PLAIN, GOOD, BAD }

    /**
     * One account. {@code press} null = it cannot be switched to now; {@code signIn} null = no "Sign in again" button;
     * {@code remove} null = no bin. {@code signingIn}: the running sign-in was started here, so its buttons are here.
     */
    public record Row(String id, String name, SkinTextures skin, String line, Tone tone, boolean active, boolean signedOut,
                      boolean signingIn, Runnable press, Runnable signIn, Runnable remove) {}

    /** The question on top of everything. {@code more} (may be null) = a smaller explanation below it. */
    public record Question(SkinTextures face, String text, String more, String no, String yes, boolean danger,
                           Runnable onNo, Runnable onYes, long since) {}

    /** What the window shows. A null action = greyed out. */
    public static final class View {
        public final List<Row> rows = new ArrayList<>();
        /** Beside the heading: why there is nothing to do now. */
        public String notice;
        public boolean noticeBad;
        /** "Add Microsoft account"; {@code signingIn} = its sign-in is running ({@code copyLink} null = no address yet). */
        public Runnable add, cancel, copyLink;
        public boolean signingIn;
        public String addLine;
        public Tone addTone = Tone.PLAIN;
        /** "Add offline account"; {@code typing} not null = its name box is open. */
        public Runnable offline, offlineAdd, offlineCancel;
        public DeckLine typing;
        public String offlineLine;
        public boolean offlineBad;
        public Runnable discord, joinDiscord, close;
        public boolean discordOn;
        /** {@code krovexDetail} = the longer explanation, shown while the mouse is on the row. */
        public String discordLine, krovexLine, krovexDetail;
        public int krovexDot;
        /** Under the player. */
        public String name, line;
        public Question question;
        /** The player is being dragged: the rows stay as they are. */
        public boolean turning;
        /** A switch is running (no bin works) / a sign-in or a switch is running (no other sign-in can start). */
        public boolean locked, signInBusy;
    }

    private static final String I_CLOSE = "M6 6l12 12M18 6L6 18", I_CHECK = "M5 12.5l4.5 4.5L19 7.5", I_CHEVRON = "M9 6l6 6-6 6",
            I_GLOBE = "M12 3a9 9 0 1 0 0 18a9 9 0 0 0 0-18zM3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3-3 15 0 18",
            I_PERSON_ADD = "M10 11.5a4 4 0 1 0 0-8a4 4 0 0 0 0 8zM3 20.5a7 7 0 0 1 14 0M19.5 8v6M16.5 11h6",
            I_TRASH = "M5 7h14M10 7V4h4v3M7 7l1 13h8l1-13";
    /** Rows: height, inner margin, where the text starts; the icon or face is centred at {@link #ICON}. */
    private static final float ROW = 58, PAD = 12, TEXT = 62, ICON = 30, FACE = 36, BUTTON = 36;

    /** How solid the glass is (the rest is the blurred background): of the window, and of the question on top of it. */
    private static final double GLASS = .7, SOLID = 1;

    private float px, py, pw, ph, split;                               // the panel and its dividing line
    private float listTop, listH, contentH;                            // the scrolling part on the right
    private final DeckAnim.Smooth scroll = new DeckAnim.Smooth(0);
    private boolean covered;                                           // a question is open: nothing below it lights up
    private boolean turning;
    private String pointed;
    private float[] figure;
    private Tip tip;

    /** The whole text for the line under the mouse (it was cut, or has more to say); x, y in window pixels. */
    public record Tip(String text, float x, float y) {}

    /** The account the mouse is on (null = none). While the mouse is over the player the last one stays. */
    public String pointed() { return pointed; }

    /** Where the player goes, in window pixels: the middle of the feet x and y, pixels per block, then the box it may use, then how visible (0..1). */
    public float[] figure() { return figure; }

    /** null = nothing to explain now. */
    public Tip tip() { return tip; }

    public void scroll(double notches) { if (!covered) scroll.target -= (float) notches * 56; }

    // ------------------------------------------------------------------ the panel

    /** {@code t} = seconds since the window opened. */
    public void back(View v, float t) {
        float[] win = DeckGfx.window();
        pw = Math.min(win[2] * .84f, 1230);
        ph = Math.min(win[3] * .84f, 760);
        px = win[0] + (win[2] - pw) / 2;
        py = win[1] + (win[3] - ph) / 2;
        split = px + Math.round(pw * .38f);
        covered = v.question != null;
        turning = v.turning;
        float a = ease(t, .35f);
        DeckGfx.pushAlpha(a);
        DeckGfx.pushOffset(0, 10 * (1 - a));
        try {
            panel(px, py, pw, ph, 26, GLASS);
            DeckGfx.rect(split, py + 1, 1, ph - 2, DeckTheme.LINE_2);
            left(v);
            right(v);
        } finally {
            DeckGfx.popOffset();
            DeckGfx.popAlpha();
        }
    }

    /** The colours of the menu's own panel as one sheet of glass, {@code solid} of it covering what is behind. */
    private static void panel(float x, float y, float w, float h, float r, double solid) {
        DeckGfx.shadow(x, y, w, h, r, 0, 26, 70, DeckTheme.a(DeckTheme.INK, .5));
        Grad menu = DeckFx.panelFill();
        int[] glass = new int[menu.colors().length];
        for (int i = 0; i < glass.length; i++) {
            int c = menu.colors()[i];
            glass[i] = DeckTheme.a(DeckTheme.lerp(DeckTheme.BG | 0xFF000000, c | 0xFF000000, (c >>> 24) / 255.0), solid);
        }
        DeckGfx.box(x, y, w, h, r, Grad.stops(menu.angle(), glass, menu.stops()), DeckTheme.LINE_2, DeckTheme.HIGHLIGHT);
    }

    /** The logo, the floor under the player and the name; room above the head for a hat and beside it for wings. */
    private void left(View v) {
        float w = split - px, cx = px + w / 2, cy = py + 40;
        float logo = DeckPauseKit.logo(px + 28, cy, 20);
        DeckType.draw(Style.P_WORD, "Krovex Client", px + 28 + logo + 11, cy, P_TEXT);
        // .53 blocks above the head are free for a hat, 1.12 beside the middle for wings
        float block = Math.min((ph - 160) / 2.33f, w / 2.25f), top = py + 54 + .53f * block + (ph - 160 - 2.33f * block) / 2, feet = top + 1.8f * block;
        DeckGfx.radial(cx, feet, block, block * .17f, new int[] {DeckTheme.a(DeckTheme.INK, .55), DeckTheme.a(DeckTheme.INK, 0)}, new double[] {0, 1});
        DeckType.drawCentre(Style.A_HEAD, DeckPauseKit.fit(Style.A_HEAD, v.name, w - 40), cx, feet + 44, P_TEXT);
        DeckType.drawCentre(Style.A_SUB, DeckPauseKit.fit(Style.A_SUB, v.line, w - 40), cx, feet + 68, P_TEXT_2);
        float s = DeckGfx.s();
        figure = new float[] {DeckGfx.physX(cx), DeckGfx.physY(feet), block * s, DeckGfx.physX(px + 1), DeckGfx.physY(py + 1), (w - 1) * s, (ph - 2) * s, DeckGfx.alpha()};
    }

    private void right(View v) {
        float x = split + 28, end = px + pw - 26, w = end - x, cy = py + 40;
        DeckType.draw(Style.A_TITLE, "Accounts", x, cy, P_TEXT);
        boolean onClose = DeckHits.isTop("acc:close");
        if (onClose) DeckGfx.box(end - 35, cy - 18, 36, 36, 18, DeckControls.solid(white(.09)), 0, 0);
        DeckGfx.icon(I_CLOSE, end - 28, cy - 11, 22, 2, onClose ? P_TEXT : P_ICON);
        DeckHits.add("acc:close", end - 35, cy - 18, 36, 36, Cursor.HAND, v.close);

        listTop = py + 66;
        listH = ph - 78;
        float max = Math.max(0, contentH - listH);
        scroll.target = Math.clamp(scroll.target, 0f, max);
        float y = listTop - scroll.step(260), start = y;
        String over = null;
        tip = null;
        DeckGfx.clip(split + 1, listTop, px + pw - split - 2, listH);
        DeckHits.pushClip(split + 1, listTop, px + pw - split - 2, listH);
        try {
            DeckType.draw(Style.A_HEAD, "Minecraft accounts", x, y + 20, P_TEXT);
            if (v.notice != null)
                DeckType.drawRight(Style.A_SUB, DeckPauseKit.fit(Style.A_SUB, v.notice, w - 200), end - PAD, y + 20, v.noticeBad ? RED_TEXT : P_TEXT_2);
            y += 38;
            for (Row r : v.rows) {
                if (account(v, r, x, y, w)) over = r.id();
                y += ROW;
            }
            if (v.rows.isEmpty()) y += ROW;                             // still loading: keep the place

            action("acc:add", I_GLOBE, "Add Microsoft account", v.addLine, v.addTone, v.signingIn ? v : null, v.add, x, y, w);
            y += ROW;
            if (v.typing != null) typing(v, x, y, w);
            else action("acc:offline", I_PERSON_ADD, "Add offline account", v.offlineLine, Tone.PLAIN, null, v.offline, x, y, w);
            y += ROW + (v.typing != null ? 24 : 0);

            DeckGfx.rect(x, y + 12, w, 1, DeckTheme.LINE_2);
            y += 24;
            DeckType.draw(Style.A_HEAD, "Connected", x, y + 20, P_TEXT);
            y += 38;
            connections(v, x, y, w);
            y += 3 * ROW;
            DeckType.draw(Style.A_SUB, DeckPauseKit.fit(Style.A_SUB, "Accounts you add here also show up in the Krovex launcher.", w), x, y + 14, P_MUTED);
            y += 26;
        } finally {
            DeckHits.popClip();
            DeckGfx.unclip();
        }
        contentH = y - start;
        if (max > 0) {
            float bar = listH * listH / contentH;
            DeckGfx.box(px + pw - 13, listTop + (listH - bar) * scroll.value / max, 4, bar, 2, DeckControls.solid(white(.22)), 0, 0);
        }
        if (!turning && (over != null || !inside(px, py, x - px, ph))) pointed = over;
    }

    // ------------------------------------------------------------------ rows

    /** Draws one account; true when the mouse is on it. */
    private boolean account(View v, Row r, float x, float y, float w) {
        String id = "acc:row:" + r.id();
        boolean over = onRow(x, y, w);
        float cy = y + ROW / 2, hv = hover(id, over && r.press() != null, x, y, w);
        DeckHits.add(id, x, y, w, ROW, r.press() != null ? Cursor.HAND : Cursor.ARROW, r.press());

        // from the right edge: the check mark of the account you play with, the bin, then the sign-in
        float right = x + w - PAD;
        if (r.active()) DeckGfx.icon(I_CHECK, right - 22, cy - 11, 22, 2.4f, 0xFF000000 | DeckPauseKit.accentRgb());
        right -= 22 + 12;
        if (r.remove() != null) {
            String bin = "acc:remove:" + r.id();
            boolean on = !v.locked && DeckHits.isTop(bin);
            if (on) DeckGfx.box(right - 34, cy - 17, 34, 34, 10, DeckControls.solid(DeckTheme.a(RED_FILL, .16)), 0, 0);
            DeckGfx.icon(I_TRASH, right - 27, cy - 10, 20, 1.8f, on ? RED_TEXT : DeckTheme.a(P_ICON, v.locked ? .2 : over ? .85 : .4));
            DeckHits.add(bin, right - 34, cy - 17, 34, 34, v.locked ? Cursor.ARROW : Cursor.HAND, v.locked ? null : r.remove());
            right -= 34 + 10;
        }
        if (r.signingIn()) right = signInButtons(v, right, cy);
        else if (r.signIn() != null) right = button("acc:again:" + r.id(), "Sign in again", right, cy, v.signInBusy ? null : r.signIn()) - 14;
        else if (hv > 0) {
            DeckType.drawRight(Style.A_SUB, "Switch", right, cy, DeckTheme.a(P_TEXT, .75 * hv));
            right -= DeckType.width(Style.A_SUB, "Switch") + 14;
        }

        if (r.signedOut()) DeckGfx.pushAlpha(.6f);
        face(r.skin(), x + PAD, cy - FACE / 2, FACE);
        if (r.signedOut()) DeckGfx.popAlpha();
        lines(r.name(), r.signedOut() ? DeckTheme.a(P_TEXT, .6) : P_TEXT, r.line(), colour(r.tone()), x + TEXT, cy, right - x - TEXT, over);
        return over;
    }

    /** "Add ... account": an icon, the label, an arrow. {@code running} not null = the sign-in runs here: its buttons instead. */
    private void action(String id, String icon, String label, String line, Tone tone, View running, Runnable press, float x, float y, float w) {
        float cy = y + ROW / 2, right = x + w - PAD;
        hover(id, press != null && onRow(x, y, w), x, y, w);
        DeckHits.add(id, x, y, w, ROW, press != null ? Cursor.HAND : Cursor.ARROW, press);
        boolean off = press == null && running == null;
        if (off) DeckGfx.pushAlpha(.5f);
        if (running != null) right = signInButtons(running, right, cy);
        else {
            DeckGfx.icon(I_CHEVRON, right - 20, cy - 9, 18, 2, P_TEXT_2);
            right -= 34;
        }
        DeckGfx.icon(icon, x + ICON - 12, cy - 12, 24, 1.8f, P_ICON);
        lines(label, P_TEXT, line, colour(tone), x + TEXT, cy, right - x - TEXT, onRow(x, y, w));
        if (off) DeckGfx.popAlpha();
    }

    /** The name box of a new offline account, with the rules (or what is wrong) below it. */
    private void typing(View v, float x, float y, float w) {
        float cy = y + ROW / 2, bx = x + TEXT, bw = 300, bh = 40;
        DeckGfx.icon(I_PERSON_ADD, x + ICON - 12, cy - 12, 24, 1.8f, P_ICON);
        DeckGfx.box(bx, cy - bh / 2, bw, bh, 10, DeckControls.solid(DeckTheme.INPUT_BG), v.offlineBad ? RED_LINE : DeckTheme.SEARCH_BORDER_ACTIVE, 0);
        String text = v.typing.text();
        float tw = DeckType.width(Style.A_BTN, text);
        if (text.isEmpty()) DeckType.draw(Style.A_BTN, "Player name", bx + 14, cy, DeckTheme.a(P_TEXT, .35));
        else {
            if (v.typing.all()) DeckGfx.box(bx + 12, cy - 11, tw + 4, 22, 3, DeckControls.solid(DeckPauseKit.accent(.35)), 0, 0);
            DeckType.draw(Style.A_BTN, text, bx + 14, cy, P_TEXT);
        }
        if (!covered && DeckLine.caretOn()) DeckGfx.rect(bx + 15 + tw, cy - 9, 1.4f, 18, P_TEXT);
        DeckHits.add("acc:name", bx, cy - bh / 2, bw, bh, Cursor.IBEAM, () -> {});
        float ax = bx + bw + 10;
        button("acc:offline:add", "Add", ax, cy - bh / 2, 72, bh, Look.ACCENT, text.isEmpty() ? null : v.offlineAdd);
        button("acc:offline:cancel", "Cancel", ax + 82, cy - bh / 2, 86, bh, Look.LINE, v.offlineCancel);
        DeckType.draw(Style.A_SUB, DeckPauseKit.fit(Style.A_SUB, v.offlineLine, w - TEXT), bx, y + ROW + 6, v.offlineBad ? RED_TEXT : P_TEXT_2);
    }

    private void connections(View v, float x, float y, float w) {
        float cy = y + ROW / 2, right = x + w - PAD, tx = x + TEXT, room = w - TEXT - 90;
        // Discord: what you play on your profile, on or off
        hover("acc:discord", v.discord != null && onRow(x, y, w), x, y, w);
        DeckHits.add("acc:discord", x, y, w, ROW, v.discord != null ? Cursor.HAND : Cursor.ARROW, v.discord);
        DeckGfx.iconFilled(DeckIcons.DISCORD, x + ICON - 13, cy - 13, 26, P_TEXT);
        lines("Discord", P_TEXT, v.discordLine, P_TEXT_2, tx, cy, room, onRow(x, y, w));
        if (v.discord == null) DeckGfx.pushAlpha(.5f);
        DeckControls.toggle(right - 40, cy - 12, DeckAnim.smooth("acc:discord:on", v.discordOn ? 1 : 0).to(v.discordOn ? 1 : 0, 300));
        if (v.discord == null) DeckGfx.popAlpha();

        // Krovex: friends and cosmetics of this account
        cy += ROW;
        y += ROW;
        if (onRow(x, y, w)) explain(v.krovexDetail, tx, cy);
        DeckHits.add("acc:krovex", x, y, w, ROW, Cursor.ARROW, () -> {});
        DeckPauseKit.logo(x + ICON - 12, cy, 22);
        lines("Krovex", P_TEXT, null, 0, tx, cy - 11, room, false);
        DeckGfx.box(tx + 1, cy + 8.5f, 7, 7, 3.5f, DeckControls.solid(v.krovexDot), 0, 0);
        DeckType.draw(Style.A_SUB, DeckPauseKit.fit(Style.A_SUB, v.krovexLine, room), tx + 15, cy + 12, P_TEXT_2);

        cy += ROW;
        y += ROW;
        DeckGfx.icon(DeckIcons.SPEECH, x + ICON - 12, cy - 12, 24, 1.8f, P_ICON);
        lines("Join the Krovex Discord", P_TEXT, null, 0, tx, cy, room, false);
        button("acc:join", "Join", right - 68, cy - BUTTON / 2, 68, BUTTON, Look.ACCENT, v.joinDiscord);
    }

    /** Cancel, and Copy link once there is an address, with their right edge at {@code right}; returns what is left. */
    private static float signInButtons(View v, float right, float cy) {
        right = button("acc:cancel", "Cancel", right, cy, v.cancel) - 8;
        if (v.copyLink != null) right = button("acc:link", "Copy link", right, cy, v.copyLink) - 8;
        return right - 6;
    }

    // ------------------------------------------------------------------ the question

    public void front(View v) {
        Question q = v.question;
        if (q == null) return;
        float[] win = DeckGfx.window();
        float a = ease((System.nanoTime() - q.since()) / 1e9f, .28f), w = 450, tw = w - 52 - 60;
        List<String> text = DeckType.wrap(Style.A_HEAD, q.text(), tw), more = q.more() == null ? List.of() : DeckType.wrap(Style.A_SUB, q.more(), w - 52);
        float textH = Math.max(46, text.size() * 25), moreH = more.isEmpty() ? 0 : 12 + more.size() * 20;
        float h = 26 + textH + moreH + 24 + 42 + 26, x = win[0] + (win[2] - w) / 2, y = win[1] + (win[3] - h) / 2;
        DeckHits.add("acc:ask:out", win[0], win[1], win[2], win[3], Cursor.ARROW, q.onNo());
        DeckGfx.pushAlpha(a);
        DeckGfx.rect(win[0], win[1], win[2], win[3], DeckTheme.a(0x050409, .64));
        DeckGfx.pushOffset(0, 8 * (1 - a));
        try {
            panel(x, y, w, h, 22, SOLID);
            DeckHits.add("acc:ask", x, y, w, h, Cursor.ARROW, () -> {});
            face(q.face(), x + 26, y + 26, 46);
            float ly = y + 26 + (textH - text.size() * 25) / 2 + 12.5f;
            for (String l : text) { DeckType.draw(Style.A_HEAD, l, x + 26 + 60, ly, P_TEXT); ly += 25; }
            ly = y + 26 + textH + 12 + 10;
            for (String l : more) { DeckType.draw(Style.A_SUB, l, x + 26, ly, P_TEXT_2); ly += 20; }
            float by = y + h - 26 - 42, bw = (w - 52 - 10) / 2;
            button("acc:ask:no", q.no(), x + 26, by, bw, 42, Look.LINE, q.onNo());
            button("acc:ask:yes", q.yes(), x + 26 + bw + 10, by, bw, 42, q.danger() ? Look.DANGER : Look.ACCENT, q.onYes());
        } finally {
            DeckGfx.popOffset();
            DeckGfx.popAlpha();
        }
    }

    // ------------------------------------------------------------------ small parts

    private enum Look { LINE, ACCENT, DANGER }

    /** An outlined button with its right edge at {@code right}; returns its left edge. */
    private static float button(String id, String label, float right, float cy, Runnable press) {
        float w = DeckType.width(Style.A_BTN, label) + 30;
        button(id, label, right - w, cy - BUTTON / 2, w, BUTTON, Look.LINE, press);
        return right - w;
    }

    private static void button(String id, String label, float x, float y, float w, float h, Look look, Runnable press) {
        float hv = DeckAnim.smooth(id + ":h", 0).to(press != null && DeckHits.isTop(id) ? 1 : 0, 240), r = 10;
        if (press == null) DeckGfx.pushAlpha(.5f);
        int text = P_TEXT;
        switch (look) {
            case LINE -> {                                              // fill and line apart: one picture for every shade
                DeckGfx.box(x, y, w, h, r, DeckControls.solid(white(.05 + .07 * hv)), 0, 0);
                DeckGfx.box(x, y, w, h, r, null, white(.2 + .2 * hv), 0);
            }
            case ACCENT -> {
                DeckGfx.box(x, y, w, h, r, DeckFx.saveFill(), DeckTheme.SAVE_BORDER, DeckTheme.SAVE_BORDER);
                if (hv > 0) DeckGfx.box(x, y, w, h, r, DeckControls.solid(white(.16 * hv)), 0, 0);
                text = DeckTheme.SAVE_TEXT;
            }
            case DANGER -> {
                DeckGfx.box(x, y, w, h, r, DeckControls.solid(DeckTheme.a(RED_FILL, .16 + .16 * hv)), 0, 0);
                DeckGfx.box(x, y, w, h, r, null, RED_LINE, 0);
                text = RED_TEXT;
            }
        }
        DeckType.drawCentre(Style.A_BTN, DeckPauseKit.fit(Style.A_BTN, label, w - 12), x + w / 2, y + h / 2, text);
        if (press == null) DeckGfx.popAlpha();
        DeckHits.add(id, x, y, w, h, press != null ? Cursor.HAND : Cursor.ARROW, press);
    }

    /** The light behind a row under the mouse; returns how far it is on (0..1). */
    private static float hover(String id, boolean on, float x, float y, float w) {
        float hv = DeckAnim.smooth(id + ":h", 0).to(on ? 1 : 0, 240);
        if (hv > 0) DeckGfx.box(x, y + 2, w, ROW - 4, 14, DeckControls.solid(white(.065 * hv)), 0, 0);
        return hv;
    }

    /** A name with a line under it, or only the name in the middle. {@code over}: a line that was cut shows whole as a tip. */
    private void lines(String name, int nameColour, String line, int lineColour, float x, float cy, float room, boolean over) {
        DeckType.draw(Style.A_ROW, DeckPauseKit.fit(Style.A_ROW, name, room), x, line == null ? cy : cy - 11, nameColour);
        if (line == null) return;
        String shown = DeckPauseKit.fit(Style.A_SUB, line, room);
        DeckType.draw(Style.A_SUB, shown, x, cy + 12, lineColour);
        if (over && !shown.equals(line)) explain(line, x, cy);
    }

    private void explain(String text, float x, float cy) { tip = new Tip(text, DeckGfx.physX(x), DeckGfx.physY(cy - 22)); }

    /** The skin's rounded face; a plain person until the skin is here. */
    private static void face(SkinTextures skin, float x, float y, float size) {
        if (DeckHeads.draw(skin, x, y, size)) return;
        DeckGfx.box(x, y, size, size, size * .2f, DeckFx.tileFill(), DeckTheme.LINE_2, 0);
        float is = size * .58f;
        DeckGfx.icon(DeckIcons.CAT_PLAYERS, x + (size - is) / 2, y + (size - is) / 2, is, 1.8f, P_TEXT_2);
    }

    /** Is the mouse on this row (also on a button in it), in the part of the list that shows? */
    private boolean onRow(float x, float y, float w) {
        return !covered && !turning && inside(x, y, w, ROW) && inside(x, listTop, w, listH);
    }

    private static boolean inside(float x, float y, float w, float h) {
        float mx = DeckGfx.mouseX() - DeckGfx.offsetX(), my = DeckGfx.mouseY() - DeckGfx.offsetY();
        return mx >= x && my >= y && mx < x + w && my < y + h;
    }

    private static int colour(Tone t) { return t == Tone.BAD ? RED_TEXT : t == Tone.GOOD ? 0xFF7EE2A8 : P_TEXT_2; }

    private static int white(double a) { return DeckTheme.a(0xFFFFFF, a); }

    private static float ease(float t, float seconds) { return DeckAnim.reduced() ? 1 : DeckAnim.out(Math.clamp(t / seconds, 0f, 1f)); }
}
