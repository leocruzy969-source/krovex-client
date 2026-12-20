package com.krovex.client.gui.deck;

import com.krovex.client.gui.deck.DeckType.Style;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;

/** Better Chat's words on their own page, from the module's settings (also for players who use Minecraft's own chat). */
public final class DeckChatWordsScreen extends Screen {
    private final Screen back;
    private final DeckChatWords words = new DeckChatWords("cws");

    private DeckChatWordsScreen(Screen back) {
        super(Text.literal("Chat words"));
        this.back = back;
    }

    public static void open() {
        MinecraftClient mc = MinecraftClient.getInstance();
        mc.setScreen(new DeckChatWordsScreen(mc.currentScreen));
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, width, height, 0xB0000000);
        DeckTheme.refresh();
        DeckGfx.begin(context, mouseX, mouseY);
        try {
            DeckHits.begin();
            float[] win = DeckGfx.window();
            float w = 480, iw = w - 56, h = Math.min(DeckChatWords.height(iw) + 168, win[3] - 30);
            float x = win[0] + (win[2] - w) / 2, y = win[1] + (win[3] - h) / 2;
            DeckPauseKit.panel(x, y, w, h);
            DeckType.draw(Style.PV_TITLE, "Chat words", x + 28, y + 38, DeckTheme.TEXT);
            DeckType.draw(Style.LABEL, "Whole words only. Capital letters do not matter.", x + 28, y + 62, DeckTheme.TEXT_2);
            words.draw(x + 28, y + 84, iw, h - 164);
            DeckPauseKit.primary("cws:done", "Done", x + 28, y + h - 62, iw, 40, true, this::close);
            DeckHits.applyCursor();
        } finally {
            DeckGfx.end();
        }
    }

    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        words.unfocus();
        if (click.button() == 0) DeckHits.press();
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        words.wheel(vertical);
        return true;
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        if (input.key() == 256) close();
        else words.key(input);
        return true;
    }

    @Override public boolean charTyped(CharInput input) { return words.chr(input); }
    @Override public void close() { if (client != null) client.setScreen(back); }
    @Override public boolean shouldPause() { return false; }
}
