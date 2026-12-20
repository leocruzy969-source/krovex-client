package com.krovex.client.mixin;

import net.minecraft.client.gui.hud.ChatHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Lays the chat's messages out again, after a tab, a search or a hidden word changed. method_44813 = refresh(). */
@Mixin(ChatHud.class)
public interface ChatHudRefresh {
    @Invoker(value = "method_44813", remap = false)
    void krovex$refresh();
}
