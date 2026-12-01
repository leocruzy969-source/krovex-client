package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPrefs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ChatInputSuggestor;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.hud.ChatHud;

import java.util.List;

/**
 * Krovex chat (design/new-gui/Chat.dc.html), shown when Custom chat is ON (its own setting, not Custom menu). It IS
 * vanilla's ChatScreen: the same text field, history (Up/Down), command suggestions, click / hover / copy on messages,
 * and anything other mods add to ChatScreen keep working; Krovex only changes the look (glass message panel and input
 * bar) and moves the input row so the Custom chat corner switch fits next to it.
 */
public final class KxChatScreen extends ChatScreen {
    private final long openedAt = System.nanoTime();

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

    /** Bar geometry in design units (left 32, 52 high, bottom aligned with the corner switch). */
    private static final float BAR_X = 32, BAR_H = 52;

    private float barW() { return Math.min(900, Kx.W - 40 - 360 - 24 - BAR_X); }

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

    /** Moves vanilla's text field into the glass bar (design units -> gui pixels). */
    private void placeField() {
        if (chatField == null || client == null) return;
        float gs = (float) client.getWindow().getScaleFactor();
        float u = client.getWindow().getFramebufferHeight() / 900f;            // same mapping as Kx.begin(…, 900)
        float toGui = u / gs;
        float W = client.getWindow().getFramebufferWidth() / u, H = 900f;
        float bw = Math.min(900, W - 40 - 360 - 24 - BAR_X);
        float chipW = 120;
        int x = Math.round((BAR_X + 16) * toGui);
        int y = Math.round((H - 14 - BAR_H / 2) * toGui - 6);
        int w = Math.max(40, Math.round((bw - 16 - chipW - 12) * toGui));
        chatField.setX(x);
        chatField.setY(y);
        chatField.setWidth(w);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        ChatHud hud = client.inGameHud.getChatHud();
        // ---- glass behind the messages and the input bar (drawn first, vanilla text goes on top)
        Kx.begin(context, mouseX, mouseY, 900f);
        try {
            float t = (System.nanoTime() - openedAt) / 1e9f;
            Kx.pushAlpha(Kx.reduced() ? 1 : Math.clamp(t / .25f, 0f, 1f));
            int lines = Math.min(hud.getVisibleLineCount(), visibleLines(hud));
            if (lines > 0) {
                float gs = (float) client.getWindow().getScaleFactor();
                double scale = client.options.getChatScale().getValue();
                double spacing = client.options.getChatLineSpacing().getValue();
                float lineGui = (float) (9 * (spacing + 1) * scale);
                float bottomGui = height - 40;
                float topGui = bottomGui - lines * lineGui;
                float widthGui = (float) (ChatHud.getWidth(client.options.getChatWidth().getValue()) * scale) + 12;
                float k = gs / Kx.u;                                          // gui px -> design units
                Kx.glass(4 * k - 6, topGui * k - 14, widthGui * k + 12, (bottomGui - topGui) * k + 26, 22, Kx.grad(160, 0x9928125A, 0xAD160934));
            }
            float bw = barW(), by = Kx.H - 14 - BAR_H;
            Kx.glass(BAR_X, by, bw, BAR_H, 18, Kx.grad(160, 0x9928125A, 0xAD160934));
            Kx.chip("ENTER to send", BAR_X + bw - 8 - Kx.chipW("ENTER to send", 11), by + BAR_H / 2 - 11);
            if (chatField.getText().isEmpty())
                Kx.text("Type a message or /command", BAR_X + 26, by + BAR_H / 2 - 9, 15, 500, 0x99E6DEFB);
            Kx.popAlpha();
            corner();             // same pass as the glass (one Kx frame per render, so its click is seen); no chat text sits there
        } finally { Kx.end(); }

        hud.render(context, textRenderer, client.inGameHud.getTicks(), mouseX, mouseY, true, false);
        chatField.render(context, mouseX, mouseY, delta);
        ChatInputSuggestor suggestor = KxHost.field(this, ChatInputSuggestor.class);
        if (suggestor != null) suggestor.render(context, mouseX, mouseY);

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

    /** "Custom chat" switch (bottom right), the chat's own setting. */
    private void corner() {
        boolean on = KxPrefs.get().customChat;
        String sub = on ? "Krovex chat is on. Turn off for the vanilla chat." : "Off. Showing the vanilla chat.";
        float w = 16 + Math.max(Kx.textW("Custom chat", 13, 800), Kx.textW(sub, 12, 500)) + 14 + 56 + 12, h = 56;
        float x = Kx.W - 40 - w, y = Kx.H - 14 - h;
        Kx.glass(x, y, w, h, 20, Kx.grad(160, 0xE628125A, 0xF0160934));
        Kx.text("Custom chat", x + 16, y + 12, 13, 800, 0xFFFFFFFF);
        Kx.text(sub, x + 16, y + 30, 12, 500, 0xFFE6DEFB);
        boolean nv = Kx.toggle("corner-chat", x + w - 12 - 56, y + 6, on);
        if (nv != on) setCustomChat(nv, this);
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
        return super.mouseClicked(click, doubled);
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
        float x = (float) (gx * Kx.guiScale() / Kx.u), y = (float) (gy * Kx.guiScale() / Kx.u);
        return x >= Kx.W - 40 - 360 && y >= Kx.H - 14 - 56 - 30 && x < Kx.W - 40 && y < Kx.H - 14 - 30;
    }

    private boolean overCorner(double gx, double gy) {
        float x = (float) (gx * Kx.guiScale() / Kx.u), y = (float) (gy * Kx.guiScale() / Kx.u);
        return x >= Kx.W - 40 - 360 && y >= Kx.H - 14 - 56 && x < Kx.W - 40 && y < Kx.H - 14;
    }
}
