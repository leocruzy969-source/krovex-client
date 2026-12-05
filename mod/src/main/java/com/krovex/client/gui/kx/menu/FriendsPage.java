package com.krovex.client.gui.kx.menu;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.features.Friends;
import com.krovex.client.gui.kx.Kx;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;

import java.util.List;

/**
 * Friends: Krovex players you added by name. Online status and server show only for MUTUAL friends (both added each
 * other); people who added you appear as requests. Settings sit on the "capes" module state (flags "friends",
 * "friendsServer"), see features/Friends.
 */
final class FriendsPage implements Page {
    private String addName = "";

    @Override public void shown() { Friends.refresh(); }

    @Override
    public void draw(KxMenuScreen menu, float x, float y, float w, float h, float t) {
        var store = KrovexClientMod.moduleStateStore();
        if (store == null) return;
        var s = store.stateFor("capes");

        Kx.enter(t, .5f, 12, .97f, x + w / 2, y + 60);
        float top = Friends.on() ? 236 : 110;
        Kx.glass(x, y, w, top, 22);
        Kx.head("Friends", x + 22, y + 20, 15, 500, 0xFFFFFFFF);
        Kx.text("Use Krovex friends", x + 22, y + 60, Kx.sz(13), 600, 0xFFFFFFFF);
        boolean on = Kx.toggle("fr-on", x + w - 22 - 56, y + 48, Friends.on());
        if (on != Friends.on()) { s.setFlag("friends", on); store.save(); if (on) Friends.refresh(); }
        if (!on) {
            Kx.endEnter();
            Kx.para("Turn this on to add Krovex players by their Minecraft name and see when they are online and which server "
                    + "they play on. You sign in through Mojang once per game start, like Krovex Capes.",
                    x + 4, y + top + 14, w - 8, Kx.sz(12), 500, Kx.SUB, 1.5f);
            return;
        }
        Kx.text("Show my server to my friends", x + 22, y + 100, Kx.sz(13), 600, 0xFFFFFFFF);
        boolean share = Kx.toggle("fr-share", x + w - 22 - 56, y + 88, Friends.shareServer());
        if (share != Friends.shareServer()) { s.setFlag("friendsServer", share); store.save(); }
        Kx.text("Tell me when a friend comes online", x + 22, y + 140, Kx.sz(13), 600, 0xFFFFFFFF);
        boolean ping = Kx.toggle("fr-notify", x + w - 22 - 56, y + 128, Friends.notifyOnline());
        if (ping != Friends.notifyOnline()) { s.setFlag("friendsNotify", ping); store.save(); }
        float aw = Ui.pillW("Add friend");
        addName = Kx.field("fr-add", addName, "Minecraft name", x + 22, y + 172, w - 44 - aw - 10, 44, 22, null, 16);
        if (Ui.whitePill("fr-add-btn", "Add friend", x + w - 22 - aw, y + 172, aw, 44) && !addName.isBlank()) {
            Friends.add(addName);
            addName = "";
        }
        Kx.endEnter();
        Friends.pageOpen();

        float ly = y + top + 12;
        String st = Friends.status();
        if (!st.isEmpty()) { Kx.text(Kx.fit(st, w - 8, Kx.sz(13), 600), x + 4, ly, Kx.sz(13), 600, Kx.SUB); ly += 26; }

        List<Friends.Request> reqs = Friends.requests();
        List<Friends.Friend> fr = Friends.friends();
        float rh = 64, gap = 10;
        int rows = reqs.size() + fr.size();
        float lh = y + h - ly;
        float off = Kx.beginScroll("fr-list", x - 4, ly - 4, w + 8, lh + 8, Math.max(1, rows) * (rh + gap) + 60);
        float ry = ly - off;
        if (rows == 0) {
            Kx.glass(x, ry, w, rh, 20);
            Kx.text(Friends.loaded() ? "No friends yet" : "Loading...", x + 18, ry + 14, 15, 800, 0xFFFFFFFF);
            Kx.text("Add a friend by name. They see you once they add you back.", x + 18, ry + 36, Kx.sz(13), 500, Kx.SUB);
            ry += rh + gap;
        }
        for (int i = 0; i < reqs.size(); i++) {
            var r = reqs.get(i);
            Kx.glass(x, ry, w, rh, 20);
            Kx.text(Kx.fit(r.name(), w - 260, 15, 800), x + 18, ry + 14, 15, 800, 0xFFFFFFFF);
            Kx.text("Added you. Add them back to see each other online.", x + 18, ry + 36, Kx.sz(13), 500, Kx.SUB);
            float bw = Ui.pillW("Add back");
            if (Ui.whitePill("fr-req-" + i, "Add back", x + w - 18 - bw, ry + (rh - 40) / 2, bw, 40)) Friends.add(r.uuid());
            ry += rh + gap;
        }
        for (int i = 0; i < fr.size(); i++) {
            var f = fr.get(i);
            Kx.glass(x, ry, w, rh, 20);
            int dot = !f.mutual() ? 0xFF6B6B80 : f.online() ? 0xFF4ADE80 : 0xFF8A8A99;
            Kx.rectRaw(x + 18, ry + 18, 10, 10, 5, Kx.solid(dot));
            Kx.text(Kx.fit(f.name(), w - 300, 15, 800), x + 36, ry + 14, 15, 800, 0xFFFFFFFF);
            String line = !f.mutual() ? "Waiting for them to add you back"
                    : !f.online() ? "Offline"
                    : f.server().isEmpty() ? "Online" : "Playing on " + f.server();
            Kx.text(Kx.fit(line, w - 300, Kx.sz(13), 500), x + 36, ry + 36, Kx.sz(13), 500, Kx.SUB);
            float rx = x + w - 18;
            float dw = Ui.pillW("Remove");
            rx -= dw;
            if (Ui.smallPill("fr-rm-" + i, "Remove", rx, ry + (rh - 40) / 2, dw, 40)) Friends.remove(f.uuid());
            if (f.mutual() && f.online() && joinable(f.server())) {
                float jw = Ui.pillW("Join");
                rx -= 8 + jw;
                if (Ui.whitePill("fr-join-" + i, "Join", rx, ry + (rh - 40) / 2, jw, 40)) join(f.server());
            }
            ry += rh + gap;
        }
        Kx.para("Online status and servers show only for friends who added you back. Krovex keeps your Minecraft ID and name, "
                + "your friends list, when you were last online and (if you share it) the server you are on.",
                x + 4, ry + 4, w - 8, Kx.sz(12), 500, Kx.SUB, 1.5f);
        Kx.endScroll();
    }

    private static boolean joinable(String server) {
        return !server.isEmpty() && !server.equals("Singleplayer") && !server.equals("Realms") && ServerAddress.isValid(server);
    }

    private static void join(String address) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world != null) { Kx.toast("Leave your world first, then press Join"); return; }
        ConnectScreen.connect(mc.currentScreen, mc, ServerAddress.parse(address),
                new ServerInfo(address, address, ServerInfo.ServerType.OTHER), false, null);
    }
}
