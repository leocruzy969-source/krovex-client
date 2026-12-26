package com.krovex.client.mixin;

import com.krovex.client.features.ChatHudMemory;
import com.krovex.client.features.ChatMemory;
import com.krovex.client.features.ChatPlus;
import com.krovex.client.features.ChatView;
import com.krovex.client.gui.kx.menu.HudScenes;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.hud.ChatHudLine;
import net.minecraft.text.OrderedText;
import net.minecraft.util.collection.ArrayListDeque;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * Better Chat: the chat holds more than 100 messages and stays quick with thousands. Laying all of them out again (a tab, a
 * search, a removed message, another chat width) does the newest ones at once and the rest in small pieces over the next
 * frames; every message still goes through the game's own addVisibleMessage, so other mods see them all.
 */
@Mixin(ChatHud.class)
abstract class KrovexChatMemoryMixin implements ChatHudMemory {
    @Unique private static final int KROVEX_FIRST = 200, KROVEX_PIECE = 40;
    @Unique private static final long KROVEX_NOW = 3_000_000L, KROVEX_FRAME = 1_500_000L;     // time for older ones, in ns

    @Shadow(remap = false) @Final private ArrayListDeque<String> field_2063;                  // messageHistory (what you sent)
    @Shadow(remap = false) @Final private List<ChatHudLine> field_2061;                       // messages (newest first)
    @Shadow(remap = false) @Final @Mutable private List<ChatHudLine.Visible> field_2064;      // visibleMessages (newest first)
    @Shadow(remap = false) @Final private List<Object> field_40392;                           // removalQueue
    @Shadow(remap = false) private int field_2066;                                            // scrolledLines

    @Shadow(remap = false) private void method_1815(ChatHudLine line) { throw new AssertionError(); }   // addVisibleMessage
    @Shadow(remap = false) private void method_44813() { throw new AssertionError(); }                  // refresh
    @Shadow(remap = false) public abstract void method_1802(int lines);                                 // scroll
    @Shadow(remap = false) public abstract int method_1813();                                           // getVisibleLineCount

    @Unique private List<ChatHudLine> krovexRest;                        // older messages that still wait for their lines
    @Unique private int krovexRestAt, krovexLineLimit = 100;
    @Unique private boolean krovexPieces, krovexStale;

    // ------------------------------------------------------------------ the limits

    // method_58744 = addMessage(ChatHudLine): while (messages.size() > 100) messages.removeLast()
    @ModifyExpressionValue(method = "method_58744", at = @At(value = "CONSTANT", args = "intValue=100"), remap = false, require = 0)
    private int krovexMessages(int limit) { return ChatMemory.messages(limit); }

    // The oldest message is dropped: its lines go too, so nothing is on screen that the game (a moderator) can't find any more
    @WrapOperation(method = "method_58744", at = @At(value = "INVOKE", target = "Ljava/util/List;removeLast()Ljava/lang/Object;", remap = false),
            remap = false, require = 0)
    private Object krovexOldest(List<?> messages, Operation<Object> original) {
        Object gone = original.call(messages);
        if (!(gone instanceof ChatHudLine line) || !ChatPlus.on()) return gone;
        if (krovexRest != null) {
            if (!krovexRest.isEmpty() && krovexRest.get(krovexRest.size() - 1) == line) krovexRest.remove(krovexRest.size() - 1);
            return gone;
        }
        List<OrderedText> cut = ChatMemory.known(line);
        int n = cut == null ? 0 : cut.size(), size = field_2064.size();
        if (n == 0 || size <= n) return gone;
        for (int i = 0; i < n; i++) if (field_2064.get(size - 1 - i).content() != cut.get(i)) return gone;
        field_2064.subList(size - n, size).clear();
        ChatView.changed();
        return gone;
    }

    // the same for the laid out lines
    @ModifyExpressionValue(method = "method_1815", at = @At(value = "CONSTANT", args = "intValue=100"), remap = false, require = 0)
    private int krovexLines(int limit) { return krovexLineLimit = ChatMemory.lines(limit); }

    // ------------------------------------------------------------------ laying out

    @WrapMethod(method = "method_44813", remap = false, require = 0)
    private void krovexRefresh(Operation<Void> original) {
        int scrolled = field_2066;
        krovexRest = null;
        krovexStale = false;
        krovexPieces = ChatPlus.on() && field_2061.size() > KROVEX_FIRST;
        field_2066 = 0;                                                  // otherwise every line would scroll on, and end at 0
        try {
            original.call();
        } finally {
            krovexPieces = false;
            ChatView.changed();
        }
        krovexOlder(KROVEX_NOW, scrolled > 0 ? scrolled + method_1813() : 0);
        if (scrolled > 0) method_1802(scrolled);                         // reading back: you stay where you were
    }

    // for (ChatHudLine line : Lists.reverse(messages))
    @WrapOperation(method = "method_44813", at = @At(value = "INVOKE", remap = false,
            target = "Lcom/google/common/collect/Lists;reverse(Ljava/util/List;)Ljava/util/List;"), remap = false, require = 0)
    private List<ChatHudLine> krovexNewest(List<ChatHudLine> all, Operation<List<ChatHudLine>> original) {
        if (!krovexPieces || all.size() <= KROVEX_FIRST) return original.call(all);
        krovexRest = new ArrayList<>(all.subList(KROVEX_FIRST, all.size()));
        krovexRestAt = 0;
        return original.call(all.subList(0, KROVEX_FIRST));
    }

    /** Lays out older messages for {@code ns}, and in any case until there are {@code wanted} lines. */
    @Unique
    private void krovexOlder(long ns, int wanted) {
        if (krovexRest == null) return;
        long end = System.nanoTime() + ns;
        List<ChatHudLine.Visible> all = field_2064;
        List<ChatHudLine> rest = krovexRest;
        krovexRest = null;                                               // an error below must not come back every frame
        int limit = Math.max(krovexLineLimit, rest.size() * 4), at = krovexRestAt, scrolled = field_2066;
        field_2066 = 0;
        try {
            while (at < rest.size() && all.size() < limit && (all.size() < wanted || System.nanoTime() < end)) {
                int to = Math.min(at + KROVEX_PIECE, rest.size());
                field_2064 = new ArrayList<>(KROVEX_PIECE * 2);          // the game adds at the front, these belong at the end
                for (int i = to - 1; i >= at; i--) method_1815(rest.get(i));
                all.addAll(field_2064);
                at = to;
            }
            if (at < rest.size() && all.size() < limit) {
                krovexRest = rest;
                krovexRestAt = at;
            }
        } finally {
            field_2064 = all;
            field_2066 = scrolled;
            ChatView.changed();
        }
    }

    // method_1805 = render(Backend, int, int, boolean), once per drawn chat
    @Inject(method = "method_1805", at = @At("HEAD"), remap = false, require = 0)
    private void krovexFrame(CallbackInfo ci) {
        if (krovexStale) method_44813();
        else if (krovexRest != null) krovexOlder(KROVEX_FRAME, 0);
    }

    // method_45587 = queueForRemoval: a moderator can remove a hundred messages at once, that is one new layout, not a hundred
    @WrapOperation(method = "method_45587", at = @At(value = "INVOKE", target = "Lnet/minecraft/class_338;method_44813()V", remap = false),
            remap = false, require = 0)
    private void krovexRemoved(ChatHud hud, Operation<Void> original) {
        if (ChatPlus.on()) krovexStale = true;
        else original.call(hud);
    }

    // method_1808 = clear
    @Inject(method = "method_1808", at = @At("RETURN"), remap = false, require = 0)
    private void krovexCleared(boolean history, CallbackInfo ci) {
        krovexRest = null;
        krovexStale = false;
        ChatView.changed();
    }

    // method_1817 = reset (the chat's size, width, scale or spacing changed)
    @Inject(method = "method_1817", at = @At("HEAD"), remap = false, require = 0)
    private void krovexReset(CallbackInfo ci) { ChatMemory.forgetCuts(); }

    // ------------------------------------------------------------------ ChatHudMemory

    @Override
    public void krovex$dropNewest(ChatHudLine line) {
        ChatView.changed();
        if (!HudScenes.isPreviewChat(this) && !ChatView.shown(line)) return;                  // it has no lines
        List<OrderedText> cut = ChatMemory.known(line);
        int n = cut == null ? 0 : cut.size();
        boolean same = n > 0 && field_2064.size() >= n && field_2064.get(0).endOfEntry();
        for (int i = 0; same && i < n; i++) same = field_2064.get(i).content() == cut.get(n - 1 - i);
        if (!same) { method_44813(); return; }                           // another mod changed the lines
        field_2064.subList(0, n).clear();
        if (field_2066 > 0) field_2066 = Math.max(1, field_2066 - n);     // the new ones scroll it back up
    }

    @Override
    public ChatMemory.Kept krovex$keep() {
        return new ChatMemory.Kept(new ArrayList<>(field_2061), new ArrayList<>(field_2063), new ArrayList<>(field_40392));
    }

    @Override
    public void krovex$bring(ChatMemory.Kept kept) {
        List<String> sent = ChatMemory.sent(kept.sent(), new ArrayList<>(field_2063));
        field_2063.clear();
        field_2063.addAll(sent);
        if (kept.messages().isEmpty()) return;
        ChatHudLine newest = kept.messages().get(0);
        for (ChatHudLine l : field_2061) if (l == newest) return;        // the game or another mod kept them already
        int limit = ChatMemory.messages(100);
        for (ChatHudLine l : kept.messages()) {
            if (field_2061.size() >= limit) break;
            field_2061.add(l);
        }
        field_40392.addAll(kept.removals());
        field_2066 = 0;
        method_44813();
    }
}
