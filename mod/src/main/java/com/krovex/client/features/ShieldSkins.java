package com.krovex.client.features;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.gui.kx.menu.ModuleSpecs;
import com.krovex.client.modules.ModuleState;
import com.krovex.client.visuals.GameView;
import com.krovex.client.visuals.ShieldView;
import com.krovex.client.visuals.SkinPainter;
import com.krovex.client.visuals.SkinPainter.Skin;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.entity.LivingEntity;

import java.util.List;

/**
 * Shield Skins: both sides of your shield get one of the looks of Weapon Skins, like your live sky. Rim and handle
 * stay, and a shield with a banner keeps its banner. visuals/ShieldPainter does the painting, this class decides who gets
 * which look. It is shared as a fifth style number in the text of Weapon Skins ({@link WeaponSkins#wire}).
 */
public final class ShieldSkins {
    private ShieldSkins() {}

    public static final String ID = "shield-skins";
    public static final String NOTE = "Rim and handle stay, and so does a banner. Players with this module on see your shield too.";

    private static final String STYLE = "style";
    private static final Skin MINE = new Skin(true);

    public static void controls(List<ModuleSpecs.Control> l) {
        l.add(new ModuleSpecs.Pick("Look", STYLE, WeaponSkins.STYLES, WeaponSkins.SKY));
        l.add(new ModuleSpecs.CustomColour(ModuleColour.KEY, STYLE, WeaponSkins.CUSTOM, "Custom colour", ModuleColour.DEF));
        l.add(new ModuleSpecs.Slider("Strength", "strength", .2, 1, 1, .05, v -> Math.round(v * 100) + "%"));
        l.add(new ModuleSpecs.Flag("See other players' shields", "others", true));
    }

    /** The module is on, or its preview shows it. Cheap: the first question for every shield drawn. */
    public static boolean on() { return Features.on(ID); }

    /** Brings your own look up to date with the settings, your sky and the theme. Called before SkinPainter's tick. */
    static void tick(MinecraftClient mc) {
        if (!on()) return;
        ModuleState s = state();
        if (s != null) update(s);
    }

    private static void update(ModuleState s) {
        int style = style(s);
        if (style == WeaponSkins.SKY) MINE.sky = WeaponSkins.sky();
        MINE.rgb = style == WeaponSkins.THEME ? Features.accent() & 0xFFFFFF : style == WeaponSkins.CUSTOM ? ModuleColour.custom(ID) : 0;
        MINE.strength = (float) Math.clamp(s.value("strength", 1), .2, 1);
        MINE.style = style;
    }

    private static ModuleState state() {
        var store = KrovexClientMod.moduleStateStore();
        return store == null ? null : store.stateFor(ID);
    }

    private static int style(ModuleState s) {
        return (int) Math.clamp(Math.round(s.value(STYLE, WeaponSkins.SKY)), 0, WeaponSkins.STYLES.length - 1);
    }

    // ------------------------------------------------------------------ who gets which look

    /** Your own look (also for a shield in a slot, which nobody holds), or null. */
    public static Skin mine() { return on() && MINE.style > 0 ? MINE : null; }

    /** The look of the shield this one carries, or null: yours, or what another Krovex player shares. Render thread only. */
    public static Skin of(LivingEntity owner) {
        if (owner == null || !on()) return null;             // on the ground, in a frame: nobody's
        if (owner == MinecraftClient.getInstance().player) return mine();
        if (!(owner instanceof AbstractClientPlayerEntity) || !Features.flag(ID, "others", true)) return null;
        WeaponSkins.Theirs theirs = CapeSync.skinsOf(owner.getUuid());
        return theirs == null ? null : theirs.shield();
    }

    /** The style other players are told, 0 = none. A preview that shows the module sends nothing. */
    static int wireStyle() {
        ModuleState s = state();
        return s == null || !s.switchedOn() ? 0 : style(s);
    }

    // ------------------------------------------------------------------ preview

    /** The settings preview: the front, large. In first person you see the inner side, which has the same picture. */
    public static void preview(ModuleState s, float x, float y, float w, float h) {
        GameView.fill(x, y, w, h, 1.2f);
        update(s);                                           // also while the module is off
        float size = Math.min(h - 56, w * 1.2f);
        ShieldView.draw(MINE.style > 0 ? MINE : null, x + (w - size * 12 / 22) / 2, y + 34 + (h - 46 - size) / 2, size);
        PreviewKit.note(SkinPainter.broken() ? "Not possible on this PC" : !s.switchedOn() ? "Module is off: this is how it would look"
                : style(s) == 0 ? "Look is Off: normal shield" : "Your shield", x, y);
    }
}
