package com.krovex.client.gui.kx;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.util.AssetInfo;
import net.minecraft.util.Identifier;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * The signed-in account as the game sees it: username, whether this session is a real online (Microsoft) session,
 * and the player's skin. Nothing here leaves the PC.
 */
public final class KxAccount {
    private KxAccount() {}

    private static Supplier<SkinTextures> skin;
    private static com.mojang.authlib.GameProfile skinFor;

    public static String name() {
        var s = MinecraftClient.getInstance().getSession();
        return s == null ? "Player" : s.getUsername();
    }

    /**
     * Online = this session was started with a real Microsoft/Minecraft access token. Offline launches (the launcher's
     * offline accounts, or any launcher without sign-in) pass a placeholder token.
     */
    public static boolean online() {
        var s = MinecraftClient.getInstance().getSession();
        if (s == null) return false;
        String token = s.getAccessToken();
        return token != null && token.length() > 60 && token.chars().filter(ch -> ch == '.').count() >= 2;
    }

    /** The session has a token at all (offline launchers pass none or a short placeholder). Only its length is looked at. */
    public static boolean hasSessionToken() {
        var s = MinecraftClient.getInstance().getSession();
        String token = s == null ? null : s.getAccessToken();
        return token != null && token.length() >= 20;
    }

    /** The account whose Minecraft cape was changed in this session while the game does not know it yet, and that cape (null = taken off). */
    private static UUID capeOf;
    private static AssetInfo.TextureAssetInfo cape;
    private static SkinTextures capeOn, withCape;

    /** Shows this Minecraft cape ({@code picture} null = none) on the account playing now, until {@link #capeKnown}. Render thread. */
    public static void cape(Identifier picture) {
        capeOf = MinecraftClient.getInstance().getGameProfile().id();
        cape = picture == null ? null : new AssetInfo.TextureAssetInfo(picture, picture);
        capeOn = null;
    }

    /** The game itself has the right cape now. */
    public static void capeKnown() {
        capeOf = null;
        cape = null;
        capeOn = withCape = null;
    }

    /** The player's skin (online skin when it has loaded, otherwise the default skin for this account), with the Minecraft cape worn now. */
    public static SkinTextures skin() {
        SkinTextures t = known();
        if (capeOf == null || !capeOf.equals(MinecraftClient.getInstance().getGameProfile().id())) return t;
        if (t != capeOn) {
            capeOn = t;
            withCape = new SkinTextures(t.body(), cape, null, t.model(), t.secure());
        }
        return withCape;
    }

    private static SkinTextures known() {
        var mc = MinecraftClient.getInstance();
        var profile = mc.getGameProfile();
        if (skin == null || !profile.equals(skinFor)) {             // also after another skin was put on (new textures)
            skinFor = profile;
            try { skin = mc.getSkinProvider().supplySkinTextures(profile, false); }
            catch (RuntimeException e) { skin = () -> DefaultSkinHelper.getSkinTextures(profile); }
        }
        try {
            SkinTextures t = skin.get();
            return t != null ? t : DefaultSkinHelper.getSkinTextures(profile);
        } catch (RuntimeException e) {
            return DefaultSkinHelper.getSkinTextures(profile);
        }
    }

    /**
     * Your own player's skin as the game shows it, with one fix: some servers send your profile with a broken texture
     * signature, so Minecraft throws the skin away and shows the default one. When the game's skin is the default one
     * but your account's own (signed, fetched at start) skin is not, that skin is used instead. Only your own view.
     */
    public static SkinTextures ownSkin(SkinTextures shown) {
        if (shown == null) return null;
        try {
            var profile = MinecraftClient.getInstance().getGameProfile();
            if (!shown.body().equals(DefaultSkinHelper.getSkinTextures(profile).body())) return shown;   // a real skin: keep it
            SkinTextures mine = skin();
            if (mine == null || mine.body().equals(DefaultSkinHelper.getSkinTextures(profile).body())) return shown;
            return new SkinTextures(mine.body(), shown.cape(), shown.elytra(), mine.model(), shown.secure());
        } catch (RuntimeException e) {
            return shown;
        }
    }

    /** True when the shown skin is the default one (offline, or the online skin could not be loaded). */
    public static boolean defaultSkin() {
        var mc = MinecraftClient.getInstance();
        return skin().body().equals(DefaultSkinHelper.getSkinTextures(mc.getGameProfile()).body());
    }

    /** A player's id with or without dashes, null when it is none. */
    public static java.util.UUID uuid(String s) {
        if (s == null) return null;
        try {
            return java.util.UUID.fromString(s.length() != 32 ? s : s.replaceFirst("(.{8})(.{4})(.{4})(.{4})(.{12})", "$1-$2-$3-$4-$5"));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Another player's head from the game's skin cache in the design-unit square at (x, y). */
    public static void head(java.util.UUID id, float x, float y, float size) {
        var m = Kx.c.getMatrices();
        m.pushMatrix();
        m.translate(Kx.px(x), Kx.px(y));
        net.minecraft.client.realms.util.RealmsUtil.drawPlayerHead(Kx.c, 0, 0, Math.round(Kx.px(size)), id);
        m.popMatrix();
    }

    /** Draws the player's face (with hat layer) in the design-unit square at (x, y). */
    public static void face(float x, float y, float size) {
        DrawContext c = Kx.c;
        int s = Math.round(Kx.px(size));
        PlayerSkinDrawer.draw(c, skin(), Math.round(Kx.px(x)), Math.round(Kx.px(y)), s);
    }

    private static net.minecraft.client.render.entity.model.PlayerEntityModel wideModel, slimModel;

    /**
     * The real player model with {@code skin} (slim or wide), drawn by Minecraft's own player-skin GUI renderer, filling
     * the design-unit box (x, y, w, h), turned {@code angle} degrees. In game the skin is the player's own (as the server
     * sent it); in menus it is the account's.
     */
    public static void drawModel(SkinTextures skin, float x, float y, float w, float h, float angle) { drawModel(skin, x, y, w, h, angle, null); }

    /** Same, showing only the skin parts switched on in {@code options} (Skin Customization), or all when null. */
    public static void drawModel(SkinTextures skin, float x, float y, float w, float h, float angle, net.minecraft.client.option.GameOptions options) {
        var mc = MinecraftClient.getInstance();
        if (wideModel == null) {
            var models = mc.getLoadedEntityModels();
            wideModel = new net.minecraft.client.render.entity.model.PlayerEntityModel(
                    models.getModelPart(net.minecraft.client.render.entity.model.EntityModelLayers.PLAYER), false);
            slimModel = new net.minecraft.client.render.entity.model.PlayerEntityModel(models.getModelPart(
                    new net.minecraft.client.render.entity.model.EntityModelLayer(net.minecraft.util.Identifier.ofVanilla("player_slim"), "main")), true);
        }
        var model = skin.model() == net.minecraft.entity.player.PlayerSkinType.SLIM ? slimModel : wideModel;
        parts(model, options);
        float g = Kx.guiScale();
        int x1 = Math.round(Kx.px(x) / g), y1 = Math.round(Kx.px(y) / g), x2 = Math.round(Kx.px(x + w) / g), y2 = Math.round(Kx.px(y + h) / g);
        float scale = .97f * (y2 - y1) / 2.125f;
        Kx.c.getMatrices().pushMatrix();
        Kx.c.getMatrices().scale(g, g);                       // back to GUI units for the entity element
        Kx.c.addPlayerSkin(model, skin.body().texturePath(), scale, -8f, angle, -1.0625f, x1, y1, x2, y2);
        Kx.c.getMatrices().popMatrix();
    }

    private static void parts(net.minecraft.client.render.entity.model.PlayerEntityModel m, net.minecraft.client.option.GameOptions o) {
        java.util.function.Predicate<net.minecraft.entity.player.PlayerModelPart> on = p -> o == null || o.isPlayerModelPartEnabled(p);
        m.hat.visible = on.test(net.minecraft.entity.player.PlayerModelPart.HAT);
        m.jacket.visible = on.test(net.minecraft.entity.player.PlayerModelPart.JACKET);
        m.leftSleeve.visible = on.test(net.minecraft.entity.player.PlayerModelPart.LEFT_SLEEVE);
        m.rightSleeve.visible = on.test(net.minecraft.entity.player.PlayerModelPart.RIGHT_SLEEVE);
        m.leftPants.visible = on.test(net.minecraft.entity.player.PlayerModelPart.LEFT_PANTS_LEG);
        m.rightPants.visible = on.test(net.minecraft.entity.player.PlayerModelPart.RIGHT_PANTS_LEG);
    }
}