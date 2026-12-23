package com.krovex.client.features;

import com.krovex.client.features.anim.ScreenMotion;
import com.krovex.client.features.anim.ScreenMotion.Pose;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.menu.ModuleSpecs;
import com.krovex.client.mixin.HandledScreenAccess;
import com.krovex.client.modules.ModuleState;
import com.krovex.client.visuals.GameView;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.DrawnTextConsumer;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.ChatHudLine;
import net.minecraft.client.gui.render.state.special.BannerResultGuiElementRenderState;
import net.minecraft.client.gui.render.state.special.BookModelGuiElementRenderState;
import net.minecraft.client.gui.render.state.special.EntityGuiElementRenderState;
import net.minecraft.client.gui.render.state.special.SignGuiElementRenderState;
import net.minecraft.client.gui.render.state.special.SpecialGuiElementRenderState;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.Identifier;
import org.joml.Matrix3x2f;

import java.lang.ref.WeakReference;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Screen Animations: short motions for Minecraft's own menus and HUD. Only the picture moves: every hook puts a matrix (and
 * an opacity) around a vanilla draw call and takes it off again, so slots, buttons, chat links and the mouse always work at
 * their real place, also while something is still moving. The curves are in anim/ScreenMotion.
 *
 * <p>Client thread only. Nothing here runs while the module is off (first check of every hook).
 */
public final class ScreenAnims {
    private ScreenAnims() {}

    public static final String ID = "screen-animations";

    // saved by index: only append
    public static final String[] OPEN = {"Off", "Pop", "Slide up", "Drop in", "Unfold", "Fade-scale"};
    public static final String[] HOTBAR = {"Off", "Glide", "Spring", "Stretch"};
    public static final String[] CHAT = {"Off", "Slide", "Rise"};
    public static final String[] LIST = {"Off", "Drop", "Fade"};
    public static final String[] TOOLTIP = {"Off", "Soft pop"};
    public static final String[] HEARTS = {"Off", "Bump", "Wave"};

    /** The line under the module's preview. */
    public static final String NOTE = "Only the picture moves: clicks work at once, also while a menu is still opening. "
            + "\"Reduce animations\" in the Krovex settings turns all of this off.";

    /** The module's settings, in order. */
    public static void controls(List<ModuleSpecs.Control> l) {
        l.add(new ModuleSpecs.Pick("Inventory and chests", "open", OPEN, 1));
        l.add(new ModuleSpecs.Pick("Hotbar slot", "hotbar", HOTBAR, 1));
        l.add(new ModuleSpecs.Flag("Chosen item bounces", "bounce", true));
        l.add(new ModuleSpecs.Pick("New chat messages", "chat", CHAT, 1));
        l.add(new ModuleSpecs.Pick("Tab list", "tab", LIST, 1));
        l.add(new ModuleSpecs.Pick("Scoreboard", "board", LIST, 1));
        l.add(new ModuleSpecs.Pick("Item tooltips", "tooltip", TOOLTIP, 1));
        l.add(new ModuleSpecs.Pick("Hearts", "hearts", HEARTS, 1));
        l.add(new ModuleSpecs.Slider("Speed", "speed", .5, 2, 1, .1, v -> String.format(Locale.ROOT, "%.1fx", v)));
    }

    public static boolean on() { return Features.on(ID) && !KxPrefs.get().reduceAnimations; }

    private static int style(String key) { return (int) Math.round(Features.value(ID, key, 1)); }

    private static float speed() { return (float) Math.clamp(Features.value(ID, "speed", 1), .5, 2); }

    private static final Pose POSE = new Pose();

    /** Seconds since {@code before} times the speed; a slow frame counts as at most 50 ms, so a motion is never skipped. */
    private static float passed(long before, long now) { return Math.clamp((now - before) / 1e9f, 0f, .05f) * speed(); }

    // ------------------------------------------------------------------ opacity of everything drawn right now

    private static float alpha = 1;
    /** Items and 3D models are drawn at the end of the frame: the opacity they were asked for with. */
    private static final Map<Object, Float> FADED = new IdentityHashMap<>();

    /** A colour with the opacity of the motion that is being drawn (KrovexAnimDrawMixin, every rectangle, picture, text). */
    public static int fade(int argb) {
        return alpha >= .999f ? argb : Math.round((argb >>> 24) * alpha) << 24 | argb & 0xFFFFFF;
    }

    /** An item (or 3D model) was put into the frame. */
    public static void faded(Object element) {
        if (alpha >= .999f) return;
        if (FADED.size() > 4000) FADED.clear();
        FADED.put(element, alpha);
    }

    /** The colour the finished picture of an item / 3D model is drawn with (its colours are premultiplied). */
    public static int fadedColour(Object element, int argb) {
        if (FADED.isEmpty() || argb != -1) return argb;
        Float a = FADED.remove(element);
        if (a == null) return argb;
        int v = Math.round(255 * Math.clamp(a, 0f, 1f));
        return v << 24 | v << 16 | v << 8 | v;
    }

    /** One matrix + opacity put on; {@link #off} takes it off again. */
    private static float put(DrawContext c, Pose p, float px, float py) {
        var m = c.getMatrices();
        m.pushMatrix();
        m.translate(px + p.x, py + p.y);
        m.scale(p.sx, p.sy);
        m.translate(-px, -py);
        float before = alpha;
        alpha = before * p.alpha;
        return before;
    }

    private static void off(DrawContext c, float before) {
        alpha = before;
        c.getMatrices().popMatrix();
    }

    // ------------------------------------------------------------------ menus (inventory, chests ...)

    private static WeakReference<HandledScreen<?>> menu = new WeakReference<>(null);
    private static float menuT = 1;
    private static long menuSeen;
    private static boolean menuMoves;            // this frame's menu is drawn with menuPose
    private static final Pose menuPose = new Pose();
    private static float menuX, menuY;           // the menu's middle
    private static int menuDepth;                // > 0 = the matrix is on
    private static float menuAlpha;

    /** The menu starts a new frame: nothing moves until {@link #menuBackground} says so. */
    public static void menuFrame() {
        menuDepth = 0;
        menuMoves = false;
        if (!FADED.isEmpty()) FADED.clear();                                                  // the last frame is long drawn
    }

    /**
     * The menu's own background comes next (vanilla's darkening is already drawn and stays still): works out this frame and
     * puts the matrix on. True = it is on, call {@link #menuOff}.
     */
    public static boolean menuBackground(HandledScreen<?> screen, DrawContext c) {
        long now = System.nanoTime();
        int style = on() ? style("open") : ScreenMotion.OFF;
        if (style <= ScreenMotion.OFF) {
            menuT = 1;
            menuSeen = now;
            if (menu.get() != screen) menu = new WeakReference<>(screen);
            return false;
        }
        if (menu.get() != screen) {
            // a server menu that swaps its page opens a new screen right after the old one: that is not "opening"
            boolean page = menu.get() != null && now - menuSeen < 150_000_000L;
            menu = new WeakReference<>(screen);
            menuT = page ? 1 : 0;
        } else if (menuT < 1) {
            menuT += passed(menuSeen, now) / ScreenMotion.openTime(style);
        }
        menuSeen = now;
        if (menuT >= 1) return false;
        HandledScreenAccess a = (HandledScreenAccess) screen;
        menuX = a.krovex$x() + a.krovex$backgroundWidth() / 2f;
        menuY = a.krovex$y() + a.krovex$backgroundHeight() / 2f;
        ScreenMotion.open(style, menuT, menuPose);
        menuMoves = true;
        return menuOn(c);
    }

    /** Puts this frame's menu matrix on (slots, items, buttons, recipe book, effects). False = nothing to do. */
    public static boolean menuOn(DrawContext c) {
        if (!menuMoves || MinecraftClient.getInstance().currentScreen != menu.get()) return false;
        if (menuDepth++ > 0) return true;                                                    // villager trades: already on
        menuAlpha = put(c, menuPose, menuX, menuY);
        return true;
    }

    public static void menuOff(DrawContext c) {
        if (menuDepth <= 0) return;
        if (--menuDepth == 0) off(c, menuAlpha);
    }

    /** 3D models in a menu (you, armor stand, book, banner) ignore the matrix: their box is moved instead. */
    public static SpecialGuiElementRenderState model(SpecialGuiElementRenderState e) {
        if (menuDepth <= 0) return e;
        float s = Math.min(menuPose.sx, menuPose.sy);
        int x1 = Math.round(menuX + menuPose.x + (e.x1() - menuX) * menuPose.sx), x2 = Math.round(menuX + menuPose.x + (e.x2() - menuX) * menuPose.sx);
        int y1 = Math.round(menuY + menuPose.y + (e.y1() - menuY) * menuPose.sy), y2 = Math.round(menuY + menuPose.y + (e.y2() - menuY) * menuPose.sy);
        x2 = Math.max(x2, x1 + 2);
        y2 = Math.max(y2, y1 + 2);
        SpecialGuiElementRenderState out = switch (e) {
            case EntityGuiElementRenderState m -> new EntityGuiElementRenderState(m.renderState(), m.translation(), m.rotation(),
                    m.overrideCameraAngle(), x1, y1, x2, y2, m.scale() * s, m.scissorArea());
            case BookModelGuiElementRenderState m -> new BookModelGuiElementRenderState(m.bookModel(), m.texture(), m.open(), m.flip(),
                    x1, y1, x2, y2, m.scale() * s, m.scissorArea());
            case BannerResultGuiElementRenderState m -> new BannerResultGuiElementRenderState(m.flag(), m.baseColor(),
                    m.resultBannerPatterns(), x1, y1, x2, y2, m.scissorArea());
            case SignGuiElementRenderState m -> new SignGuiElementRenderState(m.signModel(), m.woodType(), x1, y1, x2, y2,
                    m.scale() * s, m.scissorArea());
            default -> e;
        };
        faded(out);
        return out;
    }

    // ------------------------------------------------------------------ hotbar

    private static final Identifier SELECTION = Identifier.ofVanilla("hud/hotbar_selection");
    private static final ScreenMotion.Box BOX = new ScreenMotion.Box();
    private static long boxSeen;
    private static int slot = -1;
    private static float bounceT = 1;

    /** One picture of the hotbar is about to be drawn: draws it (moved) and returns true, or false = nothing done. */
    public static boolean box(DrawContext c, Identifier sprite, int x, int y, int w, int h, Runnable picture) {
        if (sprite == null || !sprite.equals(SELECTION)) return false;
        if (!on()) { BOX.forget(); slot = -1; bounceT = 1; return false; }
        long now = System.nanoTime();
        boolean shown = now - boxSeen < 500_000_000L;
        float dt = passed(boxSeen, now);
        boxSeen = now;
        int at = Math.round((x - (c.getScaledWindowWidth() / 2f - 92)) / 20f);
        if (at < 0 || at > 8) { BOX.forget(); slot = -1; return false; }                      // another mod's own hotbar
        if (!shown || slot < 0) { BOX.jump(at); slot = at; bounceT = 1; }
        if (at != slot) { slot = at; bounceT = 0; } else if (bounceT < 1) bounceT += dt / ScreenMotion.BOUNCE;
        BOX.step(style("hotbar"), at, dt);
        if (!BOX.moving()) return false;
        drawBox(c, BOX, x + (BOX.left() - at) * 20, x, y, w, h, picture);
        return true;
    }

    /**
     * The box with its left edge at {@code left}; {@code picture} draws it at x, y with size w x h. A stretched box is drawn as
     * left end, middle and right end, so only the middle gets longer and the frame keeps its thickness.
     */
    private static void drawBox(DrawContext c, ScreenMotion.Box box, float left, int x, int y, int w, int h, Runnable picture) {
        float more = (box.width() - 1) * 20;
        if (more < .4f) { piece(c, left, 1, x, picture); return; }
        int from = (int) Math.ceil(left + 6), to = (int) Math.floor(left + w + more - 6);
        float wide = (w + more) / w * 3;                                                      // its ends lie far outside the middle
        clipped(c, from - 40, from, left, 1, x, y, h, picture);
        clipped(c, from, to, left + (w + more) / 2 - w * wide / 2, wide, x, y, h, picture);
        clipped(c, to, to + 40, left + more, 1, x, y, h, picture);
    }

    private static void clipped(DrawContext c, int from, int to, float left, float wide, int x, int y, int h, Runnable picture) {
        c.enableScissor(from, y - 8, to, y + h + 8);
        try {
            piece(c, left, wide, x, picture);
        } finally {
            c.disableScissor();
        }
    }

    private static void piece(DrawContext c, float left, float wide, int x, Runnable picture) {
        var m = c.getMatrices();
        m.pushMatrix();
        m.translate(left, 0);
        m.scale(wide, 1);
        m.translate(-x, 0);
        try {
            picture.run();
        } finally {
            m.popMatrix();
        }
    }

    public static void boxOff(DrawContext c) { c.getMatrices().popMatrix(); }

    /** An item of the hotbar is about to be drawn ({@code seed} = 1..9 for the slots). True = call {@link #boxOff}. */
    public static boolean hotbarItem(DrawContext c, int x, int y, int seed) {
        if (bounceT >= 1 || seed - 1 != slot || !on() || !Features.flag(ID, "bounce", true)) return false;
        ScreenMotion.bounce(bounceT, POSE);
        var m = c.getMatrices();
        m.pushMatrix();
        m.translate(x + 8, y + 12 + POSE.y);
        m.scale(POSE.sx, POSE.sy);
        m.translate(-x - 8, -y - 12);
        return true;
    }

    // ------------------------------------------------------------------ hearts

    private static WeakReference<Object> heartsOf = new WeakReference<>(null);
    private static int health = -1, heartsLeft, heartStyle;
    private static float heartT = 1;
    private static long heartSeen;
    private static boolean hurt;

    /** The health bar starts at gui x {@code left} and shows {@code now} half hearts (absorption included). */
    public static void hearts(Object player, int left, int points) {
        if (!on()) { health = -1; heartT = 1; return; }
        long now = System.nanoTime();
        heartStyle = style("hearts");
        if (heartT < 1) heartT += passed(heartSeen, now) / ScreenMotion.heartTime(heartStyle);
        boolean same = heartsOf.get() == player && now - heartSeen < 1_000_000_000L;
        heartSeen = now;
        heartsLeft = left;
        if (!same) { heartsOf = new WeakReference<>(player); heartT = 1; }
        else if (health >= 0 && points != health) { hurt = points < health; heartT = 0; }
        health = points;
    }

    /** One heart is about to be drawn. True = its matrix is on, call {@link #boxOff}. */
    public static boolean heart(DrawContext c, int x, int y) {
        if (heartT >= 1) return false;
        ScreenMotion.heart(heartStyle, heartT, Math.round((x - heartsLeft) / 8f), hurt, POSE);
        if (POSE.y == 0 && POSE.sx == 1) return false;
        var m = c.getMatrices();
        m.pushMatrix();
        m.translate(x + 4.5f, y + 4.5f + POSE.y);
        m.scale(POSE.sx, POSE.sy);
        m.translate(-x - 4.5f, -y - 4.5f);
        return true;
    }

    // ------------------------------------------------------------------ scoreboard and Tab list

    private static long boardSeen;
    private static float boardT = 1, listAlpha;

    /** The scoreboard is about to be drawn. True = call {@link #listOff}. */
    public static boolean board(DrawContext c) {
        long now = System.nanoTime(), before = boardSeen;
        boardSeen = now;
        if (!on()) { boardT = 1; return false; }
        int style = style("board");
        // new = it was not on screen for a moment (many servers swap the objective all the time: that is not new)
        if (now - before > 400_000_000L) boardT = 0; else if (boardT < 1) boardT += passed(before, now) / (ScreenMotion.LIST * 1.35f);
        if (boardT >= 1 || style <= 0) return false;
        listAlpha = put(c, ScreenMotion.list(style, true, boardT, POSE), 0, 0);
        return true;
    }

    /** Next moment of the Tab list's motion: {@code t} is kept by the list itself (KrovexAnimTabMixin). */
    public static float tabStep(float t, long before) {
        return t >= 1 || !on() ? 1 : t + passed(before, System.nanoTime()) / ScreenMotion.LIST;
    }

    public static boolean tab(DrawContext c, float t) {
        if (t >= 1 || !on()) return false;
        int style = style("tab");
        if (style <= 0) return false;
        listAlpha = put(c, ScreenMotion.list(style, false, t, POSE), 0, 0);
        return true;
    }

    public static void listOff(DrawContext c) { off(c, listAlpha); }

    // ------------------------------------------------------------------ item tooltips

    private static WeakReference<Object> tipOf = new WeakReference<>(null);
    private static long tipSeen;
    private static float tipT = 1, tipAlpha;

    /** A tooltip is about to be drawn at the mouse. Only for the slots of a menu. True = call {@link #tooltipOff}. */
    public static boolean tooltip(DrawContext c, int mouseX, int mouseY) {
        if (!on() || !(MinecraftClient.getInstance().currentScreen instanceof HandledScreen<?> s)) return false;
        Object over = ((HandledScreenAccess) s).krovex$focusedSlot();
        if (over == null || style("tooltip") <= 0) return false;
        long now = System.nanoTime();
        if (tipOf.get() != over || now - tipSeen > 150_000_000L) { tipOf = new WeakReference<>(over); tipT = 0; }
        else if (tipT < 1) tipT += passed(tipSeen, now) / ScreenMotion.TOOLTIP;
        tipSeen = now;
        if (tipT >= 1) return false;
        tipAlpha = put(c, ScreenMotion.tooltip(tipT, POSE), mouseX, mouseY);
        return true;
    }

    public static void tooltipOff(DrawContext c) { off(c, tipAlpha); }

    // ------------------------------------------------------------------ chat

    private static boolean chatDrawing;          // the chat is being drawn on screen (not searched for a click)
    private static float chatTick, lineX, lineY;
    private static int chatStyle;

    public static void chatBegin(int tick) {
        lineX = lineY = 0;
        chatDrawing = on() && (chatStyle = style("chat")) > 0;
        if (chatDrawing) chatTick = tick + MinecraftClient.getInstance().getRenderTickCounter().getTickProgress(false);
    }

    public static void chatEnd() { chatDrawing = false; lineX = lineY = 0; }

    /**
     * One line of the chat comes next: works out where it is right now.
     *
     * @param lines    all laid out lines, newest first
     * @param row      0 = the lowest line on screen
     * @param scrolled lines scrolled up (Rise only moves the chat at its end)
     * @return its opacity
     */
    public static float chatLine(List<ChatHudLine.Visible> lines, ChatHudLine.Visible line, int row, int scrolled, float opacity) {
        lineX = lineY = 0;
        if (!chatDrawing || line == null) return opacity;
        float secs = ScreenMotion.CHAT / speed(), t = (chatTick - line.addedTime()) / 20f / secs;
        // Better Chat's own fade already brings a new line in; a repeated message ("x2") is not a new line
        boolean fades = ChatPlus.fade(), again = ChatPlus.on() && ChatPlus.lastCount > 1 && ChatPlus.lastLine != null
                && ChatPlus.lastLine.creationTick() == line.addedTime();
        if (chatStyle == ScreenMotion.RISE) {
            if (scrolled > 0 || again) return opacity;
            float missing = 0;
            for (int i = 0; i <= row && i < lines.size() && missing < 3; i++) {
                float age = (chatTick - lines.get(i).addedTime()) / 20f / secs;
                if (age >= 1) break;                                                          // older ones are all in place
                missing += ScreenMotion.chatMissing(age);
            }
            lineY = Math.min(missing, 3) * 9 * (1 + MinecraftClient.getInstance().options.getChatLineSpacing().getValue().floatValue());
            return t >= 1 || fades ? opacity : opacity * ScreenMotion.chatRiseAlpha(t);
        }
        if (t >= 1 || again) return opacity;
        ScreenMotion.chatSlide(t, POSE);
        lineX = POSE.x;
        return fades ? opacity : opacity * POSE.alpha;
    }

    public static void chatLineDone() { lineX = lineY = 0; }

    /** A piece of a chat line (background, mark) is about to be drawn. True = call {@link #boxOff}. */
    public static boolean chatPart(DrawContext c) {
        if (!chatDrawing || lineX == 0 && lineY == 0) return false;
        c.getMatrices().pushMatrix();
        c.getMatrices().translate(lineX, lineY);
        return true;
    }

    /** The place of a chat line's text, or null when it does not move. */
    public static DrawnTextConsumer.Transformation chatText(DrawnTextConsumer.Transformation t) {
        if (!chatDrawing || t == null || lineX == 0 && lineY == 0) return null;
        return t.withPose(new Matrix3x2f(t.pose()).translate(lineX, lineY));
    }

    // ------------------------------------------------------------------ preview

    private static final Identifier INVENTORY = Identifier.ofVanilla("textures/gui/container/inventory.png");
    private static final Identifier BAR = Identifier.ofVanilla("hud/hotbar");
    private static final Item[] KIT = {Items.DIAMOND_SWORD, Items.ENDER_PEARL, Items.GOLDEN_APPLE, Items.BOW, Items.SHIELD,
            Items.OAK_PLANKS, Items.TOTEM_OF_UNDYING, Items.COOKED_BEEF, Items.WATER_BUCKET};
    private static final int[] TOUR = {0, 1, 2, 6, 3, 4};
    private static final ScreenMotion.Box SHOW = new ScreenMotion.Box();
    private static long showSeen;

    /** The preview box in the module's settings: a menu opening and a hotbar being used (Kx units; clipped). */
    public static void preview(ModuleState s, float x, float y, float w, float h) {
        GameView.fill(x, y, w, h, 1.2f);
        boolean run = s.enabled() && !KxPrefs.get().reduceAnimations;
        float speed = (float) Math.clamp(s.value("speed", 1), .5, 2);
        int open = run ? (int) Math.round(s.value("open", 1)) : 0, bar = run ? (int) Math.round(s.value("hotbar", 1)) : 0;
        long now = System.nanoTime();
        if (now - showSeen > 500_000_000L) SHOW.forget();
        float dt = Math.clamp((now - showSeen) / 1e9f, 0f, .05f) * speed;
        showSeen = now;
        double clock = now / 1e9;
        DrawContext c = Kx.c;
        float gui = Kx.px(w) / 212f;                                                          // screen pixels of one gui pixel

        float shown = (float) (clock % 2.2);
        if (shown < 1.7f) {
            Pose p = open > 0 ? ScreenMotion.open(open, shown * speed / ScreenMotion.openTime(open), new Pose()) : new Pose();
            var m = PreviewKit.at(x + w / 2, y + h * .42f, gui * .82f);
            float before = alpha;
            try {
                m.translate(p.x, p.y);
                m.scale(p.sx, p.sy);
                alpha = before * p.alpha;
                c.drawTexture(RenderPipelines.GUI_TEXTURED, INVENTORY, -88, -83, 0f, 0f, 176, 166, 256, 256);
                for (int i = 0; i < 9; i++) c.drawItem(new ItemStack(KIT[i]), -80 + i * 18, 59);
            } finally {
                alpha = before;
                m.popMatrix();
            }
        }

        double step = clock / .62;
        int at = TOUR[(int) (Math.floor(step) % TOUR.length)];
        SHOW.step(bar, at, dt);
        var m = PreviewKit.at(x + w / 2, y + h - 26 * gui / Math.max(.01f, Kx.px(1)), gui);
        try {
            c.drawGuiTexture(RenderPipelines.GUI_TEXTURED, BAR, -91, 0, 182, 22);
            drawBox(c, SHOW, -92 + SHOW.left() * 20, 0, -1, 24, 23,
                    () -> c.drawGuiTexture(RenderPipelines.GUI_TEXTURED, SELECTION, 0, -1, 24, 23));
            for (int i = 0; i < 9; i++) {
                Pose p = run && i == at && s.flag("bounce", true)
                        ? ScreenMotion.bounce((float) (step % 1) * .62f * speed / ScreenMotion.BOUNCE, new Pose()) : new Pose();
                m.pushMatrix();
                m.translate(-88 + i * 20 + 8, 3 + 12 + p.y);
                m.scale(p.sx, p.sy);
                c.drawItem(new ItemStack(KIT[i]), -8, -12);
                m.popMatrix();
            }
        } finally {
            m.popMatrix();
        }
        if (!s.enabled()) PreviewKit.note("Module is off", x, y);
        else if (!run) PreviewKit.note("Off: Reduce animations is on", x, y);
    }
}
