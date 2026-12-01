package com.krovex.client.packmaker;

import com.krovex.client.gui.kx.Kx;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

/**
 * A Pack Maker preview picture on the GPU: one texture (an animation is one strip of square frames). The NativeImage
 * is filled off the render thread; {@link #upload} registers it (render thread); {@link #free} destroys the texture,
 * or closes the NativeImage if it was never uploaded. Previews are pictures of the pack, so they are drawn with raw
 * white (no theme tint).
 */
public final class PmPic {
    private static int counter;
    public final int w, h, frames;
    /** Seconds per frame. */
    public final double frameSec;
    private NativeImage pending;
    private Identifier id;
    private boolean freed;

    private PmPic(NativeImage img, int w, int h, int frames, double frameSec) {
        this.pending = img;
        this.w = w;
        this.h = h;
        this.frames = frames;
        this.frameSec = frameSec;
    }

    /** Copies a picture into a NativeImage (any thread). */
    public static PmPic of(Img img, int frames, double frameSec) {
        frames = Math.max(1, frames);
        NativeImage n = new NativeImage(img.w, img.h, false);
        for (int y = 0; y < img.h; y++) for (int x = 0; x < img.w; x++) n.setColorArgb(x, y, img.px[y * img.w + x]);
        return new PmPic(n, img.w, img.h / frames, frames, frameSec);
    }

    public static PmPic of(Tex t) { return of(t.img(), t.frames(), t.ft() / 20.0); }

    public static PmPic of(Img img) { return of(img, 1, 1); }

    /** Registers the texture (render thread). */
    public void upload() {
        if (freed || pending == null) return;
        id = Identifier.of("krovex-client", "pack_maker/" + (counter++));
        MinecraftClient.getInstance().getTextureManager().registerTexture(id, new NativeImageBackedTexture(() -> "krovex_pack_maker", pending));
        pending = null;
    }

    public void free() {
        if (freed) return;
        freed = true;
        if (id != null) MinecraftClient.getInstance().getTextureManager().destroyTexture(id);
        else if (pending != null) pending.close();
        pending = null;
        id = null;
    }

    /** Draws the frame showing at time {@code t} into (x, y, dw, dh) design units. */
    public void draw(float x, float y, float dw, float dh, double t) {
        if (id == null) return;
        int f = frames > 1 ? (int) Math.floor(t / frameSec) % frames : 0;
        var m = Kx.c.getMatrices();
        m.pushMatrix();
        m.translate(Kx.px(x), Kx.px(y));
        m.scale(Kx.px(dw) / w, Kx.px(dh) / h);
        Kx.c.drawTexture(RenderPipelines.GUI_TEXTURED, id, 0, 0, 0f, (float) (f * h), w, h, w, h * frames, Kx.raw(0xFFFFFFFF));
        m.popMatrix();
    }
}
