package com.krovex.client.hud;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import net.minecraft.client.MinecraftClient;

import java.awt.Rectangle;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;

/**
 * HUD text that stays readable: over a bright background (snow, sky, quartz, a white wall) a module's text turns dark,
 * and back to light when it is dark again. A few times a second the world behind each module is read back from the
 * screen, after the world is drawn and before the HUD is, the same asynchronous way the game takes screenshots (no
 * waiting on the graphics card). The module's own glass panel is counted in: a strong panel keeps light text.
 */
final class HudContrast {
    private HudContrast() {}

    private static final long EVERY_NANOS = 150_000_000L;          // about 7 reads a second per module
    private static final int MAX_PIXELS = 160 * 160;              // a bigger module is read in a grid of every n-th pixel
    private static final float DARK_ON = .62f, DARK_OFF = .50f;   // hysteresis: no flicker at the edge

    private static final class State {
        Rectangle rect;                     // GUI rectangle where the module was drawn last frame
        long askedAt, seenAt;
        boolean pending, dark;
        float world = -1f;                  // brightness behind the module, 0..1 (-1 = not read yet)
        float fade;                         // 0 light text .. 1 dark text, eased
    }

    private static final Map<String, State> STATES = new HashMap<>();
    private static long lastFrame;
    private static float dt;

    private static int savedText, savedDim;
    private static boolean swapped;

    /** Once per real HUD frame, before any module draws: asks for new reads where they are due. */
    static void frame(MinecraftClient mc) {
        long now = System.nanoTime();
        dt = lastFrame == 0 ? 0f : Math.min(.1f, (now - lastFrame) / 1e9f);
        lastFrame = now;
        if (mc.world == null) return;
        var fb = mc.getFramebuffer();
        GpuTexture tex = fb == null ? null : fb.getColorAttachment();
        if (tex == null) return;
        double gs = mc.getWindow().getScaleFactor();
        int fw = tex.getWidth(0), fh = tex.getHeight(0);
        State due = null;                                       // at most one read a frame, the longest waiting first
        for (State s : STATES.values()) {
            if (s.pending || s.rect == null || now - s.askedAt < EVERY_NANOS || now - s.seenAt > 1_000_000_000L) continue;
            if (due == null || s.askedAt < due.askedAt) due = s;
        }
        if (due != null) {
            State s = due;
            int x = (int) Math.floor(s.rect.x * gs), y = (int) Math.floor(s.rect.y * gs);
            int w = (int) Math.ceil(s.rect.width * gs), h = (int) Math.ceil(s.rect.height * gs);
            x = Math.clamp(x, 0, fw - 1);
            y = Math.clamp(y, 0, fh - 1);
            w = Math.min(w, fw - x);
            h = Math.min(h, fh - y);
            s.askedAt = now;
            if (w < 1 || h < 1) return;
            read(s, tex, x, fh - y - h, w, h);       // the texture's rows start at the bottom
        }
    }

    private static void read(State s, GpuTexture tex, int x, int y, int w, int h) {
        int pixel = tex.getFormat().pixelSize();
        if (pixel != 4) return;                              // only plain RGBA8 is read
        GpuBuffer made = null;
        GpuTexture small = null;
        try {
            var device = RenderSystem.getDevice();
            // copyTextureToBuffer wants a buffer for the WHOLE texture, so the area goes into a small texture first (like ColorGrade)
            final GpuTexture part = small = device.createTexture("Krovex HUD contrast", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_COPY_SRC, tex.getFormat(), w, h, 1, 1);
            final GpuBuffer buffer = made = device.createBuffer(() -> "Krovex HUD contrast", GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, (long) w * h * pixel);
            var encoder = device.createCommandEncoder();
            s.pending = true;
            encoder.copyTextureToTexture(tex, part, 0, 0, 0, x, y, w, h);
            encoder.copyTextureToBuffer(part, buffer, 0L, () -> {
                try (GpuBuffer.MappedView view = encoder.mapBuffer(buffer, true, false)) {
                    s.world = luminance(view.data(), w, h);
                } catch (RuntimeException ignored) {
                    // keep the last answer
                } finally {
                    buffer.close();
                    part.close();
                    s.pending = false;
                }
            }, 0);
        } catch (RuntimeException e) {
            if (made != null) made.close();
            if (small != null) small.close();
            s.pending = false;
        }
    }

    /** Average brightness 0..1 (Rec. 709), every n-th pixel for big modules. */
    static float luminance(ByteBuffer data, int w, int h) {
        int step = Math.max(1, (int) Math.ceil(Math.sqrt((double) w * h / MAX_PIXELS)));
        double sum = 0;
        int n = 0;
        for (int yy = 0; yy < h; yy += step) {
            for (int xx = 0; xx < w; xx += step) {
                int i = (yy * w + xx) * 4;
                if (i + 3 >= data.limit()) continue;
                int r = data.get(i) & 0xFF, g = data.get(i + 1) & 0xFF, b = data.get(i + 2) & 0xFF;
                sum += (.2126 * r + .7152 * g + .0722 * b) / 255.0;
                n++;
            }
        }
        return n == 0 ? 0f : (float) (sum / n);
    }

    /** What the text really sits on: the world seen through the module's glass, whose fill is dark (about 15% bright). */
    static float behind(float world, float panel) {
        return world * (1f - panel) + .15f * panel;
    }

    /** Before a module draws: its text colours, dark when it sits on something bright. */
    static void begin(String moduleId, boolean realHud) {
        swapped = false;
        if (!realHud) return;
        State s = STATES.computeIfAbsent(moduleId, k -> new State());
        float k = Glass.strength(moduleId);
        float panel = k <= 0f ? 0f : .67f * k;                         // Glass.panel: dark fill at about 67%
        if (s.world >= 0f) s.dark = behind(s.world, panel) > (s.dark ? DARK_OFF : DARK_ON);
        s.fade = Math.clamp(s.fade + (s.dark ? 1 : -1) * dt / .25f, 0f, 1f);
        if (s.fade <= 0f) return;
        savedText = Glass.text;
        savedDim = Glass.dim;
        swapped = true;
        int darkText = 0xFF14111C;
        Glass.text = Glass.mix(savedText, darkText, s.fade);
        Glass.dim = Glass.alpha(Glass.text, .72f);
        Glass.outlineDark = s.fade;
    }

    /** After a module drew: colours back, and where it was drawn (read next time). */
    static void end(String moduleId, Rectangle drawn, boolean realHud) {
        if (swapped) {
            Glass.text = savedText;
            Glass.dim = savedDim;
            Glass.outlineDark = 0f;
            swapped = false;
        }
        if (!realHud) return;
        State s = STATES.get(moduleId);
        if (s != null) { s.rect = drawn; s.seenAt = System.nanoTime(); }
    }
}
