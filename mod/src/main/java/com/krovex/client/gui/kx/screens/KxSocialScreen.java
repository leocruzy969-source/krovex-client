package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.deck.DeckGfx;
import com.krovex.client.gui.deck.DeckSocial;
import com.krovex.client.gui.deck.DeckTheme;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.screens.pause.PauseStyle;
import com.krovex.client.gui.kx.screens.title.TitleStyle;
import java.util.UUID;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;

/**
 * Social over every title screen but the Lobby (which has its own drawer) and over every pause screen: the same drawer at
 * the right edge ({@link DeckSocial}). The screen below is drawn behind it and keeps moving; a paused world stays paused.
 * Escape and a click beside it go back to it.
 */
public final class KxSocialScreen extends Screen {
    /** The second press of a double click must not hit what the first one brought up. */
    private static final long QUICK_NS = 400_000_000L;
    /** Nor may the second press (or Escape) that closed it hit the pause menu below, where "Save and Quit" can be. */
    private static final long AFTER_NS = 300_000_000L;
    private static long leftAt;

    private final Screen parent;
    private final DeckSocial window = new DeckSocial(this::close, s -> MinecraftClient.getInstance().setScreen(s));
    /** When it opened, when it was closed (0 = open), when it was last put on screen. */
    private long openedAt, closedAt, shownAt;
    private boolean drawn;

    private KxSocialScreen(Screen parent) {
        super(Text.literal("Social"));
        this.parent = parent;
    }

    /** Opens Social over a title or pause screen; {@code chat} = the player whose conversation shows, or null. */
    public static void open(Screen title, UUID chat) {
        TitleStyle.closePicker();
        PauseStyle.close();
        if (title instanceof KxPauseScreen p) p.closePopup();
        KxSocialScreen s = new KxSocialScreen(title);
        MinecraftClient.getInstance().setScreen(s);
        if (chat != null) s.window.message(chat);
    }

    /** Opens the talk with this player (null = the friends list) from a title or pause screen, wherever Social lives there. */
    public static void talk(UUID chat) {
        Screen now = MinecraftClient.getInstance().currentScreen;
        if (now instanceof KxSocialScreen s) {
            s.closedAt = 0;
            if (chat != null) s.window.message(chat);
        } else if (now != null && !DeckSocial.inLobby(now, chat)) open(now, chat);
    }

    /** The title or pause screen it lies over. */
    public Screen title() { return parent; }

    /** It went back to the screen below a moment ago: a press or Escape now still belongs to it. */
    public static boolean justLeft() { return leftAt != 0 && System.nanoTime() - leftAt < AFTER_NS; }

    private void leave() {
        leftAt = System.nanoTime();
        client.setScreen(parent);
    }

    /** Over a pause screen the world stays paused. */
    @Override public boolean shouldPause() { return parent.shouldPause(); }

    @Override
    public void onDisplayed() {
        shownAt = System.nanoTime();
        if (openedAt == 0) openedAt = shownAt;             // back from "Join this server?": it is simply there again
        closedAt = 0;
        drawn = false;
        window.show(true);
    }

    /** The title behind is not the open screen, so Minecraft does not tell it about a new window size. */
    @Override
    protected void init() {
        if (parent.width != width || parent.height != height) parent.resize(width, height);
    }

    @Override public void removed() { window.show(false); }

    @Override
    public void close() {
        if (closedAt != 0) return;
        if (DeckSocial.moves()) closedAt = System.nanoTime();
        else leave();
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        title(context, mouseX, mouseY, delta);
        context.createNewRootLayer();
        KxHost.render(this, context, mouseX, mouseY, 900f, this::ui);
        if (closedAt != 0 && System.nanoTime() - closedAt > DeckSocial.OUT * 1e9)
            client.send(() -> { if (client.currentScreen == this && closedAt != 0) leave(); });
    }

    /** One frame of the title behind, with nothing on it that answers the mouse. */
    private void title(DrawContext context, int mouseX, int mouseY, float delta) {
        DeckSocial.behind(true);
        try {
            if (parent instanceof KxTitleScreen || parent instanceof KxPauseScreen) {
                Kx.occlude(0, 0, 1e6f, 1e6f);              // the real mouse: the landscape follows it
                parent.renderWithTooltip(context, mouseX, mouseY, delta);
            } else {
                // Minecraft's own title or pause screen: what Krovex and other mods draw on it comes with the event of the open screen
                parent.renderWithTooltip(context, -1000, -1000, delta);
                ScreenEvents.afterRender(parent).invoker().afterRender(parent, context, -1000, -1000, delta);
            }
        } finally {
            DeckSocial.behind(false);
        }
    }

    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }

    private void ui() {
        DeckTheme.refresh();
        DeckGfx.setFrameExtraLeft(0);
        float g = Math.max(1e-3f, Kx.guiScale());
        DeckGfx.begin(Kx.c, Kx.mx * Kx.u / g, Kx.my * Kx.u / g);
        try {
            long now = System.nanoTime();
            window.frame((now - openedAt) / 1e9f, closedAt == 0 ? 0 : (now - closedAt) / 1e9f);
        } finally {
            DeckGfx.end();
        }
        drawn = true;
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        // before the first frame the hits are still those of the screen before this one
        if (click.button() == 0 && drawn && closedAt == 0 && System.nanoTime() - shownAt > QUICK_NS) window.press();
        return true;
    }

    @Override public boolean mouseReleased(Click click) { window.release(); return true; }
    @Override public boolean mouseDragged(Click click, double dx, double dy) { return true; }
    @Override public boolean mouseScrolled(double x, double y, double h, double v) { window.wheel((float) v); return true; }
    @Override public boolean keyPressed(KeyInput input) { if (closedAt == 0) window.key(input); return true; }
    @Override public boolean charTyped(CharInput input) { if (closedAt == 0) window.type(input); return true; }
}
