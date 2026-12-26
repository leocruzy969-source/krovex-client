package com.krovex.client.lobby.place;

import com.krovex.client.gui.deck.KrovexToast;
import com.krovex.client.features.ServerNotes;
import com.krovex.client.features.StreamerMode;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.screens.KxTitleScreen;
import com.krovex.client.lobby.LobbyFiles;
import com.krovex.client.lobby.LobbyPlaces;
import java.io.IOException;
import java.nio.file.Files;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.DisconnectedScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.screen.world.LevelLoadingScreen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.option.ServerList;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.GameMode;
import net.minecraft.world.WorldProperties;
import net.minecraft.world.dimension.DimensionType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Remembers the blocks around the spawn when you join a server ({@code KxPrefs.lobbyServers}): waits until the chunks are
 * there, copies a little per tick on the game thread ({@link SpawnCopy}), and leaves the rest to a worker ({@link SpawnPlace#build},
 * {@link SpawnStore#save}). It only reads what the game has loaded anyway; nothing is sent, and any error ends it for this visit.
 * The room where one logs in ({@link LoginRoom}) is not the spawn: it is waited out, or replaced when it turns out to be one.
 */
public final class SpawnCatcher {
    private SpawnCatcher() {}

    private static final Logger LOG = LoggerFactory.getLogger("krovex-client");
    /** Ticks since you arrived: the first look, no more waiting for the world spawn, for the outer chunks, and for anything. */
    private static final int LOOK = 100, SPAWN_LATE = 200, CHUNKS_LATE = 400, GIVE_UP = 1200;
    /** The time after which the game thread leaves the rest of the copy to the next tick. */
    private static final long BUDGET = 250_000;
    /** Moved further than this within a tick = the server put you somewhere else, and you arrive again. */
    private static final double JUMP = 16;

    /** One stay on a server, over all its worlds, until you see a menu again. */
    private static final class Visit {
        final String name, address;
        /** Nothing more to do before the next join. */
        volatile boolean over;
        /** Is the server in your list, and its spawn not saved yet? */
        CompletableFuture<Boolean> wanted;
        ClientWorld world;
        /** On a refresh: the same blocks as before. Saved when you leave, unless something better came (new light and time all the same). */
        volatile SpawnSnap same;
        /** This spot is dealt with: it gave up here, or its copy is with the worker. */
        boolean done, arrived;
        int ticks, age, gone;
        double x, y, z, lastX, lastY, lastZ;
        float yaw;
        SpawnCopy copy;
        /** Where you are now, while it can still matter whether that is a login room; else null. */
        LoginRoom room;
        int spots;
        /** With the lock of the visit: the spot that was saved, and the first one that may count (all before were login rooms). */
        int saved = -1, from;
        /** With the lock as well: the spot that was saved although it surely was a login room. */
        int again = -1;

        Visit(ServerInfo info) {
            name = info.name == null || info.name.isBlank() ? info.address : info.name;
            address = info.address;
        }

        void enter(ClientWorld world) {
            this.world = world;
            done = arrived = false;
            ticks = age = 0;
            copy = null;
        }
    }

    private static Visit visit;
    private static int errors;
    /** The world in which a login was asked for before the first look at it. */
    private static ClientWorld early;

    /** Once at client start. */
    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(SpawnCatcher::tick);
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> message(message));
        ClientSendMessageEvents.COMMAND.register(SpawnCatcher::command);
        AttackBlockCallback.EVENT.register((player, world, hand, pos, side) -> acted(world.isClient()));
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> acted(world.isClient()));
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> acted(world.isClient()));
        UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> acted(world.isClient()));
        UseItemCallback.EVENT.register((player, world, hand) -> acted(world.isClient()));
    }

    /** A message of the server (what players sign and send is something else). */
    static void message(Text text) {
        Visit v = visit;
        if (v != null && v.over && v.room == null || errors > 3) return;       // nothing to find out any more
        try {
            if (!LoginRoom.prompt(Formatting.strip(text.getString()))) return;
            ClientWorld world = MinecraftClient.getInstance().world;
            if (v != null && v.room != null && v.world == world) v.room.ask();
            else early = world;
        } catch (RuntimeException e) {
            errors++;
        }
    }

    /** You sent a command. It may hold a password: only its first word is compared, and nothing of it is kept. */
    static void command(String command) {
        Visit v = visit;
        if (v != null && v.room != null) v.room.command(LoginRoom.login(command), command.regionMatches(true, 0, "l ", 0, 2));
    }

    static ActionResult acted(boolean client) {
        Visit v = client ? visit : null;                           // the other side is your own world on another thread
        if (v != null && v.room != null) v.room.act();
        return ActionResult.PASS;
    }

    static void tick(MinecraftClient mc) {
        if (errors > 3) return;                                    // something is wrong for good: not again in this run
        try {
            step(mc);
        } catch (Throwable t) {                                    // also a changed method of another mod: never the game's problem
            errors++;
            if (visit != null) {
                visit.over = true;
                visit.copy = null;
                visit.room = null;
            }
            LOG.warn("Krovex: the spawn of this server could not be read for the Lobby", t);
        }
    }

    private static void step(MinecraftClient mc) {
        ClientWorld world = mc.world;
        ClientPlayerEntity you = mc.player;
        Visit v = visit;
        if (world == null || you == null) {
            if (v == null) {
                early = null;
                return;
            }
            v.enter(null);
            early = null;
            // servers send you from world to world with a moment of none in between; only a menu means that you left
            if (++v.gone > 600 || menu(mc.currentScreen)) {
                visit = null;
                Visit left = v;
                if (v.same != null && !v.over && !(v.room != null && v.room.sure()) && KxPrefs.get().lobbyServers) worker(() -> again(left));
            }
            return;
        }
        if (v != null && v.world == world && (v.over || v.done)) {
            if (v.over && v.room == null || !v.arrived) return;
            look(v, mc, you);
            if (near(v, you)) return;
            moved(v);
            v.enter(world);                                        // that was the login room, and the spawn is somewhere else in the same world
        }
        ServerInfo info = mc.getCurrentServerEntry();
        if (info == null || info.address == null || info.address.isBlank() || info.isLocal() || info.isRealm() || mc.isInSingleplayer()
                || com.krovex.client.features.FriendWorld.is(info.address)) {
            visit = null;
            return;
        }
        if (v == null || !v.address.equals(info.address)) {
            v = visit = new Visit(info);
            if (KxPrefs.get().lobbyServers) v.wanted = wanted(v.address);
            else v.over = true;
        }
        v.gone = 0;
        if (v.world != world) {
            moved(v);
            v.enter(world);
        }
        if (v.over) return;
        if (v.wanted.isDone() && !v.wanted.join()) {
            v.over = true;
            v.room = null;
            return;
        }
        look(v, mc, you);
        if (v.copy != null) {
            if (!near(v, you)) {
                moved(v);
                v.enter(world);
                return;
            }
            if (v.room.waiting()) {                                // the login was asked for just now
                v.copy = null;
                return;
            }
            if (!v.copy.step(world.getChunkManager(), world.getLightingProvider(), BUDGET)) return;
            SpawnCopy whole = v.copy;
            v.copy = null;
            if (whole.torn) return;                                // once more
            v.done = true;
            Visit of = v;
            int spot = v.room.spot;
            worker(() -> keep(of, whole, spot));
            return;
        }
        if (v.room != null && v.room.waiting()) {
            if (arrive(v, mc, you)) v.ticks = Math.min(v.ticks, CHUNKS_LATE);  // none of this time counts
            return;
        }
        if (++v.age > 2 * GIVE_UP || v.ticks > GIVE_UP) v.done = true;     // the next world gets its turn
        else if (arrive(v, mc, you) && v.ticks >= LOOK && v.ticks % 5 == 0 && v.wanted.isDone()) v.copy = choose(v, mc, world, you);
    }

    private static void look(Visit v, MinecraftClient mc, ClientPlayerEntity you) {
        if (v.room == null) return;
        v.room.tick(you.getX(), you.getZ());
        if (mc.currentScreen instanceof HandledScreen) v.room.act();           // choosing a server in a chest
    }

    /** The server puts you somewhere else. If you leave a login room, what was saved of it is replaced by what comes now. */
    private static void moved(Visit v) {
        LoginRoom room = v.room;
        v.room = null;
        if (room == null || !room.left()) return;
        boolean saved;
        synchronized (v) {
            v.from = room.spot + 1;
            v.same = null;
            saved = v.saved == room.spot;
            if (saved) {
                if (room.sure()) v.again = room.spot;
                v.saved = -1;
                v.over = false;
            }
        }
        // should you leave before the real one is saved: on the next join then
        if (saved && room.sure()) worker(() -> SpawnStore.again(SpawnStore.id(v.address), true));
    }

    private static boolean menu(Screen s) {
        return s instanceof TitleScreen || s instanceof KxTitleScreen || s instanceof MultiplayerScreen || s instanceof DisconnectedScreen;
    }

    /** Reads two files, so not on the game thread. A server that is not in your list could not be picked as a place. */
    private static CompletableFuture<Boolean> wanted(String address) {
        CompletableFuture<Boolean> f = new CompletableFuture<>();
        worker(() -> {
            boolean yes = false;
            try {
                yes = listed(address) && SpawnStore.wanted(address);
                if (yes) SpawnCopy.warm();
            } finally {
                f.complete(yes);
            }
        });
        return f;
    }

    private static boolean listed(String address) {
        ServerList list = new ServerList(MinecraftClient.getInstance());
        list.loadFile();
        String key = ServerNotes.key(address);
        for (int i = 0; i < list.size(); i++) if (ServerNotes.key(list.get(i).address).equals(key)) return true;
        return false;
    }

    // ------------------------------------------------------------------ where the spawn is

    /** Notes where you came in, counts from then on; true = you are there. */
    private static boolean arrive(Visit v, MinecraftClient mc, ClientPlayerEntity you) {
        double x = you.getX(), y = you.getY(), z = you.getZ();
        if (!v.arrived) {
            if (mc.currentScreen instanceof LevelLoadingScreen || !loaded(v.world, x, z)) return false;
            v.arrived = true;
        } else if (near(v, you)) {
            v.ticks++;
            return true;
        } else moved(v);
        v.room = new LoginRoom(v.spots++, x, z);
        if (early == v.world) v.room.ask();
        early = null;
        v.x = v.lastX = x;
        v.y = v.lastY = y;
        v.z = v.lastZ = z;
        v.yaw = you.getYaw();
        v.ticks = 0;
        return true;
    }

    /** False = the server put you somewhere else since the last look. */
    private static boolean near(Visit v, ClientPlayerEntity you) {
        double x = you.getX(), y = you.getY(), z = you.getZ();
        if (Math.abs(x - v.lastX) > JUMP || Math.abs(y - v.lastY) > JUMP || Math.abs(z - v.lastZ) > JUMP) return false;
        v.lastX = x;
        v.lastY = y;
        v.lastZ = z;
        return true;
    }

    /** The spawn of the world when its chunks are here, else where you arrived; null = not yet. */
    private static SpawnCopy choose(Visit v, MinecraftClient mc, ClientWorld world, ClientPlayerEntity you) {
        WorldProperties.SpawnPoint spawn = world.getSpawnPoint();
        // in adventure mode (lobbies) everybody arrives at the real spawn, and the world's own is often a forgotten corner
        boolean lobby = mc.interactionManager != null && mc.interactionManager.getCurrentGameMode() == GameMode.ADVENTURE;
        boolean here = lobby;                                      // is where you arrived the spawn?
        if (!lobby && spawn != null && world.getRegistryKey().equals(spawn.getDimension())) {
            BlockPos p = spawn.getPos();
            double x = p.getX() + .5, z = p.getZ() + .5;
            double y = loaded(world, x, z) ? standing(world, p) : Double.NaN;
            here = Math.abs(x - v.x) < 3 && Math.abs(z - v.z) < 3 && Math.abs(y - v.y) < 3;       // the same spot: you know better where one looks
            if (!Double.isNaN(y) && !here) {
                if (chunks(world, x, z, SpawnSnap.AROUND)) return copy(world, x, y, z, spawn.yaw(), true, true);
                if (v.ticks < SPAWN_LATE) return null;
            }
        }
        double x = v.x, z = v.z, y = loaded(world, x, z) ? ground(world, x, v.y, z) : Double.NaN;
        if (Double.isNaN(y)) {                                     // you came in high up in the void and were brought down since
            x = you.getX();
            z = you.getZ();
            y = loaded(world, x, z) ? ground(world, x, you.getY(), z) : Double.NaN;
        }
        if (Double.isNaN(y)) return null;
        boolean all = chunks(world, x, z, SpawnSnap.AROUND);
        return all || v.ticks >= CHUNKS_LATE && chunks(world, x, z, 16) ? copy(world, x, y, z, v.yaw, all, here) : null;
    }

    private static SpawnCopy copy(ClientWorld world, double x, double y, double z, float yaw, boolean all, boolean spawn) {
        DimensionType type = world.getDimension();
        boolean day = type.hasSkyLight() && type.skybox() == DimensionType.Skybox.OVERWORLD;
        // the world's own clock, not the one Time Changer shows
        int time = (int) Math.floorMod(world.getLevelProperties().getTimeOfDay(), 24000L);
        SpawnCopy c = new SpawnCopy(x, y, z, yaw, world.getBottomY(), world.getTopYInclusive(), type.hasSkyLight(), day, time);
        c.all = all;
        c.spawn = spawn;
        return c;
    }

    private static boolean loaded(ClientWorld world, double x, double z) {
        return world.getChunkManager().getWorldChunk(MathHelper.floor(x) >> 4, MathHelper.floor(z) >> 4, false) != null;
    }

    /** Are all chunks there within {@code around} blocks? */
    private static boolean chunks(ClientWorld world, double x, double z, int around) {
        for (int cz = MathHelper.floor(z) - around >> 4; cz <= MathHelper.floor(z) + around >> 4; cz++)
            for (int cx = MathHelper.floor(x) - around >> 4; cx <= MathHelper.floor(x) + around >> 4; cx++)
                if (world.getChunkManager().getWorldChunk(cx, cz, false) == null) return false;
        return true;
    }

    /** The height of the ground under somebody at {@code y}; NaN = nothing within the part that is kept. */
    static double ground(BlockView world, double x, double y, double z) {
        BlockPos.Mutable p = new BlockPos.Mutable();
        for (int by = MathHelper.floor(y), low = by - SpawnSnap.BELOW; by >= low; by--) {
            p.set(MathHelper.floor(x), by, MathHelper.floor(z));
            VoxelShape shape = world.getBlockState(p).getCollisionShape(world, p);
            if (shape.isEmpty()) continue;
            double top = by + shape.getMax(Direction.Axis.Y);
            if (top <= y + .6) return top;                          // higher: a fence or a wall you stand beside
        }
        return Double.NaN;
    }

    /** Where one can stand at the world spawn, at most 4 blocks above or below it; NaN = nowhere (it is in the air or walled in). */
    static double standing(BlockView world, BlockPos at) {
        for (int d = 0; d <= 8; d++) {
            BlockPos feet = at.up(d % 2 == 0 ? -d / 2 : (d + 1) / 2);
            VoxelShape floor = world.getBlockState(feet.down()).getCollisionShape(world, feet.down());
            if (!floor.isEmpty() && free(world, feet) && free(world, feet.up())) return feet.getY() - 1 + floor.getMax(Direction.Axis.Y);
        }
        return Double.NaN;
    }

    private static boolean free(BlockView world, BlockPos p) {
        BlockState s = world.getBlockState(p);
        return s.getFluidState().isEmpty() && s.getCollisionShape(world, p).isEmpty();
    }

    // ------------------------------------------------------------------ worker

    /**
     * Saves the copy, paints its card and says so. What does not count, so the next spot or world may: next to nothing (a queue,
     * a login room in the void), a place where nobody can stand (the sea), and on a refresh the same as before.
     */
    private static void keep(Visit v, SpawnCopy copy, int spot) {
        String id = SpawnStore.id(v.address);
        LobbyPlaces.Loaded place;
        try {
            SpawnSnap snap = copy.snap();
            if (snap == null || v.over) return;
            if (SpawnStore.same(id, snap)) {
                synchronized (v) {
                    if (spot >= v.from) v.same = snap;
                }
                return;
            }
            place = SpawnPlace.build(LobbyPlaces.key(v.address), snap, LobbyFiles.GAME, 2);
            if (place == null) return;
            synchronized (v) {
                if (v.over || spot < v.from) return;               // a login room, as it turned out
                v.over = true;
                if (!KxPrefs.get().lobbyServers) return;           // switched off since
                v.saved = spot;
            }
            SpawnStore.save(v.name, v.address, snap);
            boolean again;
            synchronized (v) {
                again = v.again == spot;                           // it turned out while the file was written
            }
            if (again) SpawnStore.again(id, true);
        } catch (IOException | RuntimeException | Error e) {
            v.over = true;
            LOG.warn("Krovex: the spawn of this server could not be saved for the Lobby", e);
            return;
        }
        try {
            SpawnPlace.picture(id, place, LobbyFiles.GAME);
        } catch (IOException | RuntimeException | Error e) {        // the place itself is fine: its card stays without a picture
            LOG.warn("Krovex: no picture of the saved spawn", e);
            try {
                Files.deleteIfExists(SpawnStore.picture(id));
            } catch (IOException ignored) { }                      // half a picture is not shown either
        }
        KrovexToast.place(id, SpawnStore.picture(id), copy.spawn ? "Spawn saved" : "Place saved", copy.spawn ? words(v.name) : joined(v.name));
    }

    private static void again(Visit v) {
        try {
            SpawnStore.save(v.name, v.address, v.same);
            SpawnPlace.picture(SpawnStore.id(v.address), LobbyFiles.GAME);
        } catch (IOException | RuntimeException | Error e) {
            LOG.warn("Krovex: the spawn of this server could not be saved for the Lobby", e);
        }
    }

    static String words(String name) {
        String s = shown(name) + " is now a place in your Lobby";
        return StreamerMode.hidesAddresses() ? "A" + s.substring(1) : s;
    }
    /** You logged in somewhere else, perhaps at your base: then it must not be called the spawn. */
    static String joined(String name) { return "Where you joined " + shown(name) + " is now a place in your Lobby"; }

    private static String shown(String name) {
        String s = StreamerMode.hidesAddresses() ? "a server" : Formatting.strip(name).strip();
        return s.length() > 40 ? s.substring(0, 39).strip() + "\u2026" : s;
    }

    /** Behind everything the game does itself. */
    private static void worker(Runnable work) {
        Thread t = new Thread(work, "Krovex server spawn");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }
}
