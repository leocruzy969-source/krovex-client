package com.krovex.client.gui.deck;

/**
 * What the new menu remembers between frames and between openings (PROMPT 10: tab, category and open card are kept in
 * static fields so the menu reopens where it was left). Shared by the shell, the card grid and the aside.
 */
public final class DeckState {
    private DeckState() {}

    /** Header tabs, in order. "More" lists every other Krovex page. */
    public static final String TAB_MODULES = "Modules";
    public static String tab = TAB_MODULES;
    /** Key of the selected module category ({@code DeckModules.Category.key()}). */
    public static String category = "";
    /** Id of the open card, or null. Only one card is open at a time. */
    public static String openId;

    // --- per opening (reset by the shell in its constructor)
    public static String query = "";
    public static boolean searchFocused;
    /** Module id whose keybind cell is listening for a key, or null. */
    public static String listeningId;
    /** Id of the slider being dragged ("moduleId#settingIndex"), or null. */
    public static String draggingId;
    /** System.currentTimeMillis() when the menu opened, and when the tab / category last changed (0 = never). */
    public static long openedAtMs, changedAtMs;
    /** Until when the Save button shows "Saved" (ms clock), 0 = not. */
    public static long savedUntilMs;
    /** Left mouse button is held (set by the shell from mouseClicked / mouseReleased). */
    public static boolean mouseDown;

    /** Set by the shell: opens a Krovex page by name ("Sky", "Settings", ...) inside the new menu. */
    public static java.util.function.Consumer<String> openPage = n -> {};
    /** Set by the shell: opens the classic full settings page of a module (nothing is lost for modules with special controls). */
    public static java.util.function.Consumer<String> openClassicModule = id -> {};

    public static boolean searching() { return !query.trim().isEmpty(); }

    /** Marks "list changed" (PROMPT 9.3): the card rise replays from now. */
    public static void listChanged() { changedAtMs = System.currentTimeMillis(); }

    public static void resetForOpen() {
        query = "";
        searchFocused = false;
        listeningId = null;
        draggingId = null;
        openedAtMs = System.currentTimeMillis();
        changedAtMs = 0;
        savedUntilMs = 0;
        mouseDown = false;
    }
}
