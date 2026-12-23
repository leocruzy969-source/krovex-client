package com.krovex.client.gui.deck;

import com.krovex.client.gui.deck.DeckGfx.Grad;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** What the Servers and Worlds pages share: the chosen card, moving it with the arrow keys, the scroll that follows it, double clicks and the colour of a picture. */
final class LobbyTiles {
    static final float PAD = 24, GAP = 12;
    private static final int LEFT = 263, RIGHT = 262, DOWN = 264, UP = 265, HOME = 268, END = 269;

    final LobbyKit.Scroll scroll = new LobbyKit.Scroll();
    /** Id of the chosen card, "" = none. */
    String chosen = "";
    /** Cards in a row, from the last drawing. */
    int cols = 1;
    private boolean follow;
    private float lastTop = Float.NaN;
    private String clicked = "";
    private long clickedAt;

    static int columns(float room) { return room >= 780 ? 3 : room >= 560 ? 2 : 1; }

    void choose(String id) {
        chosen = id;
        follow = true;
    }

    /** The card an arrow key leads to (index into {@code ids}), or -1 when the key is not one of them. */
    int arrow(int key, List<String> ids) {
        if (key != LEFT && key != RIGHT && key != UP && key != DOWN && key != HOME && key != END) return -1;
        if (ids.isEmpty()) return -1;
        int at = ids.indexOf(chosen);
        if (at < 0) return 0;
        int to = switch (key) {
            case LEFT -> at - 1;
            case RIGHT -> at + 1;
            case UP -> at - cols;
            case DOWN -> at + cols >= ids.size() && at / cols < (ids.size() - 1) / cols ? ids.size() - 1 : at + cols;
            case HOME -> 0;
            default -> ids.size() - 1;
        };
        return to < 0 || to >= ids.size() ? at : to;
    }

    /** Scrolls the card chosen with the keys into sight. {@code top} = where the content starts now. Inside the scroll area. */
    void follow(float top, float cardY, float cardH, float x, float y, float h) {
        boolean still = Math.abs(top - lastTop) < .5f;
        lastTop = top;
        if (!follow || !still) return;
        follow = false;
        float over = cardY < y + 6 ? cardY - y - 6 : cardY + cardH > y + h - 6 ? cardY + cardH - y - h + 6 : 0;
        if (over != 0) scroll.wheel(x + 1, y + 1, -over / 56);
    }

    /** Was this click the second one on the same card? */
    boolean twice(String id) {
        long now = System.currentTimeMillis();
        boolean yes = id.equals(clicked) && now - clickedAt < 350;
        clicked = yes ? "" : id;
        clickedAt = now;
        return yes;
    }

    /** Something else happened (a card was dragged): the next click is a first one again. */
    void once() { clicked = ""; }

    // ------------------------------------------------------------------ colour

    private static final Map<String, Integer> COLOURS = new HashMap<>();

    /** The picture's strongest colour (0xRRGGBB), or -1 when it is grey or not there yet. */
    static int colour(String key, java.util.concurrent.Callable<LobbyPics.Px> load) {
        Integer c = COLOURS.get(key);
        if (c != null) return c;
        LobbyPics.Px p = LobbyPics.get(key, load);
        if (p == null) return -1;
        if (COLOURS.size() > 400) COLOURS.clear();
        c = strongest(p);
        COLOURS.put(key, c);
        return c;
    }

    private static int strongest(LobbyPics.Px p) {
        double[][] bins = new double[12][4];                    // by hue; the fullest one wins
        int step = Math.max(1, p.w() * p.h() / 4096);
        for (int i = 0; i < p.argb().length; i += step) {
            int c = p.argb()[i], r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255, hi = Math.max(r, Math.max(g, b)), lo = Math.min(r, Math.min(g, b));
            if ((c >>> 24) < 128 || hi - lo < 28) continue;
            double weight = (hi - lo) / 255.0 * hi / 255.0;
            double hue = hi == r ? (g - b) / (double) (hi - lo) : hi == g ? 2 + (b - r) / (double) (hi - lo) : 4 + (r - g) / (double) (hi - lo);
            double[] bin = bins[(int) (((hue + 6) % 6) * 2) % 12];
            bin[0] += r * weight; bin[1] += g * weight; bin[2] += b * weight; bin[3] += weight;
        }
        double[] best = bins[0];
        for (double[] b : bins) if (b[3] > best[3]) best = b;
        if (best[3] < 8) return -1;
        return (int) (best[0] / best[3]) << 16 | (int) (best[1] / best[3]) << 8 | (int) (best[2] / best[3]);
    }

    /** A card with a light wash of {@code rgb} (-1 = plain). */
    static void card(float x, float y, float w, float h, int rgb, float hv, boolean on) {
        LobbyKit.card(x, y, w, h, 14, hv, on);
        if (rgb >= 0) DeckGfx.box(x, y, w, h, 14, Grad.of(100, DeckTheme.a(rgb, .20 + .06 * hv), DeckTheme.a(rgb, .05)), 0, 0);
    }

    /** Fades the cards in one after the other when the page opens; pair with {@code DeckGfx.popAlpha}. */
    static void pushEnter(float age, int i) { DeckGfx.pushAlpha(DeckAnim.reduced() ? 1 : DeckAnim.out(Math.clamp((age - Math.min(i, 9) * .025f) / .28f, 0, 1))); }
}
