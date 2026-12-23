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
 * Only with Settings > Accessibility > "Adaptive HUD text" on (off by default). Off: nothing is read, and the text is dark
 * only on a bright panel colour the player picked, like in the previews.
 */
final class HudContrast {
    private HudContrast() {}

    private static final long EVERY_NANOS = 150_000_000L;          // about 7 reads a second per module
    private static final int MAX_PIXELS = 160 * 160;              // a bigger module is read in a grid of every n-th pixel
    private static final float DARK_ON = .62f, DARK_OFF = .50f;   // hysteresis: no flicker at the edge
    private static final float FADE_SECONDS = .12f;
    private static final float UNSEEN = .3f;                      // a world that was not read (yet) counts as this bright

    private static final class State {
        Rectangle rect;                     // GUI rectangle where the module was drawn last frame
        long askedAt, seenAt;
        boolean pending, dark;
        float world = -1f;                  // brightness behind the module, 0..1 (-1 = not read yet)
        float fade;                         // 0 light text .. 1 dark text, over time (see shade)
    }

    private static final Map<String, State> STATES = new HashMap<>();
    private static long lastFrame;
    private static float dt;

    private static int savedText, savedDim;
    private static boolean swapped;

    private static boolean adaptive() { return com.krovex.client.gui.kx.KxPrefs.get().hudAdaptiveText; }

    /** Once per real HUD frame, before any module draws: asks for new reads where they are due. */
    static void frame(MinecraftClient mc) {
        if (!adaptive()) {
            STATES.clear();                                     // switched on again later: starts fresh (a read on its way cleans up after itself)
            return;
        }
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

    /** What the text really sits on: the world seen through the module's glass (the standard fill is dark, about 15% bright). */
    static float behind(float world, float panel) {
        return world * (1f - panel) + Glass.panelBrightness() * panel;
    }

    /**
     * How dark the text is drawn at a point of the fade: the middle is skipped, because there the text has the brightness
     * of the glass behind it and would vanish for a moment.
     */
    static float shade(float fade) { return fade < .5f ? fade * .3f : 1f - (1f - fade) * .3f; }

    /** Before a module draws: its text colours, dark when it sits on something bright. */
    static void begin(String moduleId, boolean realHud) {
        swapped = false;
        // "No background" (Armor Status, Item Counter): there is no panel, and that text brings its own dark shadow
        if (Math.round(com.krovex.client.features.Features.value(moduleId, "look", 0)) == 1) return;
        if (!realHud || !adaptive()) { onPanel(Glass.strength(moduleId)); return; }
        State s = STATES.computeIfAbsent(moduleId, k -> new State());
        float k = Glass.strength(moduleId);
        float panel = k <= 0f ? 0f : .67f * k;                         // Glass.panel: dark fill at about 67%
        s.dark = behind(s.world < 0f ? UNSEEN : s.world, panel) > (s.dark ? DARK_OFF : DARK_ON);
        s.fade = Math.clamp(s.fade + (s.dark ? 1 : -1) * dt / FADE_SECONDS, 0f, 1f);
        if (s.fade <= 0f) return;
        savedText = Glass.text;
        savedDim = Glass.dim;
        swapped = true;
        int darkText = 0xFF14111C;
        float shade = shade(s.fade);
        Glass.text = Glass.mix(darkText, savedText, shade);             // mix: the share of the FIRST colour
        Glass.dim = Glass.alpha(Glass.text, .72f);
        Glass.outlineDark = shade;
    }

    /**
     * Same without reading the world (Adaptive HUD text off, editor, menu previews, music): dark text when the player picked a bright panel colour.
     * {@link #end} puts the colours back.
     */
    static void onPanel(float k) {
        swapped = false;
        if (Glass.panel == 0 || k <= 0f || behind(UNSEEN, .67f * k) <= DARK_OFF) return;
        savedText = Glass.text;
        savedDim = Glass.dim;
        swapped = true;
        Glass.text = 0xFF14111C;
        Glass.dim = Glass.alpha(Glass.text, .72f);
        Glass.outlineDark = 1f;
    }

    /** Plain white of a design, or the dark text colour while the text is dark. */
    static int white() { return swapped ? Glass.text : 0xFFFFFFFF; }

    /** A warning colour of a design (red, amber, durability): deeper while the text is dark, or it fades into a bright panel. */
    static int warning(int argb) { return swapped ? Glass.mix(0xFF000000, argb, .75f * Glass.outlineDark) : argb; }

    /** The accent for icons and letters beside the text: they get darker together with it. */
    static int accent() { return warning(Glass.accent); }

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
