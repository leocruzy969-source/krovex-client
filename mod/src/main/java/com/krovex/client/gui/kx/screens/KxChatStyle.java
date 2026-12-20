package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.KrovexFontRegistry;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import org.joml.Matrix3x2fc;

/**
 * Krovex chat lines (fix list 6 and 8), used only while the Krovex chat screen is open (Custom chat ON): every line is
 * drawn in the font chosen in Theme, and the first line of a player's message ("<Name> ...") gets that player's head in
 * front of it. System and server messages get no head. Vanilla still draws, wraps, hovers and clicks the line, so every
 * chat feature keeps working; Custom chat OFF leaves the vanilla chat untouched.
 */
public final class KxChatStyle {
    private KxChatStyle() {}

    private static final int HEAD = 8;
    private static final java.util.Map<String, net.minecraft.text.StyleSpriteSource.Font> HI = new java.util.concurrent.ConcurrentHashMap<>();

    public static boolean active() { return MinecraftClient.getInstance().currentScreen instanceof KxChatScreen; }

    /** Called before vanilla draws one chat line at {@code y} (chat units); returns the text to draw instead. */
    public static OrderedText line(DrawContext context, Matrix3x2fc pose, int y, float opacity, OrderedText text) {
        if (text == null) return null;
        OrderedText out = active() ? styled(context, pose, y, opacity, text) : text;
        com.krovex.client.features.ChatView.marks(context, pose, y, opacity, text, out);
        return out;
    }

    private static OrderedText styled(DrawContext context, Matrix3x2fc pose, int y, float opacity, OrderedText text) {
        String plain = plain(text);
        Style font = fontStyle(plain);
        OrderedText styled = font == null ? text : restyle(text, font);
        String sender = hasFace(text) ? null : sender(plain);      // Chat Heads already put a face on this line
        if (sender == null) return styled;
        // the head, in the chat's own coordinates (the line is drawn at x 0)
        try {
            var m = context.getMatrices();
            m.pushMatrix();
            if (pose != null) m.mul(pose);
            int alpha = Math.round(Math.clamp(opacity, 0f, 1f) * 255);
            if (alpha > 8) PlayerSkinDrawer.draw(context, skinOf(sender), 0, y, HEAD, (alpha << 24) | 0xFFFFFF);
            m.popMatrix();
        } catch (RuntimeException ignored) { }
        // room for the head: spaces in the same font, about 10 px
        var tr = MinecraftClient.getInstance().textRenderer;
        Style spaceStyle = font == null ? Style.EMPTY : font;
        int space = Math.max(1, tr.getWidth(Text.literal(" ").setStyle(spaceStyle)));
        String pad = " ".repeat(Math.max(1, (int) Math.ceil((HEAD + 5) / (double) space)));
        return OrderedText.concat(OrderedText.styledForwardsVisitedString(pad, spaceStyle), styled);
    }

    /** "<Name> message" -> Name (vanilla's player chat format); anything else -> null (system / server text). */
    static String sender(String plain) {
        if (plain.length() < 4 || plain.charAt(0) != '<') return null;
        int end = plain.indexOf("> ");
        if (end < 2 || end > 17) return null;
        String name = plain.substring(1, end);
        return name.matches("[A-Za-z0-9_]{1,16}") ? name : null;
    }

    private static SkinTextures skinOf(String name) {
        var mc = MinecraftClient.getInstance();
        if (mc.getNetworkHandler() != null) {
            for (PlayerListEntry e : mc.getNetworkHandler().getPlayerList())
                if (e.getProfile() != null && name.equalsIgnoreCase(e.getProfile().name())) return e.getSkinTextures();
        }
        if (mc.player != null && name.equalsIgnoreCase(mc.player.getGameProfile().name())) return mc.player.getSkin();
        return DefaultSkinHelper.getSkinTextures(java.util.UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    /** The Theme font for chat text, or null when the line has characters the bundled fonts don't cover. */
    private static Style fontStyle(String plain) {
        String family = KrovexFontRegistry.activeFamily();
        Text probe = KrovexFontRegistry.sized(Text.literal(plain.isEmpty() ? "a" : plain), family, false, 8);
        Style s = probe.getStyle();
        if (s.getFont() == null) return null;
        // GUI scale 3 / 4: the normal cut is rasterised for scale 2 and would be stretched (soft); the x3 / x4 cuts
        // are the same size and widths drawn at 3 or 4 screen pixels per GUI pixel
        int scale = (int) Math.round(MinecraftClient.getInstance().getWindow().getScaleFactor());
        if (scale >= 3 && s.getFont() instanceof net.minecraft.text.StyleSpriteSource.Font f
                && f.id().getNamespace().equals("krovex-client") && f.id().getPath().endsWith("_8")) {
            String name = f.id().getPath() + (scale == 3 ? "x3" : "x4");
            return Style.EMPTY.withFont(HI.computeIfAbsent(name, n -> new net.minecraft.text.StyleSpriteSource.Font(
                    net.minecraft.util.Identifier.of("krovex-client", n))));
        }
        return Style.EMPTY.withFont(s.getFont());
    }

    private static OrderedText restyle(OrderedText text, Style font) {
        // pictures inside the text (a Chat Heads face, a server's sprite) keep their own source
        return visitor -> text.accept((index, style, cp) -> visitor.accept(index, picture(style) ? style : style.withFont(font.getFont()), cp));
    }

    /** The line's letters. Pictures inside the text (not letters, and not in any font) are left out. */
    private static String plain(OrderedText text) {
        StringBuilder sb = new StringBuilder();
        text.accept((i, s, cp) -> { if (!picture(s)) sb.appendCodePoint(cp); return true; });
        return sb.toString();
    }

    private static boolean picture(Style style) {
        var source = style.getFont();
        return source instanceof net.minecraft.text.StyleSpriteSource.Player || source instanceof net.minecraft.text.StyleSpriteSource.Sprite;
    }

    private static boolean hasFace(OrderedText text) {
        boolean[] found = {false};
        text.accept((i, s, cp) -> { if (s.getFont() instanceof net.minecraft.text.StyleSpriteSource.Player) found[0] = true; return !found[0]; });
        return found[0];
    }
}
