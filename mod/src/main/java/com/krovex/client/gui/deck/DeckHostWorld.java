package com.krovex.client.gui.deck;

import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.entity.player.SkinTextures;

import static com.krovex.client.gui.deck.LobbyKit.*;

/**
 * The Host World card over the pause menu. Before: who may join, the guests' game mode, cheats and how many, then Start. While hosting: the same
 * choice of who, the guests with a Remove button, and the friends who are online with an Invite button. What to show and what a click does come in
 * a new {@link View} every frame ({@link com.krovex.client.gui.kx.screens.KxHostWorldScreen}). Also the small card "Connecting to ...'s world"
 * ({@link #connecting}). Design px of the deck frame.
 */
public final class DeckHostWorld {
    /** {@code press} null = nothing to press now ("Invited"). */
    public record Person(String uuid, String name, SkinTextures skin, String line, boolean here, String button, Runnable press) {}

    public static final class View {
        public Runnable close, start, stop, lan, fix;
        /** The world's name; why hosting is not possible ("" = it is) and the words of a button that helps (null = none). */
        public String world = "", missing = "", fixLabel;
        /** What went wrong last ("" = nothing). */
        public String trouble = "";
        public boolean hosting, open, again, busy, cheats;
        /** 0 friends, 1 party, 2 only invited. */
        public int who, max = 4, mode;
        public String whoLine = "";
        public String[] modes = {};
        public IntConsumer pickWho, pickMode, pickMax;
        public Runnable cheatsPress;
        public List<Person> guests = new ArrayList<>(), friends = new ArrayList<>();
    }

    private static final String[] WHO = {"Friends", "Party", "Only invited"};
    private static final float PAD = 28, SETUP_W = 520, HOST_W = 860, HOST_H = 560, LEFT_W = 372, ROW = 56;

    private final Scroll scroll = new Scroll();

    public void wheel(float amount) { if (!blocked()) scroll.wheel(DeckGfx.mouseX(), DeckGfx.mouseY(), amount); }

    /** The question "Remove ...?" is open: Escape and Enter belong to it. */
    public boolean key(net.minecraft.client.input.KeyInput in) { return LobbyKit.key(in); }

    /** The screen went away: open questions go with it. */
    public void closed() { closeAll(); }

    /** Inside a deck frame; {@code age} = seconds since the card opened. */
    public void frame(View v, float age) {
        DeckHits.begin();
        Frame f = LobbyKit.frame(age);
        float in = DeckAnim.reduced() ? 1 : DeckAnim.out(Math.clamp(age / .3f, 0, 1));
        DeckHits.add("hw:out", f.l(), f.t(), f.w(), f.h(), Cursor.ARROW, v.close);
        DeckGfx.pushAlpha(in);
        DeckGfx.pushOffset(0, 10 * (1 - in));
        try {
            if (v.hosting) hosting(v, f); else setup(v, f);
        } finally {
            DeckGfx.popOffset();
            DeckGfx.popAlpha();
        }
        overlays(f);
        DeckHits.applyCursor();
    }

    private static void window(float x, float y, float w, float h) {
        sheet(x, y, w, h, 22);
        DeckHits.add("hw:card", x, y, w, h, Cursor.ARROW, null);
    }

    private static void close(View v, float right, float cy) { icon("hw:close", I_CLOSE, right - 14, cy, 36, null, false, 0, v.close); }

    private static void label(String s, float x, float cy) { text(Style.L_SECTION, s, x, cy, TEXT_2); }

    // ------------------------------------------------------------------ before hosting

    private void setup(View v, Frame f) {
        List<String> notice = v.missing.isEmpty() ? v.trouble.isEmpty() ? List.of() : DeckType.wrap(Style.L_SUB, v.trouble, SETUP_W - 2 * PAD - 48)
                : DeckType.wrap(Style.L_SUB, v.missing, SETUP_W - 2 * PAD - 48 - (v.fixLabel == null ? 0 : buttonW(v.fixLabel, null) + 12));
        float noticeH = notice.isEmpty() ? 0 : Math.max(48, 24 + notice.size() * 17), w = SETUP_W, h = 438 + (noticeH == 0 ? 0 : noticeH + 16);
        float x = f.cx() - w / 2, y = Math.max(f.t() + 12, (f.t() + f.b() - h) / 2), ix = x + PAD, iw = w - 2 * PAD, right = x + w - PAD;
        window(x, y, w, h);
        text(Style.L_TITLE, "Host World", ix, y + 38, WHITE);
        close(v, right, y + 38);
        text(Style.L_SUB, "Friends join from anywhere. Nobody sees your IP address.", ix, y + 64, iw, TEXT_2);
        float cy = y + 90;
        if (noticeH > 0) {
            boolean bad = v.missing.isEmpty();
            int ink = bad ? RED : AMBER;
            DeckGfx.box(ix, cy, iw, noticeH, 13, DeckControls.solid(DeckTheme.a(ink, .11)), DeckTheme.a(ink, .45), 0);
            DeckGfx.icon(KrovexToast.I_WARN, ix + 14, cy + noticeH / 2 - 9, 18, 2, ink);
            float ly = cy + noticeH / 2 - (notice.size() - 1) * 8.5f;
            for (String s : notice) { text(Style.L_SUB, s, ix + 44, ly, WHITE); ly += 17; }
            if (!bad && v.fixLabel != null) {
                float bw = buttonW(v.fixLabel, null);
                button("hw:fix", v.fixLabel, null, right - 10 - bw, cy + noticeH / 2 - 15, bw, 30, Look.GLASS, v.fix);
            }
            cy += noticeH + 16;
        }
        boolean off = !v.missing.isEmpty();
        if (off) DeckGfx.pushAlpha(.45f);
        label("Who may join", ix, cy + 8);
        segments("hw:who", WHO, v.who, ix, cy + 22, iw, 38, off || v.busy ? i -> {} : v.pickWho);
        text(Style.L_SUB, v.whoLine, ix, cy + 76, iw, MUTED);
        label("Game mode for guests", ix, cy + 108);
        segments("hw:mode", v.modes, v.mode, ix, cy + 122, iw, 38, off || v.busy ? i -> {} : v.pickMode);
        text(Style.L_ROW, "Cheats", ix, cy + 188, WHITE);
        text(Style.L_SUB, "Guests may use commands too", ix, cy + 206, MUTED);
        DeckControls.toggle(right - 40, cy + 184, ease("hw:cheats", v.cheats, 240));
        DeckHits.add("hw:cheats", ix, cy + 174, iw, 44, off || v.busy ? Cursor.ARROW : Cursor.HAND, off || v.busy ? null : v.cheatsPress);
        text(Style.L_ROW, "Guests at most", ix, cy + 238, WHITE);
        stepper(v, right, cy + 238, off || v.busy);
        if (off) DeckGfx.popAlpha();
        float by = y + h - PAD - 42, lw = buttonW("Open to LAN", null) + 6;
        button("hw:lan", "Open to LAN", null, ix, by, lw, 42, Look.GLASS, v.busy ? null : v.lan);
        if (DeckHits.isTop("hw:lan")) tip("Minecraft's own way: only for players in your home network", x + w / 2, by + 44);
        button("hw:start", v.busy ? "Starting\u2026" : "Start", null, ix + lw + 10, by, iw - lw - 10, 42, Look.PRIMARY, off || v.busy ? null : v.start);
    }

    /** "-  4  +" with its right edge at {@code right}. */
    private static void stepper(View v, float right, float cy, boolean off) {
        boolean less = !off && v.max > 1, more = !off && v.max < com.krovex.client.features.HostWorld.MOST;
        button("hw:less", "", "M6 12h12", right - 112, cy - 16, 36, 32, Look.GLASS, less ? () -> v.pickMax.accept(v.max - 1) : null);
        DeckType.drawCentre(Style.L_HEAD, Integer.toString(v.max), right - 56, cy, WHITE);
        button("hw:more", "", I_PLUS, right - 36, cy - 16, 36, 32, Look.GLASS, more ? () -> v.pickMax.accept(v.max + 1) : null);
    }

    // ------------------------------------------------------------------ while hosting

    private void hosting(View v, Frame f) {
        float w = Math.min(HOST_W, f.w() - 40), h = Math.min(HOST_H, f.h() - 40), x = f.cx() - w / 2, y = (f.t() + f.b() - h) / 2, split = x + LEFT_W;
        window(x, y, w, h);
        DeckGfx.rect(split, y + 1, 1, h - 2, white(.09));

        float ix = x + PAD, iw = LEFT_W - 2 * PAD + 6, right = ix + iw;
        text(Style.L_TITLE, "Host World", ix, y + 38, WHITE);
        text(Style.L_SUB, v.world, ix, y + 64, iw, TEXT_2);
        dot(ix + 4, y + 90, v.open ? GREEN : AMBER);
        text(Style.L_SUB_B, v.open ? "Open for guests, " + v.guests.size() + " of " + v.max + " are in" : v.again ? "Connecting again\u2026" : "Opening\u2026", ix + 16, y + 90, iw - 16, WHITE);

        float cy = y + 118;
        label("Who may join", ix, cy + 8);
        segments("hw:who", WHO, v.who, ix, cy + 22, iw, 38, v.pickWho);
        float ly = cy + 76;
        for (String s : DeckType.wrap(Style.L_SUB, v.whoLine, iw)) { text(Style.L_SUB, s, ix, ly, MUTED); ly += 17; }
        cy += 128;
        text(Style.L_ROW, "Guests at most", ix, cy, WHITE);
        stepper(v, right, cy, false);
        cy += 34;
        divider(ix, cy, iw);
        cy += 22;
        for (String s : DeckType.wrap(Style.L_SUB, "The world does not pause while you host. It closes for guests when you leave it.", iw)) { text(Style.L_SUB, s, ix, cy, MUTED); cy += 17; }
        button("hw:stop", "Stop hosting", null, ix, y + h - PAD - 42, iw, 42, Look.DANGER, v.stop);

        // the lists
        float lx = split + 16, lw = x + w - 10 - lx, top = y + 60;
        text(Style.L_HEAD, "Players", split + 28, y + 38, WHITE);
        close(v, x + w - PAD, y + 38);
        float start = scroll.begin(lx, top, lw, y + h - 14 - top), ry = start;
        label("In your world", lx + 12, ry + 12);
        ry += 26;
        if (v.guests.isEmpty()) {
            text(Style.L_SUB, "Nobody yet. Invite a friend below.", lx + 12, ry + 14, lw - 24, MUTED);
            ry += 34;
        }
        for (Person p : v.guests) { person("g", p, lx, ry, lw - 8); ry += ROW; }
        ry += 12;
        label("Friends online", lx + 12, ry + 12);
        ry += 26;
        if (v.friends.isEmpty()) {
            text(Style.L_SUB, "None of your friends is online right now.", lx + 12, ry + 14, lw - 24, MUTED);
            ry += 34;
        }
        for (Person p : v.friends) { person("f", p, lx, ry, lw - 8); ry += ROW; }
        scroll.end(ry - start + 6);
    }

    private void person(String list, Person p, float x, float y, float w) {
        if (!scroll.sees(y, ROW)) return;
        String id = "hw:" + list + p.uuid();
        float hv = hover(id), cy = y + ROW / 2, right = x + w - 12;
        if (hv > 0) DeckGfx.box(x, y + 2, w, ROW - 4, 14, DeckControls.solid(white(.05 * hv)), 0, 0);
        DeckHits.add(id, x, y, w, ROW, Cursor.ARROW, null);
        roundFace(p.skin(), p.name(), x + 12 + 19, cy, 38, p.here() ? GREEN : AMBER, 0);
        if (p.button() != null) {
            float bw = Math.max(76, buttonW(p.button(), null));
            boolean guest = list.equals("g");
            button(id + "b", p.button(), null, right - bw, cy - 16, bw, 32, guest || p.press() == null ? Look.GLASS : Look.PRIMARY,
                    p.press() == null ? null : !guest ? p.press() : () -> ask("Remove " + p.name() + "?", "They leave your world and can't come back until you invite them.", "Remove", true, p.press()));
            right -= bw + 12;
        }
        float tx = x + 12 + 38 + 14;
        text(Style.L_ROW, p.name(), tx, cy - 9, right - tx, WHITE);
        text(Style.L_SUB, p.line(), tx, cy + 10, right - tx, TEXT_2);
    }

    // ------------------------------------------------------------------ on the way to a friend's world

    /** {@code wrong} "" = still connecting. {@code again} null = no second try. */
    public static void connecting(SkinTextures skin, String name, String wrong, Runnable back, Runnable again, float age) { connecting(skin, name, "world", wrong, back, again, age); }

    /** {@code what} = what of theirs: "world" or "Lobby". */
    public static void connecting(SkinTextures skin, String name, String what, String wrong, Runnable back, Runnable again, float age) {
        DeckHits.begin();
        Frame f = LobbyKit.frame(age);
        boolean bad = !wrong.isEmpty();
        float w = 440, tw = w - 2 * PAD - 66;
        List<String> lines = DeckType.wrap(Style.L_SUB, bad ? wrong : "Through the Krovex " + (what.equals("world") ? "world " : "") + "server. This takes a few seconds.", tw);
        float h = 28 + Math.max(50, 30 + lines.size() * 17) + 24 + 40 + 26, x = f.cx() - w / 2, y = (f.t() + f.b() - h) / 2, in = DeckAnim.reduced() ? 1 : DeckAnim.out(Math.clamp(age / .3f, 0, 1));
        DeckGfx.pushAlpha(in);
        DeckGfx.pushOffset(0, 10 * (1 - in));
        try {
            window(x, y, w, h);
            float fx = x + PAD + 25, fy = y + 28 + 25, tx = x + PAD + 66;
            roundFace(skin, name, fx, fy, 50, 0, 0);
            if (!bad) for (int i = 0; i < 12; i++) {                          // dots that run round the face
                double a = Math.toRadians(i * 30 - 90);
                double lit = DeckAnim.reduced() ? .4 : Math.pow(1 - ((age * 12 - i) % 12 + 12) % 12 / 12, 2);
                DeckGfx.box(fx + (float) Math.cos(a) * 32 - 2, fy + (float) Math.sin(a) * 32 - 2, 4, 4, 2, DeckControls.solid(accent(.12 + .88 * lit)), 0, 0);
            }
            text(Style.L_HEAD, (bad ? "Could not join " : "Connecting to ") + name + "'s " + what, tx, y + 28 + 14, tw, WHITE);
            float ly = y + 28 + 38;
            for (String s : lines) { text(Style.L_SUB, s, tx, ly, bad ? 0xFFFCA5A5 : TEXT_2); ly += 17; }
            float by = y + h - 26 - 40, iw = w - 2 * PAD, bw = again == null ? iw : (iw - 10) / 2;
            button("wj:back", bad ? "Back" : "Cancel", null, x + PAD, by, bw, 40, Look.GLASS, back);
            if (again != null) button("wj:again", "Try again", null, x + PAD + bw + 10, by, bw, 40, Look.PRIMARY, again);
        } finally {
            DeckGfx.popOffset();
            DeckGfx.popAlpha();
        }
        overlays(f);
        DeckHits.applyCursor();
    }
}
