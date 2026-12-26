package com.krovex.client.hud;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.features.Features;
import com.krovex.client.features.PartyMark;
import com.krovex.client.gui.KrovexFontRegistry;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.mixin.KrovexTabAccess;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.client.gui.hud.PlayerListHud;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.scoreboard.ReadableScoreboardScore;
import net.minecraft.scoreboard.ScoreHolder;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.ScoreboardCriterion;
import net.minecraft.scoreboard.ScoreboardDisplaySlot;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.scoreboard.number.StyledNumberFormat;
import net.minecraft.text.CharacterVisitor;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Style;
import net.minecraft.text.StyleSpriteSource;
import net.minecraft.text.Text;
import net.minecraft.text.TextColor;
import net.minecraft.util.Identifier;
import net.minecraft.util.Language;
import net.minecraft.world.GameMode;
import org.slf4j.LoggerFactory;

import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Better Tab List, look "Krovex": the Tab player list as one glass panel in the style and font of the HUD widgets. What is
 * in it stays the game's business: its own order and limit (collectPlayerEntries), its own name texts (getPlayerName, so
 * team colours, prefixes, tiers, stars and badges of other modules and mods stay), at most 20 rows per column, header,
 * footer, the score column with numbers or hearts, faces only where the game shows them. Only the drawing is ours. The empty
 * rows a server fills its columns with stay empty, without the grey head it gives them.
 * <p>
 * Laid out in the HUD's design px (half a GUI px at 100%). A list that does not fit the window is made smaller as a whole;
 * only when the names would get too small to read, the longest ones are cut. Every text is turned into the theme font once
 * and kept until it changes, so 80 rows cost about what Minecraft's own list costs.
 */
public final class TabList {
    private TabList() {}

    public static final String ID = "better-tab";
    /** Setting "look". Saved by index: only append. */
    public static final String[] LOOKS = {"Krovex", "Minecraft"};

    private static final float ROW = 20, ROW_GAP = 2, COL_GAP = 8, PAD_X = 10, PAD_Y = 10, LINE = 20, BLOCK_GAP = 8;
    private static final float CELL_X = 6, FACE = 16, FACE_GAP = 7, HEARTS = 180, HEARTS_TIGHT = 96;
    private static final int TOP = 8, MAX_ROWS = 20, PINGS = 999;

    /** One text in the theme font: letters with their styles, ready to draw, and its width in design px. */
    private static final class Line implements OrderedText {
        final int[] letters;
        final Style[] styles;
        boolean blank;                      // nothing of it can be seen: spaces, or a server's own letters that only take up room
        float w;
        Line cut;
        float cutFor = -1;

        Line(int[] letters, Style[] styles) { this.letters = letters; this.styles = styles; }

        @Override
        public boolean accept(CharacterVisitor visitor) {
            for (int i = 0; i < letters.length; i++) if (!visitor.accept(i, styles[i], letters[i])) return false;
            return true;
        }
    }

    /** A text of the game and what became of it; made again only when the game's text is another one. */
    private static final class Kept {
        Text from;
        Line line;
    }

    /** One list (the real one, or the one of the module's preview): its kept texts and its last layout. */
    private static final class State {
        final Map<UUID, Kept> names = new HashMap<>(), scores = new HashMap<>();
        final Line[] pings = new Line[PINGS + 1];
        Text header, footer;
        List<Line> headerLines = List.of(), footerLines = List.of();
        String family;
        Language language;                  // a new one after every resource reload: the fonts can be others then
        int linesWidth;
        float unit;
        boolean dark;
        float fit = 1;                      // 1 = the size from the settings, less = the window is too small for that
        // the layout of this frame
        List<PlayerListEntry> entries = List.of();
        final List<Line> shownNames = new ArrayList<>(), shownScores = new ArrayList<>();
        int[] points = new int[80];
        int rows, cols;
        boolean faces, hearts, ms;
        Identifier filler;                  // the head of the server's empty rows
        float nameW, scoreW, pingW, cellW, gridW, w, h;
        Rectangle area;
        long at;
    }

    private static final State REAL = new State(), SAMPLE = new State();
    private static boolean failed;
    private static Boolean other;

    /** The list is drawn in our look (the module is on, "Look" is Krovex, nothing went wrong). */
    static boolean on() {
        boolean ours = !failed && Features.on(ID) && Math.round(Features.value(ID, "look", 0)) == 0 && !other();
        return VanillaHudMod.tabList(ours) && ours;
    }

    /** A mod that brings a whole Tab list of its own (scrolling, more columns): its list stays. */
    private static boolean other() {
        if (other == null) other = FabricLoader.getInstance().isModLoaded("bettertab");
        return other;
    }

    /** Draws the list instead of the game. False = nothing was drawn, the game draws its own (KrovexAnimTabMixin). */
    public static boolean draw(PlayerListHud hud, DrawContext c, int width, Scoreboard scoreboard, ScoreboardObjective objective) {
        if (!on()) return false;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.getNetworkHandler() == null) return false;
        boolean real = hud == mc.inGameHud.getPlayerListHud();
        int accent = Glass.accent, text = Glass.text, dim = Glass.dim, panel = Glass.panel;
        float k = Glass.k, outlineDark = Glass.outlineDark;
        Rectangle drawn = null;
        try {
            var theme = KrovexClientMod.themeStore().getActiveTheme();
            Glass.theme(theme);
            Glass.accent = Features.themeAccent(theme.accentColor()) | 0xFF000000;
            Glass.outlineDark = 0;
            HudContrast.begin(ID, real);
            try {
                State s = real ? REAL : SAMPLE;
                boolean dark = Glass.outlineDark > .5f;
                if (dark != s.dark) { s.dark = dark; forget(s); }
                float gs = (float) mc.getWindow().getScaleFactor();
                layout(s, mc, hud, width, mc.getWindow().getScaledHeight(), gs, scoreboard, objective);
                paint(s, mc, hud, c, gs);
                drawn = s.area;
            } finally {
                HudContrast.end(ID, drawn, real && drawn != null);
            }
            return true;
        } catch (RuntimeException | LinkageError e) {
            failed = true;
            LoggerFactory.getLogger("krovex-client").warn("Krovex Tab list disabled, Minecraft's own list is used", e);
            return false;
        } finally {
            Glass.accent = accent;
            Glass.text = text;
            Glass.dim = dim;
            Glass.panel = panel;
            Glass.k = k;
            Glass.outlineDark = outlineDark;
        }
    }

    /** Where the list is (or will be, in the first frame) in GUI px, or null when it is not drawn in our look (TabFade). */
    static Rectangle area(MinecraftClient mc, int width) {
        if (!on() || mc.player == null || mc.world == null || mc.getNetworkHandler() == null) return null;
        if (REAL.area != null && System.nanoTime() - REAL.at < 200_000_000L) return REAL.area;
        try {
            Scoreboard scoreboard = mc.world.getScoreboard();
            layout(REAL, mc, mc.inGameHud.getPlayerListHud(), width, mc.getWindow().getScaledHeight(),
                    (float) mc.getWindow().getScaleFactor(), scoreboard, scoreboard.getObjectiveForSlot(ScoreboardDisplaySlot.LIST));
            return REAL.area;
        } catch (RuntimeException | LinkageError e) {
            return null;                                       // draw() meets the same trouble and says so
        }
    }

    // ------------------------------------------------------------------ layout

    private static void layout(State s, MinecraftClient mc, PlayerListHud hud, int sw, int sh, float gs, Scoreboard scoreboard, ScoreboardObjective objective) {
        KrovexTabAccess game = (KrovexTabAccess) hud;
        s.entries = game.krovex$entries();
        int n = s.entries.size();
        if (s.points.length < n) s.points = new int[n];
        s.rows = n;
        s.cols = 1;
        while (s.rows > MAX_ROWS) { s.cols++; s.rows = (n + s.cols - 1) / s.cols; }
        s.faces = mc.isInSingleplayer() || mc.getNetworkHandler().getConnection().isEncrypted();      // the game's own rule
        s.hearts = objective != null && objective.getRenderType() == ScoreboardCriterion.RenderType.HEARTS;
        s.ms = Features.flag(ID, "ms", true);
        float size = (float) Math.clamp(Features.value(ID, "size", 1), .7, 1.3);
        boolean opened = System.nanoTime() - s.at > 300_000_000L;           // then the size is worked out freshly; the texts are kept, so opening is cheap

        // the texts are measured at the size they are drawn at (the fonts have fixed cuts), so a new size measures again
        for (int round = 0; ; round++) {
            measure(s, hud, gs * .5f * size * s.fit, sw, game.krovex$header(), game.krovex$footer(), scoreboard, objective);
            float free = (sw - 12) / (.5f * size);             // design px at 100%
            arrange(s);
            float wide = free / s.w;
            if (wide < .7f && s.hearts) {                             // hearts closer together (the game does that itself) before names get cut
                s.scoreW = HEARTS_TIGHT;
                arrange(s);
                wide = free / s.w;
            }
            if (wide < .7f && s.gridW + 2 * PAD_X >= s.w - 8) {       // too many long names: from here on they are cut
                s.nameW = Math.max(48, s.nameW - (s.w - free / .7f) / s.cols - 1);
                arrange(s);
                wide = free / s.w;
            }
            float tall = s.h * .5f * size;
            // above the hotbar if it can be read there, else down to the edge of the window
            float want = Math.min(1, Math.min(wide, Math.max(Math.min(.8f, (sh - TOP - 6) / tall), (sh - TOP - 46) / tall)));
            want = Math.max(.2f, (float) Math.floor(want * 40) / 40);
            if (round >= 3 || want == s.fit || !opened && want > s.fit && want < s.fit + .06f) break;       // a little room to spare: no size that flickers
            s.fit = want;
        }
        float scale = .5f * size * s.fit;
        int gw = (int) Math.ceil(s.w * scale), gh = (int) Math.ceil(s.h * scale);
        s.area = new Rectangle(Math.round((sw - s.w * scale) / 2), TOP, gw, gh);
        s.at = System.nanoTime();
    }

    /** Text size: the bundled fonts at 16, Minecraft's pixel font at its own size (one font pixel = one GUI pixel). */
    private static float textSize() { return KrovexFontRegistry.isVanilla() ? 18 : 16; }

    private static void measure(State s, PlayerListHud hud, float unit, int sw, Text header, Text footer, Scoreboard scoreboard, ScoreboardObjective objective) {
        String family = KrovexFontRegistry.activeFamily();
        Language language = Language.getInstance();
        if (unit != s.unit || !family.equals(s.family) || language != s.language) { s.unit = unit; s.family = family; s.language = language; forget(s); }
        if (s.names.size() > 400 + s.entries.size()) { s.names.clear(); s.scores.clear(); }
        s.shownNames.clear();
        s.shownScores.clear();
        s.nameW = s.scoreW = 0;
        boolean pings = false;
        for (int i = 0; i < s.entries.size(); i++) {
            PlayerListEntry entry = s.entries.get(i);
            UUID id = entry.getProfile().id();
            Line name = keep(s, s.names, id, hud.getPlayerName(entry));
            s.shownNames.add(name);
            s.nameW = Math.max(s.nameW, name.w);
            pings |= entry.getLatency() > 0;
            Line value = null;
            s.points[i] = 0;
            if (objective != null) {
                ReadableScoreboardScore score = scoreboard.getScore(ScoreHolder.fromProfile(entry.getProfile()), objective);
                if (score != null) s.points[i] = score.getScore();
                if (!s.hearts) {
                    value = keep(s, s.scores, id, ReadableScoreboardScore.getFormattedScore(score, objective.getNumberFormatOr(StyledNumberFormat.YELLOW)));
                    s.scoreW = Math.max(s.scoreW, value.w);
                }
            }
            s.shownScores.add(value);
        }
        if (s.hearts) s.scoreW = HEARTS;
        s.nameW = Math.min((float) Math.ceil(s.nameW), s.cols > 2 ? 320 : 480);       // one endless name must not blow up every column
        s.pingW = !s.ms ? 20 : pings ? (float) Math.ceil(ping(s, PINGS).w) : 0;       // a server that sends no ping needs no room for it
        s.filler = s.faces ? filler(s) : null;
        if (header != s.header || footer != s.footer || s.linesWidth != sw) {
            s.header = header;
            s.footer = footer;
            s.linesWidth = sw;
            s.headerLines = lines(s, header, sw);
            s.footerLines = lines(s, footer, sw);
        }
    }

    /** Room the ping takes at the end of a row. */
    private static float pingRoom(State s) { return s.pingW > 0 ? 14 + s.pingW : 0; }

    /**
     * Servers fill their columns up with empty rows, all with the same grey head that hides in Minecraft's own list. It is the
     * one most of the empty rows have, and their headings often have it too. Never one of Minecraft's own skins: players use those.
     */
    private static Identifier filler(State s) {
        Identifier most = null;
        int lead = 0, empty = 0, same = 0;
        for (int i = 0; i < s.entries.size(); i++) {
            if (!s.shownNames.get(i).blank) continue;
            Identifier skin = skin(s.entries.get(i));
            if (own(skin)) continue;
            if (lead == 0) most = skin;
            lead += skin.equals(most) ? 1 : -1;
        }
        if (most == null) return null;
        for (int i = 0; i < s.entries.size(); i++) {
            if (!s.shownNames.get(i).blank) continue;
            empty++;
            if (most.equals(skin(s.entries.get(i)))) same++;
        }
        return same * 2 > empty ? most : null;
    }

    private static Identifier skin(PlayerListEntry entry) { return entry.getSkinTextures().body().texturePath(); }

    /** One of Minecraft's own skins (Steve and the others), also while a real one is still loading. */
    private static boolean own(Identifier skin) { return skin.getPath().startsWith("textures/"); }

    private static void arrange(State s) {
        s.cellW = CELL_X + (s.faces ? FACE + FACE_GAP : 0) + s.nameW + (s.scoreW > 0 ? 12 + s.scoreW : 0) + pingRoom(s) + CELL_X + 1;
        if (s.rows == 0) s.cellW = 0;
        s.gridW = s.cols * s.cellW + (s.cols - 1) * COL_GAP;
        float inner = s.gridW;
        for (Line l : s.headerLines) inner = Math.max(inner, l.w);
        for (Line l : s.footerLines) inner = Math.max(inner, l.w);
        inner = Math.max(inner, Math.min(150, s.cellW * 1.5f));
        s.w = (float) Math.ceil((inner + 2 * PAD_X) / 8) * 8;           // in steps, so a header that moves makes no new panel every frame
        if (s.rows > 0) {                                               // rows a little wider when the header is, so the block looks filled
            float room = (s.w - 2 * PAD_X - (s.cols - 1) * COL_GAP) / s.cols;
            s.cellW = (float) Math.floor(Math.min(room, Math.max(150, s.cellW * 1.3f)));
            s.gridW = s.cols * s.cellW + (s.cols - 1) * COL_GAP;
        }
        s.h = 2 * PAD_Y + (s.rows > 0 ? s.rows * ROW + (s.rows - 1) * ROW_GAP : 0);
        if (!s.headerLines.isEmpty()) s.h += s.headerLines.size() * LINE + (s.rows > 0 ? BLOCK_GAP : 0);
        if (!s.footerLines.isEmpty()) s.h += s.footerLines.size() * LINE + (s.rows > 0 || !s.headerLines.isEmpty() ? BLOCK_GAP : 0);
    }

    // ------------------------------------------------------------------ drawing

    private static void paint(State s, MinecraftClient mc, PlayerListHud hud, DrawContext c, float gs) {
        var m = c.getMatrices();
        m.pushMatrix();
        try {
            m.translate(s.area.x, s.area.y);
            Kx.beginHud(c, s.unit);
            try {
                Glass.k = Glass.strength(ID);
                Glass.panel(0, 0, s.w, s.h, 14);
                boolean shadow = Glass.k < .7f && !s.dark;               // hardly any glass behind it: the letters bring their own shadow
                float y = PAD_Y;
                for (Line l : s.headerLines) {
                    line(c, s, l, (s.w - l.w) / 2, y, LINE, Glass.text, shadow);
                    y += LINE;
                }
                if (!s.headerLines.isEmpty()) y += BLOCK_GAP;
                float left = (s.w - s.gridW) / 2;
                UUID me = mc.player.getGameProfile().id();
                int row = Glass.alpha(s.dark ? 0xFF000000 : 0xFFFFFFFF, .06f * Glass.k), mine = Glass.alpha(Glass.accent, .30f * Glass.k);
                for (int i = 0; i < s.entries.size(); i++)
                    row(s, mc, hud, c, i, left + i / s.rows * (s.cellW + COL_GAP), y + i % s.rows * (ROW + ROW_GAP), me, row, mine, shadow);
                if (s.rows > 0) y += s.rows * ROW + (s.rows - 1) * ROW_GAP + BLOCK_GAP;
                for (Line l : s.footerLines) {
                    line(c, s, l, (s.w - l.w) / 2, y, LINE, Glass.text, shadow);
                    y += LINE;
                }
            } finally {
                Kx.endOverlay();
            }
        } finally {
            m.popMatrix();
        }
    }

    private static void row(State s, MinecraftClient mc, PlayerListHud hud, DrawContext c, int i, float x, float y, UUID me, int glass, int mine, boolean shadow) {
        PlayerListEntry entry = s.entries.get(i);
        UUID id = entry.getProfile().id();
        boolean spectator = entry.getGameMode() == GameMode.SPECTATOR;
        Line name = s.shownNames.get(i);
        Identifier skin = s.faces ? skin(entry) : null;
        boolean head = s.faces && !skin.equals(s.filler) && !(name.blank && own(skin));
        if (name.blank && !head) return;                        // an empty row of the server: it only keeps its place
        Glass.rect(x, y, s.cellW, ROW, 6, id.equals(me) ? mine : glass);
        float nx = x + CELL_X, right = x + s.cellW - CELL_X - 1;
        if (s.faces) {
            if (head) face(mc, c, entry, skin, nx, y, spectator);
            nx += FACE + FACE_GAP;
        }
        // rows wider than needed (a wide header) give the name the room, a name still too long is cut
        float room = right - pingRoom(s) - (s.scoreW > 0 ? s.scoreW + 12 : 0) - nx;
        if (name.w > room + .5f) name = cut(s, name, room);
        line(c, s, name, nx, y, ROW, spectator ? Glass.alpha(Glass.text, .56f) : Glass.text, shadow);
        if (s.scoreW > 0 && !spectator) {
            float end = right - pingRoom(s);
            if (s.hearts) hearts(s, hud, c, id, end - s.scoreW, y, s.points[i]);
            else {
                Line value = s.shownScores.get(i);
                if (value != null) line(c, s, value, end - value.w, y, ROW, Glass.text, shadow);
            }
        }
        if (s.ms) {
            int ms = entry.getLatency();
            if (ms <= 0) return;                                // not known (yet), or never sent
            Line number = ping(s, ms);
            int colour = Features.flag(ID, "colour", true) ? HudContrast.warning(pingColour(ms)) : Glass.dim;
            line(c, s, number, right - number.w, y, ROW, colour, shadow);
        } else {
            bars(hud, c, entry, right - 20, y);
        }
    }

    /** The same steps as in Minecraft's look (KrovexTabPingMixin), a little softer on glass. */
    private static int pingColour(int ms) {
        return ms < 60 ? 0xFF6EE787 : ms < 120 ? 0xFFC4EE73 : ms < 200 ? 0xFFFFD866 : ms < 350 ? 0xFFFFA657 : 0xFFFF6B6B;
    }

    /** Face and hat layer like the game draws them, in whole skin pixels so they stay sharp. */
    private static void face(MinecraftClient mc, DrawContext c, PlayerListEntry entry, Identifier skin, float x, float y, boolean spectator) {
        int most = (int) (Kx.px(ROW) / 8) * 8, size = Math.clamp(Math.round(Kx.px(FACE) / 8f) * 8, 8, Math.max(8, most));
        var player = mc.world == null ? null : mc.world.getPlayerByUuid(entry.getProfile().id());
        boolean flip = player != null && PlayerEntityRenderer.shouldFlipUpsideDown(player);
        PlayerSkinDrawer.draw(c, skin, Math.round(Kx.px(x + FACE / 2) - size / 2f),
                Math.round(Kx.px(y + ROW / 2) - size / 2f), size, entry.shouldShowHat(), flip, spectator ? 0x90FFFFFF : -1);
    }

    /** The game's own hearts (blinking, absorption, the "hp" text when there is no room), 90 GUI px wide as in its list, less when it is crowded. */
    private static void hearts(State s, PlayerListHud hud, DrawContext c, UUID id, float x, float y, int score) {
        var m = c.getMatrices();
        m.pushMatrix();
        try {
            m.translate(Kx.px(x), Kx.px(y + (ROW - 18) / 2));
            m.scale(Kx.px(2), Kx.px(2));
            ((KrovexTabAccess) hud).krovex$hearts(0, 0, (int) (s.scoreW / 2), id, c, score);
        } finally {
            m.popMatrix();
        }
    }

    /** Ping as bars: the game's own icon, so resource packs and mods that change it count. */
    private static void bars(PlayerListHud hud, DrawContext c, PlayerListEntry entry, float x, float y) {
        var m = c.getMatrices();
        m.pushMatrix();
        try {
            m.translate(Kx.px(x), Kx.px(y + (ROW - 16) / 2));
            m.scale(Kx.px(2), Kx.px(2));
            ((KrovexTabAccess) hud).krovex$pingIcon(c, 11, 0, 0, entry);
        } finally {
            m.popMatrix();
        }
    }

    // ------------------------------------------------------------------ text

    private static float fontScale(float gs) { return Math.min(gs, 2f); }             // like Kx: the cuts are made for GUI scale 2

    /** Size of the cut in GUI px, and how much it is scaled down where there is no small enough cut. */
    private static float cutPx(State s) { return KrovexFontRegistry.cutPx(s.family, false, textSize() * s.unit / fontScale(scaleNow())); }
    private static float shrink(State s, float cut) {
        float gui = textSize() * s.unit / fontScale(scaleNow());
        return cut > gui * 1.12f ? gui / cut : 1f;
    }

    private static float scaleNow() { return (float) MinecraftClient.getInstance().getWindow().getScaleFactor(); }

    /** Draws a text in the middle of a line box of {@code height} design px, its capitals centred like all HUD text. */
    private static void line(DrawContext c, State s, Line l, float x, float y, float height, int colour, boolean shadow) {
        if (l.letters.length == 0) return;
        float gs = Kx.guiScaleNow(), fs = fontScale(gs), cut = cutPx(s), k = shrink(s, cut);
        var m = c.getMatrices();
        m.pushMatrix();
        try {
            // the bundled cuts have their baseline 8 GUI px down (Kx.baselineFix), Minecraft's own capitals are 7 px high
            float top = KrovexFontRegistry.isVanilla() ? Kx.px(height) / 2 - 3.5f * fs * k : Kx.px(height) / 2 + .37f * cut * fs * k - 8 * fs * k;
            m.translate(Math.round(Kx.px(x)), Math.round(Kx.px(y) + top));
            m.scale(fs * k, fs * k);
            c.drawText(MinecraftClient.getInstance().textRenderer, l, 0, 0, Kx.raw(colour), shadow);
        } finally {
            m.popMatrix();
        }
    }

    private static float width(State s, OrderedText text) {
        return MinecraftClient.getInstance().textRenderer.getWidth(text) * fontScale(scaleNow()) * shrink(s, cutPx(s)) / s.unit;
    }

    private static void forget(State s) {
        s.names.clear();
        s.scores.clear();
        Arrays.fill(s.pings, null);
        s.linesWidth = -1;
    }

    private static Line keep(State s, Map<UUID, Kept> kept, UUID id, Text text) {
        Kept k = kept.get(id);
        if (k == null) kept.put(id, k = new Kept());
        if (k.line == null || k.from != text && !text.equals(k.from)) k.line = krovex(s, text.asOrderedText());
        k.from = text;
        return k.line;
    }

    private static Line ping(State s, int ms) {
        int at = Math.min(ms, PINGS);
        Line l = s.pings[at];
        if (l == null) s.pings[at] = l = krovex(s, Text.literal(Integer.toString(at)).asOrderedText());
        return l;
    }

    /** Header or footer, wrapped where the game wraps it. */
    private static List<Line> lines(State s, Text text, int sw) {
        if (text == null) return List.of();
        List<Line> out = new ArrayList<>();
        for (OrderedText t : MinecraftClient.getInstance().textRenderer.wrapLines(text, sw - 50)) out.add(krovex(s, t));
        return out;
    }

    /** A text shortened with "..." to {@code room} design px; kept with the text. */
    private static Line cut(State s, Line l, float room) {
        if (l.cut != null && l.cutFor == room) return l.cut;
        int lo = 0, hi = l.letters.length;
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            if (width(s, dots(l, mid)) <= room) lo = mid; else hi = mid - 1;
        }
        Line out = dots(l, lo);
        out.w = width(s, out);
        l.cut = out;
        l.cutFor = room;
        return out;
    }

    private static Line dots(Line l, int n) {
        while (n > 0 && l.letters[n - 1] == ' ') n--;
        int[] letters = Arrays.copyOf(l.letters, n + 1);
        Style[] styles = Arrays.copyOf(l.styles, n + 1);
        letters[n] = 0x2026;
        styles[n] = n > 0 && !picture(l.styles[n - 1]) ? l.styles[n - 1] : Style.EMPTY;
        return new Line(letters, styles);
    }

    private static boolean picture(Style style) { return !(style.getFont() instanceof StyleSpriteSource.Font); }

    /**
     * The game's text in the theme font. Fonts and pictures a server or mod chose stay, and so does Minecraft's font for a
     * word with letters the theme font does not have (Cyrillic, small capitals) and for single symbols it does not have.
     */
    private static Line krovex(State s, OrderedText text) {
        int[][] letters = {new int[24]};
        Style[][] styles = {new Style[24]};
        int[] n = {0};
        text.accept((index, style, letter) -> {
            if (n[0] == letters[0].length) {
                letters[0] = Arrays.copyOf(letters[0], n[0] * 2);
                styles[0] = Arrays.copyOf(styles[0], n[0] * 2);
            }
            letters[0][n[0]] = letter;
            styles[0][n[0]++] = style;
            return true;
        });
        int count = n[0];
        int[] in = Arrays.copyOf(letters[0], count);
        Style[] out = Arrays.copyOf(styles[0], count);
        StyleSpriteSource regular = null, bold = null;
        if (!KrovexFontRegistry.isVanilla()) {
            float gui = textSize() * s.unit / fontScale(scaleNow());
            regular = KrovexFontRegistry.sized(Text.empty(), s.family, false, gui).getStyle().getFont();
            bold = KrovexFontRegistry.sized(Text.empty(), s.family, true, gui).getStyle().getFont();
        }
        for (int from = 0; from < count; ) {
            int to = from;
            boolean word = true;
            while (to < count && in[to] != ' ') { if (Character.isLetter(in[to]) && !covered(s, in[to])) word = false; to++; }
            to = Math.min(count, to + 1);                       // the space belongs to the word before it
            Style last = null, made = null;
            boolean lastOurs = false;
            for (int i = from; i < to; i++) {
                Style style = out[i];
                boolean ours = regular != null && word && covered(s, in[i]) && StyleSpriteSource.DEFAULT.equals(style.getFont());
                if (style != last || ours != lastOurs) {
                    last = style;
                    lastOurs = ours;
                    made = readable(s, regular == null ? style : PartyMark.low(style));
                    // a real bold cut instead of the letters drawn twice
                    if (ours) made = style.isBold() ? made.withFont(bold).withBold(false) : made.withFont(regular);
                }
                out[i] = made;
            }
            from = to;
        }
        Line line = new Line(in, out);
        line.w = width(s, line);
        line.blank = MinecraftClient.getInstance().textRenderer.prepare(line, 0, 0, -1, false, false, 0).getScreenRect() == null;
        return line;
    }

    private static boolean covered(State s, int letter) {
        return letter < 0x80 || letter < 0x10000 && KrovexFontRegistry.coverable(s.family, String.valueOf((char) letter));
    }

    /** A team or prefix colour keeps its tone, but never sinks into the glass: lighter on dark glass, deeper on bright. */
    private static Style readable(State s, Style style) {
        TextColor colour = style.getColor();
        if (colour == null) return style;
        int rgb = readable(colour.getRgb(), s.dark);
        return rgb == (colour.getRgb() & 0xFFFFFF) ? style : style.withColor(rgb);
    }

    static int readable(int rgb, boolean dark) {
        rgb &= 0xFFFFFF;
        float light = (.2126f * (rgb >> 16) + .7152f * (rgb >> 8 & 255) + .0722f * (rgb & 255)) / 255f;
        if (dark) return light <= .32f ? rgb : Glass.mix(rgb, 0xFF000000, .32f / light) & 0xFFFFFF;
        return light >= .33f ? rgb : Glass.mix(0xFFFFFFFF, rgb, (.33f - light) / (1 - light)) & 0xFFFFFF;
    }
}
