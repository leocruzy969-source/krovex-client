package com.krovex.client.gui.kx.screens;

import com.krovex.client.features.ChatSymbols;
import com.krovex.client.features.ChatView;
import com.krovex.client.gui.deck.DeckChat;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPrefs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ChatInputSuggestor;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;

import java.util.List;

/**
 * Krovex chat (design/new-gui/Chat.dc.html), shown when Custom chat is ON (its own setting, not Custom menu). It IS
 * vanilla's ChatScreen: the same text field, history (Up/Down), command suggestions, click / hover / copy on messages,
 * and anything other mods add to ChatScreen keep working; Krovex only changes the look (glass message panel and input
 * bar in vanilla's own place at the very bottom, so it never covers the newest lines); the Custom chat switch sits
 * inside the bar at its right end, away from the messages. Better Chat's tabs, search, filter and symbols: DeckChat.
 */
public final class KxChatScreen extends ChatScreen {
    private final long openedAt = System.nanoTime();
    private final DeckChat controls = new DeckChat(symbol -> chatField.write(symbol));
    private int mostLines;                                     // the panel keeps its height while a tab or a search shows less

    public KxChatScreen(String text, boolean draft) { super(text, draft); }

    /** The Krovex chat for a vanilla ChatScreen that is about to open (same text and draft state). */
    public static Screen of(ChatScreen s) {
        List<String> strings = KxHost.fieldsOf(s, String.class);   // chatLastMessage, originalChatText
        String text = strings.size() > 1 ? strings.get(1) : "";
        Boolean draft = KxHost.field(s, Boolean.class);
        boolean d = false;
        for (var f : ChatScreen.class.getDeclaredFields()) {
            if (f.getType() != boolean.class || java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
            try { f.setAccessible(true); d = f.getBoolean(s); } catch (ReflectiveOperationException | RuntimeException ignored) { }
        }
        return new KxChatScreen(text == null ? "" : text, d);
    }

    private static float cornerX, cornerY, cornerW, cornerH;   // the in-bar switch, design units
    /** Units the switches were drawn with: clicks arrive between frames, when Kx.u may hold a later HUD / overlay frame's. */
    private static float cornerU = 1, vanillaU = 1, vanillaW, vanillaH;

    /** Input bar in GUI pixels, where vanilla puts its own: 2 px from the sides, the bottom 15 px of the screen. */
    private static final int BAR_TOP = 15, BAR_BOTTOM = 1, FIELD_X = 16;
    private static final String HINT = "Enter to send";

    private static final String SWITCH = "Krovex chat";
    /** Room for the symbol button left of the hint. */
    private static final int SMILE = 17;

    /** Right end of the bar (hint, divider, "Krovex chat" switch), in GUI pixels. */
    private int hintGui() {
        if (textRenderer == null) return 130;
        return (ChatView.symbols() ? SMILE : 0) + 8 + textRenderer.getWidth(HINT) + 8 + 1 + 8 + textRenderer.getWidth(SWITCH) + 5 + 16 + 6;
    }

    @Override
    protected void init() {
        super.init();
        placeField();
    }

    @Override
    public void resize(int width, int height) {
        super.resize(width, height);
        placeField();
    }

    /** Vanilla's text field sits inside the bar, after the prompt mark, before the hint (same row as vanilla). */
    private void placeField() {
        if (chatField == null) return;
        chatField.setX(FIELD_X);
        chatField.setY(height - 12);
        chatField.setWidth(Math.max(40, width - FIELD_X - 4 - hintGui()));
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        ChatHud hud = client.inGameHud.getChatHud();
        float panelTop = height - 40, panelRight = 1, smileX = -1;
        // ---- glass behind the messages and the input bar (drawn first, vanilla text goes on top)
        Kx.begin(context, mouseX, mouseY, 900f);
        try {
            float t = (System.nanoTime() - openedAt) / 1e9f;
            float in = Kx.reduced() ? 1 : Kx.easeOut(Math.clamp(t / .2f, 0f, 1f));
            Kx.pushAlpha(in);
            float k = (float) client.getWindow().getScaleFactor() / Kx.u;    // gui px -> design units
            int accent = Kx.col(0xFFC4B5FD);
            // messages: a soft dark panel with an accent edge, ending well above the input bar (vanilla's spot)
            int lines = Math.min(hud.getVisibleLineCount(), visibleLines(hud));
            boolean nothing = lines == 0 && ChatView.narrowed();
            mostLines = Math.max(lines, Math.min(mostLines, hud.getVisibleLineCount()));
            if (ChatView.narrowed()) lines = Math.max(1, mostLines);
            if (lines > 0) {
                double scale = client.options.getChatScale().getValue();
                double spacing = client.options.getChatLineSpacing().getValue();
                float lineGui = (float) (9 * (spacing + 1) * scale);
                float bottomGui = height - 40;
                float topGui = bottomGui - lines * lineGui;
                float widthGui = (float) (ChatHud.getWidth(client.options.getChatWidth().getValue()) * scale) + 10;
                panelTop = topGui - 4;
                panelRight = 1 + widthGui;
                float px = 1 * k, py = (topGui - 4) * k, pw = widthGui * k, ph = (bottomGui - topGui + 7) * k;
                Kx.shadow(px, py, pw, ph, 8 * k, 4 * k, 16 * k, 0x660A021E);
                Kx.box(px, py, pw, ph, 5 * k, Kx.grad(180, 0x8C1A0E36, 0xA60E0820), 1, 0x26FFFFFF);
                Kx.rect(px + 1.5f * k, py + 4 * k, 1.5f * k, ph - 8 * k, .75f * k, Kx.on());
                if (nothing) Kx.textRaw("No messages here", px + 7 * k, (bottomGui - 10) * k, 8 * k, 500, 0x99E6DEFB);
            }
            // input bar: vanilla's place and size, Krovex look
            float bx = 2 * k, by = Kx.H - BAR_TOP * k, bw = Kx.W - 4 * k, bh = (BAR_TOP - BAR_BOTTOM) * k;
            float focus = Kx.approach("chat-bar-focus", chatField.isFocused() && !chatField.getText().isEmpty() ? 1 : 0, .15f);
            Kx.shadow(bx, by, bw, bh, 5 * k, 3 * k, 14 * k, 0x800A021E);
            Kx.box(bx, by, bw, bh, 5 * k, Kx.grad(180, 0xF5201238, 0xF7120A24), 1,
                    mix(0x40FFFFFF, Kx.col(0xB3C4B5FD), focus));
            // prompt mark, placeholder, hint
            float ts = 8 * k;
            String mark = chatField.getText().startsWith("/") ? "/" : ">";
            Kx.textRaw(mark, bx + 5 * k, by + (bh - ts) / 2 - .5f * k, ts, 800, accent);
            if (chatField.getText().isEmpty())
                Kx.textRaw("Type a message or /command", FIELD_X * k, by + (bh - ts) / 2, ts, 500, 0x80E6DEFB);
            // right end: "Enter to send" | Krovex chat [switch]   (the switch lives in the bar, never over the messages)
            float sw = 16 * k, sh = 9 * k, sx = bx + bw - 6 * k - sw, sy = by + (bh - sh) / 2;
            float lw = textRenderer.getWidth(SWITCH) * k, lx = sx - 5 * k - lw;
            float dx = lx - 8 * k;
            float hw = textRenderer.getWidth(HINT) * k;
            Kx.textRaw(HINT, dx - 8 * k - hw, by + (bh - ts) / 2, ts, 600, 0x66E6DEFB);
            if (ChatView.symbols()) smileX = (dx - 8 * k - hw) / k - SMILE / 2f;
            Kx.rect(dx, by + 3 * k, Math.max(1, k * .5f), bh - 6 * k, 0, 0x33FFFFFF);
            cornerX = lx - 3 * k; cornerY = by; cornerW = sx + sw + 3 * k - cornerX; cornerH = bh; cornerU = Kx.u;
            boolean on = KxPrefs.get().customChat;
            boolean hot = Kx.hover("chat-switch", cornerX, cornerY, cornerW, cornerH);
            if (Kx.clicked("chat-switch", cornerX, cornerY, cornerW, cornerH)) { Kx.blip(); setCustomChat(!on, this); }
            Kx.textRaw(SWITCH, lx, by + (bh - ts) / 2, ts, 700, hot ? 0xFFFFFFFF : 0xB3E6DEFB);
            float knob = Kx.approach("chat-switch#k", on ? 1 : 0, .15f);
            Kx.rect(sx, sy, sw, sh, sh / 2, on ? Kx.switchOn() : Kx.solid(0x4DFFFFFF));
            float kd = sh - 2 * k;
            Kx.rect(sx + k + (sw - kd - 2 * k) * knob, sy + k, kd, kd, kd / 2, 0xFFFFFFFF);
            Kx.popAlpha();
        } finally { Kx.end(); }

        hud.render(context, textRenderer, client.inGameHud.getTicks(), mouseX, mouseY, true, false);
        chatField.render(context, mouseX, mouseY, delta);
        ChatInputSuggestor suggestor = KxHost.field(this, ChatInputSuggestor.class);
        if (suggestor != null) suggestor.render(context, mouseX, mouseY);
        controls.draw(context, mouseX, mouseY, 1, panelTop, panelRight, height - BAR_TOP, smileX, height - BAR_TOP + (BAR_TOP - BAR_BOTTOM) / 2f);
    }

    private static int mix(int a, int b, float t) {
        int r = 0;
        for (int sh = 0; sh < 32; sh += 8) {
            int x = a >>> sh & 255, y = b >>> sh & 255;
            r |= Math.round(x + (y - x) * t) << sh;
        }
        return r;
    }

    private int visibleLines(ChatHud hud) {
        for (var f : ChatHud.class.getDeclaredFields()) {
            if (!List.class.isAssignableFrom(f.getType())) continue;
            try {
                f.setAccessible(true);
                List<?> l = (List<?>) f.get(hud);
                if (l != null && !l.isEmpty() && l.get(0) instanceof net.minecraft.client.gui.hud.ChatHudLine.Visible) return l.size();
            } catch (ReflectiveOperationException | RuntimeException ignored) { }
        }
        return 0;
    }

    /** Changes Custom chat and swaps the open chat to the other version, keeping what was typed. */
    public static void setCustomChat(boolean on, ChatScreen current) {
        KxPrefs p = KxPrefs.get();
        p.customChat = on;
        p.save();
        if (current == null) return;
        String text = current instanceof KxChatScreen k ? k.chatField.getText() : "";
        MinecraftClient mc = MinecraftClient.getInstance();
        KxHost.later(() -> mc.setScreen(on ? new KxChatScreen(text, false) : new ChatScreen(text, false)));
    }

    /** Clicks on the corner switch go to Krovex; everything else is vanilla chat (messages, suggestions, field). */
    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        Kx.mousePressed(click.x(), click.y(), click.button());
        if (overCorner(click.x(), click.y())) return true;
        if (controls.click(click.button())) return true;
        return super.mouseClicked(click, doubled);
    }

    /** The pointer is on a tab, a button or a window of Better Chat. */
    public boolean overPanel() { return controls.over(); }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        return controls.wheel(vertical) || super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override
    public boolean keyPressed(KeyInput input) { return controls.key(input) || super.keyPressed(input); }

    @Override
    public boolean charTyped(CharInput input) {
        if (controls.chr(input)) return true;
        boolean typed = super.charTyped(input);
        if (typed && input.codepoint() == ' ' && ChatView.names()) named();
        return typed;
    }

    /** ":heart: " just typed: the symbol takes its place. */
    private void named() {
        String text = chatField.getText(), done = ChatSymbols.replace(text);
        if (done.equals(text)) return;
        int end = done.length() - (text.length() - Math.min(chatField.getCursor(), text.length()));   // what follows the cursor stays after it
        chatField.setText(done);
        chatField.setCursor(Math.clamp(end, 0, done.length()), false);
    }

    @Override
    public void removed() {
        super.removed();
        ChatView.closed();
    }

    @Override
    public boolean mouseReleased(Click click) {
        Kx.mouseReleased(click.x(), click.y(), click.button());
        if (overCorner(click.x(), click.y())) return true;
        return super.mouseReleased(click);
    }

    /** With Custom chat OFF the vanilla chat still shows the switch, so it can be turned back on. */
    public static void registerVanillaCorner() {
        net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (screen.getClass() != ChatScreen.class) return;
            net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.afterRender(screen).register((s, ctx, mx, my, delta) -> {
                if (KxPrefs.get().customChat) return;
                ctx.createNewRootLayer();
                Kx.begin(ctx, mx, my, 900f);
                vanillaU = Kx.u; vanillaW = Kx.W; vanillaH = Kx.H;
                try {
                    String sub = "Off. Showing the vanilla chat.";
                    float cw = 16 + Math.max(Kx.textW("Custom chat", 13, 800), Kx.textW(sub, 12, 500)) + 14 + 56 + 12;
                    float x = Kx.W - 40 - cw, y = Kx.H - 14 - 56 - 30;     // above vanilla's input row
                    Kx.glass(x, y, cw, 56, 20, Kx.grad(160, 0xE628125A, 0xF0160934));
                    Kx.text("Custom chat", x + 16, y + 12, 13, 800, 0xFFFFFFFF);
                    Kx.text(sub, x + 16, y + 30, 12, 500, 0xFFE6DEFB);
                    if (Kx.toggle("corner-chat-v", x + cw - 12 - 56, y + 6, false)) setCustomChat(true, (ChatScreen) s);
                } finally { Kx.end(); }
            });
            net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents.allowMouseClick(screen).register((s, click) -> {
                if (KxPrefs.get().customChat || !overVanillaCorner(click.x(), click.y())) return true;
                Kx.mousePressed(click.x(), click.y(), click.button());
                return false;
            });
            net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents.allowMouseRelease(screen).register((s, click) -> {
                if (KxPrefs.get().customChat) return true;
                Kx.mouseReleased(click.x(), click.y(), click.button());
                return !overVanillaCorner(click.x(), click.y());
            });
        });
    }

    private static boolean overVanillaCorner(double gx, double gy) {
        float x = (float) (gx * Kx.guiScale() / vanillaU), y = (float) (gy * Kx.guiScale() / vanillaU);
        return x >= vanillaW - 40 - 360 && y >= vanillaH - 14 - 56 - 30 && x < vanillaW - 40 && y < vanillaH - 14 - 30;
    }

    private boolean overCorner(double gx, double gy) {
        float x = (float) (gx * Kx.guiScale() / cornerU), y = (float) (gy * Kx.guiScale() / cornerU);
        return x >= cornerX && y >= cornerY && x < cornerX + cornerW && y < cornerY + cornerH;
    }
}
