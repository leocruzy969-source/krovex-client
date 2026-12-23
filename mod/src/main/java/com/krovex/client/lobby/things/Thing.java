package com.krovex.client.lobby.things;

import java.util.Locale;

/**
 * Something in a place one can use. {@code x, y, z} = the middle of its foot in scene blocks, {@code w, h, d} its box (before the
 * turn), {@code yaw} like a person's; {@code atX, atZ} = where you stand to use it. Built-in places list theirs in
 * scene.json ("things"), server places get theirs from {@code lobby.place.SpawnLayout}.
 */
public record Thing(String id, Kind kind, float x, float y, float z, float w, float h, float d, float yaw, float atX, float atZ) {
    /** {@code word} = what shows above it under the mouse. Saved in scene.json in small letters. */
    public enum Kind {
        CAMPFIRE("Stir the fire"), LAMP("Light"), BELL("Ring"), JUKEBOX("Music"), SEAT("Sit down"), MIRROR("Wardrobe"), BOARD("Social"), GATE("Servers"),
        DUMMY("Hit it"), FIREWORKS("Launch one"), PILE("Throw some"), PET("Pet it");

        public final String word;
        Kind(String word) { this.word = word; }

        /** Null for a word this version does not know. */
        public static Kind of(String name) {
            for (Kind k : values()) if (k.name().toLowerCase(Locale.ROOT).equals(name)) return k;
            return null;
        }
    }
}
