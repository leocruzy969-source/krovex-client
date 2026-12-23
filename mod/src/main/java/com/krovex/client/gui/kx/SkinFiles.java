package com.krovex.client.gui.kx;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.PlayerSkinProvider;
import net.minecraft.util.Identifier;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The picture files Minecraft keeps of downloaded skins and capes. Some mods free a texture's pixels once the graphics card
 * has them; the figures in the menus can then still read the cape from here. Nothing is downloaded.
 */
public final class SkinFiles {
    private SkinFiles() {}

    private static Path folder;
    private static boolean looked;

    /** The picture behind "minecraft:capes/..." or "minecraft:skins/...", or null. The caller closes it. */
    public static NativeImage read(Identifier id) {
        String path = id.getPath();
        int cut = path.indexOf('/');
        if (!id.getNamespace().equals("minecraft") || cut < 0 || !path.startsWith("capes/") && !path.startsWith("skins/")) return null;
        String hash = path.substring(cut + 1);
        Path all = folder();
        if (all == null || !hash.matches("[0-9a-f]{3,64}")) return null;
        Path file = all.resolve(hash.substring(0, 2)).resolve(hash);
        if (!Files.isRegularFile(file)) return null;
        try (InputStream in = Files.newInputStream(file)) {
            return NativeImage.read(in);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** Where the game's skin provider puts them; found by type, so it works with every name mapping. */
    private static synchronized Path folder() {
        if (looked) return folder;
        looked = true;
        try {
            Object provider = MinecraftClient.getInstance().getSkinProvider();
            for (Field f : PlayerSkinProvider.class.getDeclaredFields()) {
                if (f.getType().getDeclaringClass() != PlayerSkinProvider.class) continue;
                for (Field p : f.getType().getDeclaredFields()) {
                    if (p.getType() != Path.class) continue;
                    f.setAccessible(true);
                    p.setAccessible(true);
                    return folder = (Path) p.get(f.get(provider));
                }
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            // the figures then show no such cape
        }
        return null;
    }
}
