package com.krovex.client.gui.deck;

import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.LobbyKit.Rect;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.screens.KxSocialScreen;
import com.krovex.client.gui.kx.screens.title.TitleStyle;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;

/**
 * The Social drawer on its own, for {@code gui.kx.screens.KxSocialScreen}: slides in and out over the title or the pause menu, and
 * passes mouse and keys on. Also what those screens (other packages) need to know of it.
 */
public final class DeckSocial {
    /** Seconds the drawer needs to come in and to go. */
    public static final float IN = .28f, OUT = .16f;
    /** True while the title behind the open drawer is drawn. */
    private static boolean behind;

    private final Runnable close;
    final LobbySocial social;

    public DeckSocial(Runnable close, Consumer<Screen> open) {
        this(close, new LobbySocial(new LobbySocial.Host() {
            @Override public void close() { close.run(); }
            @Override public void open(Screen s) { open.accept(s); }
        }));
    }

    DeckSocial(Runnable close, LobbySocial social) {
        this.close = close;
        this.social = social;
    }

    public void show(boolean on) {
        social.show(on);
        if (!on) LobbyKit.closeAll();
    }

    public void message(UUID friend) { social.message(friend); }

    // ------------------------------------------------------------------ the title behind it

    /** The title is drawn now and the drawer goes over it in the same frame. */
    public static void behind(boolean on) { behind = on; }

    /**
     * Instead of {@link DeckHits#begin} for a title or pause screen that draws deck parts: with the drawer over it there is one list of
     * things to click per frame and it is the drawer's, so what the title adds must not count.
     */
    public static void titleHits() {
        if (behind) DeckHits.pushClip(0, 0, 0, 0);
        else DeckHits.begin();
    }

    /** Is Social open over (or in) this screen? */
    static boolean openOver(Screen s) {
        return s instanceof KxSocialScreen || lobby(s) && LobbyShell.get().social();
    }

    /** Is this screen the Lobby? */
    static boolean lobby(Screen s) {
        LobbyShell lobby = LobbyShell.get();
        return lobby != null && lobby.title() == s && TitleStyle.lobby();
    }

    /** The Lobby has its own drawer: opens it there (null = the friends list). False when {@code now} is not the Lobby. */
    public static boolean inLobby(Screen now, UUID friend) {
        if (!lobby(now)) return false;
        LobbyShell lobby = LobbyShell.get();
        LobbyKit.closeAll();
        if (friend == null) { lobby.close(); lobby.social(true); }
        else lobby.message(friend);
        return true;
    }

    // ------------------------------------------------------------------ one frame

    /** Can the drawer move, or does it just appear (Reduce motion)? */
    public static boolean moves() { return !DeckAnim.reduced(); }

    /** Inside a deck frame, everything of one frame; {@code age} = seconds since it opened, {@code left} = seconds since it was closed (0 = open). */
    public void frame(float age, float left) {
        DeckHits.begin();
        LobbyKit.Frame f = LobbyKit.frame(age);
        Rect d = f.drawer();
        float in = !moves() ? 1 : DeckAnim.out(Math.clamp(age / IN, 0, 1)) * (1 - DeckAnim.inOut(Math.clamp(left / OUT, 0, 1)));
        DeckGfx.rect(f.l(), f.t(), f.w(), f.h(), DeckTheme.a(0x05060C, .30 * in));       // the title steps back, but stays sharp
        DeckHits.add("ds:out", f.l(), f.t(), f.w(), f.h(), Cursor.ARROW, close);
        social.draw(new Rect(d.x() + (1 - in) * (d.w() + 30), f.t() + LobbyKit.DRAWER_X, d.w(), f.h() - 2 * LobbyKit.DRAWER_X));
        String bad = LobbyTogether.news();
        if (!bad.isEmpty()) LobbyKit.toastFailed(bad);
        LobbyKit.overlays(f);
        DeckHits.applyCursor();
    }

    public void press() {
        LobbyKit.held(true);
        if (DeckHits.live()) Kx.blip();
        DeckHits.press();
    }

    public void release() { LobbyKit.held(false); }

    public void wheel(float amount) { if (!LobbyKit.blocked()) social.wheel(DeckGfx.mouseX(), DeckGfx.mouseY(), amount); }

    public void key(KeyInput in) {
        if (LobbyKit.key(in) || LobbyKit.blocked()) return;
        if (in.key() == 256) { if (!social.back()) close.run(); }
        else social.key(in);
    }

    public void type(CharInput in) { if (!LobbyKit.blocked()) social.chr(in); }
}
