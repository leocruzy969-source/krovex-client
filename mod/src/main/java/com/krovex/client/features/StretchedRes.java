package com.krovex.client.features;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.modules.ModuleState;
import com.krovex.client.visuals.GameView;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import org.joml.Matrix4f;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Stretched Resolution: the world is drawn for another screen shape (4:3, 5:4 ...) and fills the whole window, so
 * everything in it looks wider, like a stretched resolution but without losing sharpness. Only the width factor of the
 * game's projection changes (KrovexStretchedMixin); the HUD and the menus are not touched. Everything of Krovex that
 * needs the shape of the view asks {@link #aspect(double)}.
 */
public final class StretchedRes {
    private StretchedRes() {}

    public static final String ID = "stretched-res";
    public static final String[] SHAPES = {"16:10", "4:3", "5:4", "1:1", "Custom"};
    private static final double[] RATIOS = {1.6, 4 / 3.0, 1.25, 1};
    /** Index of 4:3, the shape until the player picks one. */
    public static final int DEFAULT = 1;
    public static final int CUSTOM = 4;
    public static final double MIN = .8, MAX = 2.4;

    /** Mods that change the shape of the world themselves: two at once would stretch twice. */
    private static final Pattern OTHERS = Pattern.compile("^rescale$|(visual|screen|aspect)[ _-]?ratio|kastsize|stretch(ed)?[ _-]?res");
    private static final List<String> OTHER_IDS = List.of("krovex-client", "minecraft", "java", "fabricloader", "fabric-api");
    private static String other;
    /** True while Iris sets up its own hand pass (it asks the game for the world's projection). */
    private static boolean irisHand;

    /** The name of a loaded mod that already does this, or "" when there is none. */
    public static String otherMod() {
        if (other == null) {
            other = "";
            for (var mod : FabricLoader.getInstance().getAllMods()) {
                var meta = mod.getMetadata();
                if (OTHER_IDS.contains(meta.getId())) continue;
                if (OTHERS.matcher(meta.getId().toLowerCase(Locale.ROOT)).find() || OTHERS.matcher(meta.getName().toLowerCase(Locale.ROOT)).find()) {
                    other = meta.getName();
                    break;
                }
            }
        }
        return other;
    }

    public static boolean on() { return Features.on(ID) && otherMod().isEmpty(); }

    /** The picked shape as width : height. */
    private static double shape(int pick, double custom) {
        return pick >= 0 && pick < RATIOS.length ? RATIOS[pick] : Math.clamp(custom, MIN, MAX);
    }

    /** Width : height the world is drawn for: the picked shape, or the window's own while the module is off. */
    public static double aspect(double window) {
        return on() ? shape((int) Math.round(Features.value(ID, "shape", DEFAULT)), Features.value(ID, "custom", 4 / 3.0)) : window;
    }

    /** The world's projection as the game made it: the picked shape spread over the whole window. */
    public static void apply(Matrix4f projection, int width, int height) {
        if (width <= 0 || height <= 0 || irisHand && !hand()) return;
        double window = width / (double) height, aspect = aspect(window);
        if (aspect != window) projection.m00((float) (projection.m00() * window / aspect));
    }

    private static boolean hand() { return Features.flag(ID, "hand", false); }

    /** The width the first-person hand is drawn for (its projection only takes a window size). */
    public static int handWidth(int width, int height) {
        return on() && hand() ? Math.max(1, (int) Math.round(height * aspect(width / (double) Math.max(1, height)))) : width;
    }

    public static void irisHand(boolean drawing) { irisHand = drawing; }

    /** The line under the settings. */
    public static String note() {
        String mod = otherMod();
        if (!mod.isEmpty()) return mod + " is installed and already does this, so Krovex leaves the picture to it. Remove that mod to use this one.";
        return "Works in singleplayer and on servers. Your HUD and menus keep their normal shape. It only changes your picture, but some servers have rules about it.";
    }

    /** The settings preview: the real view. While the module is off, its middle part is spread out just as the module would do it. */
    public static void preview(ModuleState s, float x, float y, float w, float h) {
        var window = MinecraftClient.getInstance().getWindow();
        float sw = window.getScaledWidth(), sh = window.getScaledHeight();
        double shape = shape((int) Math.round(s.value("shape", DEFAULT)), s.value("custom", 4 / 3.0));
        boolean live = on() || !otherMod().isEmpty();
        // a wider shape than the window needs more of the world than the picture has: that one only shows once it is on
        float part = live ? sw : (float) Math.min(sw, sh * shape);
        GameView.draw(x, y, w, h, (sw - part) / 2, 0, part, sh);
        String label = !otherMod().isEmpty() ? otherMod() + " is in charge"
                : !live && shape > sw / sh ? "Turn it on to see this shape" : name(s) + ", stretched to your window";
        float tw = Kx.textW(label, 10, 700);
        Kx.rect(x + 6, y + h - 26, tw + 14, 20, 7, 0xD914101F);
        Kx.textBox(label, x + 13, y + h - 21, 10, 700, 0xFFFFFFFF);
    }

    private static String name(ModuleState s) {
        int pick = (int) Math.round(s.value("shape", DEFAULT));
        return pick >= 0 && pick < RATIOS.length ? SHAPES[pick] : ratio(s.value("custom", 4 / 3.0));
    }

    /** "1.33 : 1" */
    public static String ratio(double v) { return String.format(Locale.ROOT, "%.2f : 1", v); }
}
