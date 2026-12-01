package com.krovex.client.gui.kx;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.entity.player.SkinTextures;

import java.util.function.Supplier;

/**
 * The signed-in account as the game sees it: username, whether this session is a real online (Microsoft) session,
 * and the player's skin. Nothing here leaves the PC.
 */
public final class KxAccount {
    private KxAccount() {}

    private static Supplier<SkinTextures> skin;
    private static String skinFor;

    public static String name() {
        var s = MinecraftClient.getInstance().getSession();
        return s == null ? "Player" : s.getUsername();
    }

    /**
     * Online = this session was started with a real Microsoft/Minecraft access token. Offline launches (the launcher's
     * offline accounts, or any launcher without sign-in) pass a placeholder token and no Xbox user id.
     */
    public static boolean online() {
        var s = MinecraftClient.getInstance().getSession();
        if (s == null) return false;
        String token = s.getAccessToken();
        boolean jwtLike = token != null && token.length() > 60 && token.chars().filter(ch -> ch == '.').count() >= 2;
        return jwtLike && s.getXuid().isPresent() && !s.getXuid().get().isBlank();
    }

    /** The player's skin (online skin when it has loaded, otherwise the default skin for this account). */
    public static SkinTextures skin() {
        var mc = MinecraftClient.getInstance();
        var profile = mc.getGameProfile();
        String key = profile.id() + ":" + profile.name();
        if (skin == null || !key.equals(skinFor)) {
            skinFor = key;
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

    /** True when the shown skin is the default one (offline, or the online skin could not be loaded). */
    public static boolean defaultSkin() {
        var mc = MinecraftClient.getInstance();
        return skin().body().equals(DefaultSkinHelper.getSkinTextures(mc.getGameProfile()).body());
    }

    /** Draws the player's face (with hat layer) in the design-unit square at (x, y). */
    public static void face(float x, float y, float size) {
        DrawContext c = Kx.c;
        int s = Math.round(Kx.px(size));
        PlayerSkinDrawer.draw(c, skin(), Math.round(Kx.px(x)), Math.round(Kx.px(y)), s);
    }
}
