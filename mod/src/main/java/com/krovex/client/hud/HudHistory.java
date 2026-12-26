package com.krovex.client.hud;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Undo / redo of the HUD editors: every step holds the places before and after it, one entry per element. Each HUD layout
 * has its own history, shared by the live editor and the HUD Editor page, kept until the game closes. No Minecraft classes.
 */
public final class HudHistory {
    private static final int MAX = 100;
    /** Key presses or wheel steps on one element with less than this between them are one step. */
    private static final long BURST = 1_000_000_000L;
    private static final Map<HudLayout, HudHistory> ALL = new WeakHashMap<>();

    private record Change(HudElementLayout.Place before, HudElementLayout.Place after) {}
    private record Step(Map<String, Change> changes, String burst, long at) {}

    private final ArrayDeque<Step> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();   // the newest first

    private HudHistory() {}

    /** The history of the layout this config has in use. */
    public static HudHistory of(HudProfile profile) { return ALL.computeIfAbsent(profile.inUse(), l -> new HudHistory()); }

    /**
     * Remembers a finished change of one element: {@code before} = its place then, the place it has now is the new one.
     * {@code burst} names a change that comes in many small steps ("move", "size"), null for one that stands alone.
     */
    public void record(HudProfile profile, String id, HudElementLayout.Place before, String burst, long now) {
        var after = profile.layoutFor(id).place();
        if (before == null || before.equals(after)) return;
        String key = burst == null ? null : burst + ":" + id;
        Step last = undo.peek();
        if (key != null && last != null && key.equals(last.burst) && redo.isEmpty() && now - last.at < BURST
                && last.changes.get(id).after.equals(before)) {
            undo.pop();
            before = last.changes.get(id).before;
            if (before.equals(after)) return;              // there and back again: nothing left to undo
        }
        push(Map.of(id, new Change(before, after)), key, now);
    }

    /** The place of every element, for {@link #recordAll}. */
    public static Map<String, HudElementLayout.Place> all(HudProfile profile) {
        Map<String, HudElementLayout.Place> m = new LinkedHashMap<>();
        for (var e : profile.allLayouts().entrySet()) m.put(e.getKey(), e.getValue().place());
        return m;
    }

    /** One step for a change of many elements ("Reset layout"). */
    public void recordAll(HudProfile profile, Map<String, HudElementLayout.Place> before, long now) {
        Map<String, Change> m = new LinkedHashMap<>();
        for (var e : before.entrySet()) {
            var after = profile.layoutFor(e.getKey()).place();
            if (!after.equals(e.getValue())) m.put(e.getKey(), new Change(e.getValue(), after));
        }
        if (!m.isEmpty()) push(m, null, now);
    }

    private void push(Map<String, Change> changes, String burst, long now) {
        redo.clear();
        undo.push(new Step(changes, burst, now));
        while (undo.size() > MAX) undo.removeLast();
    }

    /** Takes back the last step. Returns the element it was about ("" = several), or null when there was nothing. */
    public String undo(HudProfile profile) { return go(profile, undo, redo, true); }

    public String redo(HudProfile profile) { return go(profile, redo, undo, false); }

    private String go(HudProfile profile, ArrayDeque<Step> from, ArrayDeque<Step> to, boolean back) {
        Step s = from.peek();
        if (s == null) return null;
        for (var e : s.changes.entrySet()) {
            var is = profile.layoutFor(e.getKey()).place();
            if (!is.equals(back ? e.getValue().after : e.getValue().before)) {
                undo.clear();                              // changed somewhere else since (a share code, a reset): out of date
                redo.clear();
                return null;
            }
        }
        from.pop();
        for (var e : s.changes.entrySet()) profile.layoutFor(e.getKey()).place(back ? e.getValue().before : e.getValue().after);
        to.push(new Step(s.changes, null, s.at));          // no burst any more: the next key press starts a step of its own
        return s.changes.size() == 1 ? s.changes.keySet().iterator().next() : "";
    }
}
