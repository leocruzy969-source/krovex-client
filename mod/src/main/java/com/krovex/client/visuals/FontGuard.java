package com.krovex.client.visuals;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Remembers which TrueTypeFont objects were closed, so the font guard mixins never let FreeType touch a freed face.
 * Keyed by the font object itself (TrueTypeFont does not override equals, so this is by identity; weak, so no leak).
 */
public final class FontGuard {
    private static final Map<Object, Boolean> CLOSED = Collections.synchronizedMap(new WeakHashMap<>());
    private static volatile Field glyphField, fontField;   // baked glyph -> TtfGlyph -> TrueTypeFont (intermediary names)
    private static volatile boolean noFields;

    private FontGuard() {}

    public static void closed(Object font) { if (font != null) CLOSED.put(font, Boolean.TRUE); }

    public static boolean isClosed(Object font) { return font != null && CLOSED.containsKey(font); }

    /** The TrueTypeFont a baked glyph belongs to, or null when the fields cannot be found (the guard then only locks). */
    public static Object fontOfBaked(Object baked) {
        if (noFields || baked == null) return null;
        try {
            if (glyphField == null) {
                Field g = baked.getClass().getDeclaredField("field_37843");
                g.setAccessible(true);
                Field f = g.getType().getDeclaredField("field_2336");
                f.setAccessible(true);
                fontField = f;
                glyphField = g;
            }
            return fontField.get(glyphField.get(baked));
        } catch (ReflectiveOperationException | RuntimeException e) {
            noFields = true;
            return null;
        }
    }
}
