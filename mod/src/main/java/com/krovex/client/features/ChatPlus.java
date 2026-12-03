package com.krovex.client.features;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.hud.ChatHudLine;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Better Chat module: timestamps, repeated messages stacked into one line with "x2", "x3"..., new lines fading in, a
 * tinted background and right-click to copy a message. The ChatHud hooks live in KrovexChatPlusMixin; this class holds
 * the settings reads and the shared state.
 */
public final class ChatPlus {
    private ChatPlus() {}

    public static final String ID = "chat-plus";
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm"), HMS = DateTimeFormatter.ofPattern("HH:mm:ss");

    /** The last message added (its plain text before Krovex decorated it), for stacking. */
    public static String lastPlain;
    public static int lastCount;
    public static ChatHudLine lastLine;

    public static boolean on() { return Features.on(ID); }
    public static boolean stack() { return on() && Features.flag(ID, "stack", true); }
    public static boolean fade() { return on() && Features.flag(ID, "fade", true); }
    public static boolean tint() { return on() && Features.flag(ID, "tint", true); }
    public static boolean copy() { return on() && Features.flag(ID, "copy", true); }

    /** The message as shown: "[12:34] " in front when timestamps are on, " x3" after it when stacked. */
    public static Text decorate(Text message, int count) {
        Text out = message;
        if (count > 1) out = message.copy().append(Text.literal(" x" + count).formatted(Formatting.GRAY));
        if (Features.flag(ID, "time", true)) {
            String time = LocalTime.now().format(Features.flag(ID, "seconds", false) ? HMS : HM);
            out = Text.empty().append(Text.literal("[" + time + "] ").formatted(Formatting.DARK_GRAY)).append(out);
        }
        return out;
    }

    /** Opacity multiplier for a line added at {@code addedTick}: eases in over 5 ticks (250 ms). */
    public static float fadeIn(int addedTick) {
        if (!fade()) return 1f;
        MinecraftClient mc = MinecraftClient.getInstance();
        float age = mc.inGameHud.getTicks() - addedTick + mc.getRenderTickCounter().getTickProgress(false);
        float t = Math.clamp(age / 5f, 0f, 1f);
        return t * t * (3 - 2 * t);
    }

    /** The chat background colour: same alpha, dark tint of the theme accent instead of black. */
    public static int background(int argb) {
        if (!tint()) return argb;
        int acc = Features.accent();
        int r = (acc >> 16 & 255) * 22 / 100, g = (acc >> 8 & 255) * 22 / 100, b = (acc & 255) * 22 / 100;
        return argb & 0xFF000000 | r << 16 | g << 8 | b;
    }

    // ------------------------------------------------------------------ right-click copy

    /**
     * The whole message under the mouse (gui coordinates) in the open chat, or null. Uses the same line maths as
     * ChatHud.render: lines from the bottom (window height - 40) up, each (9 * (spacing + 1)) high, scaled by chat scale.
     */
    public static String messageAt(ChatHud hud, List<ChatHudLine.Visible> visible, int scrolled, double guiX, double guiY) {
        MinecraftClient mc = MinecraftClient.getInstance();
        double scale = mc.options.getChatScale().getValue();
        int lineH = (int) (9 * (mc.options.getChatLineSpacing().getValue() + 1));
        int bottom = (int) Math.floor((mc.getWindow().getScaledHeight() - 40) / scale);
        double cx = guiX / scale - 4, cy = guiY / scale;
        int width = (int) Math.ceil(ChatHud.getWidth(mc.options.getChatWidth().getValue()) / scale);
        if (cx < -4 || cx > width + 8 || lineH <= 0) return null;
        int row = (int) Math.floor((bottom - cy) / lineH);
        int shown = Math.min(visible.size() - scrolled, hud.getVisibleLineCount());
        if (row < 0 || row >= shown) return null;
        int index = row + scrolled;
        // a message's lines sit together: the one marked endOfEntry is the newest (lowest index) of its group
        int end = index;
        while (end > 0 && !visible.get(end).endOfEntry()) end--;
        if (!visible.get(end).endOfEntry()) return null;
        List<OrderedText> parts = new ArrayList<>();
        parts.add(visible.get(end).content());
        for (int j = end + 1; j < visible.size() && !visible.get(j).endOfEntry(); j++) parts.add(visible.get(j).content());
        StringBuilder sb = new StringBuilder();
        for (int i = parts.size() - 1; i >= 0; i--) {          // oldest line first
            parts.get(i).accept((idx, style, cp) -> { sb.appendCodePoint(cp); return true; });
            if (i > 0) sb.append(' ');
        }
        String text = sb.toString().replaceAll("\\s+", " ").trim();
        // strip our own timestamp so the copy is the message itself
        return text.replaceFirst("^\\[\\d{2}:\\d{2}(:\\d{2})?] ", "");
    }
}
