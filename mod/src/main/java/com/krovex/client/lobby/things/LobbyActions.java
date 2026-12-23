package com.krovex.client.lobby.things;

/** What things in the lobby may ask of the screen around it. Render thread; the Lobby title implements it. */
public interface LobbyActions {
    /** Nothing happens (pictures outside the game). */
    LobbyActions NONE = new LobbyActions() { };

    default void wardrobe() { }
    default void social() { }
    default void servers() { }
    /** Requests, invites and unread messages. */
    default int news() { return 0; }
    /** Plays or pauses the song; opens the Music page when none is loaded. */
    default void music() { }
    default boolean musicPlaying() { return false; }
}
