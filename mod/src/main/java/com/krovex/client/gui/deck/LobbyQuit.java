package com.krovex.client.gui.deck;

import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.gui.deck.LobbyKit.Frame;
import com.krovex.client.gui.deck.LobbyKit.Look;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.stats.KxStats;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.MinecraftClient;

/** The small panel under the X: are you sure, and what you played today. */
final class LobbyQuit {
    private final LobbyShell shell;
    String today = "", last = "";
    private boolean dontAsk;

    LobbyQuit(LobbyShell shell) { this.shell = shell; }

    /** The X was pressed. */
    void ask(float y) {
        if (!KxPrefs.get().lobbyQuitAsk) { quit(); return; }
        dontAsk = false;
        read();
        shell.pop(LobbyShell.Pop.QUIT, 0, y);
    }

    void quit() {
        if (dontAsk) {
            KxPrefs.get().lobbyQuitAsk = false;
            KxPrefs.get().save();
        }
        MinecraftClient.getInstance().scheduleStop();
    }

    private void read() {
        Map<?, ?> days = KxStats.data().get("days") instanceof Map<?, ?> m ? m : Map.of();
        LocalDate now = LocalDate.now();
        long sec = days.get(now.toString()) instanceof Number n ? n.longValue() : 0;
        today = sec < 60 ? "Not yet" : sec < 3600 ? sec / 60 + " min" : sec / 3600 + "h " + sec / 60 % 60 + "m";
        String newest = "";
        for (Object d : days.keySet()) if (d instanceof String s && s.compareTo(newest) > 0) newest = s;
        last = newest.isEmpty() ? "Never" : day(newest, now);
    }

    private static String day(String date, LocalDate now) {
        try {
            LocalDate d = LocalDate.parse(date);
            return d.equals(now) ? "Today" : d.equals(now.minusDays(1)) ? "Yesterday" : d.format(DateTimeFormatter.ofPattern(d.getYear() == now.getYear() ? "MMM d" : "MMM d, yyyy", Locale.ENGLISH));
        } catch (java.time.DateTimeException e) {
            return "Never";
        }
    }

    /** What today was, in words. */
    private String played() {
        return !today.equals("Not yet") ? "You played " + today + " today" : last.equals("Never") ? "Nothing played yet" : "Last played: " + last;
    }

    void draw(Frame f, LobbyState s, float y) {
        float w = 330, h = 178, x = f.r() - LobbyKit.MARGIN - w, pad = 18, tx = x + pad + 48 + 14;
        LobbyKit.sheet(x, y, w, h, 20);
        DeckHits.add("lb:quit:bg", x, y, w, h, Cursor.ARROW, null);
        LobbyKit.roundFace(s.skin, s.name, x + pad + 24, y + pad + 24, 48, 0, 0);
        DeckType.draw(Style.L_HEAD, "Quit the game?", tx, y + pad + 14, LobbyKit.WHITE);
        LobbyKit.text(Style.L_SUB, played(), tx, y + pad + 35, x + w - pad - tx, LobbyKit.TEXT_2);

        float ry = y + 78, hv = LobbyKit.hover("lb:quit:ask");
        DeckGfx.box(x + pad, ry + 7, 18, 18, 6, DeckControls.solid(dontAsk ? LobbyKit.accent() : LobbyKit.white(.06 + .08 * hv)), dontAsk ? 0 : LobbyKit.white(.25 + .2 * hv), 0);
        if (dontAsk) DeckGfx.icon(LobbyKit.I_CHECK, x + pad + 3, ry + 10, 12, 3, DeckPauseKit.onAccent());
        DeckType.draw(Style.L_SUB, "Don't ask again", x + pad + 27, ry + 16, DeckTheme.lerp(LobbyKit.TEXT_2, LobbyKit.WHITE, hv));
        DeckHits.add("lb:quit:ask", x + pad - 4, ry, DeckType.width(Style.L_SUB, "Don't ask again") + 40, 32, Cursor.HAND, () -> dontAsk = !dontAsk);

        float qy = y + h - pad - 38, qw = (w - 2 * pad - 8) / 2;
        LobbyKit.button("lb:quit:no", "Cancel", null, x + pad, qy, qw, 38, Look.GLASS, shell::close);
        LobbyKit.button("lb:quit:yes", "Quit Game", null, x + pad + qw + 8, qy, qw, 38, Look.DANGER, this::quit);
    }
}
