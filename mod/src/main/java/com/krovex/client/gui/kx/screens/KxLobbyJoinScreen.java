package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.deck.DeckHits;
import com.krovex.client.gui.deck.DeckHostWorld;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.lobby.live.LobbyLive;
import java.util.UUID;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;

/**
 * "Connecting to ...'s Lobby", for a visit that does not start on the Lobby title itself. {@link LobbyLive} brings you in when the line stands;
 * a world you are in is only left then, so a "no" costs nothing. Cancel and Escape go back.
 */
public final class KxLobbyJoinScreen extends Screen {
    private final Screen from;
    private final UUID friend;
    private final String name;
    private final long openedAt = System.nanoTime();
    private boolean started, drawn, arrived;

    public KxLobbyJoinScreen(Screen from, UUID friend, String name) {
        super(Text.literal("Connecting to " + name + "'s Lobby"));
        this.from = from;
        this.friend = friend;
        this.name = name;
    }

    /** Where Visit was pressed. */
    public Screen from() { return from; }

    /** True when this was asked before: the way in is only gone once. */
    public boolean arrived() { boolean was = arrived; arrived = true; return was; }

    /** The way in did not work out: the next try may go it again. */
    public void again() { arrived = false; }

    @Override public void onDisplayed() { if (!started) { started = true; LobbyLive.connect(friend, name); } }

    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) { KxHost.render(this, context, mouseX, mouseY, 900f, this::ui); }
    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }

    private void ui() {
        String wrong = LobbyLive.state() == LobbyLive.State.OFF ? LobbyLive.trouble() : "";
        KxHostWorldScreen.backdrop(this::applyBlur);
        KxHostWorldScreen.deck(() -> DeckHostWorld.connecting(KxHostWorldScreen.skin(friend.toString()), name, "Lobby", wrong, () -> { Kx.blip(); close(); },
                wrong.isEmpty() ? null : () -> { Kx.blip(); LobbyLive.connect(friend, name); }, (System.nanoTime() - openedAt) / 1e9f));
        drawn = true;
    }

    /** The world you are still in waits. */
    @Override public boolean shouldPause() { return true; }
    @Override public void close() { MinecraftClient.getInstance().setScreen(from); }

    /** Anything else that takes this screen away ends the try. */
    @Override public void removed() { if (!arrived) LobbyLive.leave(); }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (click.button() == 0 && drawn && !doubled) DeckHits.press();
        return true;
    }

    @Override public boolean keyPressed(KeyInput input) { if (input.key() == 256) close(); return true; }
}
