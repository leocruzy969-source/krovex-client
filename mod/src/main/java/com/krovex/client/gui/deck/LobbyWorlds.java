package com.krovex.client.gui.deck;

import com.krovex.client.gui.deck.DeckGfx.Grad;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.gui.deck.LobbyGames.World;
import com.krovex.client.lobby.LobbyStage;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** All singleplayer worlds: search, create, play, edit, back up, re-create, delete; the chosen one's details on the right. */
final class LobbyWorlds implements LobbyPage {
    private static final int ENTER = 257, PAD_ENTER = 335, DELETE = 261, F5 = 294;
    private static final float PIC_H = 104, CARD_H = PIC_H + 72;

    private final DeckLine search = new DeckLine(64);
    private final LobbyTiles cards = new LobbyTiles();
    private boolean searching;
    private List<World> visible = List.of();
    private List<String> ids = List.of();

    @Override public LobbyStage.View view() { return LobbyStage.View.PAGE; }
    @Override public boolean bar() { return true; }

    @Override public void show(boolean on) {
        searching = false;
        if (on) { search.set(""); cards.scroll.top(); }
    }

    @Override public void draw(LobbyKit.Frame f) {
        collect();
        LobbyKit.panel(f.mainX(), f.mainY(), f.mainW(), f.mainH());
        head(f);
        list(f);
        side(f);
    }

    private void collect() {
        String q = search.text().trim().toLowerCase(Locale.ROOT);
        visible = LobbyGames.worlds().stream().filter(w -> q.isEmpty() || w.name().toLowerCase(Locale.ROOT).contains(q) || w.id().toLowerCase(Locale.ROOT).contains(q)).toList();
        List<String> names = new ArrayList<>();
        for (World w : visible) {
            names.add("wo:" + w.id());
            if (LobbyPlay.picked(w)) cards.chosen = "wo:" + w.id();
        }
        ids = names;
    }

    private World chosen() {
        int i = ids.indexOf(cards.chosen);
        return i < 0 ? null : visible.get(i);
    }

    private void pick(int i) {
        cards.choose(ids.get(i));
        LobbyPlay.pick(visible.get(i));
    }

    // ------------------------------------------------------------------ the panel

    private void head(LobbyKit.Frame f) {
        float x = f.mainX(), y = f.mainY(), r = x + f.mainW() - LobbyTiles.PAD;
        float end = LobbyKit.title("wo-back", "Worlds", x + 26, y + 36, () -> { if (!back()) LobbyShell.get().go(LobbyShell.PLAY); });
        float cw = LobbyKit.buttonW("Create world", LobbyKit.I_PLUS), sx = end + 24;
        LobbyKit.button("wo-new", "Create world", LobbyKit.I_PLUS, r - cw, y + 18, cw, 36, LobbyKit.Look.PRIMARY, LobbySaves::create);
        LobbyKit.icon("wo-refresh", LobbyKit.I_REFRESH, r - cw - 28, y + 36, 32, "Refresh", false, 0, LobbySaves::load);
        LobbyKit.field("wo-search", search, "Search worlds", LobbyKit.I_SEARCH, sx, y + 18, Math.min(320, r - cw - 56 - sx), 36, searching || !search.text().isEmpty(), () -> searching = true);
    }

    private void list(LobbyKit.Frame f) {
        float x = f.mainX() + LobbyTiles.PAD, w = f.mainW() - 2 * LobbyTiles.PAD, y = f.mainY() + 70, h = f.mainY() + f.mainH() - y - 1;
        float top = cards.scroll.begin(x - 8, y, w + 20, h), cy = top + 4;
        cards.cols = LobbyTiles.columns(w);
        float cw = (w - (cards.cols - 1) * LobbyTiles.GAP) / cards.cols;
        for (int i = 0; i < visible.size(); i++) {
            int col = i % cards.cols;
            if (i > 0 && col == 0) cy += CARD_H + LobbyTiles.GAP;
            if (ids.get(i).equals(cards.chosen)) cards.follow(top, cy, CARD_H, x, y, h);
            if (!cards.scroll.sees(cy - 20, CARD_H + 40)) continue;
            LobbyTiles.pushEnter(f.age(), i);
            card(i, x + col * (cw + LobbyTiles.GAP), cy, cw);
            DeckGfx.popAlpha();
        }
        if (!visible.isEmpty()) cy += CARD_H;
        else if (LobbyGames.worldsLoaded()) empty(x + w / 2, y + h * .46f, Math.min(340, w));
        cards.scroll.end(cy - top + 18);
    }

    private void empty(float cx, float cy, float w) {
        if (!search.text().isBlank()) LobbyKit.empty(LobbyKit.I_SEARCH, "Nothing found", "No world matches \"" + search.text().trim() + "\".", cx, cy, w);
        else if (LobbySaves.problem != null) LobbyKit.empty(LobbyKit.I_WORLD, "Couldn't read your worlds", LobbySaves.problem, cx, cy, w);
        else {
            LobbyKit.empty(LobbyKit.I_WORLD, "No worlds yet", "Create your first one.", cx, cy, w);
            float bw = LobbyKit.buttonW("Create world", LobbyKit.I_PLUS);
            LobbyKit.button("wo-new2", "Create world", LobbyKit.I_PLUS, cx - bw / 2, cy + 56, bw, 36, LobbyKit.Look.PRIMARY, LobbySaves::create);
        }
    }

    private void card(int i, float x, float y, float w) {
        World o = visible.get(i);
        LobbySaves.Detail d = LobbySaves.detail(o);
        String id = ids.get(i), more = id + "#more";
        float hv = LobbyKit.ease(id + "#in", DeckHits.isTop(id) || DeckHits.isTop(more), 150);
        boolean on = id.equals(cards.chosen);
        LobbyKit.card(x, y, w, CARD_H, 14, hv, on);
        DeckHits.add(id, x, y, w, CARD_H, Cursor.HAND, () -> {
            boolean twice = cards.twice(id);
            int at = ids.indexOf(id);
            if (at < 0) return;
            pick(at);
            if (twice) LobbyGames.play(visible.get(at));
        });
        if (!o.canPlay()) DeckGfx.pushAlpha(.5f);
        picture(o, d, x + 7, y + 7, w - 14, PIC_H, 9);
        if (!o.canPlay()) DeckGfx.popAlpha();
        LobbyKit.icon(more, LobbyKit.I_MORE, x + w - 21, y + PIC_H + 29, 28, null, false, 0, () -> LobbyKit.menu(x + w - 6, y + PIC_H + 46, menu(o)));
        float room = w - 14 - 40;
        LobbyKit.text(Style.L_ROW, o.name(), x + 14, y + PIC_H + 27, room, LobbyKit.WHITE);
        boolean warn = !d.note().isEmpty();
        String played = o.lastPlayed() > 0 ? LobbySaves.ago(System.currentTimeMillis() - o.lastPlayed()) : "Never played";
        String line = warn ? d.note() : d.mode() + (d.version().isEmpty() ? "" : " \u00b7 " + d.version()) + " \u00b7 " + played;
        LobbyKit.text(Style.L_SUB, line, x + 14, y + PIC_H + 47, w - 28 - (warn ? 0 : 6), warn ? LobbyKit.AMBER : LobbyKit.MUTED);
    }

    /** The world's picture, or a quiet landscape where it has none. */
    private static void picture(World o, LobbySaves.Detail d, float x, float y, float w, float h, float r) {
        if (o.icon() != null && LobbyPics.draw("world|" + d.iconKey(), () -> soft(o.icon()), x, y, w, h, r)) return;
        DeckGfx.box(x, y, w, h, r, Grad.of(160, LobbyKit.accent(.34), 0xFF161A2A), 0, 0);
        DeckGfx.icon(LobbyKit.I_WORLD, x + w / 2 - 17, y + h / 2 - 17, 34, 1.5f, LobbyKit.white(.55));
    }

    /** Minecraft saves 64 x 64 pictures: made bigger smoothly here, so a wide card does not show blocks. */
    private static LobbyPics.Px soft(Path icon) throws java.io.IOException {
        LobbyPics.Px p = LobbyPics.png(Files.newInputStream(icon));
        if (p == null || p.w() >= 320) return p;
        int k = Math.max(1, 512 / p.w()), w = p.w() * k, h = p.h() * k;
        BufferedImage from = new BufferedImage(p.w(), p.h(), BufferedImage.TYPE_INT_ARGB), to = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        from.setRGB(0, 0, p.w(), p.h(), p.argb(), 0, p.w());
        Graphics2D g = to.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(from, 0, 0, w, h, null);
        g.dispose();
        return new LobbyPics.Px(w, h, to.getRGB(0, 0, w, h, null, 0, w));
    }

    private List<LobbyKit.Entry> menu(World o) {
        LobbySaves.Detail d = LobbySaves.detail(o);
        List<LobbyKit.Entry> m = new ArrayList<>();
        if (o.canPlay()) m.add(new LobbyKit.Entry("Play", LobbyKit.I_PLAY, false, () -> LobbyGames.play(o)));
        if (d.canEdit()) {
            m.add(new LobbyKit.Entry("Edit or rename", LobbyKit.I_EDIT, false, () -> LobbySaves.edit(o)));
            m.add(new LobbyKit.Entry("Make a backup", LobbyKit.I_COPY, false, () -> LobbySaves.backup(o)));
        }
        if (d.canRecreate()) m.add(new LobbyKit.Entry("Re-create", LobbyKit.I_REFRESH, false, () -> LobbySaves.recreate(o)));
        m.add(new LobbyKit.Entry("Open folder", LobbyKit.I_FOLDER, false, () -> LobbySaves.openFolder(o)));
        if (d.canDelete()) m.add(new LobbyKit.Entry("Delete", LobbyKit.I_TRASH, true, () -> delete(o)));
        return m;
    }

    private static void delete(World o) {
        if (!LobbySaves.detail(o).canDelete()) return;
        LobbyKit.ask("Delete " + o.name() + "?", "The world is gone for good. It does not go to the recycle bin.", "Delete", true, () -> LobbySaves.delete(o));
    }

    // ------------------------------------------------------------------ the chosen world (right column)

    private void side(LobbyKit.Frame f) {
        float x = f.sideX(), y = f.sideY(), w = f.sideW(), h = f.sideH(), ix = x + 20, iw = w - 40;
        LobbyKit.panel(x, y, w, h);
        World o = chosen();
        if (o == null) {
            LobbyKit.empty(LobbyKit.I_WORLD, "No world chosen", "Click a world to see it here.", x + w / 2, y + h / 2 + 6, w - 60);
            return;
        }
        LobbySaves.Detail d = LobbySaves.detail(o);
        float pic = Math.min(150, h - 278);
        picture(o, d, x + 12, y + 12, w - 24, pic, 12);
        float cy = y + 12 + pic + 26;
        LobbyKit.text(Style.L_HEAD, o.name(), ix, cy, iw, LobbyKit.WHITE);
        cy += 22;
        LobbyKit.text(Style.L_SUB, d.note().isEmpty() ? o.lastPlayed() > 0 ? "Played " + LobbySaves.ago(System.currentTimeMillis() - o.lastPlayed()) : "Never played" : d.note(), ix, cy, iw, d.note().isEmpty() ? LobbyKit.MUTED : LobbyKit.AMBER);
        cy += 27;
        cy = fact("Mode", d.mode(), ix, cy, iw);
        cy = fact("Difficulty", d.difficulty(), ix, cy, iw);
        cy = fact("Cheats", d.mode().isEmpty() ? "" : d.cheats() ? "On" : "Off", ix, cy, iw);
        cy = fact("Version", d.version(), ix, cy, iw);
        fact("Size", LobbySaves.size(o), ix, cy, iw);
        float by = y + h - 16 - 34, bw = (iw - 8) / 2;
        LobbyKit.button("wo-edit", "Edit", LobbyKit.I_EDIT, ix, by, bw, 34, LobbyKit.Look.GLASS, d.canEdit() ? () -> LobbySaves.edit(o) : null);
        LobbyKit.button("wo-folder", "Folder", LobbyKit.I_FOLDER, ix + bw + 8, by, bw, 34, LobbyKit.Look.GLASS, () -> LobbySaves.openFolder(o));
    }

    private static float fact(String name, String value, float x, float cy, float w) {
        if (value.isEmpty()) return cy;
        LobbyKit.text(Style.L_SUB, name, x, cy, LobbyKit.MUTED);
        String v = LobbyKit.fit(Style.L_SUB_B, value, w - 90);
        DeckType.drawRight(Style.L_SUB_B, v, x + w, cy, LobbyKit.WHITE);
        return cy + 24;
    }

    // ------------------------------------------------------------------ keys

    @Override public boolean key(KeyInput in) {
        if (LobbyKit.blocked()) return false;
        int to = cards.arrow(in.key(), ids);
        if (to >= 0) { pick(to); return true; }
        World o = chosen();
        if (in.key() == ENTER || in.key() == PAD_ENTER) {
            if (o != null) LobbyGames.play(o);
            return o != null;
        }
        if (in.key() == DELETE && !typing()) {                         // not while somebody searches
            if (o != null) delete(o);
            return o != null;
        }
        if (in.key() == F5) { LobbySaves.load(); return true; }
        String was = search.text();
        boolean used = search.key(in);
        if (!was.equals(search.text())) cards.scroll.top();
        return used;
    }

    @Override public boolean typing() { return searching || !search.text().isEmpty(); }

    @Override public boolean chr(CharInput in) {
        if (LobbyKit.blocked()) return false;
        search.type(in.asString());
        cards.scroll.top();
        return true;
    }

    @Override public boolean wheel(float mx, float my, float amount) { return cards.scroll.wheel(mx, my, amount); }

    @Override public boolean back() {
        if (search.text().isEmpty()) return false;
        search.set("");
        return true;
    }
}
