package com.krovex.client.features.skin3d;

import net.minecraft.client.model.ModelPart;
import net.minecraft.client.util.math.MatrixStack;

import java.util.Map;
import java.util.WeakHashMap;

/** Is an outer part still Minecraft's own box? A pack or mod that swapped the model keeps its own look. Render thread only. */
final class SkinBoxes {
    private SkinBoxes() {}

    static final int OTHER = 0, HAT = 1, RIGHT_WIDE = 2, RIGHT_SLIM = 3, LEFT_WIDE = 4, LEFT_SLIM = 5;
    /** {min x, min y, min z, max x, max y, max z} for the kinds above. */
    private static final float[][] BOXES = {
            {-4, -8, -4, 4, 0, 4},
            {-3, -2, -2, 1, 10, 2}, {-2, -2, -2, 1, 10, 2},
            {-1, -2, -2, 3, 10, 2}, {-1, -2, -2, 2, 10, 2}};

    private static final Map<ModelPart, Integer> KNOWN = new WeakHashMap<>();

    static int kind(ModelPart part) {
        if (part == null) return OTHER;
        Integer known = KNOWN.get(part);
        if (known == null) KNOWN.put(part, known = look(part));
        return known;
    }

    private static int look(ModelPart part) {
        if (part.getClass() != ModelPart.class) return OTHER;
        int[] found = {0, OTHER};   // how many boxes, which one
        part.forEachCuboid(new MatrixStack(), (entry, path, index, box) -> {
            found[0]++;
            for (int i = 0; i < BOXES.length; i++) {
                float[] b = BOXES[i];
                if (box.minX == b[0] && box.minY == b[1] && box.minZ == b[2] && box.maxX == b[3] && box.maxY == b[4] && box.maxZ == b[5]) {
                    found[1] = i + 1;
                }
            }
        });
        return found[0] == 1 ? found[1] : OTHER;
    }
}
