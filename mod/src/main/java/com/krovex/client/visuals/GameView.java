package com.krovex.client.visuals;

import com.krovex.client.gui.kx.Kx;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Identifier;

/**
 * A copy of the game picture as it is right now (world and hand, before the HUD, menus and blur), so a menu preview can
 * show the player's real view. Copied only while a preview asks for it. Any error switches it off for the session and
 * the previews fall back to their drawn scene.
 */
public final class GameView {
    private GameView() {}

    private static final Identifier ID = Identifier.of("krovex-client", "game_view");
    private static final boolean VULKAN = FabricLoader.getInstance().isModLoaded("vulkanmod");
    private static long requested;
    private static GpuTexture texture;
    private static GpuTextureView view;
    private static Holder holder;
    private static int width, height;
    private static boolean ready, failed;

    private static final class Holder extends net.minecraft.client.texture.AbstractTexture {
        void set(GpuTexture t, GpuTextureView v) { glTexture = t; glTextureView = v; }
        @Override public void close() { }
    }

    /** Called once a frame after the screen effects and before the HUD. */
    public static void capture(MinecraftClient client) {
        if (failed || client.world == null || System.nanoTime() - requested > 400_000_000L) { ready = false; return; }
        try {
            var target = client.getFramebuffer();
            if (texture == null || width != target.textureWidth || height != target.textureHeight) {
                if (view != null) view.close();
                if (texture != null) texture.close();
                width = target.textureWidth;
                height = target.textureHeight;
                var device = RenderSystem.getDevice();
                texture = device.createTexture("Krovex game view", GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING,
                        target.getColorAttachment().getFormat(), width, height, 1, 1);
                view = device.createTextureView(texture);
                if (holder == null) {
                    holder = new Holder();
                    client.getTextureManager().registerTexture(ID, holder);
                }
                holder.set(texture, view);
            }
            FrameCopy.copy(RenderSystem.getDevice().createCommandEncoder(), target.getColorAttachmentView(), view, VULKAN);
            ready = true;
        } catch (RuntimeException e) {
            failed = true;
            ready = false;
            org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Live module previews disabled", e);
        }
    }

    /**
     * Draws part of the game picture into the box (design units). The part is given in GUI pixels of the real screen:
     * {@code left, top, w, h}. False until a copy exists (the first frame a preview is open, or on the title screen).
     */
    public static boolean draw(float x, float y, float boxW, float boxH, float left, float top, float w, float h) {
        requested = System.nanoTime();
        if (!ready || failed || MinecraftClient.getInstance().world == null) return false;
        var window = MinecraftClient.getInstance().getWindow();
        float sw = window.getScaledWidth(), sh = window.getScaledHeight();
        float u0 = left / sw, u1 = (left + w) / sw, v0 = 1f - top / sh, v1 = 1f - (top + h) / sh;   // stored bottom-up
        var m = Kx.c.getMatrices();
        m.pushMatrix();
        m.translate(Kx.px(x), Kx.px(y));
        m.scale(Kx.px(boxW) / 1000f, Kx.px(boxH) / 1000f);
        Kx.c.drawTexturedQuad(ID, 0, 0, 1000, 1000, u0, u1, v0, v1);
        m.popMatrix();
        return true;
    }

    /** The whole screen, cropped to the box's shape around its centre (where the crosshair is). */
    public static boolean fill(float x, float y, float boxW, float boxH, float zoom) {
        var window = MinecraftClient.getInstance().getWindow();
        float sw = window.getScaledWidth(), sh = window.getScaledHeight();
        float scale = Math.max(boxW / sw, boxH / sh) * zoom;
        float w = boxW / scale, h = boxH / scale;
        return draw(x, y, boxW, boxH, (sw - w) / 2, (sh - h) / 2, w, h);
    }
}
