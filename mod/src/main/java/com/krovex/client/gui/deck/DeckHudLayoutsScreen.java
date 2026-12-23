package com.krovex.client.gui.deck;

import com.krovex.client.gui.kx.Kx;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;

/** The window that manages the HUD layouts of the active config (drawn by {@link DeckHudLayouts}). */
public final class DeckHudLayoutsScreen extends Screen {
    private final Screen back;
    private final DeckHudLayouts view = new DeckHudLayouts(this::close);

    private DeckHudLayoutsScreen(Screen back) {
        super(Text.literal("HUD layouts"));
        this.back = back;
    }

    /** Opens it over the current screen; closing goes back there. */
    public static void open() {
        MinecraftClient mc = MinecraftClient.getInstance();
        mc.setScreen(new DeckHudLayoutsScreen(mc.currentScreen));
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, width, height, client != null && client.world != null ? 0xA8000000 : 0xFF07080C);
        DeckTheme.refresh();
        DeckGfx.setFrameExtraLeft(0);
        DeckGfx.begin(context, mouseX, mouseY);
        try {
            DeckHits.begin();
            view.draw();
        } finally {
            DeckGfx.end();
        }
        Kx.begin(context, mouseX, mouseY, 720);
        try {
            view.drawStage();
        } finally {
            Kx.end();
        }
        DeckGfx.begin(context, mouseX, mouseY);
        try {
            view.drawOver();
            DeckHits.applyCursor();
        } finally {
            DeckGfx.end();
        }
    }

    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (click.button() == 0) {
            view.pressed(DeckHits.top());
            DeckHits.press();
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        if (!view.key(input) && input.key() == 256) close();
        return true;
    }

    @Override
    public boolean charTyped(CharInput input) {
        if (input.isValidChar()) view.type(input.asString());
        return true;
    }

    @Override
    public void close() {
        view.commitRename();
        if (client != null) client.setScreen(back);
    }

    @Override public boolean shouldPause() { return false; }
}
