package com.krovex.client.hud;

import com.krovex.client.features.Features;
import com.krovex.client.features.HudAlpha;
import com.krovex.client.gui.kx.Kx;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

import java.awt.Rectangle;

/**
 * Inventory HUD: a small copy of the 27 inventory slots (the hotbar is on screen anyway) with the real stacks, their
 * counts, durability bars and cooldowns. Only reads your own inventory. One item is 16 GUI px at 100%, the same size as in
 * the hotbar, so the pictures stay sharp. The stacks themselves are drawn (no copies), so a frame makes no new objects.
 */
final class InventoryHud {
    private InventoryHud() {}

    static final String ID = "inventory-hud";

    private static final int SLOTS = 27, HOTBAR = PlayerInventory.getHotbarSize();
    /** Design px (2 per GUI px): distance from slot to slot, the slot square, the item in it, the room around the slots. */
    private static final int STEP = 36, BOX = 34, ICON = 32, PAD = 6;

    private static ItemStack[] sample;
    private static boolean broken;

    static Rectangle draw(DrawContext c, MinecraftClient client, HudElementLayout layout, boolean editor) {
        if (broken) return null;
        try {
            return show(c, client, layout, editor);
        } catch (RuntimeException e) {
            broken = true;
            org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Inventory HUD switched off for this session", e);
            return null;
        }
    }

    private static Rectangle show(DrawContext c, MinecraftClient client, HudElementLayout layout, boolean editor) {
        PlayerInventory inv = client.player == null ? null : client.player.getInventory();
        boolean empty = inv == null || isEmpty(inv);
        if (empty && !editor && (inv == null || Features.flag(ID, "hidewhenempty", false))) return null;
        PlayerInventory real = empty && editor ? null : inv;             // nothing to show in a menu: sample items
        boolean upright = Math.round(Features.value(ID, "layout", 0)) == 1;
        int look = (int) Math.round(Features.value(ID, "look", 0));       // 0 panel, 1 only the items, 2 only the slot squares
        boolean hideEmpty = Features.flag(ID, "hideempty", false);
        float w = PAD * 2 + STEP * (upright ? 3 : 9), h = PAD * 2 + STEP * (upright ? 9 : 3);
        float k = Glass.strength(ID);
        return Glass.place(c, layout, w, h, () -> {
            Glass.k = k;
            if (look == 0) Glass.panel(0, 0, w, h, 14);
            // Glass.text turns dark on a bright background (HudContrast), and the slot squares with it
            int free = Glass.alpha(Glass.text, .07f), used = Glass.alpha(Glass.text, .13f);
            for (int i = 0; look != 1 && i < SLOTS; i++) {
                boolean none = stack(real, i).isEmpty();
                if (none && hideEmpty) continue;
                float x = x(i, upright) + (STEP - BOX) / 2f, y = y(i, upright) + (STEP - BOX) / 2f;
                if (look == 2) Glass.rect(x, y, BOX, BOX, 7, none ? 0x48000000 : 0x66000000);
                else Glass.rect(x, y, BOX, BOX, 7, none ? free : used);
            }
            if (HudAlpha.get() < .5f) return;                             // items cannot fade: they go halfway, like in the other modules
            var m = c.getMatrices();
            for (int i = 0; i < SLOTS; i++) {
                ItemStack st = stack(real, i);
                if (st.isEmpty()) continue;
                m.pushMatrix();
                try {
                    m.translate(Kx.px(x(i, upright) + (STEP - ICON) / 2f), Kx.px(y(i, upright) + (STEP - ICON) / 2f));
                    m.scale(Kx.px(ICON) / 16f, Kx.px(ICON) / 16f);
                    c.drawItem(st, 0, 0);
                    c.drawStackOverlay(client.textRenderer, st, 0, 0);    // count, durability bar, cooldown
                } finally {
                    m.popMatrix();
                }
            }
        });
    }

    /** Upright = the inventory turned on its side: each of its rows becomes a column, neighbours stay neighbours. */
    private static float x(int i, boolean upright) { return PAD + STEP * (upright ? i / 9 : i % 9); }
    private static float y(int i, boolean upright) { return PAD + STEP * (upright ? i % 9 : i / 9); }

    private static ItemStack stack(PlayerInventory inv, int i) { return inv == null ? samples()[i] : inv.getStack(HOTBAR + i); }

    private static boolean isEmpty(PlayerInventory inv) {
        for (int i = 0; i < SLOTS; i++) if (!inv.getStack(HOTBAR + i).isEmpty()) return false;
        return true;
    }

    /** For the menus and the HUD editor while you carry nothing (or are in no world). */
    private static ItemStack[] samples() {
        if (sample != null) return sample;
        ItemStack[] s = new ItemStack[SLOTS];
        java.util.Arrays.fill(s, ItemStack.EMPTY);
        s[0] = new ItemStack(Items.ENDER_PEARL, 16);
        s[1] = new ItemStack(Items.GOLDEN_APPLE, 12);
        s[2] = new ItemStack(Items.COOKED_BEEF, 64);
        s[4] = worn(Items.DIAMOND_PICKAXE, .35f);
        s[7] = new ItemStack(Items.ARROW, 64);
        s[8] = new ItemStack(Items.ARROW, 27);
        s[9] = new ItemStack(Items.OAK_LOG, 48);
        s[10] = new ItemStack(Items.COBBLESTONE, 64);
        s[11] = new ItemStack(Items.COBBLESTONE, 64);
        s[13] = worn(Items.ELYTRA, .7f);
        s[16] = new ItemStack(Items.TOTEM_OF_UNDYING);
        s[17] = new ItemStack(Items.TOTEM_OF_UNDYING);
        s[18] = new ItemStack(Items.TORCH, 41);
        s[19] = new ItemStack(Items.IRON_INGOT, 23);
        s[20] = new ItemStack(Items.DIAMOND, 9);
        s[26] = new ItemStack(Items.WATER_BUCKET);
        return sample = s;
    }

    private static ItemStack worn(net.minecraft.item.Item item, float part) {
        ItemStack st = new ItemStack(item);
        st.setDamage(Math.round(st.getMaxDamage() * part));
        return st;
    }
}
