package com.krovex.client.features.tiers;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * A gamemode the lists rank, under one name for all of them. The settings store the place in this order (after "Best
 * tier"), so only append. {@code icon} = the item shown for it (null: its name is shown).
 */
public enum TierMode {
    VANILLA("Vanilla", "end_crystal", "vanilla", "htvanilla", "ltvanilla", "crystal"),
    SWORD("Sword", "diamond_sword", "sword"),
    UHC("UHC", "golden_apple", "uhc"),
    POT("Pot", "dragon_breath", "pot"),
    NETHOP("NethOP", "netherite_ingot", "nethop", "nethpot", "netheritepot"),
    SMP("SMP", "ender_pearl", "smp"),
    AXE("Axe", "diamond_axe", "axe"),
    MACE("Mace", "mace", "mace"),
    SPEAR("Spear", "netherite_spear", "spear"),
    SPEAR_MACE("Spear Mace", "diamond_spear", "spearmace"),
    DIAMOND_SMP("Diamond SMP", "diamond", "diamondsmp", "diasmp"),
    DIAMOND_VANILLA("Diamond Vanilla", "diamond_chestplate", "diacrystal", "diamondvanilla", "diamondcrystal"),
    DIAMOND_OP("Diamond OP", "diamond_helmet", "diamondop"),
    ELYTRA("Elytra", "elytra", "elytra"),
    ELYTRA_SPEAR("Elytra Spear", "iron_spear", "elytraspear"),
    CART("Cart", "tnt_minecart", "cart", "ltcart", "htcart", "minecart"),
    DIAMOND_CART("Diamond Cart", "minecart", "diamondcart"),
    MODERN_SMP("Modern SMP", "wind_charge", "modernsmp"),
    BOW("Bow", "bow", "bow"),
    TRIDENT("Trident", "trident", "trident"),
    BED("Bed", null, "bed"),
    CREEPER("Creeper", "gunpowder", "creeper"),
    DEBUFF("DeBuff", "fermented_spider_eye", "debuff"),
    SPEED("Speed", "sugar", "speed"),
    MANHUNT("Manhunt", "compass_16", "manhunt"),
    OG_VANILLA("OG Vanilla", "experience_bottle", "ogvanilla"),
    SPLEEF("Spleef", "diamond_shovel", "spleef"),
    PUFFERFISH("Pufferfish", "pufferfish", "pufferfish");

    public final String label, icon;
    private final String[] slugs;

    TierMode(String label, String icon, String... slugs) {
        this.label = label;
        this.icon = icon;
        this.slugs = slugs;
    }

    private static final Map<String, TierMode> BY_SLUG = new HashMap<>();
    static {
        for (TierMode m : values()) for (String s : m.slugs) BY_SLUG.put(s, m);
    }

    /** "neth_pot", "Spear Mace", "ht_vanilla" ... -> the gamemode, or null for one Krovex does not know. */
    public static TierMode of(String slug) {
        if (slug == null) return null;
        StringBuilder b = new StringBuilder(slug.length());
        for (char c : slug.toLowerCase(Locale.ROOT).toCharArray()) if (c >= 'a' && c <= 'z' || c >= '0' && c <= '9') b.append(c);
        return BY_SLUG.get(b.toString());
    }
}
