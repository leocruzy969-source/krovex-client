package com.krovex.client.gui.kx.screens;

import com.krovex.client.features.FriendWorld;
import com.krovex.client.features.world.GuestTunnel;
import com.krovex.client.features.world.WorldException;
import com.krovex.client.gui.deck.DeckHits;
import com.krovex.client.gui.deck.DeckHostWorld;
import com.krovex.client.gui.kx.Kx;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;

/**
 * "Connecting to ...'s world": waits for the line to a friend's world, then goes in ({@link FriendWorld#enter}). The world you are in is only left
 * when the line stands, so a "no" costs nothing. Cancel and Escape go back.
 */
public final class KxWorldJoinScreen extends Screen {
    private final Screen from;
    private final String uuid, name;
    private final long openedAt = System.nanoTime();
    /** Goes up with every try and when the screen closes: an answer for an older one is thrown away. */
    private volatile int run;
    private String wrong = "";
    private boolean started, drawn;

    public KxWorldJoinScreen(Screen from, String uuid, String name) {
        super(Text.literal("Connecting to " + name + "'s world"));
        this.from = from;
        this.uuid = uuid;
        this.name = name;
    }

    @Override public void onDisplayed() { if (!started) { started = true; connect(); } }

    private void connect() {
        int mine = ++run;
        wrong = "";
        Thread.ofVirtual().name("Krovex world join").start(() -> {
            GuestTunnel line = null;
            String no = "";
            try { line = FriendWorld.reach(uuid); }
            catch (WorldException e) { no = e.getMessage(); }
            catch (RuntimeException e) { no = "The Krovex world server could not be reached."; }
            GuestTunnel got = line;
            String why = no == null || no.isBlank() ? "The world could not be joined." : no;
            MinecraftClient.getInstance().execute(() -> {
                if (mine != run || MinecraftClient.getInstance().currentScreen != this) { if (got != null) got.close(); }
                else if (got != null) { run++; FriendWorld.enter(got, uuid, name, from); }
                else wrong = why;
            });
        });
    }

    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) { KxHost.render(this, context, mouseX, mouseY, 900f, this::ui); }
    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }

    private void ui() {
        KxHostWorldScreen.backdrop(this::applyBlur);
        KxHostWorldScreen.deck(() -> DeckHostWorld.connecting(KxHostWorldScreen.skin(uuid), name, wrong, () -> { Kx.blip(); close(); },
                wrong.isEmpty() ? null : () -> { Kx.blip(); connect(); }, (System.nanoTime() - openedAt) / 1e9f));
        drawn = true;
    }

    /** The world you are still in waits; joining does not need it to run. */
    @Override public boolean shouldPause() { return true; }
    @Override public void close() { MinecraftClient.getInstance().setScreen(from); }
    @Override public void removed() { run++; }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (click.button() == 0 && drawn && !doubled) DeckHits.press();
        return true;
    }

    @Override public boolean keyPressed(KeyInput input) { if (input.key() == 256) close(); return true; }
}
