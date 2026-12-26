package com.krovex.client.gui.deck;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.account.Account;
import com.krovex.client.account.AccountException;
import com.krovex.client.account.Accounts;
import com.krovex.client.account.SkinUpload;
import com.krovex.client.features.Capes;
import com.krovex.client.features.Features;
import com.krovex.client.features.Outfits;
import com.krovex.client.features.SavedOutfits;
import com.krovex.client.gui.kx.KxAccount;
import com.krovex.client.gui.kx.KxAccountSwitch;
import com.krovex.client.gui.kx.SkinFiles;
import com.krovex.client.mixin.MinecraftClientSessionAccess;
import com.krovex.theme.json.Json;

import com.google.common.collect.ImmutableMultimap;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import com.mojang.authlib.yggdrasil.ProfileResult;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.entity.player.PlayerModelPart;
import net.minecraft.entity.player.PlayerSkinType;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.util.AssetInfo;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** Everything the Wardrobe page needs from the game. The page only talks to this, so it can be drawn with example data. */
interface LobbyCloset {
    /** What you wear: the same settings as the Cosmetics page (indexes into its lists, 0 = none; {@code cape} -1 = none). */
    record Look(int cape, int colour, int wings, int hat, int pet, int trail, String sky) {
        static final Look NOTHING = new Look(-1, Capes.DEFAULT_COLOUR, 0, 0, 0, 0, "aurora");
        Look cape(int v) { return new Look(v, colour, wings, hat, pet, trail, sky); }
        Look colour(int v) { return new Look(cape, v, wings, hat, pet, trail, sky); }
        Look wings(int v) { return new Look(cape, colour, v, hat, pet, trail, sky); }
        Look hat(int v) { return new Look(cape, colour, wings, v, pet, trail, sky); }
        Look pet(int v) { return new Look(cape, colour, wings, hat, v, trail, sky); }
        Look trail(int v) { return new Look(cape, colour, wings, hat, pet, v, sky); }
        Look sky(String v) { return new Look(cape, colour, wings, hat, pet, trail, v); }
    }

    /** Pixels with a name that changes when they do. A skin is 64 x 64, a cape 64 x 32 (or that LobbyFigures.fine times as fine). */
    record Cloth(String key, int[] argb) {}
    record Me(Cloth skin, boolean slim) {}
    /** The figure that shows what you wear: you in the lobby, or a drawn one in another window. Render thread only. */
    interface Figure {
        void turn(float degrees);
        void turnBack();
        /** A click on it. */
        void poke();
        void emote(int index);
        /**
         * Shows a skin that is tried on. {@code pixels} null = your own again: {@code textures} is then the skin put on in this
         * session while the game does not have it yet, else null ({@link LobbyCloset#me} always has the right pixels).
         */
        void skin(Cloth pixels, boolean slim, SkinTextures textures);
        /** Opens the account window. */
        void accounts();
    }

    /** Can this account change its Minecraft skin here? */
    enum Sign { READY, OFFLINE, MISSING }

    /** Once per frame, before anything else. */
    void tick();
    /** Runs something on the render thread soon. */
    void run(Runnable r);
    Look look();
    /** {@code save} false while a colour is being dragged. */
    void wear(Look look, boolean save);
    boolean flag(String key, boolean def);
    void flag(String key, boolean def, boolean on);
    float wave();
    void wave(float v, boolean save);
    int accent();

    /** The cape's picture, or null when it is not ready yet. */
    Cloth cape(int style, int colour);
    /** Your own skin, or null while it loads. */
    Me me();
    /** Tells the account playing now from another one. */
    default String account() { return ""; }
    /** The Minecraft cape of the account playing now, or null (none, or its picture is not there yet). */
    default Cloth minecraftCape() { return null; }
    /** A Minecraft cape was just put on ({@code cape} null = taken off): it shows at once, long before the game knows it. */
    default void minecraftCape(Cloth cape) {}
    /** Is the cape switched on in Minecraft's Skin Customization? Off = no cape shows, neither here nor in a world. */
    default boolean capeShown() { return true; }
    default void showCape() {}

    List<SavedOutfits.Outfit> outfits();
    boolean wearing(int outfit);
    void wearOutfit(int i);
    boolean saveOutfit();
    void renameOutfit(int i, String name);
    void deleteOutfit(int i);

    /** Is the left mouse button held? */
    boolean pressed();
    void turn(float degrees);
    void turnBack();
    /** A click on yourself. */
    void poke();
    void emote(int index);
    /** Shows a skin on the figure; null = your own. */
    void tryOn(Cloth skin, boolean slim);

    /** The Krovex folder with the shared skins. */
    Path home();
    /** Blocks. */
    Sign sign();
    /** Blocks: the Minecraft login of the account playing now. */
    String login() throws AccountException;
    void openAccounts();
    /** The account now has this skin: show it everywhere without a restart. */
    void changed(Cloth skin, boolean slim, SkinUpload.Profile profile);
    /** Blocks: the PNG chosen in a file window, or null when it was closed. */
    Path pickPng();

    // ------------------------------------------------------------------ the real game

    final class Live implements LobbyCloset {
        private static final int READS = 2;

        private final Figure figure;
        private final Map<String, Cloth> capes = new HashMap<>();
        private int reads;
        private Me me;
        private Identifier meFrom;
        private long meRetry;
        /** Try-on textures, oldest first. The one shown and the one before it stay: the last frame may still use it. */
        private final ArrayDeque<Identifier> tried = new ArrayDeque<>();
        /** A skin put on in this session, shown until the game itself has it. */
        private static SkinTextures worn;
        private static Identifier wornBefore;
        private static UUID wornBy;
        private static boolean trying;
        /** Minecraft capes put on in this session: a few small textures that stay. */
        private static final java.util.Set<Identifier> put = new java.util.HashSet<>();
        /** Counts the changes at Mojang: an answer to an older one is out of date. */
        private static int changes;

        Live(Figure figure) { this.figure = figure; }

        private static com.krovex.client.modules.ModuleState state() { return KrovexClientMod.moduleStateStore().stateFor("capes"); }

        @Override public void tick() { reads = READS; }
        @Override public void run(Runnable r) { MinecraftClient.getInstance().execute(r); }

        @Override public Look look() {
            return new Look(Features.on("capes") ? Capes.myStyle() : -1, Capes.myColour(), Outfits.myWings(), Outfits.myHat(), Outfits.myPet(), Outfits.myTrail(), Capes.skyKind());
        }

        @Override public void wear(Look n, boolean save) {
            Look o = look();
            var s = state();
            if (n.cape() != o.cape()) {
                if (n.cape() >= 0) s.setValue("cape", n.cape());
                s.setEnabled(n.cape() >= 0);
            }
            if (n.colour() != o.colour()) s.setValue("capecolour", n.colour() & 0xFFFFFF);
            if (n.wings() != o.wings()) s.setValue("wings", n.wings());
            if (n.hat() != o.hat()) s.setValue("hat", n.hat());
            if (n.pet() != o.pet()) s.setValue("pet", n.pet());
            if (n.trail() != o.trail()) s.setValue("trail", n.trail());
            if (!n.sky().equals(o.sky())) Capes.skyKind(n.sky());
            if (save) KrovexClientMod.moduleStateStore().save();
        }

        @Override public boolean flag(String key, boolean def) { return state().flag(key, def); }
        @Override public void flag(String key, boolean def, boolean on) { state().setFlag(key, on); KrovexClientMod.moduleStateStore().save(); }
        @Override public float wave() { return (float) Math.clamp(state().value("wave", 1), 0, 2); }
        @Override public void wave(float v, boolean save) { state().setValue("wave", v); if (save) KrovexClientMod.moduleStateStore().save(); }
        @Override public int accent() { return Features.accentBright() & 0xFFFFFF; }

        private Cloth themeBefore;

        @Override public Cloth cape(int style, int colour) {
            boolean own = style == Capes.CUSTOM && colour == Capes.myColour();
            String key = style == Capes.CUSTOM ? "custom" + colour : "theme".equals(Capes.KEYS[style]) ? "theme" + accent() : Capes.KEYS[style];
            boolean theme = key.startsWith("theme");
            Cloth c = capes.get(key);
            if (c != null || reads <= 0) return c == null && theme ? themeBefore : c;      // RGB wave: the last colour stays until the new one is read
            reads--;
            Identifier id = Capes.texture(style == Capes.CUSTOM && !own ? Capes.CUSTOM_FLAG | colour : style);
            int[] px = style == Capes.CAT ? whole(id) : pixels(id, 32);
            if (px == null) return null;
            if (capes.size() > 96) capes.clear();                // a colour being dragged makes many
            capes.put(key, c = new Cloth("cape:" + key, px));
            if (theme) themeBefore = c;
            return c;
        }

        @Override public Me me() {
            SkinTextures t = own();
            Identifier id = t.body().texturePath();
            boolean slim = t.model() == PlayerSkinType.SLIM;
            if (me != null && id.equals(meFrom) && me.slim() == slim) return me;
            if (System.nanoTime() < meRetry) return me;
            int[] px = pixels(id, 64);
            if (px == null) { meRetry = System.nanoTime() + 1_000_000_000L; return me; }
            meFrom = id;
            return me = new Me(new Cloth("me:" + Arrays.hashCode(px), px), slim);
        }

        private Cloth mine;
        private Identifier mineFrom;
        private long mineRetry;

        @Override public String account() { return String.valueOf(MinecraftClient.getInstance().getGameProfile().id()); }

        @Override public Cloth minecraftCape() {
            var cape = KxAccount.skin().cape();
            Identifier id = cape == null ? null : cape.texturePath();
            if (id == null) return null;
            if (id.equals(mineFrom)) return mine;
            if (System.nanoTime() < mineRetry) return null;
            int[] px = pixels(id, 32);
            if (px == null) { mineRetry = System.nanoTime() + 500_000_000L; return null; }
            mineFrom = id;
            return mine = new Cloth("cape:mc" + Arrays.hashCode(px), px);
        }

        @Override public void minecraftCape(Cloth cape) {
            if (cape == null) { KxAccount.cape(null); return; }
            // not "krovex-client": what looks at a cape's name takes those for Krovex capes
            Identifier id = Identifier.of("krovex-account", "cape_" + Integer.toHexString(Arrays.hashCode(cape.argb())));
            if (put.add(id)) {
                NativeImage img = new NativeImage(64, 32, false);
                for (int i = 0; i < cape.argb().length; i++) img.setColorArgb(i % 64, i / 64, cape.argb()[i]);
                MinecraftClient.getInstance().getTextureManager().registerTexture(id, new NativeImageBackedTexture(() -> "krovex_account_cape", img));
            }
            KxAccount.cape(id);
        }

        @Override public boolean capeShown() {
            var o = MinecraftClient.getInstance().options;
            return o == null || o.isPlayerModelPartEnabled(PlayerModelPart.CAPE);
        }

        @Override public void showCape() {
            var o = MinecraftClient.getInstance().options;
            if (o == null) return;
            o.setPlayerModelPart(PlayerModelPart.CAPE, true);
            o.write();
        }

        private static SkinTextures own() {
            SkinTextures now = KxAccount.skin();
            if (worn == null) return now;
            // another account, or the game itself has the new skin now
            if (!MinecraftClient.getInstance().getGameProfile().id().equals(wornBy) || !now.body().texturePath().equals(wornBefore) && !KxAccount.defaultSkin()) worn = null;
            return worn == null ? now : worn;
        }

        /** The top left 64 x {@code h} pixels of a texture the game holds, or of a picture in the game's files. */
        private static int[] pixels(Identifier id, int h) {
            if (id == null) return null;
            var mc = MinecraftClient.getInstance();
            if (mc.getTextureManager().getTexture(id) instanceof NativeImageBackedTexture t && t.getImage() != null) return copy(t.getImage(), h);
            var file = mc.getResourceManager().getResource(id);
            if (file.isEmpty()) {                                // its pixels were freed: the game's own copy on the disk
                try (NativeImage img = SkinFiles.read(id)) { return img == null ? null : copy(img, h); }
            }
            try (InputStream in = file.get().getInputStream(); NativeImage img = NativeImage.read(in)) {
                return copy(img, h);
            } catch (IOException e) {
                return null;
            }
        }

        /** Every pixel of a finer cape (LobbyFigures.fine tells how fine it is). */
        private static int[] whole(Identifier id) {
            return id != null && MinecraftClient.getInstance().getTextureManager().getTexture(id) instanceof NativeImageBackedTexture t && t.getImage() != null
                    ? t.getImage().copyPixelsArgb() : null;
        }

        private static int[] copy(NativeImage img, int h) {
            int k = img.getWidth() / 64;                         // bigger skins: one pixel out of each block
            if (k < 1 || img.getHeight() < h * k) return null;
            int[] out = new int[64 * h];
            for (int y = 0; y < h; y++) for (int x = 0; x < 64; x++) out[y * 64 + x] = img.getColorArgb(x * k, y * k);
            return out;
        }

        @Override public List<SavedOutfits.Outfit> outfits() { return SavedOutfits.all(); }
        @Override public boolean wearing(int i) { return SavedOutfits.wearing(i); }
        @Override public void wearOutfit(int i) { SavedOutfits.wear(i); }
        @Override public boolean saveOutfit() { return SavedOutfits.saveCurrent(); }
        @Override public void renameOutfit(int i, String name) { SavedOutfits.rename(i, name); }
        @Override public void deleteOutfit(int i) { SavedOutfits.delete(i); }

        @Override public boolean pressed() {
            return GLFW.glfwGetMouseButton(MinecraftClient.getInstance().getWindow().getHandle(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
        }

        @Override public void turn(float degrees) { figure.turn(degrees); }
        @Override public void turnBack() { figure.turnBack(); }
        @Override public void poke() { figure.poke(); }
        @Override public void emote(int index) { figure.emote(index); }

        @Override public void tryOn(Cloth skin, boolean slim) {
            trying = skin != null;
            own();                                               // forgets a worn skin that is out of date
            figure.skin(skin, slim, skin == null ? worn : textures(skin, slim));
        }

        /** {@code skin} as a texture of the game, with the Minecraft cape you already have. */
        private SkinTextures textures(Cloth skin, boolean slim) {
            var mc = MinecraftClient.getInstance();
            Identifier id = Identifier.of("krovex-client", "lobby/skin_" + Integer.toHexString(Arrays.hashCode(skin.argb())));
            if (!tried.remove(id)) {
                NativeImage img = new NativeImage(64, 64, false);
                for (int i = 0; i < skin.argb().length; i++) img.setColorArgb(i % 64, i / 64, skin.argb()[i]);
                mc.getTextureManager().registerTexture(id, new NativeImageBackedTexture(() -> "krovex_try_skin", img));
            }
            tried.addLast(id);
            while (tried.size() > 3) {
                Identifier old = tried.removeFirst();
                if (worn == null || !worn.body().texturePath().equals(old)) mc.getTextureManager().destroyTexture(old);
            }
            SkinTextures now = KxAccount.skin();
            return new SkinTextures(new AssetInfo.TextureAssetInfo(id, id), now.cape(), now.elytra(), slim ? PlayerSkinType.SLIM : PlayerSkinType.WIDE, true);
        }

        @Override public Path home() { return Accounts.home(MinecraftClient.getInstance().runDirectory.toPath()); }

        /** The stored Krovex account that is playing now, or null. Blocks. */
        private static Account playing() throws AccountException {
            for (Account a : KxAccountSwitch.accounts().list()) if (KxAccountSwitch.playing(a)) return a;
            return null;
        }

        @Override public Sign sign() {
            try {
                Account a = playing();
                if (a == null) return KxAccount.online() ? Sign.MISSING : Sign.OFFLINE;
                return a.offline() ? Sign.OFFLINE : KxAccountSwitch.accounts().signedIn(a) ? Sign.READY : Sign.MISSING;
            } catch (AccountException e) {
                return Sign.MISSING;
            }
        }

        @Override public String login() throws AccountException {
            Account a = playing();
            if (a == null || a.offline()) throw new AccountException("Sign in to this account in Krovex first.", true);
            return KxAccountSwitch.accounts().login(a);
        }

        @Override public void openAccounts() { figure.accounts(); }

        @Override public void changed(Cloth skin, boolean slim, SkinUpload.Profile profile) {
            var mc = MinecraftClient.getInstance();
            GameProfile before = mc.getGameProfile();
            int change = ++changes;
            if (skin != null) {
                worn = null;
                wornBefore = KxAccount.skin().body().texturePath();
                wornBy = before.id();
                worn = textures(skin, slim);
            }
            // Mojang's profile server needs a moment. If it still answers with the old skin, the new address is put in by hand.
            CompletableFuture.supplyAsync(() -> {
                try {
                    ProfileResult r = mc.getApiServices().sessionService().fetchProfile(before.id(), true);
                    if (r != null && shows(r.profile(), profile)) return r;
                } catch (RuntimeException ignored) { }
                return new ProfileResult(byHand(before, profile));
            }, CompletableFuture.delayedExecutor(3, TimeUnit.SECONDS, Util.getIoWorkerExecutor())).thenAccept(r ->
                // the picture is loaded first, so the default skin never shows in between
                mc.getSkinProvider().fetchSkinTextures(r.profile()).whenComplete((got, failed) -> mc.execute(() -> {
                    if (change != changes || !before.id().equals(mc.getSession().getUuidOrNull())) return;
                    ((MinecraftClientSessionAccess) mc).krovex$setGameProfile(CompletableFuture.completedFuture(r));
                    boolean cape = capeUrl(profile) != null;
                    if (got != null && got.isPresent() && cape == (got.get().cape() != null)) KxAccount.capeKnown();
                    if (!trying) tryOn(null, false);
                })));
        }

        private static String capeUrl(SkinUpload.Profile p) {
            for (SkinUpload.Cape c : p.capes()) if (c.active()) return c.url();
            return null;
        }

        private static boolean shows(GameProfile g, SkinUpload.Profile p) {
            for (Property t : g.properties().get("textures")) {
                String s = new String(Base64.getDecoder().decode(t.value()), StandardCharsets.UTF_8);
                String cape = capeUrl(p);
                return (p.skinUrl() == null || s.contains(last(p.skinUrl()))) && (cape == null ? !s.contains("\"CAPE\"") : s.contains(last(cape)));
            }
            return false;
        }

        private static String last(String url) { return url.substring(url.lastIndexOf('/') + 1); }

        private static GameProfile byHand(GameProfile g, SkinUpload.Profile p) {
            Map<String, Object> textures = new LinkedHashMap<>(), root = new LinkedHashMap<>();
            if (p.skinUrl() != null) {
                Map<String, Object> skin = new LinkedHashMap<>();
                skin.put("url", p.skinUrl());
                if (p.slim()) skin.put("metadata", Map.of("model", "slim"));
                textures.put("SKIN", skin);
            }
            if (capeUrl(p) != null) textures.put("CAPE", Map.of("url", capeUrl(p)));
            root.put("timestamp", System.currentTimeMillis());
            root.put("profileId", g.id().toString().replace("-", ""));
            root.put("profileName", g.name());
            root.put("textures", textures);
            String value = Base64.getEncoder().encodeToString(Json.write(root, false).getBytes(StandardCharsets.UTF_8));
            return new GameProfile(g.id(), g.name(), new PropertyMap(ImmutableMultimap.of("textures", new Property("textures", value))));
        }

        @Override public Path pickPng() {
            String path = org.lwjgl.util.tinyfd.TinyFileDialogs.tinyfd_openFileDialog("Choose a skin (a PNG file)", null, null, "Minecraft skin (*.png)", false);
            return path == null ? null : Path.of(path);
        }
    }
}
