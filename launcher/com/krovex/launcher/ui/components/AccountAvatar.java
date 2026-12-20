package com.krovex.launcher.ui.components;

import com.krovex.launcher.model.MicrosoftAccount;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.URI;
import javax.imageio.ImageIO;
import javax.net.ssl.HttpsURLConnection;
import javax.swing.*;

final class AccountAvatar {
    private AccountAvatar() {}

    /**
     * Downloads the account's skin (textures.minecraft.net only, 64x32 / 64x64 PNG, at most 128 KB) off the event
     * thread and hands it to {@code done} on the event thread. Nothing is called when there is no skin or it fails.
     */
    static void loadSkin(MicrosoftAccount account, java.util.function.Consumer<BufferedImage> done) {
        if (account == null || account.skinUrl() == null) return;
        new SwingWorker<BufferedImage, Void>() {
            @Override protected BufferedImage doInBackground() throws IOException {
                URI uri = URI.create(account.skinUrl());
                if (!"textures.minecraft.net".equalsIgnoreCase(uri.getHost())
                        || uri.getPath() == null || !uri.getPath().matches("/texture/[a-fA-F0-9]+")) return null;
                URI texture = URI.create("https://textures.minecraft.net" + uri.getPath());
                var connection = (HttpsURLConnection) texture.toURL().openConnection();
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(3500);
                connection.setReadTimeout(3500);
                try (var input = connection.getInputStream()) {
                    byte[] bytes = input.readNBytes(131073);
                    if (bytes.length > 131072) return null;
                    try (var image = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
                        var readers = ImageIO.getImageReaders(image);
                        if (!readers.hasNext()) return null;
                        var reader = readers.next();
                        try {
                            reader.setInput(image);
                            int height = reader.getHeight(0);
                            if (reader.getWidth(0) != 64 || (height != 32 && height != 64)) return null;
                            return reader.read(0);
                        } finally { reader.dispose(); }
                    }
                } finally { connection.disconnect(); }
            }

            @Override protected void done() {
                try {
                    BufferedImage skin = get();
                    if (skin != null) done.accept(skin);
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                } catch (java.util.concurrent.ExecutionException ignored) {
                    // Unavailable textures leave the account name visible.
                }
            }
        }.execute();
    }

    /** The 8x8 face with the hat layer on top, from a skin. */
    static BufferedImage head(BufferedImage skin) {
        var head = new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB);
        var g = head.createGraphics();
        g.drawImage(skin, 0, 0, 8, 8, 8, 8, 16, 16, null);
        g.drawImage(skin, 0, 0, 8, 8, 40, 8, 48, 16, null);
        g.dispose();
        return head;
    }
}
