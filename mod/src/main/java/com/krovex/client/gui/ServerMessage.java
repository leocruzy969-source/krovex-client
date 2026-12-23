package com.krovex.client.gui;

import com.krovex.client.features.StreamerMode;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.text.OrderedText;
import net.minecraft.text.StringVisitable;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Language;

import java.util.ArrayList;
import java.util.List;

/**
 * A server's message (MOTD) the way Minecraft's own list shows it: Minecraft's font with the server's colours, bold, lines
 * through and moving letters, two lines broken at the same place. Servers lay their message out for exactly that; its bare
 * words in another font are not what they made. Every length here is in font pixels.
 */
public final class ServerMessage {
    /** The room Minecraft's list leaves for it (a row of 305 without the picture and the gaps), and how many lines it shows. */
    private static final int ROOM = 267, LINES = 2;
    /** From one line to the next, as in Minecraft. */
    private static final int LINE = 9;
    /** How high a message with both lines is. */
    public static final int TALL = LINES * LINE - 1;

    /** {@code from}, {@code to} = where the first letter starts and the last one ends. */
    private record Line(StringVisitable words, OrderedText text, int from, int to) {}

    private final List<Line> lines;
    /** Lines a server centred with spaces keep their places against each other; false = each one starts at the left edge. */
    private final boolean placed;

    private ServerMessage(List<Line> lines, boolean placed) {
        this.lines = List.copyOf(lines);
        this.placed = placed;
    }

    /** The message of a server that has answered; empty while it has not, or when it says nothing. */
    public static ServerMessage of(ServerInfo s) {
        boolean answered = s.getStatus() == ServerInfo.Status.SUCCESSFUL || s.getStatus() == ServerInfo.Status.INCOMPATIBLE;
        return of(answered && s.label != null ? s.label : Text.empty());
    }

    static ServerMessage of(Text message) {
        String all = message.getString(), shown = StreamerMode.place(all);
        List<Line> out = new ArrayList<>();
        add(out, shown.equals(all) ? message : Text.literal(shown), ROOM);      // with an address a streamer hides: only the words
        return new ServerMessage(out.subList(0, Math.min(LINES, out.size())), true);
    }

    /** The same message for a place that is only {@code room} wide: what does not fit goes on in the next line. */
    public ServerMessage within(int room) {
        if (width() <= room) return this;
        List<Line> out = new ArrayList<>();
        for (Line l : lines) {
            if (l.to - l.from <= room) out.add(l);
            else add(out, l.words, room);
        }
        return new ServerMessage(out, false);
    }

    /** Adds {@code words}, broken at {@code room}. Lines with nothing to see are left out. */
    private static void add(List<Line> out, StringVisitable words, int room) {
        TextRenderer font = font();
        for (StringVisitable part : font.wrapLinesWithoutLanguage(words, room)) {
            OrderedText text = Language.getInstance().reorder(part);
            float[] at = {0, -1, 0};                               // the pen, the first letter, the end of the last one
            text.accept((i, style, c) -> {
                boolean blank = (Character.isWhitespace(c) || Character.isSpaceChar(c)) && !style.isStrikethrough() && !style.isUnderlined();
                if (!blank && at[1] < 0) at[1] = at[0];
                at[0] += font.getTextHandler().getWidth(OrderedText.styled(c, style));
                if (!blank) at[2] = at[0];
                return true;
            });
            if (at[1] >= 0) out.add(new Line(part, text, (int) at[1], (int) Math.ceil(at[2])));
        }
    }

    private static TextRenderer font() { return MinecraftClient.getInstance().textRenderer; }

    public boolean isEmpty() { return lines.isEmpty(); }

    /** Its bare words, to search in. */
    public String words() {
        StringBuilder b = new StringBuilder();
        for (Line l : lines) b.append(Formatting.strip(l.words.getString())).append(' ');
        return b.toString();
    }

    public int width() {
        int w = 0;
        for (Line l : lines) w = Math.max(w, l.to - left(l));
        return w;
    }

    public int height() { return isEmpty() ? 0 : lines.size() * LINE - 1; }

    /** Where a line starts to be drawn: the empty room all lines share is dropped, so the message begins under the server's name. */
    private int left(Line l) {
        int least = l.from;
        if (placed) for (Line o : lines) least = Math.min(least, o.from);
        return least;
    }

    /**
     * Draws it with its top left corner at (x, y) of the current matrix, {@code size} units per font pixel. {@code colour}
     * is for words the server gave none; its alpha counts for all of them.
     */
    public void draw(DrawContext c, float x, float y, float size, int colour) {
        var m = c.getMatrices();
        m.pushMatrix();
        m.translate(x, y);
        m.scale(size, size);
        for (int i = 0; i < lines.size(); i++) c.drawText(font(), lines.get(i).text, -left(lines.get(i)), i * LINE, colour, true);
        m.popMatrix();
    }
}
