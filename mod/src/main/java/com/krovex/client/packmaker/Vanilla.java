package com.krovex.client.packmaker;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * The game's own textures the Pack Maker recolours (the web version's VAN map, keyed by the path under
 * assets/minecraft/textures/). In the game they are read from the built-in vanilla pack (see VanillaGame); the
 * headless test reads the same files from the Minecraft client jar. Nothing here is ever shipped in the Krovex jar.
 */
public final class Vanilla {
    /** The web version's NEED list, plus the two hit particles (recoloured instead of the web's built-in pixel art). */
    public static final Pattern NEED = Pattern.compile("^(item/((\\w+_)?(sword|axe|pickaxe|shovel|hoe|spear|spear_in_hand|helmet|chestplate|leggings|boots)|mace|totem_of_undying|ender_pearl|golden_apple|enchanted_golden_apple|cooked_beef|bow(_pulling_\\d)?|crossbow_\\w+|trident|arrow|spectral_arrow|elytra|end_crystal|wind_charge|snowball|egg|fire_charge|fishing_rod|fishing_rod_cast|shears|flint_and_steel)"
            + "|gui/sprites/hud/(hotbar|hotbar_selection|crosshair|experience_bar_background|experience_bar_progress|food_empty|food_half|food_full|armor_empty|armor_half|armor_full|heart/(container|(hardcore_)?(full|half)(_blinking)?)|hotbar_offhand_(left|right))"
            + "|entity/equipment/(humanoid|humanoid_leggings|wings)/\\w+|entity/player/wide/steve|entity/trident|entity/projectiles/(arrow|spectral_arrow|wind_charge)|entity/end_crystal/end_crystal|entity/shield_base(_nopattern)?|gui/sprites/widget/button(_highlighted|_disabled)?"
            + "|trims/color_palettes/(?!trim_palette)\\w+|font/(ascii|accented|nonlatin_european)|block/(grass_block_top|dirt|stone|fire_0|fire_1|glass|glass_pane_top|end_stone|terracotta)|block/(white|orange|magenta|light_blue|yellow|lime|pink|gray|light_gray|cyan|purple|blue|brown|green|red|black)_(wool|terracotta|stained_glass|stained_glass_pane_top)|misc/enchanted_glint_(item|armor)|particle/(critical_hit|enchanted_hit))\\.png$");

    /** Path under textures/ -> picture; iteration in path order. */
    public final Map<String, Img> tex = Collections.synchronizedMap(new TreeMap<>());

    public Img get(String path) { return tex.get(path); }
    public int size() { return tex.size(); }

    /** Adds one file if it is on the list (path under textures/). */
    public void offer(String path, Supplier<InputStream> open) {
        if (!NEED.matcher(path).matches()) return;
        try (InputStream in = open.get()) {
            if (in != null) tex.put(path, Img.read(in));
        } catch (IOException | RuntimeException ignored) { }
    }

    /** Reads the textures from a Minecraft client jar (the headless test). */
    public static Vanilla fromJar(Path jar) throws IOException {
        Vanilla v = new Vanilla();
        String pre = "assets/minecraft/textures/";
        try (ZipFile z = new ZipFile(jar.toFile())) {
            Enumeration<? extends ZipEntry> en = z.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                if (!e.getName().startsWith(pre)) continue;
                v.offer(e.getName().substring(pre.length()), () -> { try { return z.getInputStream(e); } catch (IOException ex) { return null; } });
            }
        }
        return v;
    }
}
