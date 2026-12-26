package com.krovex.client.features;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.gui.MenuStyle;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.menu.ModuleSpecs;
import com.krovex.client.modules.ModuleState;
import com.krovex.client.sky.SkyPreset;
import com.krovex.client.sky.SkyPresetStore;
import com.krovex.client.sky.SkyRenderer;
import com.krovex.client.visuals.GameView;
import com.krovex.client.visuals.SkinPainter;
import com.krovex.client.visuals.SkinPainter.Skin;
import com.krovex.client.visuals.SkinShapes;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.item.ItemRenderState;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemDisplayContext;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.util.Hand;
import net.minecraft.util.HeldItemContext;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Weapon Skins: the blade of your swords, the head of your mace and spears and the body of your totems get a look of their
 * own, like your live sky inside the blade. Handle, guard, outline and shape stay, so everybody still sees which weapon it
 * is and what it is made of. visuals/SkinPainter does the painting, this class decides who gets which look. Other Krovex
 * players' looks come from the cape server (CapeSync): four style numbers (a fifth for Shield Skins), a colour and a sky
 * name, nothing else.
 */
public final class WeaponSkins {
    private WeaponSkins() {}

    public static final String ID = "weapon-skins";
    public static final String NOTE = "Only the blade or head changes, so you still see which weapon it is. Krovex players see your skins too, "
            + "while sharing is on in Cosmetics. Mace Colours goes first on Density and Breach maces.";

    /** The kinds in the order they are sent, and their setting. The numbers are the ones of SkinShapes. */
    static final String[] KEYS = {"sword", "mace", "spear", "totem"};
    /** Saved and sent by number: only ever append one. */
    static final String[] STYLES = {"Off", "Your sky", "Theme colour", "Ember", "Frost", "Galaxy", "Prism", "Gold", "Custom colour"};
    static final int SKY = SkinPainter.SKY, THEME = 2, CUSTOM = 8;
    /** The place of the shield among the styles sent: after the weapons. */
    private static final int SHIELD = KEYS.length;

    static int first(int kind) { return kind == SkinShapes.TOTEM ? 0 : SKY; }

    public static void controls(List<ModuleSpecs.Control> l) {
        String[] names = {"Swords", "Mace", "Spears", "Totem"};
        for (int i = 0; i < KEYS.length; i++) l.add(new ModuleSpecs.Pick(names[i], KEYS[i], STYLES, first(i)));
        l.add(new ModuleSpecs.CustomColour(ModuleColour.KEY, null, 0, "Custom colour (for weapons set to it)", ModuleColour.DEF));
        l.add(new ModuleSpecs.Slider("Strength", "strength", .2, 1, 1, .05, v -> Math.round(v * 100) + "%"));
        l.add(new ModuleSpecs.Flag("See other players' skins", "others", true));
    }

    public static void register() { }

    /** The module is on (Sheathed uses this too). */
    public static boolean on() { return Features.on(ID); }

    // ------------------------------------------------------------------ your own

    private static final Skin[] MINE = {new Skin(true), new Skin(true), new Skin(true), new Skin(true)};
    private static boolean previewing;                       // the settings preview is drawing: works with the module off too

    public static void tick(MinecraftClient mc) {
        if (Features.on(ID)) mine();
        ShieldSkins.tick(mc);
        SkinPainter.tick(mc);
    }

    /** Brings your own looks up to date with the settings, your sky and the theme. */
    private static void mine() {
        var store = KrovexClientMod.moduleStateStore();
        if (store == null) return;
        ModuleState s = store.stateFor(ID);
        SkyPreset sky = null;
        for (int i = 0; i < MINE.length; i++) {
            Skin skin = MINE[i];
            int style = style(s, i);
            if (style == SKY) skin.sky = sky == null ? sky = sky() : sky;
            skin.rgb = style == THEME ? Features.accent() & 0xFFFFFF : style == CUSTOM ? ModuleColour.custom(ID) : 0;
            skin.strength = (float) Math.clamp(s.value("strength", 1), .2, 1);
            skin.style = style;
        }
    }

    private static int style(ModuleState s, int kind) { return (int) Math.clamp(Math.round(s.value(KEYS[kind], first(kind))), 0, STYLES.length - 1); }

    /** The sky you picked, or the one on your cape while your sky is Minecraft's. */
    static SkyPreset sky() {
        SkyPreset own = SkyRenderer.ownCustom();
        return own != null ? own : SkyCloth.preset(SkyCloth.index(Capes.skyKind()));
    }

    // ------------------------------------------------------------------ which item gets which look

    /** SkinShapes.SWORD, MACE, SPEAR, TOTEM, or -1. */
    static int kind(ItemStack stack) {
        if (stack.isOf(Items.MACE)) return SkinShapes.MACE;
        if (stack.isOf(Items.TOTEM_OF_UNDYING)) return SkinShapes.TOTEM;
        if (stack.isIn(ItemTags.SWORDS)) return SkinShapes.SWORD;
        return stack.isIn(ItemTags.SPEARS) ? SkinShapes.SPEAR : -1;
    }

    /** Whether this item can have a look at all. Called for every item drawn: the cheap checks come first. */
    public static boolean may(ItemStack stack) {
        return stack != null && !stack.isEmpty() && (previewing || Features.on(ID)) && !SkinPainter.broken() && kind(stack) >= 0;
    }

    /** The item still has Minecraft's own look (no other model given by a server, a data pack or Skin Totem). */
    private static boolean plain(ItemStack stack) {
        return Registries.ITEM.getId(stack.getItem()).equals(stack.get(DataComponentTypes.ITEM_MODEL))
                && !stack.contains(DataComponentTypes.CUSTOM_MODEL_DATA);
    }

    /** Swaps the picture of the weapon that was just put into {@code state}. */
    public static void dress(ItemRenderState state, ItemRenderState.LayerRenderState[] layers, int from, int to, ItemStack stack,
                             ItemDisplayContext ctx, HeldItemContext holder) {
        try {
            if (!plain(stack)) return;                       // Skin Totem's figure, or a server's own look
            int kind = kind(stack);
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc.player == null || !mc.isOnThread()) return;
            Skin skin = skin(mc, stack, ctx, holder, kind);
            if (skin == null || skin.style <= 0) return;
            if (kind == SkinShapes.TOTEM && SkinTotem.swap(stack, ctx, holder) != null) return;      // that one is you already
            SkinPainter.dress(state, layers, from, to, kind, skin, size(ctx), stack.hasGlint());
        } catch (RuntimeException e) {
            SkinPainter.fail(e);
        }
    }

    private static int size(ItemDisplayContext ctx) {
        if (previewing) return SkinPainter.MENU;
        return switch (ctx) {
            case GUI -> SkinPainter.SLOT;
            case FIRST_PERSON_LEFT_HAND, FIRST_PERSON_RIGHT_HAND -> SkinPainter.HAND;
            default -> SkinTotem.popping() ? SkinPainter.HAND : SkinPainter.FAR;
        };
    }

    private static Skin skin(MinecraftClient mc, ItemStack stack, ItemDisplayContext ctx, HeldItemContext holder, int kind) {
        LivingEntity owner = holder == null ? null : holder.getEntity();
        // the game names you as the owner of every icon, also of what a HUD shows in somebody else's hand
        if (ctx == ItemDisplayContext.GUI && MaceColours.heldByOther(mc, stack)) return null;
        if (owner == mc.player) return MINE[kind];           // in your hands, on your body
        if (owner == null) {
            if (ctx == ItemDisplayContext.GUI) return MaceColours.heldByOther(mc, stack) ? null : MINE[kind];
            return kind == SkinShapes.TOTEM && SkinTotem.popping() ? MINE[kind] : null;               // on the ground, in a frame: nobody's
        }
        if (ctx != ItemDisplayContext.THIRD_PERSON_LEFT_HAND && ctx != ItemDisplayContext.THIRD_PERSON_RIGHT_HAND) return null;
        if (!(owner instanceof AbstractClientPlayerEntity) || !Features.flag(ID, "others", true)) return null;
        Theirs theirs = CapeSync.skinsOf(owner.getUuid());
        return theirs == null ? null : theirs.skin(kind);
    }

    // ------------------------------------------------------------------ sharing (sent and looked up by CapeSync)

    /**
     * What this player shares, for PUT /outfit: the four styles, a colour and a sky, "1,1,1,0;000000;AURORA_RIBBONS".
     * With a shield look of Shield Skins a fifth style follows, "0,0,0,0,3;...": versions that do not know it read four.
     * "" = nothing (both modules are off, or every style is). The colour is there once: with the theme colour on one weapon
     * and the custom colour on another, others see the custom one on both. The weapons' custom colour goes before the shield's.
     */
    public static String wire() {
        var store = KrovexClientMod.moduleStateStore();
        if (store == null) return "";
        ModuleState s = store.stateFor(ID);
        boolean on = s.switchedOn();                         // a preview that shows the module sends nothing
        int shield = ShieldSkins.wireStyle();
        if (!on && shield <= 0) return "";
        StringBuilder sb = new StringBuilder();
        boolean any = false, sky = false, theme = false, custom = false;
        for (int i = 0; i < KEYS.length; i++) {
            int style = on ? style(s, i) : 0;
            any |= style > 0;
            sky |= style == SKY;
            theme |= style == THEME;
            custom |= style == CUSTOM;
            sb.append(i == 0 ? "" : ",").append(style);
        }
        if (shield > 0) sb.append(',').append(shield);
        else if (!any) return "";
        sky |= shield == SKY;
        int rgb = custom ? ModuleColour.custom(ID) : shield == CUSTOM ? ModuleColour.custom(ShieldSkins.ID)
                : theme || shield == THEME ? steadyAccent() : 0;
        sb.append(String.format(Locale.ROOT, ";%06x;", rgb));
        if (sky) {
            SkyPreset own = sky();
            if (own.supportsAnimationControls()) sb.append(own.kind().name());        // a picture of your own stays on this PC
        }
        return sb.toString();
    }

    /** The theme colour without the RGB wave: that one never stands still, and only a colour that does is sent. */
    private static int steadyAccent() {
        var store = KrovexClientMod.themeStore();
        return (MenuStyle.rainbow() && store != null ? store.getActiveTheme().accentColor() : Features.accent()) & 0xFFFFFF;
    }

    /** What another player shares, read once. */
    static final class Theirs {
        private final int[] styles;
        private final int rgb;
        private final SkyPreset sky;
        private final Skin[] skins = new Skin[SHIELD + 1];   // render thread only

        private Theirs(int[] styles, int rgb, SkyPreset sky) {
            this.styles = styles;
            this.rgb = rgb;
            this.sky = sky;
        }

        int style(int kind) { return styles[kind]; }
        int rgb() { return rgb; }
        SkyPreset sky() { return sky; }

        /** The look of their shield, or null. */
        Skin shield() { return skin(SHIELD); }

        /** The look, or null. Players with the same one share it, and so its picture. */
        Skin skin(int kind) {
            int style = styles[kind];
            if (style <= 0) return null;
            if (skins[kind] != null) return skins[kind];
            if (SHARED.size() > 256) SHARED.clear();
            boolean coloured = style == THEME || style == CUSTOM;
            return skins[kind] = SHARED.computeIfAbsent(style + ";" + (coloured ? rgb : 0) + ";" + (style == SKY ? sky.kind() : ""), k -> {
                Skin s = new Skin(false);
                s.rgb = rgb;
                s.sky = sky;
                s.style = style;
                return s;
            });
        }
    }

    private static final Map<String, Skin> SHARED = new HashMap<>();                 // render thread only

    /** {@link #wire} of another player, or null when it is none. A style this version does not know yet = Off. */
    static Theirs parse(Object wire) {
        if (!(wire instanceof String w) || !w.matches("\\d{1,2}(,\\d{1,2}){3,7};[0-9a-f]{6};[A-Z_]{0,40}")) return null;
        String[] part = w.split(";", -1), styles = part[0].split(",");
        int[] out = new int[SHIELD + 1];                     // from a version without Shield Skins there are only four
        boolean any = false;
        for (int i = 0; i < Math.min(out.length, styles.length); i++) {
            int style = Integer.parseInt(styles[i]);
            out[i] = style < STYLES.length ? style : 0;
            any |= out[i] > 0;
        }
        if (!any) return null;
        SkyPreset sky = SkyCloth.preset(SkyCloth.DEFAULT);
        for (SkyPreset p : SkyPresetStore.builtins()) if (p.supportsAnimationControls() && p.kind().name().equals(part[2])) sky = p;
        return new Theirs(out, Integer.parseInt(part[1], 16), sky);
    }

    // ------------------------------------------------------------------ previews

    private static final class Show {
        static final ItemStack[] ITEMS = {new ItemStack(Items.NETHERITE_SWORD), new ItemStack(Items.MACE), new ItemStack(Items.DIAMOND_SPEAR),
                new ItemStack(Items.TOTEM_OF_UNDYING)};
    }

    /** What "See it in game" puts in your hands: the first two weapons that have a skin. */
    public static ItemStack shown(Hand hand) {
        int skip = hand == Hand.MAIN_HAND ? 0 : 1;
        for (int i = 0; i < MINE.length; i++) if (MINE[i].style > 0 && skip-- == 0) return Show.ITEMS[i];
        return hand == Hand.MAIN_HAND ? Show.ITEMS[0] : ItemStack.EMPTY;
    }

    /** The settings preview: one of each weapon with its look, as sharp as the screen. */
    public static void preview(ModuleState s, float x, float y, float w, float h) {
        MinecraftClient mc = MinecraftClient.getInstance();
        GameView.fill(x, y, w, h, 1.2f);
        Kx.rect(x, y, w, h, 14, 0x66101018);
        float gap = 10, top = y + 34, tw = (w - gap * 3) / 2, th = (y + h - top - gap * 2) / 2;
        String[] names = {"Sword", "Mace", "Spear", "Totem"};
        previewing = true;
        try {
            mine();
            for (int i = 0; i < KEYS.length; i++) {
                float ix = x + gap + i % 2 * (tw + gap), iy = top + i / 2 * (th + gap), size = Math.min(th - 24, tw - 12);
                Kx.rect(ix, iy, tw, th, 12, 0x99101018);
                Kx.outline(ix, iy, tw, th, 12, 1, 0x40FFFFFF);
                float px = ix + (tw - size) / 2, py = iy + 5;
                ItemRenderState state = new ItemRenderState();
                SkinPainter.look();
                mc.getItemModelManager().clearAndUpdate(state, Show.ITEMS[i], ItemDisplayContext.GUI, mc.world, null, 0);
                SkinPainter.Shown pic = MINE[i].style > 0 && !SkinPainter.broken() ? SkinPainter.shown() : null;
                if (pic != null) {
                    int side = Math.round(Kx.px(size));
                    Kx.c.drawTexture(RenderPipelines.GUI_TEXTURED, pic.id(), Math.round(Kx.px(px)), Math.round(Kx.px(py)), pic.x(), pic.y(),
                            side, side, pic.w(), pic.h(), pic.sheetW(), pic.sheetH(), 0xFFFFFFFF);
                } else {
                    var m = PreviewKit.at(px, py, Kx.px(size) / 16f);
                    Kx.c.drawItem(Show.ITEMS[i], 0, 0);
                    m.popMatrix();
                }
                Kx.text(names[i], ix + (tw - Kx.textW(names[i], 11, 700)) / 2, iy + th - 17, 11, 700, 0xFFFFFFFF);
            }
        } finally {
            previewing = false;
        }
        PreviewKit.note(s.switchedOn() ? "Your own weapons" : "Module is off: normal weapons", x, y);
    }
}
