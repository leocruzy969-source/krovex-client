package com.krovex.client.gui.deck;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.gui.deck.LobbyKit.Frame;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.menu.KxMenuScreen;
import com.krovex.client.gui.kx.screens.pause.PauseWidgets;
import com.krovex.client.lobby.LobbySounds;
import com.krovex.client.music.LocalMediaSession;
import com.krovex.client.music.SpotifyTrack;
import net.minecraft.client.MinecraftClient;
import net.minecraft.sound.SoundCategory;

/** The small things around the pages: the song at the top while one is loaded, and the sound panel beside the rail. */
final class LobbyCards {
    private LobbyCards() {}

    // ------------------------------------------------------------------ mini player

    static final float SONG_W = 324;
    private static final float SONG_H = 44;
    /** Stays while the pill fades out. */
    private static SpotifyTrack last;
    /** 0..1 = where the song will go on once the button is let go; below 0 = the line is not held. */
    private static float seek = -1;

    /** The mini player, in the middle of the top bar; nothing without a song. */
    static void song(Frame f, float cx, SpotifyTrack t) {
        float in = LobbyKit.ease("lb:song#in", t != null, 260);
        if (t == null) seek = -1;
        else last = t;
        if (in < .01f || last == null) { last = null; return; }
        boolean live = t != null;
        t = last;
        float x = cx - SONG_W / 2, y = f.t() + 12, cy = y + SONG_H / 2, r = x + SONG_W;
        DeckGfx.pushAlpha(in);
        DeckGfx.pushOffset(0, -10 * (1 - in));
        LobbyKit.panel(x, y, SONG_W, SONG_H, SONG_H / 2);
        DeckHits.add("lb:song", x, y, SONG_W, SONG_H, Cursor.ARROW, null);

        LobbyKit.icon("lb:next", LobbyKit.I_FOLLOWING, r - 24, cy, 30, "Next", false, 0, action(live, "next"));
        toggle(t.isPlaying(), r - 57, cy, action(live, "toggle"));
        LobbyKit.icon("lb:prev", LobbyKit.I_PREVIOUS, r - 90, cy, 30, "Previous", false, 0, action(live, "previous"));

        // cover and words lead to the Music page
        float tx = x + 48, tw = r - 90 - 15 - 8 - tx, hv = LobbyKit.hover("lb:music");
        if (hv > 0) DeckGfx.box(x + 4, y + 4, tx + tw - x - 2, SONG_H - 8, (SONG_H - 8) / 2, DeckControls.solid(LobbyKit.white(.08 * hv)), 0, 0);
        if (!PauseWidgets.cover(x + 6, cy - 16, 32, 16)) {
            DeckGfx.box(x + 6, cy - 16, 32, 32, 16, DeckControls.solid(LobbyKit.white(.12)), LobbyKit.white(.10), 0);
            DeckGfx.icon(PauseWidgets.NOTE, x + 15, cy - 7, 14, 1.9f, 0xFFE2E4EC);
        }
        DeckHits.add("lb:music", x + 4, y + 4, tx + tw - x - 2, SONG_H - 10, Cursor.HAND, () -> {
            LobbyShell shell = LobbyShell.get();
            if (shell != null) shell.screen(KxMenuScreen.open(shell.title(), "Music"));
        });

        boolean length = t.durationMs() > 0, hot = line(t, live && length, tx, y + SONG_H - 3, r - 26 - tx);
        String artist = t.artist() == null ? "" : t.artist(), second = hot ? SpotifyTrack.clock(seek < 0 ? t.progressMs() : (long) (seek * t.durationMs())) + " of " + SpotifyTrack.clock(t.durationMs()) : artist;
        boolean one = second.isBlank();
        LobbyKit.text(Style.L_SUB_B, t.title(), tx, one ? cy : cy - 7.5f, tw, LobbyKit.WHITE);
        if (!one) LobbyKit.text(Style.L_SMALL, second, tx, cy + 7.5f, tw, LobbyKit.TEXT_2);
        DeckGfx.popOffset();
        DeckGfx.popAlpha();
    }

    private static Runnable action(boolean live, String what) { return live ? () -> KrovexClientMod.musicAction(what) : null; }

    private static void toggle(boolean playing, float cx, float cy, Runnable press) {
        String id = "lb:toggle";
        float hv = LobbyKit.hover(id);
        DeckGfx.box(cx - 15, cy - 15, 30, 30, 15, DeckControls.solid(LobbyKit.white(.14 + .12 * hv)), 0, 0);
        DeckGfx.icon(playing ? LobbyKit.I_PAUSE : LobbyKit.I_PLAY, cx - (playing ? 7 : 6.5f), cy - 7, 14, 2.2f, LobbyKit.WHITE);
        DeckHits.add(id, cx - 15, cy - 15, 30, 30, Cursor.HAND, press);
        if (DeckHits.isTop(id)) LobbyKit.tip(playing ? "Pause" : "Play", cx, cy + 15);
    }

    /** The thin line along the bottom edge; with the mouse on it, it can be pulled to another part of the song. True while it is. */
    private static boolean line(SpotifyTrack t, boolean length, float x, float y, float w) {
        if (!length) { seek = -1; return false; }                  // some apps do not say how long a song is
        boolean may = LocalMediaSession.get().available();
        String id = "lb:song:line";
        if (seek >= 0) {
            seek = Math.clamp((DeckGfx.mouseX() - x) / w, 0, 1);
            if (!LobbyKit.held()) {
                if (may) LocalMediaSession.get().seek((long) (seek * t.durationMs()));
                seek = -1;
            }
        }
        boolean hot = seek >= 0 || may && DeckHits.isTop(id);
        float at = LobbyKit.ease(id + "#on", hot, 140), h = 2 + 1.5f * at, part = seek >= 0 ? seek : Math.clamp(t.progressFraction(), 0, 1), px = x + w * part;
        DeckGfx.box(x, y - h / 2, w, h, h / 2, DeckControls.solid(LobbyKit.white(.16)), 0, 0);
        if (part > 0) DeckGfx.box(x, y - h / 2, Math.max(h, px - x), h, h / 2, DeckControls.solid(LobbyKit.accent()), 0, 0);
        if (at > .02f) {
            float k = 5 * at;
            DeckGfx.box(px - k, y - k, 2 * k, 2 * k, k, DeckControls.solid(LobbyKit.WHITE), 0, 0);
        }
        if (may) DeckHits.add(id, x - 4, y - 4, w + 8, 11, Cursor.HAND, () -> seek = Math.clamp((DeckGfx.mouseX() - x) / w, 0, 1));
        return hot;
    }

    // ------------------------------------------------------------------ sound

    private static SoundCategory dragged;

    /** The slider is let go, or its panel closes: also a pulled song line is let go without a jump. */
    static void drop() {
        seek = -1;
        if (dragged == null) return;
        dragged = null;
        MinecraftClient.getInstance().options.write();
    }

    /** Volumes and the lobby's own sounds, beside the rail; {@code x, bottom} = the panel's lower left corner. */
    static void sound(LobbyState s, float x, float bottom) {
        float w = 286, h = 184, y = bottom - h, in = x + 18, room = w - 36;
        LobbyKit.sheet(x, y, w, h, 18);
        DeckHits.add("lb:sound:bg", x, y, w, h, Cursor.ARROW, null);
        slider(SoundCategory.MASTER, "Master volume", s.master, in, y + 16, room, 1);
        slider(SoundCategory.MUSIC, "Minecraft music", s.music, in, y + 66, room, s.master <= 0 ? .5f : 1);
        LobbyKit.divider(in, y + 121, room);

        String id = "lb:sound:lobby";
        boolean on = KxPrefs.get().lobbySounds;
        float hv = LobbyKit.hover(id), cy = y + 152;
        if (hv > 0) DeckGfx.box(x + 8, cy - 23, w - 16, 46, 12, DeckControls.solid(LobbyKit.white(.06 * hv)), 0, 0);
        DeckType.draw(Style.L_SUB_B, "Lobby sounds", in, cy - 8, LobbyKit.WHITE);
        LobbyKit.text(Style.L_SMALL, "Steps, the campfire, the bell", in, cy + 8, room - 52, LobbyKit.TEXT_2);
        DeckControls.toggle(x + w - 18 - 40, cy - 12, LobbyKit.ease(id + "#on", on, 200));
        DeckHits.add(id, x + 8, cy - 23, w - 16, 46, Cursor.HAND, () -> {
            KxPrefs.get().lobbySounds = !on;
            KxPrefs.get().save();
            LobbySounds.play(LobbySounds.Sound.SWITCH);            // silent when it was just switched off
        });
    }

    private static void slider(SoundCategory c, String label, float value, float x, float y, float w, float alpha) {
        String id = "lb:vol:" + c.getName();
        if (dragged == c && !LobbyKit.held()) {
            drop();
            if (c == SoundCategory.MASTER) Kx.blip();              // how loud it is now
        }
        if (dragged == c) {
            float v = Math.clamp((DeckGfx.mouseX() - x) / w, 0, 1);
            v = Math.round(v * 100) / 100f;
            if (v != value) MinecraftClient.getInstance().options.getSoundVolumeOption(c).setValue((double) v);
            value = v;
        }
        float hv = Math.max(LobbyKit.hover(id), dragged == c ? 1 : 0), cy = y + 30, r = 6.5f + 1.5f * hv, kx = x + r + (w - 2 * r) * value;
        DeckGfx.pushAlpha(alpha);
        DeckType.draw(Style.L_SUB_B, label, x, y + 8, LobbyKit.WHITE);
        DeckType.drawRight(Style.L_SUB, value <= 0 ? "Off" : Math.round(value * 100) + "%", x + w, y + 8, LobbyKit.TEXT_2);
        DeckGfx.box(x, cy - 2.5f, w, 5, 2.5f, DeckControls.solid(LobbyKit.white(.16)), 0, 0);
        if (value > 0) DeckGfx.box(x, cy - 2.5f, kx - x, 5, 2.5f, DeckControls.solid(LobbyKit.accent()), 0, 0);
        DeckGfx.popAlpha();
        DeckGfx.box(kx - r, cy - r, 2 * r, 2 * r, r, DeckControls.solid(LobbyKit.WHITE), 0, 0);
        DeckHits.add(id, x - 6, cy - 12, w + 12, 24, Cursor.HAND, () -> dragged = c);
    }
}
