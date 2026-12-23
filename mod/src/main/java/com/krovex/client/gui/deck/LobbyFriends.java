package com.krovex.client.gui.deck;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.features.CapeSync;
import com.krovex.client.features.Capes;
import com.krovex.client.features.FriendChat;
import com.krovex.client.features.FriendHighlight;
import com.krovex.client.features.Friends;
import com.krovex.client.features.Outfits;
import com.krovex.client.features.Party;
import com.krovex.client.features.Pets;
import com.krovex.client.features.StreamerMode;
import com.krovex.client.features.Trails;
import com.krovex.client.gui.deck.LobbyPics.Px;
import com.krovex.client.gui.kx.KxAccount;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.entity.player.PlayerSkinType;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.util.Identifier;

/** What the Social page shows ({@link Data}) and what its buttons do ({@link Act}); {@link Live} connects both to the game. */
final class LobbyFriends {
    private LobbyFriends() {}

    /** NO = not possible now, CAN = you may invite them, WAITING = they have your invite, ASKED = you have theirs, IN = you play together. */
    enum With { NO, CAN, WAITING, ASKED, IN }

    /**
     * A friend. {@code line} = what they are doing; {@code last / lastAt / lastMine} = the newest message (lastAt 0 = none);
     * {@code join} = the server you can join them on ("" = none), {@code invited} = they sent you that server.
     */
    record Pal(String uuid, String name, SkinTextures skin, boolean mutual, boolean online, String line, long ago, boolean offlineAccount, int unread,
               String last, long lastAt, boolean lastMine, String join, boolean invited, With party) {}

    /** Somebody who added you. */
    record Asker(String uuid, String name, SkinTextures skin, boolean offlineAccount) {}

    record Member(String uuid, String name, SkinTextures skin, String line, boolean online, boolean leader, boolean you) {}

    /** {@code join} = the server the leader is on ("" = none). A party you did not start only knows its leader. */
    record Group(boolean leading, String leaderName, List<Member> members, String join) {}

    /** What a friend wears; names, "" = nothing. {@code cape} = texture of the cape or null. */
    record Outfit(String capeName, String wings, String hat, String pet, String trail, Identifier cape) {
        boolean nothing() { return capeName.isEmpty() && wings.isEmpty() && hat.isEmpty() && pet.isEmpty() && trail.isEmpty(); }
    }

    enum Link { OK, WAIT, DOWN, LOCAL }

    /** Everything one frame of the page needs. */
    static final class Data {
        boolean on, loaded;
        Link link = Link.OK;
        String linkLabel = "", linkDetail = "", note = "", status = "";
        boolean showServer = true, notify = true, chatLines = true, highlight = true;
        /** The server you are on and may invite friends to ("" = none). */
        String here = "";
        final List<Pal> friends = new ArrayList<>();
        final List<Asker> requests = new ArrayList<>();
        Group group;

        Pal pal(String uuid) {
            for (Pal p : friends) if (p.uuid().equals(uuid)) return p;
            return null;
        }
    }

    enum Switch { FRIENDS, SERVER, NOTIFY, CHAT, HIGHLIGHT }

    interface Act {
        Data data();
        void set(Switch s, boolean on);
        void add(String nameOrUuid);
        void ignore(String uuid);
        void remove(String uuid);
        void party(Pal p);
        void acceptParty(String uuid);
        void declineParty(String uuid);
        void leaveParty();
        void kick(String uuid);
        void join(String address, String who, boolean invited);
        void invite(Pal p, String address);
        int inviteAll(String address);
        /** Called every frame while this conversation is on screen; null = none is. */
        void reading(String uuid);
        List<Friends.Message> messages(String uuid);
        void send(String uuid, String text);
        String error(String uuid);
        /** null = still being looked up. */
        Outfit outfit(String uuid);
        Px pixels(Identifier texture);
        void opened();
        void closed();
    }

    // ------------------------------------------------------------------ the game

    static final class Live implements Act {
        private Data data = new Data();
        private long at;
        /** The conversation on screen, null = none. */
        private String talking;
        private final Map<Identifier, Px> pixels = new HashMap<>();
        private long skyAt;

        /** Read again five times a second, and at once after a button. */
        @Override public Data data() {
            long now = System.nanoTime();
            if (at == 0 || now - at > 200_000_000L) { at = now; data = read(); }
            return data;
        }

        private Data read() {
            Data d = new Data();
            d.on = Friends.on();
            if (!d.on) return d;
            CapeSync.wakeSignIn();
            Friends.pageOpen();
            d.loaded = Friends.loaded();
            d.link = switch (CapeSync.connection()) {
                case NOT_CONNECTED -> Link.DOWN;
                case LOCAL_ONLY -> Link.LOCAL;
                case CONNECTING -> d.loaded ? Link.OK : Link.WAIT;
                default -> Link.OK;
            };
            d.linkLabel = CapeSync.connectionLabel();
            d.linkDetail = CapeSync.connectionDetail();
            d.status = LobbyNotes.status();
            d.note = CapeSync.accountNote();
            if (d.note.equals(d.status)) d.note = "";
            d.showServer = Friends.shareServer();
            d.notify = Friends.notifyOnline();
            d.chatLines = FriendChat.chatLines();
            d.highlight = FriendHighlight.flag();
            d.here = Friends.inviteAddress();
            for (Friends.Friend f : Friends.friends()) d.friends.add(pal(f));
            d.friends.sort(Comparator.comparingInt((Pal p) -> !p.mutual() ? 2 : p.online() ? 0 : 1)
                    .thenComparingLong(p -> p.mutual() && !p.online() ? p.ago() < 0 ? Long.MAX_VALUE : p.ago() / 60_000 : 0).thenComparing(Pal::name, String.CASE_INSENSITIVE_ORDER));
            for (Friends.Request r : Friends.requests())
                if (LobbyNotes.waits(r.uuid())) d.requests.add(new Asker(r.uuid(), r.name(), LobbyNotes.skin(r.uuid()), r.offline()));
            if (Party.inParty()) d.group = group(d);
            return d;
        }

        private Pal pal(Friends.Friend f) {
            List<Friends.Message> l = Friends.conversation(f.uuid());
            Friends.Message m = null;
            try { if (!l.isEmpty()) m = l.get(l.size() - 1); } catch (IndexOutOfBoundsException ignored) { }   // the list lives on another thread
            Friends.Message inv = f.mutual() ? Friends.activeInvite(f.uuid()) : null;
            boolean invited = inv != null && FriendChat.joinable(inv.text());
            String join = invited ? inv.text() : f.mutual() && f.online() && joinable(f.server()) ? f.server() : "";
            With with = !f.mutual() ? With.NO : Party.with(f.uuid()) ? With.IN : Party.invitedBy(f.uuid()) ? With.ASKED
                    : !f.online() || !Party.leader().isEmpty() ? With.NO : Party.invited(f.uuid()) ? With.WAITING : With.CAN;
            return new Pal(f.uuid(), f.name(), LobbyNotes.skin(f.uuid()), f.mutual(), f.online(), line(f), f.agoMs(), f.offline(), Friends.unread(f.uuid()),
                    m == null ? "" : m.invite() ? m.mine() ? "You sent an invite" : "Invited you to a server" : m.text(), m == null ? 0 : m.at(), m != null && m.mine() && !m.invite(), join, invited, with);
        }

        private static String line(Friends.Friend f) {
            if (!f.mutual()) return "Waiting for them to add you back";
            if (!f.online()) return f.agoMs() >= 0 ? "Last online " + LobbySocial.ago(f.agoMs()) : "Offline";
            return switch (f.server()) {
                case "" -> "Online";
                case "Singleplayer" -> "Playing singleplayer";
                case "Realms" -> "Playing on Realms";
                default -> "Playing on " + StreamerMode.friend(f.server());
            };
        }

        private static boolean joinable(String server) { return !server.equals("Singleplayer") && !server.equals("Realms") && FriendChat.joinable(server); }

        private Group group(Data d) {
            List<Member> l = new ArrayList<>();
            boolean leading = Party.leading();
            if (leading) l.add(new Member("", KxAccount.name(), KxAccount.skin(), "You", true, true, true));
            Map<String, String> others = leading ? Party.members() : Map.of(Party.leader(), Party.leaderName());
            for (var e : others.entrySet()) {
                Pal p = d.pal(e.getKey());
                l.add(new Member(e.getKey(), e.getValue(), LobbyNotes.skin(e.getKey()), p == null ? "" : p.line(), p != null && p.online(), !leading, false));
            }
            if (!leading) l.add(new Member("", KxAccount.name(), KxAccount.skin(), "You", true, false, true));
            String at = leading ? "" : Party.leaderAddress();
            return new Group(leading, leading ? "" : Party.leaderName(), l, FriendChat.joinable(at) ? at : "");
        }

        @Override public void set(Switch s, boolean on) {
            var store = KrovexClientMod.moduleStateStore();
            if (store == null) return;
            store.stateFor("capes").setFlag(switch (s) {
                case FRIENDS -> "friends";
                case SERVER -> "friendsServer";
                case NOTIFY -> "friendsNotify";
                case CHAT -> "friendsChat";
                case HIGHLIGHT -> "friendsHighlight";
            }, on);
            store.save();
            if (s == Switch.FRIENDS && on) Friends.refresh();
            at = 0;
        }

        /** A name you typed, or the id of somebody who asked. */
        @Override public void add(String v) {
            Asker asked = null;
            for (Asker a : data.requests) if (a.uuid().equals(v)) asked = a;
            if (asked != null) LobbyNotes.accept(v, asked.name());
            else Friends.add(v);
            at = 0;
        }

        @Override public void ignore(String uuid) { LobbyNotes.ignore(uuid); at = 0; }
        @Override public void remove(String uuid) { Friends.remove(uuid); at = 0; }
        @Override public void party(Pal p) { Party.invite(p.uuid(), p.name()); at = 0; }
        @Override public void acceptParty(String uuid) { Party.accept(uuid); LobbyNotes.changed(); at = 0; }
        @Override public void declineParty(String uuid) { Party.decline(uuid); LobbyNotes.changed(); at = 0; }
        @Override public void leaveParty() { Party.leave(); at = 0; }
        @Override public void kick(String uuid) { Party.kick(uuid); at = 0; }
        @Override public void join(String address, String who, boolean invited) { MinecraftClient.getInstance().send(() -> FriendChat.askJoin(address, who, invited)); }
        @Override public void invite(Pal p, String address) { Friends.sendInvite(p.uuid(), address); }
        @Override public int inviteAll(String address) { return Friends.inviteAllOnline(address); }

        @Override public void reading(String uuid) {
            if (uuid == null) {
                if (talking != null) Friends.setChatOpen((String) null);        // else what they write next still counts as read
                talking = null;
                Friends.setChatOpen(true);
                return;
            }
            if (!uuid.equals(talking)) LobbyChat.opened(uuid, Friends.unread(uuid));     // asked before they count as read
            talking = uuid;
            Friends.setChatOpen(uuid);
            FriendChat.viewing(uuid);
        }

        @Override public List<Friends.Message> messages(String uuid) { return LobbyOutbox.with(uuid, Friends.conversation(uuid)); }
        @Override public void send(String uuid, String text) { LobbyOutbox.send(uuid, text); }
        @Override public String error(String uuid) { return FriendChat.errorFor(uuid); }
        @Override public void opened() { at = 0; if (Friends.on()) Friends.refresh(); }
        @Override public void closed() { Friends.setChatOpen((String) null); talking = null; pixels.clear(); }

        @Override public Outfit outfit(String uuid) {
            UUID id = LobbyNotes.uuid(uuid);
            int[] o = id == null ? null : CapeSync.profileOutfit(id);
            if (o == null) return null;
            int c = o[0];
            String cape = c < 0 ? "" : Capes.nameOf(c);
            return new Outfit(cape, o[1] == Outfits.WING_SKY && o.length > 5 ? "Sky: " + com.krovex.client.features.SkyCloth.name(o[5]) : name(Outfits.WING_NAMES, o[1]), name(Outfits.HAT_NAMES, o[2]), name(Pets.NAMES, o[3]), name(Trails.NAMES, o[4]), cape.isEmpty() ? null : Capes.texture(c));
        }

        private static String name(String[] names, int i) { return i > 0 && i < names.length ? names[i] : ""; }

        /** A skin or cape as pixels: from the texture the game holds, else (default skins) from its file, read in the background. */
        @Override public Px pixels(Identifier id) {
            if (id == null) return null;
            Px p = pixels.get(id);
            if (id.getPath().startsWith("capes/cape_sky_") && System.nanoTime() - skyAt > 1_000_000_000L) {        // painted again and again: a fresh look once a second
                skyAt = System.nanoTime();
                p = null;
            }
            if (p != null) return p;
            var mc = MinecraftClient.getInstance();
            if (mc.getTextureManager().getTexture(id) instanceof NativeImageBackedTexture t && t.getImage() instanceof NativeImage img) {
                int w = img.getWidth(), h = img.getHeight();
                p = new Px(w, h, img.copyPixelsArgb());
            } else p = LobbyPics.get("tex|" + id, () -> {
                var res = mc.getResourceManager().getResource(id);
                return res.isEmpty() ? null : LobbyPics.png(res.get().getInputStream());
            });
            if (p != null) pixels.put(id, p);
            return p;
        }
    }

    static boolean slim(SkinTextures s) { return s != null && s.model() == PlayerSkinType.SLIM; }
}
