package com.krovex.client.features;

import com.krovex.client.KrovexConfigPaths;
import com.krovex.client.config.ConfigFiles;
import com.krovex.theme.json.Json;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Server notes: a short note per multiplayer server ("join with the PvP config"), kept in
 * config/krovex-client/server-notes.json (address -> note). When you join that server the note is shown once, about
 * 1.5 s after the world loads, as a chat line only you see ("Krovex Client: note"; added locally, never sent). Written
 * from the server list's note button or with the client command /knote. Personal: never in share codes or exports.
 */
public final class ServerNotes {
    private ServerNotes() {}

    public static final int MAX = 200;
    private static final long DELAY_MS = 1500;

    private static Map<String, String> notes;
    private static boolean registered;
    /** Address whose note waits to be shown, and when. */
    private static String pending;
    private static long showAt;

    private static Path file() { return KrovexConfigPaths.configDir().resolve("server-notes.json"); }

    /** Lower case, trimmed, without the default port (so "Play.Example.net:25565" and "play.example.net" are one server). */
    public static String key(String address) {
        if (address == null) return "";
        String a = address.trim().toLowerCase(Locale.ROOT);
        if (a.endsWith(":25565")) a = a.substring(0, a.length() - 6);
        while (a.endsWith(".")) a = a.substring(0, a.length() - 1);
        return a;
    }

    /** A note as it may be stored: one line, no colour codes, at most {@link #MAX} characters. */
    public static String clean(String note) {
        if (note == null) return "";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < note.length(); i++) {
            char c = note.charAt(i);
            if (c == '\u00a7') { i++; continue; }
            b.append(Character.isISOControl(c) ? ' ' : c);
        }
        String s = b.toString().replaceAll("\\s+", " ").trim();
        if (s.codePointCount(0, s.length()) > MAX) s = s.substring(0, s.offsetByCodePoints(0, MAX)).trim();
        return s;
    }

    @SuppressWarnings("unchecked")
    private static synchronized Map<String, String> data() {
        if (notes != null) return notes;
        notes = new LinkedHashMap<>();
        try {
            if (Files.exists(file())) {
                Map<String, Object> raw = Json.parseObject(ConfigFiles.readText(file()));
                for (var e : raw.entrySet()) {
                    String k = key(e.getKey()), v = e.getValue() instanceof String s ? clean(s) : "";
                    if (!k.isEmpty() && !v.isEmpty()) notes.put(k, v);
                }
            }
        } catch (IOException | RuntimeException e) {   // unreadable: no notes for now, the file itself is kept
            ConfigFiles.keepBroken(file(), e);
            notes = new LinkedHashMap<>();
        }
        return notes;
    }

    private static synchronized void save() {
        ConfigFiles.save(file(), Json.write(new LinkedHashMap<String, Object>(data()), true));
    }

    /** The note for this server address, or "". */
    public static synchronized String get(String address) {
        String n = data().get(key(address));
        return n == null ? "" : n;
    }

    public static boolean has(String address) { return !get(address).isEmpty(); }

    /** Stores the note (an empty one removes it). */
    public static synchronized void set(String address, String note) {
        String k = key(address), v = clean(note);
        if (k.isEmpty()) return;
        if (v.isEmpty()) { if (data().remove(k) == null) return; }
        else if (v.equals(data().put(k, v))) return;
        save();
    }

    /** The address of the server you are on, or null (singleplayer / menus). */
    public static String currentAddress() {
        ServerInfo s = MinecraftClient.getInstance().getCurrentServerEntry();
        return s == null || s.address == null || s.address.isBlank() ? null : s.address;
    }

    /** "Krovex Client: note" with the label bold in the theme accent and the note light grey. */
    public static MutableText line(String note) {
        return Text.empty()
                .append(Text.literal("Krovex Client: ").styled(s -> s.withColor(Features.accent() & 0xFFFFFF).withBold(true)))
                .append(Text.literal(note).styled(s -> s.withColor(0xE4E4E7).withBold(false)));
    }

    /** A chat line only this player sees (never sent anywhere). */
    private static void chat(Text line) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null || mc.inGameHud == null) return;
        mc.inGameHud.getChatHud().addMessage(line);
    }

    /** Once at client start. */
    public static void register() {
        if (registered) return;
        registered = true;
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> client.execute(() -> {
            pending = currentAddress();
            showAt = System.currentTimeMillis() + DELAY_MS;
        }));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> pending = null);
        ClientTickEvents.END_CLIENT_TICK.register(ServerNotes::tick);
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) ->
                dispatcher.register(ClientCommandManager.literal("knote")
                        .executes(ctx -> command(""))
                        .then(ClientCommandManager.argument("text", StringArgumentType.greedyString())
                                .executes(ctx -> command(StringArgumentType.getString(ctx, "text"))))));
    }

    private static void tick(MinecraftClient mc) {
        if (pending == null || System.currentTimeMillis() < showAt || mc.world == null || mc.player == null) return;
        String address = pending;
        pending = null;
        if (!address.equals(currentAddress())) return;
        String note = get(address);
        if (!note.isEmpty()) chat(line(note));
    }

    /** /knote = show, /knote clear = remove, /knote text = set. Client side only: nothing reaches the server. */
    private static int command(String text) {
        String address = currentAddress();
        if (address == null) { chat(line("Server notes are for multiplayer servers. Join one, then type /knote <note>.")); return 0; }
        String t = text.trim();
        if (t.isEmpty()) {
            String note = get(address);
            chat(line(note.isEmpty() ? "No note for this server yet. Type /knote <note> to add one." : note));
            return 1;
        }
        if (t.equalsIgnoreCase("clear")) {
            set(address, "");
            chat(line("Note removed for this server."));
            return 1;
        }
        set(address, t);
        chat(line(get(address)));
        return 1;
    }
}
