package com.krovex.client.features;

import com.krovex.client.mixin.ChatHudAccess;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.DrawnTextConsumer;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.Style;
import net.minecraft.text.Text;

/**
 * Clicks in the open chat that Krovex handles itself, before vanilla:
 * right-click a message = copy it (Better Chat), and the screenshot buttons (Copy / Delete) which are
 * ClickEvent.Custom with the "krovex" namespace (vanilla would send those to the server).
 */
public final class ChatClicks {
    private ChatClicks() {}

    public static void register() {
        ChatView.register();
        ChatMemory.register();
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (!(screen instanceof ChatScreen)) return;
            ScreenMouseEvents.allowMouseClick(screen).register((s, click) -> {
                try {
                    return !handle(click.x(), click.y(), click.button());
                } catch (RuntimeException e) {
                    return true;
                }
            });
        });
    }

    private static boolean handle(double x, double y, int button) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.currentScreen instanceof com.krovex.client.gui.kx.screens.KxChatScreen k && k.overPanel()) return false;
        ChatHud hud = mc.inGameHud.getChatHud();
        if (button == 1 && ChatPlus.copy()) {
            ChatHudAccess acc = (ChatHudAccess) hud;
            String msg = ChatPlus.messageAt(hud, acc.krovex$visible(), acc.krovex$scrolled(), x, y);
            if (msg == null || msg.isEmpty()) return false;
            mc.keyboard.setClipboard(ChatHeads.stripPlain(msg));
            mc.inGameHud.setOverlayMessage(Text.literal("Copied message"), false);
            return true;
        }
        if (button == 0) {
            DrawnTextConsumer.ClickHandler handler = new DrawnTextConsumer.ClickHandler(mc.textRenderer, (int) x, (int) y).insert(false);
            hud.render(handler, mc.getWindow().getScaledHeight(), mc.inGameHud.getTicks(), true);
            Style style = handler.getStyle();
            if (style != null && style.getClickEvent() instanceof ClickEvent.Custom custom
                    && "krovex".equals(custom.id().getNamespace())) {
                String arg = custom.payload().flatMap(n -> n.asString()).orElse("");
                if (FriendChat.click(custom.id().getPath(), arg)) return true;
                ScreenshotTools.action(custom.id().getPath(), arg);
                return true;
            }
        }
        return false;
    }
}
