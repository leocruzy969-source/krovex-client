package com.krovex.client.gui.deck;

import com.krovex.client.features.Emotes;
import com.krovex.client.features.FriendChat;
import com.krovex.client.features.Friends;
import com.krovex.client.features.Party;
import com.krovex.client.features.Privacy;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.gui.deck.LobbyKit.Entry;
import com.krovex.client.gui.deck.LobbyKit.Frame;
import com.krovex.client.gui.deck.LobbyKit.Look;
import com.krovex.client.gui.kx.screens.KxAccountsScreen;
import com.krovex.client.lobby.LobbyPeople;
import com.krovex.client.lobby.LobbyPeople.Person;
import com.krovex.client.lobby.LobbyStage;
import com.krovex.client.lobby.LobbyStage.Tag;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Play view: the names over the people in the lobby, the words of things and effects, what a click on somebody offers, and the
 * line for an empty lobby. A name stands free in the scene: white with a soft shadow, a short accent line and what they do below.
 */
final class LobbyPlates {
    private LobbyPlates() {}

    private static final String ID = "lb:p:", FIGURE = "lb:who";
    /** The spot under the mouse while it is on a thing one can use: only for the hand cursor, the press goes on to the scene. */
    static final String THING = "lb:thing";
    private static final float NAME_W = 190, LINE_W = 230, STATUS_H = 16, YOU_W = 332;

    static boolean isPlate(String id) { return id.startsWith(ID) || id.equals(FIGURE) || id.equals(THING); }

    /** The name's middle and its bottom edge; {@code status} = how much of the lower line shows, {@code a} = 0..1 visible. */
    private record Plate(Person who, Style st, float cx, float y, float w, float h, float nameW, float status, float hv, float a) {
        float x() { return cx - w / 2; }
    }

    /** Who stands far away now, with some room between coming and going, so a name never flickers between two sizes. */
    private static final Set<UUID> FAR = new HashSet<>();

    /** {@code left right} = the part of the window where the scene is free (right of the rail, left of an open drawer). */
    static void draw(LobbyShell shell, Frame f, LobbyState s, float left, float right) {
        // the figure under the mouse is clickable too: a small rect that travels with the mouse, below everything else
        // in a game a press on somebody belongs to the scene: one runs after them or throws, no menu opens
        boolean game = LobbyMatchHud.running();
        if (s.over != null && !game) {
            Person who = s.over;
            DeckHits.add(FIGURE, DeckGfx.mouseX() - 24, DeckGfx.mouseY() - 24, 48, 48, Cursor.HAND, () -> shell.whenLifted(() -> pick(shell, who)));
        }
        else if (s.thing) DeckHits.add(THING, DeckGfx.mouseX() - 24, DeckGfx.mouseY() - 24, 48, 48, Cursor.HAND, shell::scene);
        // near ones keep their place, far ones move up when they would cover each other
        List<Plate> done = new ArrayList<>();
        for (int i = s.tags.size() - 1; i >= 0 && done.size() < 16; i--) {
            Plate p = place(f, s, s.tags.get(i), left, right, done);
            if (p != null) done.add(p);
        }
        for (int i = done.size() - 1; i >= 0; i--) plate(shell, done.get(i), game);
        for (LobbyStage.Word w : s.words) {
            float cx = designX(w.x()), tw = DeckType.width(Style.L_ROW, w.text());
            DeckGfx.pushAlpha(w.alpha() * inside(cx, left, right));
            shadowed(Style.L_ROW, w.text(), snapX(within(cx, tw, left, right) - tw / 2), snapY(designY(w.y())), w.argb());
            DeckGfx.popAlpha();
        }
        if (s.scene && s.tags.size() == 1 && !LobbyTogether.showing() && !shell.social() && !shell.chooser()) alone(shell, f, s);
    }

    private static Plate place(Frame f, LobbyState s, Tag t, float left, float right, List<Plate> done) {
        Person p = t.person();
        float cx = designX(t.x()), a = t.alpha() * inside(cx, left, right);
        if (a <= .01f) return null;
        String id = ID + p.uuid();
        if (t.distance() > (FAR.contains(p.uuid()) ? 8.6f : 9.4f)) FAR.add(p.uuid()); else FAR.remove(p.uuid());
        boolean far = FAR.contains(p.uuid()), over = DeckHits.isTop(id) || s.over != null && s.over.uuid().equals(p.uuid()) && DeckHits.isTop(FIGURE);
        float hv = LobbyKit.ease(id + "#h", over, 160), status = LobbyKit.ease(id + "#s", over || !far, 200);
        Style st = far ? Style.L_SUB_B : Style.L_PLATE;
        float nameW = markW(p, st) + Math.min(NAME_W, DeckType.width(st, p.name()));
        float w = Math.max(nameW, status > .02f ? Math.min(LINE_W, DeckType.width(Style.L_SUB, p.line())) : 0), h = (far ? 23 : 27) + STATUS_H * status;
        cx = within(cx, w, left, right);
        float bottom = designY(t.y()) - 7, up = 0;
        for (int k = 0; k < done.size(); k++) {
            Plate o = done.get(k);
            float y = bottom - up;
            if (Math.abs(cx - o.cx) < (w + o.w) / 2 + 10 && y > o.y - o.h - 5 && y - h < o.y + 5) { up = bottom - (o.y - o.h - 6); k = -1; }
        }
        // moving out of somebody's way is soft, the walk of the figure itself is followed at once
        float y = bottom - DeckAnim.smooth(id + "#up", up).to(up, 240);
        return new Plate(p, st, cx, Math.max(y, f.t() + LobbyKit.TOP + h), w, h, nameW, status, hv, a);
    }

    /** 1 where the scene is free, 0 a bit behind an edge: a name fades away behind the drawer instead of lying on it. */
    private static float inside(float x, float left, float right) { return Math.clamp(1 + Math.min(x - left, right - x) / 26, 0, 1); }

    /** The middle of something {@code w} wide, moved so that it lies in the free part. */
    private static float within(float cx, float w, float left, float right) { return Math.max(left + w / 2, Math.min(cx, right - w / 2)); }

    static final String CROWN = "M4.500 19.500h15l1.800-12-5.300 4-4-7-4 7-5.300-4z";
    /** How far the shadow of free text reaches, and its colour. */
    private static final float BLUR = 8;
    private static final int SHADOW = 0xF205060C;

    private static float markH(Style st) { return st == Style.L_PLATE ? 11 : 9; }
    /** The crown or K in front of a name, with the gap behind it. */
    private static float markW(Person p, Style st) { float h = markH(st); return p.leader() ? h * 1.45f + 6 : h * DeckMenuScreen.LOGO_W / DeckMenuScreen.LOGO_H + 6; }

    private static void plate(LobbyShell shell, Plate p, boolean game) {
        Person who = p.who;
        float top = snapY(p.y - p.h), x = snapX(p.cx - p.nameW / 2), nameY = top + (p.st == Style.L_PLATE ? 10 : 8), lineY = top + p.h - STATUS_H * p.status - 4;
        DeckGfx.pushAlpha(p.a);
        float mh = markH(p.st);
        if (who.leader()) {
            float size = mh * 1.45f;
            DeckGfx.iconFilled(CROWN, x, nameY - size / 2 + 1, size, 0x8005060C);
            DeckGfx.iconFilled(CROWN, x, nameY - size / 2, size, LobbyKit.AMBER);
        } else {
            float s = DeckGfx.s(), mw = mh * DeckMenuScreen.LOGO_W / DeckMenuScreen.LOGO_H;
            int pad = Math.round(BLUR * s), w = Math.round(mw * s), h = Math.round(mh * s);
            DeckGfx.image("lobby-shadow|K" + w, x - pad / s, nameY - mh / 2 + 1 - pad / s, (w + 2 * pad) / s, (h + 2 * pad) / s, SHADOW, false, (iw, ih) -> blurred(DeckMenuScreen.kLogo(w, h), w, h, pad, iw, ih));
            DeckPauseKit.logo(x, nameY, mh);
        }
        shadowed(p.st, LobbyKit.fit(p.st, who.name(), NAME_W), x + markW(who, p.st), nameY, LobbyKit.WHITE);

        float lw = (p.st == Style.L_PLATE ? 20 : 14) + (p.nameW - 20) * p.hv, lx = snapX(p.cx - lw / 2);
        DeckGfx.shadow(lx, lineY, lw, 2, 1, 0, 1, 6, 0xCC05060C);
        DeckGfx.rect(lx, lineY, lw, 2, DeckTheme.lerp(LobbyKit.accent(), LobbyKit.WHITE, .22f));
        if (p.status > .02f) {
            String line = LobbyKit.fit(Style.L_SUB, who.line(), LINE_W);
            DeckGfx.pushAlpha(p.status);
            shadowed(Style.L_SUB, line, snapX(p.cx - DeckType.width(Style.L_SUB, line) / 2), top + p.h - 7, DeckTheme.lerp(0xFFE9EAF2, LobbyKit.WHITE, p.hv));
            DeckGfx.popAlpha();
        }
        DeckGfx.popAlpha();
        if (!game) DeckHits.add(ID + who.uuid(), p.x() - 6, p.y - p.h - 2, p.w + 12, p.h + 5, Cursor.HAND, () -> shell.whenLifted(() -> pick(shell, who)));
    }

    // ------------------------------------------------------------------ free text over the scene

    private static float designX(float px) { return (px - DeckGfx.physX(0)) / DeckGfx.s(); }
    private static float designY(float px) { return (px - DeckGfx.physY(0)) / DeckGfx.s(); }
    /** On a whole pixel, so the parts of a name do not shake against each other while the camera moves. */
    private static float snapX(float x) { return designX(Math.round(DeckGfx.physX(x))); }
    private static float snapY(float y) { return designY(Math.round(DeckGfx.physY(y))); }

    /** Text without a box: a blurred dark copy of the letters below it keeps it readable on snow and on night. */
    private static void shadowed(Style st, String text, float x, float cy, int argb) {
        String t = DeckType.prep(st, text);
        float s = DeckGfx.s(), sq = DeckType.quantise(s);
        String key = DeckType.imageKey(st, t, sq);
        DeckType.Raster r = DeckType.raster(key, st, t, sq);
        if (r.w() > 0 && r.h() > 0) {
            int pad = Math.round(BLUR * sq);
            DeckGfx.image("lobby-shadow|" + key, x - (r.originX() + pad) / s, DeckType.baselineFor(st, cy) + 1 - (r.baseRow() + pad) / s, (r.w() + 2 * pad) / s, (r.h() + 2 * pad) / s,
                    DeckTheme.a(SHADOW, (SHADOW >>> 24) / 255.0 * (argb >>> 24) / 255), false, (w, h) -> blurred(DeckType.rasterise(r, r.w(), r.h()), r.w(), r.h(), pad, w, h));
        }
        DeckType.draw(st, text, x, cy, argb);
    }

    /** The shape of this picture, blurred, on a canvas with {@code pad} pixels around it. */
    private static int[] blurred(int[] ink, int inkW, int inkH, int pad, int w, int h) {
        int[] out = new int[w * h];
        float[] a = new float[w * h], b = new float[w * h];
        for (int y = 0; y < inkH; y++)
            for (int x = 0; x < inkW; x++) if (x + pad < w && y + pad < h) a[(y + pad) * w + x + pad] = (ink[y * inkW + x] >>> 24) / 255f;
        int half = Math.max(1, Math.round(pad * .28f));            // three passes of a box = a soft round blur that ends inside the padding
        for (int i = 0; i < 3; i++) {
            box(a, b, w, h, 1, w, half);
            box(b, a, h, w, w, 1, half);
        }
        for (int i = 0; i < out.length; i++) out[i] = Math.round(255 * Math.min(1, a[i] * 3.2f)) << 24 | 0xFFFFFF;
        return out;
    }

    /** One pass along lines of {@code n} pixels that are {@code step} apart. */
    private static void box(float[] from, float[] to, int n, int lines, int step, int next, int half) {
        for (int l = 0; l < lines; l++) {
            int at = l * next;
            float sum = 0;
            for (int i = 0; i < Math.min(half, n); i++) sum += from[at + i * step];
            for (int i = 0; i < n; i++) {
                if (i + half < n) sum += from[at + (i + half) * step];
                to[at + i * step] = sum / (2 * half + 1);
                if (i - half >= 0) sum -= from[at + (i - half) * step];
            }
        }
    }

    /** Nobody else is here: how to change that. */
    private static void alone(LobbyShell shell, Frame f, LobbyState s) {
        String text = s.friendsOn ? "Friends who are online stand here with you" : "Turn on Friends and they stand here with you", label = s.friendsOn ? "Add friends" : "Open Social";
        float tw = DeckType.width(Style.L_SUB, text), bw = LobbyKit.buttonW(label, LobbyKit.I_PERSON_ADD), w = tw + bw + 36;
        float x = f.bar().x(), y = f.bar().y() - 54;
        LobbyKit.panel(x, y, w, 42, 21);
        DeckHits.add("lb:alone", x, y, w, 42, Cursor.ARROW, null);
        DeckType.draw(Style.L_SUB, text, x + 18, y + 21, LobbyKit.TEXT_2);
        LobbyKit.button("lb:addfriends", label, LobbyKit.I_PERSON_ADD, x + w - bw - 8, y + 7, bw, 28, Look.GLASS, () -> shell.social(true));
    }

    // ------------------------------------------------------------------ a click on somebody

    /** Opens what belongs to this person beside them, so one still sees them wave. */
    private static void pick(LobbyShell shell, Person p) {
        if (p.you()) {
            LobbyStage.get().people().poke();
            float[] at = beside(shell, p, YOU_W);
            shell.pop(LobbyShell.Pop.YOU, at[0], at[1]);
            return;
        }
        List<Entry> l = entries(shell, p);
        float w = 170;
        for (Entry e : l) w = Math.max(w, DeckType.width(Style.L_ROW, e.label()) + 62);     // as wide as LobbyKit draws it
        float[] at = beside(shell, p, w);
        LobbyKit.menu(at[0] + w, at[1] + 8, l);
    }

    /** The upper left corner for a panel of this width right of the person, or left of them where that has no room. */
    private static float[] beside(LobbyShell shell, Person p, float w) {
        float x = DeckGfx.mouseX(), y = DeckGfx.mouseY(), half = 40;
        Frame f = LobbyKit.frame(0);
        for (Tag t : LobbyStage.get().tags()) if (t.person().uuid().equals(p.uuid())) {
            x = designX(t.x());
            y = designY(t.y());
            half = Math.clamp(f.h() * .62f / Math.max(1, t.distance()), 24, 150);           // about how wide the figure is there
        }
        float right = x + half + 14, left = x - half - 14 - w;
        return new float[] {right + w <= shell.right() || left < shell.left() ? right : left, y - 24};
    }

    private static List<Entry> entries(LobbyShell shell, Person p) {
        String id = p.uuid().toString().replace("-", "");
        Friends.Friend f = Friends.friend(id);
        LobbyPeople people = LobbyStage.get().people();
        List<Entry> l = new ArrayList<>();
        int dance = people.danceOf(p.uuid());
        if (dance >= 0) l.add(new Entry("Dance along", LobbyKit.I_SMILE, false, () -> people.emote(dance)));
        l.add(new Entry("Wave", LobbyKit.I_WAVE, false, () -> people.greet(p.uuid(), false)));
        if (people.near(p.uuid(), 4)) l.add(new Entry("High five", LobbyKit.I_SMILE, false, () -> people.greet(p.uuid(), true)));
        if (f != null) l.add(new Entry("Message", LobbyKit.I_CHAT, false, () -> shell.message(p.uuid())));
        String join = f == null ? "" : FriendChat.joinOf(f);
        if (!join.isEmpty()) l.add(new Entry("Join", LobbyKit.I_PLAY, false, () -> FriendChat.askJoin(join, f.name(), com.krovex.client.features.FriendWorld.invited(f.uuid()))));
        if (Party.leading() && Party.with(id)) l.add(new Entry("Remove from the party", LobbyKit.I_CLOSE, false, () -> LobbySocial.askRemove(p.name(), () -> Party.kick(id))));
        else if (Party.with(id) || Party.isMember(p.uuid())) l.add(new Entry("Leave party", LobbyKit.I_CLOSE, false, Party::leave));
        else if (Party.invitedBy(id)) l.add(new Entry("Join their party", LobbyKit.I_PEOPLE, false, () -> Party.accept(id)));
        else if (f != null && Party.leader().isEmpty())
            l.add(new Entry(Party.invited(id) ? "Invite again" : "Invite to party", LobbyKit.I_PEOPLE, false, () -> Party.invite(id, p.name())));
        LobbyTogether.entries(l, id, p.name(), f != null && f.mutual(), f != null && f.online());
        if (f != null) l.add(new Entry("Profile", LobbyKit.I_PERSON, false, () -> shell.profile(p.uuid())));
        else {                                                     // somebody of the party who is not on your list
            l.add(new Entry("Add friend", LobbyKit.I_PERSON_ADD, false, () -> LobbyNotes.request(id, p.name())));
            l.add(new Entry("Block", LobbyKit.I_BLOCK, true, () -> LobbySocial.askBlock(p.name(), null, () -> { Privacy.block(id, p.name()); LobbyNotes.changed(); })));
        }
        return l;
    }

    /** Your own panel beside your figure: who you are, the way to the wardrobe, the skins and the accounts, and every emote. */
    static void you(LobbyShell shell, Frame f, LobbyState s, float px, float py) {
        float w = YOU_W, pad = 14, in = w - 2 * pad, gap = 6, cw = (in - 2 * gap) / 3, rowH = 32;
        int rows = (Emotes.count() + 2) / 3;
        float h = 62 + 60 + 34 + rows * rowH - gap + pad;
        float x = Math.clamp(px, f.l() + 8, f.r() - 8 - w), y = Math.max(f.t() + LobbyKit.TOP, Math.min(py, f.bar().y() - 10 - h));
        LobbyKit.sheet(x, y, w, h, 20);
        DeckHits.add("lb:you", x, y, w, h, Cursor.ARROW, null);
        LobbyKit.roundFace(s.skin, s.name, x + pad + 18, y + 32, 36, s.online ? LobbyKit.GREEN : LobbyKit.MUTED, 0);
        LobbyKit.text(Style.L_HEAD, s.name, x + pad + 48, y + 24, in - 86, LobbyKit.WHITE);
        LobbyKit.text(Style.L_SUB, s.online ? "This is you" : "This is you (offline)", x + pad + 48, y + 42, in - 86, LobbyKit.MUTED);
        LobbyKit.icon("lb:youX", LobbyKit.I_CLOSE, x + w - pad - 13, y + 32, 30, null, false, 0, shell::close);

        String[] words = {"Wardrobe", "Skins", "Accounts"}, icons = {LobbyKit.I_CAPE, LobbyKit.I_PERSON, LobbyKit.I_PEOPLE};
        Runnable[] go = {() -> shell.go(LobbyShell.WARDROBE), shell::skins, () -> { shell.close(); shell.screen(new KxAccountsScreen(shell.title())); }};
        float cy = y + 62;
        for (int i = 0; i < 3; i++) {
            String id = "lb:you" + i;
            float bx = x + pad + i * (cw + gap), hv = LobbyKit.hover(id);
            LobbyKit.card(bx, cy, cw, 52, 13, hv, false);
            DeckGfx.icon(icons[i], bx + cw / 2 - 9, cy + 9, 18, 1.9f, LobbyKit.WHITE);
            DeckType.drawCentre(Style.L_SUB_B, words[i], bx + cw / 2, cy + 38, DeckTheme.lerp(LobbyKit.TEXT_2, LobbyKit.WHITE, hv));
            DeckHits.add(id, bx, cy, cw, 52, Cursor.HAND, go[i]);
        }
        cy += 60;
        DeckType.draw(Style.L_SUB_B, "Emotes", x + pad + 2, cy + 16, LobbyKit.WHITE);
        cy += 32;
        for (int i = 0; i < Emotes.count(); i++) {
            int k = i;
            String id = "lb:em" + i;
            float bx = x + pad + i % 3 * (cw + gap), by = cy + i / 3 * rowH, hv = LobbyKit.hover(id);
            DeckGfx.box(bx, by, cw, rowH - gap, 8, DeckControls.solid(LobbyKit.white(.06 + .10 * hv)), LobbyKit.white(.08 * hv), 0);
            DeckType.drawCentre(Style.L_SUB, LobbyKit.fit(Style.L_SUB, Emotes.NAMES[i], cw - 10), bx + cw / 2, by + (rowH - gap) / 2, DeckTheme.lerp(LobbyKit.TEXT_2, LobbyKit.WHITE, hv));
            DeckHits.add(id, bx, by, cw, rowH - gap, Cursor.HAND, () -> LobbyStage.get().people().emote(k));
        }
    }
}
