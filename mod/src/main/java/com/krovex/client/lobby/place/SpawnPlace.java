package com.krovex.client.lobby.place;

import com.krovex.client.lobby.LobbyFiles;
import com.krovex.client.lobby.LobbyGround;
import com.krovex.client.lobby.LobbyMesh;
import com.krovex.client.lobby.LobbyPlaces;
import com.krovex.client.lobby.LobbyScene;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.concurrent.ForkJoinPool;
import javax.imageio.ImageIO;

/** From a saved spawn to a place of the lobby: blocks, ground, layout, light. On a worker thread, every time the place opens (the packs may have changed). */
public final class SpawnPlace {
    private SpawnPlace() {}

    /** Size of the card pictures. */
    public static final int CARD_W = 480, CARD_H = 270;

    /** Null when nothing is saved for this key, or when nobody could stand in it. */
    public static LobbyPlaces.Loaded load(String key, LobbyFiles files) throws IOException {
        SpawnSnap snap = SpawnStore.load(LobbyPlaces.id(key));
        return snap == null ? null : build(key, snap, files);
    }

    /** The whole way without any file of the player: also for pictures outside the game. Half of the processors do it: the title goes on being drawn meanwhile. */
    public static LobbyPlaces.Loaded build(String key, SpawnSnap snap, LobbyFiles files) {
        return build(key, snap, files, Math.clamp(Runtime.getRuntime().availableProcessors() / 2, 1, 8));
    }

    /** All parts of the work share these threads, and they are as quiet as the one that asks. */
    static LobbyPlaces.Loaded build(String key, SpawnSnap snap, LobbyFiles files, int threads) {
        try (ForkJoinPool pool = new ForkJoinPool(threads)) {
            return pool.submit(() -> whole(key, snap, files)).join();
        }
    }

    private static LobbyPlaces.Loaded whole(String key, SpawnSnap snap, LobbyFiles files) {
        LobbyMesh mesh = SpawnMesher.mesh(snap, files);
        if (mesh.quads == 0) return null;
        LobbyScene scene = SpawnLayout.scene(key, snap, mesh);
        if (scene == null) return null;
        SpawnLight.bake(snap, scene, mesh);
        return new LobbyPlaces.Loaded(scene, mesh, LobbyGround.of(scene, mesh));
    }

    /** Paints the card picture of a saved spawn. */
    public static void picture(String id, LobbyFiles files) throws IOException {
        SpawnSnap snap = SpawnStore.load(id);
        LobbyPlaces.Loaded place = snap == null ? null : build("server:" + id, snap, files);
        if (place != null) picture(id, place, files);
    }

    static void picture(String id, LobbyPlaces.Loaded place, LobbyFiles files) throws IOException {
        BufferedImage img = new BufferedImage(CARD_W, CARD_H, BufferedImage.TYPE_INT_RGB);
        img.setRGB(0, 0, CARD_W, CARD_H, SpawnCard.paint(place, files, CARD_W, CARD_H), 0, CARD_W);
        ImageIO.write(img, "png", SpawnStore.picture(id).toFile());
    }
}
