package com.krovex.client.features;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxAccount;
import com.krovex.client.gui.kx.menu.ModuleSpecs;
import com.krovex.client.modules.ModuleState;
import com.krovex.client.packmaker.PmPic;
import com.krovex.client.packmaker.TotemFigure;
import com.krovex.client.visuals.GameView;
import com.krovex.client.visuals.SkinPixels;
import com.krovex.client.visuals.SpritePaint;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.item.ItemDisplayContext;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.HeldItemContext;
import net.minecraft.util.Identifier;

import java.util.List;

/**
 * Skin Totem: your own totems of undying are a small figure of you. The figure (packmaker/TotemFigure) is an item model in
 * the mod jar whose picture, krovex-client:item/skin_totem, is repainted with your skin inside the item atlas in the
 * client tick, so there is no resource pack and no reload. KrovexSkinTotemMixin draws a totem of yours with that model.
 * Until the skin is painted, and whenever something is missing, the normal totem shows. Other players' totems never change.
 */
public final class SkinTotem {
    private SkinTotem() {}

    public static final String ID = "skin-totem";
    public static final String NOTE = "Only you see it, and only on your own totems: in your hands, your slots and when one saves you. "
            + "Totems with a model of their own from a server stay as they are.";
    private static final Identifier SPRITE = Identifier.of("krovex-client", "item/skin_totem"), VANILLA = Identifier.ofVanilla("totem_of_undying"),
            WIDE = Identifier.of("krovex-client", "skin_totem"), SLIM = Identifier.of("krovex-client", "skin_totem_slim");

    public static void controls(List<ModuleSpecs.Control> l) {
        l.add(new ModuleSpecs.Flag("Outer layer (hat, jacket, sleeves)", "outer", true));
    }

    private static boolean broken, popping;
    private static Object stamp;                             // the atlas our picture is painted in
    private static TotemFigure.Skin painted;                 // null = not painted: the normal totem shows
    private static int version;

    // ------------------------------------------------------------------ which totems

    /** The totem that flies up when one saves you is being drawn (only your own does that). */
    public static void popping(boolean on) { popping = on; }
    static boolean popping() { return popping; }

    /** The totem to draw instead of this one, or null to leave it alone. Called for every item drawn: the cheap checks come first. */
    public static ItemStack swap(ItemStack stack, ItemDisplayContext ctx, HeldItemContext holder) {
        if (broken || painted == null || stack == null || !stack.isOf(Items.TOTEM_OF_UNDYING) || !Features.on(ID)) return null;
        try {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc.player == null || !mc.isOnThread()) return null;
            LivingEntity owner = holder == null ? null : holder.getEntity();
            switch (ctx) {
                case GUI -> { if (owner != null && owner != mc.player || heldByOther(mc, stack)) return null; }
                case FIRST_PERSON_LEFT_HAND, FIRST_PERSON_RIGHT_HAND, THIRD_PERSON_LEFT_HAND, THIRD_PERSON_RIGHT_HAND -> {
                    if (owner != mc.player) return null;
                }
                default -> { if (!popping) return null; }    // on the ground, in a frame: not yours to dress up
            }
            // a server's or data pack's own totem look
            if (!VANILLA.equals(stack.get(DataComponentTypes.ITEM_MODEL)) || stack.contains(DataComponentTypes.CUSTOM_MODEL_DATA)) return null;
            return Stacks.ALL[(painted.slim() ? 1 : 0) + (stack.hasGlint() ? 2 : 0)];
        } catch (RuntimeException e) {
            fail(e);
            return null;
        }
    }

    /** What the inventory's item cache tells pictures apart by: a new one after every repaint. */
    public static Object key() { return new Stamp(version); }
    private record Stamp(int version) {}

    /** The totems that carry our model: wide, slim, and both with the enchantment shine. */
    private static final class Stacks {
        static final ItemStack[] ALL = {stack(WIDE, false), stack(SLIM, false), stack(WIDE, true), stack(SLIM, true)};

        private static ItemStack stack(Identifier model, boolean glint) {
            ItemStack s = new ItemStack(Items.TOTEM_OF_UNDYING);
            s.set(DataComponentTypes.ITEM_MODEL, model);
            if (glint) s.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
            return s;
        }
    }

    /** Some HUD mods draw what another player holds as an icon: that stays a normal totem. */
    private static boolean heldByOther(MinecraftClient mc, ItemStack stack) {
        if (mc.world == null) return false;
        for (AbstractClientPlayerEntity p : mc.world.getPlayers())
            if (p != mc.player && (p.getMainHandStack() == stack || p.getOffHandStack() == stack)) return true;
        return false;
    }

    private static void fail(Throwable e) {
        broken = true;
        painted = null;
        org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Skin Totem switched off for this session", e);
    }

    // ------------------------------------------------------------------ the picture

    /** Your skin as the game shows it now: follows a new skin, another account and what the server says. */
    private static TotemFigure.Skin skin(MinecraftClient mc) {
        SkinTextures s = mc.player != null ? mc.player.getSkin() : KxAccount.skin();
        return SkinPixels.read(s, Features.flag(ID, "outer", true));
    }

    /** Once a client tick: paints the skin into the item atlas when it, the setting or the atlas changed. */
    public static void tick(MinecraftClient mc) {
        if (!showing()) freePicture();
        if (broken || !Features.on(ID) || mc.player == null) { painted = null; return; }
        try {
            SpriteAtlasTexture atlas = SpritePaint.atlas(SpriteAtlasTexture.ITEMS_ATLAS_TEXTURE);
            if (atlas == null) { painted = null; return; }                          // a resource reload is running
            Object now = SpritePaint.stamp(atlas);
            if (now != stamp) { painted = null; stamp = now; }
            TotemFigure.Skin skin = skin(mc);
            if (skin == null || skin == painted) return;                            // not readable yet: what is there stays
            Sprite sprite = SpritePaint.sprite(atlas, SPRITE);
            var models = mc.getBakedModelManager();
            if (sprite == null || sprite.getContents().getWidth() != 64 || sprite.getContents().getHeight() != 64
                    || models.getItemModel(WIDE) == models.getItemModel(Identifier.of("krovex-client", "no_such_item"))) return;
            try (NativeImage img = new NativeImage(64, 64, false)) {
                for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) img.setColorArgb(x, y, skin.px()[y * 64 + x]);
                SpritePaint.write(atlas, sprite, new NativeImage[] {img});
            }
            painted = skin;
            version++;
        } catch (RuntimeException e) {
            fail(e);
        }
    }

    // ------------------------------------------------------------------ settings preview

    private static final int PICTURE = 224;
    private static PmPic picture;
    private static TotemFigure.Skin pictureOf, making;
    private static long shownAt;

    private static boolean showing() { return System.currentTimeMillis() - shownAt < 1000; }

    private static void freePicture() {
        if (picture == null) return;
        picture.free();
        picture = null;
        pictureOf = null;
    }

    /** The figure as it looks in a slot, big (also while the module is off). Drawn once per skin, off the game thread. */
    public static void preview(ModuleState s, float x, float y, float w, float h) {
        GameView.fill(x, y, w, h, 1.2f);
        Kx.rect(x, y, w, h, 14, 0x66101018);
        shownAt = System.currentTimeMillis();
        TotemFigure.Skin skin = skin(MinecraftClient.getInstance());
        if (skin != null && skin != pictureOf && making == null) {
            making = skin;
            Thread th = new Thread(() -> {
                PmPic made = null;
                try { made = PmPic.of(TotemFigure.picture(skin, PICTURE)); } catch (RuntimeException ignored) { }
                PmPic pic = made;
                MinecraftClient.getInstance().execute(() -> {
                    making = null;
                    freePicture();
                    pictureOf = skin;
                    if (pic == null) return;
                    pic.upload();
                    picture = pic;
                });
            }, "krovex-skin-totem-preview");
            th.setDaemon(true);
            th.start();
        }
        float size = Math.min(w * .8f, h * .74f), left = x + (w - size) / 2, top = y + (h - size) / 2 + 8;
        Kx.rect(left, top, size, size, 12, 0x99101018);
        Kx.outline(left, top, size, size, 12, 1, 0x40FFFFFF);
        if (picture != null) picture.draw(left + size * .06f, top + size * .06f, size * .88f, size * .88f, 0);
        else {
            String wait = skin == null ? "Your skin is not loaded yet" : "Making the picture...";
            Kx.text(wait, x + (w - Kx.textW(wait, 12, 700)) / 2, top + size / 2 - 6, 12, 700, 0xFFFFFFFF);
        }
        PreviewKit.note(s.enabled() ? "Your own totems" : "Module is off: normal totems", x, y);
    }
}
