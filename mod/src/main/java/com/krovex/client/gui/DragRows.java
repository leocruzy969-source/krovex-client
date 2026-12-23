package com.krovex.client.gui;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.IntFunction;
import java.util.function.IntUnaryOperator;

/**
 * Moving the rows of a list (or the cards of a grid) by hand: which one is held, where it would land, where every row
 * stands while the others slide out of its way, and when the list has to scroll by itself. Only numbers: no drawing and
 * no game classes, so both server menus use the same code and a test can run it.
 *
 * A row is known by its object, never by its place or its name: the same server may be on a list twice. Rows with the
 * same group number stand next to each other and can change places; a number below 0 = this row stays where it is.
 */
public final class DragRows<T> {
    /** A press becomes a drag once the pointer is further than this from where it went down. */
    public static final float LIFT = 6;
    /** Seconds in which a row covers about two thirds of the way to its place. */
    private static final float GLIDE = .055f;
    /** The strip at the top and bottom of a list where it scrolls by itself, and its speed at the very edge (a second). */
    private static final float EDGE = 56, SPEED = 1200;

    /** {@code row} belongs directly behind ({@code after}) or in front of {@code beside} now. */
    public record Move<T>(T row, T beside, boolean after) {}

    private List<T> rows = List.of();
    private int cols = 1, lo, hi;                              // lo..hi = the places the held row may take
    private float stepX, stepY, originX, originY, keep;
    private final Map<T, float[]> at = new IdentityHashMap<>();  // where each row stands, counted from the first place

    private T held, top;
    private boolean lifted, seen;
    private int from, to, near;
    private float pressX, pressY, grabX, grabY, x, y, slackX, slackY, lift, up;

    // ------------------------------------------------------------------ once a frame

    /**
     * Before drawing: the rows in their order, which of them may change places, how many stand side by side, how far apart
     * they are and where the first one is on screen. They glide to their places; when other rows show than before (search,
     * refresh, delete) or the sizes changed they are simply there, as with {@code glide} false.
     */
    public void frame(List<T> rows, IntUnaryOperator group, int cols, float stepX, float stepY, float originX, float originY, float dt, boolean glide) {
        boolean same = glide && cols == this.cols && stepX == this.stepX && stepY == this.stepY && rows.size() == at.size();
        for (int i = 0; same && i < rows.size(); i++) same = at.containsKey(rows.get(i));
        this.rows = rows;
        this.cols = cols;
        this.stepX = stepX;
        this.stepY = stepY;
        this.originX = originX;
        this.originY = originY;
        keep = glide ? (float) Math.exp(-dt / GLIDE) : 0;
        if (held != null) {
            from = lo = hi = indexOf(held);
            if (from < 0 || group.applyAsInt(from) < 0) cancel();      // it is gone, or it may not move any more
            else {
                int g = group.applyAsInt(from);
                while (lo > 0 && group.applyAsInt(lo - 1) == g) lo--;
                while (hi < rows.size() - 1 && group.applyAsInt(hi + 1) == g) hi++;
                to = Math.clamp(to, lo, hi);
            }
        }
        if (!same) at.clear();
        for (int i = 0; i < rows.size(); i++) {
            int p = place(i);
            float px = p % cols * stepX, py = p / cols * stepY;
            float[] a = at.computeIfAbsent(rows.get(i), k -> new float[] {px, py});
            a[0] = settle(px + (a[0] - px) * keep, px);
            a[1] = settle(py + (a[1] - py) * keep, py);
        }
        lift = lifted ? 1 - (1 - lift) * keep : lift * keep;
        if (!lifted && top != null) {                          // on its way home; on top of the others until it is there
            int i = indexOf(top);
            float[] a = at.get(top);
            if (i < 0 || a[0] == i % cols * stepX && a[1] == i / cols * stepY && lift < .02f) { top = null; lift = 0; }
        }
    }

    private static float settle(float v, float place) { return Math.abs(v - place) < .25f ? place : v; }

    private int indexOf(T row) {
        for (int i = 0; i < rows.size(); i++) if (rows.get(i) == row) return i;
        return -1;
    }

    /** The place of row {@code i} while one is lifted: that one goes to {@code to}, the ones between move up by one. */
    private int place(int i) {
        if (!lifted) return i;
        return i == from ? to : i > from && i <= to ? i - 1 : i < from && i >= to ? i + 1 : i;
    }

    // ------------------------------------------------------------------ the held row

    /** The left button went down on a row that may move. It is only lifted once the pointer has gone far enough. */
    public void press(T row, float px, float py) {
        float[] a = at.get(row);
        if (a == null) return;
        held = row;
        lifted = seen = false;
        up = 0;
        from = to = near = lo = hi = indexOf(row);
        pressX = px;
        pressY = py;
        grabX = px - originX - a[0];
        grabY = py - originY - a[1];
    }

    /**
     * Every frame while a row is held, with the pointer: lifts the row, keeps it under the pointer and finds the place it
     * would land on. Its top edge stays between {@code min} and {@code max} (on screen), so it never leaves the list.
     */
    public void move(float px, float py, float min, float max) {
        if (held == null) return;
        float gx = cols == 1 ? 0 : Math.clamp(px - originX - grabX, 0, (cols - 1) * stepX);
        float gy = Math.max(min, Math.min(max, py - grabY)) - originY;
        if (!lifted) {
            if (Math.hypot(px - pressX, py - pressY) <= LIFT) return;
            lifted = true;
            top = held;
            lift = 0;
            slackX = at.get(held)[0] - gx;                     // it catches up with the pointer instead of jumping to it
            slackY = at.get(held)[1] - gy;
        }
        slackX *= keep;
        slackY *= keep;
        x = gx + slackX;
        y = gy + slackY;
        near = Math.clamp((long) Math.round(gy / stepY) * cols + (cols == 1 ? 0 : Math.round(gx / stepX)), 0, rows.size() - 1);
        to = Math.clamp(near, lo, hi);
    }

    /**
     * How fast the list should scroll by itself now (a second, below 0 = up): a row is held near the top or bottom edge, and
     * the nearer the faster. Only to the side it is carried to: picking up the last row in sight must not start it.
     */
    public float edge(float py, float top, float bottom) {
        if (!lifted) return 0;
        float zone = Math.min(EDGE, (bottom - top) / 4), above = Math.min(1, (top + zone - py) / zone), below = Math.min(1, (py - bottom + zone) / zone);
        return above > 0 && py < pressY ? -SPEED * above * above : below > 0 && py > pressY ? SPEED * below * below : 0;
    }

    /**
     * The button is up although nobody said so (a loading screen took the message). {@code down} = what the window says; it
     * only counts if the window saw the button go down (a controller's pointer never shows there), and after a moment.
     */
    public boolean lost(boolean down, float dt) {
        if (held == null) return false;
        if (down) seen = true;
        up = down ? 0 : up + dt;
        return seen && up > .15f;
    }

    /** The button was let go: the row glides to its place. Null = it was not lifted, or it lands where it was. */
    public Move<T> drop() {
        Move<T> m = lifted && to != from ? new Move<>(held, rows.get(to), to > from) : null;
        cancel();
        return m;
    }

    /** Lets go without moving anything: the row glides back. True when one was lifted. */
    public boolean cancel() {
        boolean was = lifted;
        if (was) at.put(held, new float[] {x, y});
        held = null;
        lifted = false;
        return was;
    }

    // ------------------------------------------------------------------ for drawing

    /** The row under the held button, lifted or not yet. */
    public T held() { return held; }
    public boolean lifted() { return lifted; }
    /** The row to draw last: the lifted one, also while it glides home. */
    public T top() { return top; }
    /** 0..1: how far {@link #top} is off the page (its shadow). */
    public float lift() { return lift; }
    /** Where a row is on screen now. */
    public float x(T row) { return originX + (lifted && row == held ? x : at.get(row)[0]); }
    public float y(T row) { return originY + (lifted && row == held ? y : at.get(row)[1]); }
    /** The free place the lifted row would land on. */
    public float slotX() { return originX + at.get(held)[0]; }
    public float slotY() { return originY + at.get(held)[1]; }
    /** The place nearest to the lifted row, also when it may not go there. */
    public int nearest() { return near; }

    // ------------------------------------------------------------------ the order behind the rows

    /**
     * Which rows belong together. {@code place} = each row's place in the saved list, below 0 = not on it (a world on the
     * network, a row another mod added): a row never moves past one of those. Returns 0, 1, 2... for the runs between
     * them; -1 = stays where it is. A run that does not follow the saved order stays too: something else sorts it.
     */
    public static int[] runs(int[] place) {
        int[] run = new int[place.length];
        for (int i = 0, n = 0; i < place.length; n++) {
            int end = i;
            boolean sorted = true;
            for (; end < place.length && place[end] >= 0; end++) sorted &= end == i || place[end] > place[end - 1];
            for (; i < end; i++) run[i] = sorted ? n : -1;
            if (i < place.length) run[i++] = -1;
        }
        return run;
    }

    /**
     * Puts {@code item} directly next to {@code beside} in a list that can only be read and written place by place
     * (Minecraft's server list). All others keep their order. False = nothing changed, so nothing needs saving.
     */
    public static <T> boolean put(int size, IntFunction<T> get, BiConsumer<Integer, T> set, T item, T beside, boolean after) {
        List<T> old = new ArrayList<>(), now = new ArrayList<>();
        for (int i = 0; i < size; i++) old.add(get.apply(i));
        int found = 0;
        for (T t : old) {
            if (t == item) { found++; continue; }
            if (t != beside) { now.add(t); continue; }
            found += 2;
            if (!after) now.add(item);
            now.add(t);
            if (after) now.add(item);
        }
        boolean changed = false;
        for (int i = 0; found == 3 && i < size; i++) changed |= old.get(i) != now.get(i);
        for (int i = 0; changed && i < size; i++) set.accept(i, now.get(i));
        return changed;
    }
}
