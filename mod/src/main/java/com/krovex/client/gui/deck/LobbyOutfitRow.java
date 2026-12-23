package com.krovex.client.gui.deck;

import static com.krovex.client.gui.deck.LobbyKit.*;

import com.krovex.client.features.Outfits;
import com.krovex.client.features.SavedOutfits;
import com.krovex.client.gui.deck.DeckType.Style;

import java.util.List;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;

/** The saved looks as one row of the shelf, in the Wardrobe and in the Skins window: save what you wear, wear one again, rename, delete. */
final class LobbyOutfitRow {
    private static final float CARD = 158, GAP = 10;

    private final LobbyCloset closet;
    private final Row cards = new Row();
    private final DeckLine name = new DeckLine(SavedOutfits.MAX_NAME);
    /** The outfit that gets a new name, or -1. */
    private int renaming = -1;
    private boolean wasPressed;
    /** The row goes to its last card when it is drawn next. */
    private boolean toEnd;

    LobbyOutfitRow(LobbyCloset closet) { this.closet = closet; }

    void row(Rect r) {
        boolean pressed = closet.pressed();
        if (pressed && !wasPressed && renaming >= 0 && !DeckHits.isTop("wr:name")) rename();      // a click anywhere else ends typing
        wasPressed = pressed;
        List<SavedOutfits.Outfit> all = closet.outfits();
        float step = CARD + GAP, x = cards.begin("wr:out", r.x(), r.y(), r.w(), r.h());
        int worn = saved(all);
        if (cards.sees(x, CARD)) add(all, worn >= 0, x, r);
        for (int i = 0; i < all.size(); i++) {
            float cx = x + (i + 1) * step;
            if (cards.sees(cx, CARD)) outfit(i, all.get(i), i == worn, cx, r);
        }
        if (all.isEmpty()) {
            float tx = x + step + 14, w = Math.min(420, r.r() - tx - 10);
            text(Style.L_HEAD, "No outfits yet", tx, r.cy() - 26, w, WHITE);
            float ty = r.cy() - 2;
            for (String s : DeckType.wrap(Style.L_SUB, "Put on a cape, wings, a hat or a pet, then save the look here to wear it again with one click.", w)) { text(Style.L_SUB, s, tx, ty, MUTED); ty += 17; }
        }
        float content = (all.size() + 1) * step - GAP;
        cards.end(content);
        if (toEnd) cards.show(content - CARD, CARD);
        toEnd = false;
    }

    /** The saved outfit you wear now, or -1. */
    private int saved(List<SavedOutfits.Outfit> all) {
        for (int i = 0; i < all.size(); i++) if (closet.wearing(i)) return i;
        return -1;
    }

    private void add(List<SavedOutfits.Outfit> all, boolean saved, float x, Rect r) {
        boolean full = all.size() >= SavedOutfits.MAX, ready = !saved && !full;
        float hv = ready ? hover("wr:add") : 0, cx = x + CARD / 2;
        LobbyKit.card(x, r.y(), CARD, r.h(), 14, hv, false);
        DeckGfx.pushAlpha(ready ? 1 : .6f);
        tile(cx - 24, r.y() + 34, 48, 24);
        DeckGfx.icon(saved ? I_CHECK : I_PLUS, cx - 11, r.y() + 47, 22, 2, WHITE);
        DeckType.drawCentre(Style.L_SUB_B, saved ? "This look is saved" : full ? "No room left" : "Save this look", cx, r.b() - 58, WHITE);
        DeckType.drawCentre(Style.L_SMALL, full && !saved ? "Delete one first" : all.size() + " of " + SavedOutfits.MAX + " saved", cx, r.b() - 40, MUTED);
        DeckGfx.popAlpha();
        cards.hit("wr:add", x, r.y(), CARD, r.h(), ready ? this::save : null);
    }

    private void outfit(int i, SavedOutfits.Outfit o, boolean on, float x, Rect r) {
        String id = "wr:o" + i;
        LobbyWearing.card(x, r.y(), CARD, r.h(), hover(id), on);
        cards.hit(id, x, r.y(), CARD, r.h(), on ? null : () -> closet.wearOutfit(i));
        LobbyCloset.Me me = closet.me();
        var look = new LobbyCloset.Look(SavedOutfits.capeIndex(o.cape()), o.capeColour(), Outfits.indexOf(Outfits.WING_KEYS, o.wings()), Outfits.indexOf(Outfits.HAT_KEYS, o.hat()),
                Outfits.indexOf(Outfits.PET_KEYS, o.pet()), Outfits.indexOf(Outfits.TRAIL_KEYS, o.trail()), o.sky().isEmpty() ? closet.look().sky() : o.sky());
        float fh = r.h() - 42, fw = fh * .72f;
        LobbyThumbs.person(closet, me == null ? null : me.skin(), me != null && me.slim(), look, 160, x + CARD - 2 - fw, r.y() + 5, fw, fh);
        LobbyThumbs.person(closet, me == null ? null : me.skin(), me != null && me.slim(), look, 24, x + 2, r.y() + 5, fw, fh);
        if (i == renaming) {
            field("wr:name", name, "Name", null, x + 6, r.b() - 33, CARD - 12, 28, true, () -> {});
            return;
        }
        text(Style.L_SUB_B, o.name(), x + 12, r.b() - 18, CARD - 44, WHITE);
        if (DeckHits.isTop(id) && DeckType.width(Style.L_SUB_B, o.name()) > CARD - 44) tip(o.name(), x + CARD / 2, r.y() - 34);
        icon("wr:more" + i, I_MORE, x + CARD - 19, r.b() - 18, 26, null, false, 0, () -> menu(x + CARD, r.b() - 100, List.of(
                new Entry("Rename", I_EDIT, false, () -> startRename(i, o.name())),
                new Entry("Delete", I_TRASH, true, () -> ask("Delete " + o.name() + "?", "The saved look is gone then. What you wear now stays on.", "Delete", true, () -> closet.deleteOutfit(i))))));
    }

    /** Saves what you wear, unless it is saved already. */
    void save() {
        List<SavedOutfits.Outfit> all = closet.outfits();
        if (saved(all) >= 0) toast("This look is saved already");
        else if (closet.saveOutfit()) {
            toEnd = true;
            toast("Saved in Outfits");
        } else toast("All " + SavedOutfits.MAX + " places for outfits are used");
    }

    private void startRename(int i, String now) {
        renaming = i;
        wasPressed = true;                                     // the press that opened the box is no press beside it
        name.set(now);
        name.key(new KeyInput(65, 0, 2));                      // Ctrl+A: typing replaces the old name
    }

    private void rename() {
        if (renaming < 0) return;
        String to = name.text().strip();
        if (!to.isEmpty()) closet.renameOutfit(renaming, to);
        renaming = -1;
    }

    /** The tab or the page is left. */
    void close() {
        rename();
        cards.start();
    }

    boolean typing() { return renaming >= 0; }

    boolean key(KeyInput in) {
        if (renaming < 0) return false;
        if (in.key() == 257 || in.key() == 335) rename();
        else name.key(in);
        return true;
    }

    boolean chr(CharInput in) {
        if (renaming < 0) return false;
        name.type(in.asString());
        return true;
    }

    /** Escape: the old name stays. */
    boolean back() {
        if (renaming < 0) return false;
        renaming = -1;
        return true;
    }

    boolean wheel(float mx, float my, float amount) { return cards.wheel(mx, my, amount); }
}
