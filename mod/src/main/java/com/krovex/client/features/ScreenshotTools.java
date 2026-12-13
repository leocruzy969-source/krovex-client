package com.krovex.client.features;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.nbt.NbtString;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.Collections;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Screenshot Tools module: after F2 the chat line gets [Open] [Copy] [Delete] [Folder] buttons, and a small preview card
 * slides in at the top right for a few seconds. Copy puts the picture itself on the clipboard; Delete moves it to the
 * Recycle Bin. Only screenshots taken in this session can be copied or deleted (a server message can't point the
 * buttons at other files).
 */
public final class ScreenshotTools {
    private ScreenshotTools() {}

    public static final String ID = "screenshot-tools";
    private static final Set<String> TAKEN = Collections.synchronizedSet(new HashSet<>());
    private static final long SHOW_NS = 6_000_000_000L;

    private static volatile File pending;
    private static Identifier thumb;
    private static int thumbW, thumbH, counter;
    private static long shownAt;
    private static String shownName = "";

    private static boolean on() { return Features.on(ID); }

    /** Wraps vanilla's message receiver: swaps the "Saved screenshot" line for one with buttons. Runs on an IO thread. */
    public static Consumer<Text> wrap(Consumer<Text> original) {
        return text -> {
            try {
                File file = savedFile(text);
                if (file != null && on()) {
                    TAKEN.add(file.getAbsolutePath());
                    if (Features.flag(ID, "card", true)) pending = file;
                    if (Features.flag(ID, "buttons", true)) {
                        original.accept(withButtons(text, file));
                        return;
                    }
                }
            } catch (RuntimeException ignored) { }
            original.accept(text);
        };
    }

    private static File savedFile(Text text) {
        if (!(text.getContent() instanceof TranslatableTextContent t) || !"screenshot.success".equals(t.getKey())) return null;
        Object[] args = t.getArgs();
        if (args.length == 0 || !(args[0] instanceof Text name)) return null;
        if (name.getStyle().getClickEvent() instanceof ClickEvent.OpenFile open) return new File(open.path());
        return null;
    }

    private static Text withButtons(Text original, File file) {
        String path = file.getAbsolutePath();
        MutableText out = Text.empty().append(original).append(" ");
        out.append(button("Open", Formatting.AQUA, new ClickEvent.OpenFile(path), "Open the picture"));
        out.append(button("Copy", Formatting.GREEN,
                new ClickEvent.Custom(Identifier.of("krovex", "shot_copy"), Optional.of(NbtString.of(path))), "Copy the picture to the clipboard"));
        out.append(button("Edit", Formatting.LIGHT_PURPLE,
                new ClickEvent.Custom(Identifier.of("krovex", "shot_edit"), Optional.of(NbtString.of(path))), "Crop or blur the picture, then copy or save a copy"));
        out.append(button("Delete", Formatting.RED,
                new ClickEvent.Custom(Identifier.of("krovex", "shot_delete"), Optional.of(NbtString.of(path))), "Move the picture to the Recycle Bin"));
        out.append(button("Folder", Formatting.GRAY,
                new ClickEvent.OpenFile(file.getParentFile().getAbsolutePath()), "Open the screenshots folder"));
        return out;
    }

    static Text button(String label, Formatting colour, ClickEvent click, String hover) {
        return Text.literal("[" + label + "]").formatted(colour)
                .styled(s -> s.withClickEvent(click).withHoverEvent(new HoverEvent.ShowText(Text.literal(hover))))
                .append(Text.literal(" ").styled(s -> s.withClickEvent(null).withHoverEvent(null)));
    }

    /** A krovex:shot_* click from chat (see ChatClicks). */
    public static void action(String what, String path) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (path == null || !TAKEN.contains(path) || !new File(path).isFile()) {
            mc.inGameHud.setOverlayMessage(Text.literal("That screenshot is gone"), false);
            return;
        }
        switch (what) {
            case "shot_copy" -> run(COPY_SCRIPT, path, "Copied the screenshot", "Could not copy the screenshot");
            case "shot_edit" -> com.krovex.client.gui.kx.screens.KxScreenshotEditor.open(null, new File(path));
            case "shot_delete" -> run("Add-Type -AssemblyName Microsoft.VisualBasic;"
                    + "[Microsoft.VisualBasic.FileIO.FileSystem]::DeleteFile($env:KX_SHOT,'OnlyErrorDialogs','SendToRecycleBin')",
                    path, "Moved the screenshot to the Recycle Bin", "Could not delete the screenshot");
            default -> { }
        }
    }

    private static final String COPY_SCRIPT = "Add-Type -AssemblyName System.Windows.Forms,System.Drawing;"
            + "$i=[System.Drawing.Image]::FromFile($env:KX_SHOT);[System.Windows.Forms.Clipboard]::SetImage($i);$i.Dispose()";

    /** Puts the picture file on the clipboard (the Copy button's path). Blocks: call it from a worker thread only. */
    public static boolean copyFileToClipboard(String path) { return exec(COPY_SCRIPT, path); }

    private static boolean exec(String script, String path) {
        try {
            ProcessBuilder pb = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-STA",
                    "-ExecutionPolicy", "Bypass", "-WindowStyle", "Hidden", "-Command", script);
            pb.environment().put("KX_SHOT", path);
            pb.redirectErrorStream(true);
            Process p = pb.start();
            p.getInputStream().transferTo(java.io.OutputStream.nullOutputStream());
            return p.waitFor() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    private static void run(String script, String path, String ok, String fail) {
        Thread t = new Thread(() -> {
            boolean done = exec(script, path);
            if (done && script.contains("DeleteFile")) TAKEN.remove(path);
            MinecraftClient mc = MinecraftClient.getInstance();
            mc.execute(() -> mc.inGameHud.setOverlayMessage(Text.literal(done ? ok : fail), false));
        }, "krovex-screenshot-tool");
        t.setDaemon(true);
        t.start();
    }

    // ------------------------------------------------------------------ preview card

    public static void tick(MinecraftClient client) {
        File f = pending;
        if (f == null) return;
        pending = null;
        Thread th = new Thread(() -> {
            try (InputStream in = Files.newInputStream(f.toPath())) {
                NativeImage full = NativeImage.read(in);
                int tw = Math.min(240, full.getWidth()), h = Math.max(1, full.getHeight() * tw / full.getWidth());
                NativeImage small = new NativeImage(tw, h, false);
                full.resizeSubRectTo(0, 0, full.getWidth(), full.getHeight(), small);
                full.close();
                client.execute(() -> {
                    var tm = client.getTextureManager();
                    if (thumb != null) tm.destroyTexture(thumb);
                    thumb = Identifier.of("krovex-client", "shot_card/" + (counter++));
                    tm.registerTexture(thumb, new NativeImageBackedTexture(() -> "krovex_shot_card", small));
                    thumbW = tw;
                    thumbH = h;
                    shownName = f.getName();
                    shownAt = System.nanoTime();
                });
            } catch (Exception ignored) { }
        }, "krovex-shot-card");
        th.setDaemon(true);
        th.start();
    }

    /** Draws the card (from the HUD overlay). */
    public static void render(DrawContext ctx) {
        if (thumb == null || shownAt == 0) return;
        long age = System.nanoTime() - shownAt;
        if (age > SHOW_NS) {
            MinecraftClient.getInstance().getTextureManager().destroyTexture(thumb);
            thumb = null;
            shownAt = 0;
            return;
        }
        float in = Math.min(1f, age / 250_000_000f), out = Math.min(1f, (SHOW_NS - age) / 300_000_000f);
        float t = Math.min(in, out);
        t = t * t * (3 - 2 * t);
        MinecraftClient mc = MinecraftClient.getInstance();
        int sw = mc.getWindow().getScaledWidth();
        int iw = 96, ih = Math.max(24, Math.min(72, thumbH * iw / Math.max(1, thumbW)));
        int cw = iw + 8, ch = ih + 22;
        int x = Math.round(sw - (cw + 8) * t), y = 8;
        int alpha = Math.round(t * 255);
        int accent = Features.accent() & 0xFFFFFF;
        ctx.fill(x - 1, y - 1, x + cw + 1, y + ch + 1, (alpha * 3 / 4) << 24 | accent);
        ctx.fill(x, y, x + cw, y + ch, (alpha * 9 / 10) << 24 | 0x101018);
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, thumb, x + 4, y + 4, 0f, 0f, iw, ih, thumbW, thumbH, thumbW, thumbH, alpha << 24 | 0xFFFFFF);
        ctx.drawText(mc.textRenderer, Text.literal("Screenshot saved"), x + 4, y + ih + 8, alpha << 24 | 0xFFFFFF, false);
    }
}
