package com.krovex.client.features.world;

/** A world could not be joined. The message is plain English, made to be shown to the player. */
public final class WorldException extends Exception {
    private static final long serialVersionUID = 1L;

    public WorldException(String message) {
        super(message);
    }
}
