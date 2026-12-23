package com.krovex.client.gui.deck;

import com.krovex.client.features.CapeSync;
import com.krovex.client.features.DiscordPresence;
import com.krovex.client.features.Friends;
import com.krovex.client.gui.kx.KxAccount;
import com.krovex.client.gui.kx.KxBind;
import com.krovex.client.gui.kx.screens.KxUpdateScreen;
import com.krovex.client.gui.kx.screens.pause.EssentialCompat;
import com.krovex.client.gui.kx.screens.pause.PauseWidgets;
import com.krovex.client.lobby.LobbyPeople.Person;
import com.krovex.client.lobby.LobbyStage;
import com.krovex.client.music.SpotifyTrack;
import java.util.List;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.sound.SoundCategory;

/** What one frame of the lobby shows around its pages. The drawing only reads this; {@link #live} fills it from the game. */
final class LobbyState {
    String name = "", version = "", menuKey = "";
    boolean online = true;
    SkinTextures skin;

    boolean friendsOn;
    int friendsOnline, news;
    List<LobbyNotes.Note> notes = List.of();

    DiscordPresence.Link discord = DiscordPresence.Link.OFF;
    boolean essential, fullscreen;
    int fps;
    SpotifyTrack song;
    float master = 1, music = 1;

    /** Is the 3D lobby there; can it never be (then no scene chooser); who the mouse is on (their figure). */
    boolean scene, broken;
    float shown = 1;
    List<LobbyStage.Tag> tags = List.of();
    Person over;
    /** The mouse is on a thing one can use. */
    boolean thing;

    /** Words in the scene; what the chooser shows, null while it is closed. */
    List<LobbyStage.Word> words = List.of();
    LobbyChooser.View places;

    // ------------------------------------------------------------------ from the game

    static LobbyState live(boolean scene, boolean chooser) {
        MinecraftClient mc = MinecraftClient.getInstance();
        LobbyStage stage = LobbyStage.get();
        LobbyState s = new LobbyState();
        s.name = KxAccount.name();
        s.online = KxAccount.online();
        s.skin = KxAccount.skin();
        s.version = KxUpdateScreen.label();
        s.menuKey = KxBind.menuKey();
        s.friendsOn = Friends.on();
        if (s.friendsOn) {
            Friends.pageOpen();
            CapeSync.wakeSignIn();
            for (Friends.Friend f : Friends.friends()) if (f.mutual() && f.online()) s.friendsOnline++;
            s.notes = LobbyNotes.list();
            s.news = LobbyNotes.count();
        }
        s.discord = DiscordPresence.link();
        s.essential = EssentialCompat.loaded();
        s.fullscreen = mc.getWindow().isFullscreen();
        s.fps = mc.getCurrentFps();
        s.song = PauseWidgets.track();
        s.master = mc.options.getSoundVolume(SoundCategory.MASTER);
        s.music = mc.options.getSoundVolume(SoundCategory.MUSIC);
        s.scene = scene;
        s.broken = stage.broken();
        s.shown = scene ? stage.shown() : 1;
        s.tags = scene ? stage.tags() : List.of();
        s.over = scene ? stage.at(DeckGfx.physX(DeckGfx.mouseX()), DeckGfx.physY(DeckGfx.mouseY())) : null;
        s.words = scene ? stage.words() : List.of();
        s.thing = scene && stage.hover() != null;
        if (chooser) s.places = LobbyChooser.live(s.broken);
        return s;
    }
}
