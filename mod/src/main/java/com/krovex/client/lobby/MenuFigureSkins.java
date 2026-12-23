package com.krovex.client.lobby;

import com.krovex.client.features.Capes;
import com.krovex.client.features.Features;
import com.krovex.client.features.Outfits;
import com.krovex.client.gui.kx.KxAccount;
import com.krovex.client.gui.kx.SkinFiles;
import com.krovex.client.lobby.LobbyFigure.Picture;
import java.io.InputStream;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.entity.player.PlayerModelPart;
import net.minecraft.entity.player.PlayerSkinType;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;

/** Puts the skins, capes and cosmetics of the running game on a {@link MenuFigure}. One per screen; render thread only. */
public final class MenuFigureSkins {
    private static final long SECOND = 1_000_000_000L;

    /** A picture the game has; read again now and then while it is not there yet, or when it moves (Krovex capes). */
    private static final class Read {
        volatile Picture picture;
        volatile boolean busy;
        long at;
    }

    private final MenuFigure figure;
    private final Map<Identifier, Read> read = new HashMap<>();

    public MenuFigureSkins(MenuFigure figure) { this.figure = figure; }

    /** Your own cape or wings are worth seeing first: the figure then starts with its back to you. */
    public static boolean backFirst() {
        if (Outfits.myWings() > 0) return true;
        return shown(PlayerModelPart.CAPE) && (Features.on("capes") || KxAccount.skin().cape() != null);
    }

    /**
     * One frame: dresses the figure and asks for its next picture. {@code other} = the skin and cape of another account,
     * null = the one you play with, with everything Krovex it wears.
     */
    public void show(SkinTextures other, float pixelsPerBlock) {
        if (!figure.free()) return;
        boolean you = other == null;
        SkinTextures skin = you ? KxAccount.skin() : other;
        LobbyFigure f = figure.body;
        int style = you && Features.on("capes") ? Capes.myStyle() : -1, wings = you ? Outfits.myWings() : 0;
        Picture body = pixels(skin.body().texturePath());
        boolean slim = skin.model() == PlayerSkinType.SLIM;
        if (body == null) {                                  // not here yet: a default skin, never an empty place
            SkinTextures plain = DefaultSkinHelper.getSkinTextures(MinecraftClient.getInstance().getGameProfile().id());
            body = pixels(plain.body().texturePath());
            slim = plain.model() == PlayerSkinType.SLIM;
        }
        f.skin(body, slim, layers());
        Identifier cloth = !shown(PlayerModelPart.CAPE) ? null : style >= 0 ? Capes.texture(style)
                : wings == 0 && skin.cape() != null ? skin.cape().texturePath() : null;       // wings replace a normal cape
        Picture cape = cloth == null ? null : pixels(cloth);
        if (cloth == null || cape != null || !you) f.cape(cape);
        f.outfit(wings, Capes.mySky(), you ? Outfits.myHat() : 0, you ? Outfits.myPet() : 0);
        figure.ask(pixelsPerBlock);
    }

    /** The outer layers switched on in Skin Customization. */
    private static int layers() {
        return bit(PlayerModelPart.HAT, LobbyFigure.HAT) | bit(PlayerModelPart.JACKET, LobbyFigure.JACKET)
                | bit(PlayerModelPart.RIGHT_SLEEVE, LobbyFigure.RIGHT_SLEEVE) | bit(PlayerModelPart.LEFT_SLEEVE, LobbyFigure.LEFT_SLEEVE)
                | bit(PlayerModelPart.RIGHT_PANTS_LEG, LobbyFigure.RIGHT_TROUSER) | bit(PlayerModelPart.LEFT_PANTS_LEG, LobbyFigure.LEFT_TROUSER);
    }

    private static int bit(PlayerModelPart part, int bit) { return shown(part) ? bit : 0; }

    private static boolean shown(PlayerModelPart part) {
        GameOptions o = MinecraftClient.getInstance().options;
        return o == null || o.isPlayerModelPartEnabled(part);
    }

    private static void load(Read r, java.util.concurrent.Callable<NativeImage> from) {
        r.busy = true;
        Util.getIoWorkerExecutor().execute(() -> {
            try (NativeImage img = from.call()) {
                r.picture = img == null ? null : new Picture(img.copyPixelsArgb(), img.getWidth(), img.getHeight());
            } catch (Exception e) {
                r.picture = null;                            // asked again a little later
            } finally {
                r.busy = false;
            }
        });
    }

    /** The pixels of a texture; null until they are there. The same object = nothing changed. */
    private Picture pixels(Identifier id) {
        long now = System.nanoTime();
        Read r = read.computeIfAbsent(id, i -> new Read());
        Picture had = r.picture;
        if (r.busy || had != null && !id.getNamespace().equals("krovex-client")) return had;
        // a moving cape 25 times a second (a big one 12), one that is not there yet four times
        if (r.at != 0 && now - r.at < (had == null ? SECOND / 4 : had.w() > 64 ? SECOND / 12 : SECOND / 25)) return had;
        r.at = now;
        MinecraftClient mc = MinecraftClient.getInstance();
        try {
            var file = mc.getResourceManager().getResource(id);
            if (file.isPresent()) {                          // a default skin
                load(r, () -> { try (InputStream in = file.get().getInputStream()) { return NativeImage.read(in); } });
                return had;
            }
            // the same picture the faces in the list are cut from
            if (mc.getTextureManager().getTexture(id) instanceof NativeImageBackedTexture t && t.getImage() != null) {
                NativeImage img = t.getImage();
                int[] px = img.copyPixelsArgb();
                if (img.getWidth() >= 64 && img.getHeight() >= 32 && (had == null || !Arrays.equals(px, had.argb())))
                    r.picture = new Picture(px, img.getWidth(), img.getHeight());
            } else if (had == null) load(r, () -> SkinFiles.read(id));   // its pixels were freed: the game's own copy on the disk
        } catch (RuntimeException e) {
            return had;                                      // closed just now: the old pixels stay
        }
        return r.picture;
    }
}
