package com.krovex.client.lobby;

import com.krovex.client.features.StreamerMode;
import com.krovex.client.lobby.place.SpawnPlace;
import com.krovex.client.lobby.place.SpawnStore;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Every place the lobby can be in: the five that come with Krovex ("cherry") and the spawns of your servers
 * ("server:&lt;id&gt;", see {@code lobby.place}). The key is what KxPrefs.lobbyScene saves.
 */
public final class LobbyPlaces {
    private LobbyPlaces() {}

    /** NONE = a server of your list nobody saved the spawn of yet. */
    public enum State { BUILT_IN, SAVED, NONE }

    /** {@code label} and {@code line} are ready to be shown (Streamer Mode already applied); {@code address} "" for the built-in ones. */
    public record Place(String key, String label, String line, State state, String address) {
        public boolean ready() { return state != State.NONE; }
    }

    /** A place that can be drawn: numbers, blocks and where one can walk. */
    public record Loaded(LobbyScene scene, LobbyMesh mesh, LobbyGround ground) {}

    /** An entry of the multiplayer list. */
    public record Server(String name, String address) {}

    private static final String SERVER = "server:";
    private static final Pattern ID = Pattern.compile("[0-9a-f]{16}");

    public static List<Place> builtIn() {
        List<Place> l = new ArrayList<>();
        for (int i = 0; i < LobbyScene.KEYS.length; i++) l.add(new Place(LobbyScene.KEYS[i], LobbyScene.LABELS[i], LobbyScene.LINES[i], State.BUILT_IN, ""));
        return l;
    }

    /** One place per server of the list, in its order; the same address twice is one place. */
    public static List<Place> servers(List<Server> list) {
        List<Place> l = new ArrayList<>();
        for (Server s : list) {
            String key = key(s.address());
            if (l.stream().anyMatch(p -> p.key().equals(key))) continue;
            SpawnStore.Entry e = SpawnStore.find(id(key));
            l.add(new Place(key, StreamerMode.place(s.name()), e == null ? "Join once to add its spawn" : e.again() ? "Saved again on your next join" : "Its spawn, as you saw it",
                    e == null ? State.NONE : State.SAVED, s.address()));
        }
        return l;
    }

    /** The key of a server's place; the address itself is not in it. */
    public static String key(String address) { return SERVER + SpawnStore.id(address); }
    public static boolean server(String key) { return key.startsWith(SERVER); }
    /** The id {@link SpawnStore} uses; only for keys of servers. */
    public static String id(String key) { return key.substring(SERVER.length()); }

    /** Looks like a key (also of a server whose spawn is gone): what may be read from a settings file. */
    public static boolean valid(String key) { return server(key) ? ID.matcher(id(key)).matches() : List.of(LobbyScene.KEYS).contains(key); }

    /** Reads or builds a place; null = there is none with this key (then the first built-in one is used). Never on the render thread. */
    public static Loaded load(String key, LobbyFiles files) throws IOException {
        if (server(key)) return SpawnPlace.load(key, files);
        LobbyScene scene = LobbyScene.get(key);
        if (scene == null) return null;
        LobbyMesh mesh = LobbyMesh.load(key);
        return new Loaded(scene, mesh, LobbyGround.of(scene, mesh));
    }

    /** The card picture (jpg or png); null = none. Not on the render thread. */
    public static InputStream picture(String key) throws IOException {
        if (!server(key)) return LobbyPlaces.class.getResourceAsStream("/assets/krovex-client/lobby/" + key + "/card.jpg");
        var file = SpawnStore.picture(id(key));
        return Files.exists(file) ? Files.newInputStream(file) : null;
    }
}
