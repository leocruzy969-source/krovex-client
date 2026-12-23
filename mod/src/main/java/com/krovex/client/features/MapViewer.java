package com.krovex.client.features;

import java.util.Optional;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.TooltipComponentCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.tooltip.TooltipComponent;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.MapRenderState;
import net.minecraft.client.util.InputUtil;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.MapIdComponent;
import net.minecraft.item.FilledMapItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.map.MapState;
import net.minecraft.item.tooltip.TooltipData;
import org.lwjgl.glfw.GLFW;

/**
 * Map Viewer module (default off): hover a filled map in any inventory or chest and its picture shows in the tooltip,
 * so you can see map art without holding it. Setting "Show" (value "mode"): 0 = only while you hold the Map Viewer key
 * (default Left Shift), 1 = always. Size = picture size in GUI pixels. Holding a map in your hand stays
 * vanilla. Only maps the game already knows can be shown (a map nobody has opened yet stays blank, like in vanilla).
 */
public final class MapViewer {
    private MapViewer() {}

    public static final String ID = "map-viewer";
    private static KeyBinding key;

    public record Data(MapIdComponent id) implements TooltipData {}

    public static void register(KeyBinding.Category category) {
        key = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.krovex-client.map-viewer", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_SHIFT, category));
        TooltipComponentCallback.EVENT.register(data -> data instanceof Data d ? new Picture(d) : null);
    }

    /** Key check that also works while a screen is open (key bindings do not update there). */
    private static boolean keyDown() {
        if (key == null) return false;
        try {
            InputUtil.Key bound = KeyBindingHelper.getBoundKeyOf(key);
            if (bound.equals(InputUtil.UNKNOWN_KEY)) return false;
            var window = MinecraftClient.getInstance().getWindow();
            if (bound.getCategory() == InputUtil.Type.MOUSE)
                return GLFW.glfwGetMouseButton(window.getHandle(), bound.getCode()) == GLFW.GLFW_PRESS;
            return InputUtil.isKeyPressed(window, bound.getCode());
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Tooltip data for a filled map while the module wants a picture; otherwise {@code original}. */
    public static Optional<TooltipData> tooltipData(ItemStack stack, Optional<TooltipData> original) {
        if (stack.isEmpty() || !Features.on(ID)) return original;
        MapIdComponent id = stack.get(DataComponentTypes.MAP_ID);
        if (id == null) return original;
        boolean always = Features.value(ID, "mode", 0) >= .5;
        if (!always && !keyDown()) return original;
        return Optional.of(new Data(id));
    }

    private static final class Picture implements TooltipComponent {
        private final Data data;
        private final MapRenderState state = new MapRenderState();
        Picture(Data data) { this.data = data; }

        private static int size() { return (int) Math.round(Math.clamp(Features.value(ID, "size", 64), 32, 192)); }

        @Override public int getWidth(TextRenderer tr) { return size() + 4; }
        @Override public int getHeight(TextRenderer tr) { return size() + 6; }

        @Override
        public void drawItems(TextRenderer tr, int x, int y, int width, int height, DrawContext c) {
            var mc = MinecraftClient.getInstance();
            int s = size();
            c.fill(x, y + 2, x + s + 4, y + s + 6, 0xFF2A2433);
            c.fill(x + 1, y + 3, x + s + 3, y + s + 5, 0xFFE8DCC0);
            MapState map = mc.world == null ? null : FilledMapItem.getMapState(data.id(), mc.world);
            if (map == null) {
                c.drawCenteredTextWithShadow(tr, "Not loaded", x + 2 + s / 2, y + 2 + s / 2, 0xFFB8B0C8);
                return;
            }
            try {
                mc.getMapRenderer().update(data.id(), map, state);
                c.getMatrices().pushMatrix();
                c.getMatrices().translate(x + 2, y + 4);
                c.getMatrices().scale(s / 128f, s / 128f);
                c.drawMap(state);
                c.getMatrices().popMatrix();
            } catch (RuntimeException ignored) { }
        }
    }
}
