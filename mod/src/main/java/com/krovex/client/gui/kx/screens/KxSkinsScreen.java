package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.deck.DeckGfx;
import com.krovex.client.gui.deck.DeckHits;
import com.krovex.client.gui.deck.DeckSkins;
import com.krovex.client.gui.deck.DeckTheme;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxAccount;
import com.krovex.client.gui.kx.menu.KxMenuScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;

import java.nio.file.Path;
import java.util.List;

/**
 * The skin changer, opened with the Skins button in the corner of every title screen but the Lobby (which has its Wardrobe).
 * {@link DeckSkins} draws it and knows what it can do; Done, the arrow and Escape go back to the title.
 */
public final class KxSkinsScreen extends Screen {
    /** The second press of a double click must not hit what the first one brought up. */
    private static final long QUICK_NS = 400_000_000L;
    private static long closedAt = System.nanoTime() - QUICK_NS;

    private final Screen parent;
    private final DeckSkins window = new DeckSkins(this::accounts, this::cosmetics, this::close);
    private long openedAt;
    private boolean drawn, away;                    // away: the account window or the menu is open and comes back here

    private KxSkinsScreen(Screen parent) {
        super(Text.literal("Skins"));
        this.parent = parent;
    }

    /** The click on the title's Skins button. */
    public static void open(Screen title) {
        if (System.nanoTime() - closedAt > QUICK_NS) MinecraftClient.getInstance().setScreen(new KxSkinsScreen(title));
    }

    private void accounts() { away = true; client.setScreen(new KxAccountsScreen(this)); }
    private void cosmetics() { away = true; client.setScreen(KxMenuScreen.open(this, "Cosmetics")); }

    /** Also when the account window or the menu goes back to this one: another account may play now. */
    @Override
    public void onDisplayed() {
        openedAt = System.nanoTime();
        drawn = false;
        away = false;
        window.open();
    }

    @Override
    public void removed() {
        closedAt = System.nanoTime();
        window.closed(away);
    }

    @Override public void close() { client.setScreen(parent); }

    // ------------------------------------------------------------------ frame

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        KxHost.render(this, context, mouseX, mouseY, 900f, this::ui);
    }

    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }

    private void ui() {
        KxHost.background(.2f);
        DeckTheme.refresh();
        DeckGfx.setFrameExtraLeft(0);
        float g = Math.max(1e-3f, Kx.guiScale());
        DeckGfx.begin(Kx.c, Kx.mx * Kx.u / g, Kx.my * Kx.u / g);
        try {
            DeckHits.begin();
            window.draw(KxAccount.name(), KxAccount.online() ? "Playing now" : "Playing now, offline", (System.nanoTime() - openedAt) / 1e9f);
            DeckHits.applyCursor();
        } finally {
            DeckGfx.end();
        }
        drawn = true;
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        // before the first frame the hits are still those of the screen before this one
        if (click.button() == 0 && drawn && System.nanoTime() - openedAt > QUICK_NS) window.press();
        return true;
    }

    @Override public boolean mouseReleased(Click click) { if (click.button() == 0) window.release(); return true; }
    @Override public boolean mouseDragged(Click click, double dx, double dy) { return true; }
    @Override public boolean mouseScrolled(double x, double y, double h, double v) { window.wheel((float) v); return true; }
    @Override public boolean keyPressed(KeyInput input) { window.key(input); return true; }
    @Override public boolean charTyped(CharInput input) { window.type(input); return true; }
    @Override public void onFilesDropped(List<Path> files) { window.dropped(files); }
}
