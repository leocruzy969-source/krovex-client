package com.krovex.client.mods;

import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;

/**
 * One mod as the Mod Menu page shows it: everything is plain text, already cleaned. Filled in by {@link ModCatalog} (mods
 * the game runs) or {@link ModFiles} (jar files in the folder) off the render thread, and only read after that; the two
 * things Mod Menu knows ({@link #settings}, {@link #update}) are set later on the render thread.
 */
public final class ModEntry {
    /** ON = the game runs it, OFF = a ".disabled" file in the mods folder, WAITING = put there after the game started. */
    public enum State { ON, OFF, WAITING }

    public record Link(String label, String url) {}
    /** A mod or library by name; {@code owner} = id of the listed mod it belongs to (itself, or the one it is bundled in). */
    public record Part(String id, String name, String version, String owner) {}
    /** What metadata asks for: the version ranges are alternatives, "*" or none = any version. */
    public record Dep(String id, List<String> ranges) {}
    /** A dependency after looking it up: {@code have} = installed version, null when missing. */
    public record Need(String id, String name, String range, String have, boolean fits, String owner) {
        public boolean ok() { return have != null && fits; }
    }
    public record Update(String version, String place, String url) {}

    public static final String KROVEX = "krovex-client", FABRIC_API = "fabric-api";

    public String id = "", name = "", version = "", description = "";
    public List<String> authors = List.of(), contributors = List.of(), licences = List.of();
    public List<Link> links = List.of();
    public boolean client, library, deprecated;
    /** The mod this one adds to (Mod Menu's "parent" value), "" when none. */
    public String parentId = "", parentName = "";
    public State state = State.ON;
    public String fileName = "";
    public long fileSize = -1;
    /** Reads the icon file, or null when the mod has none. */
    public Callable<byte[]> icon;

    public List<Dep> depends = List.of();
    /** Everything bundled inside, at any depth. */
    public List<Part> inside = List.of();
    /** Other ids it answers to. */
    public List<String> provides = List.of();

    // worked out by ModCatalog.link
    public List<Need> needs = List.of();
    public List<Part> neededBy = List.of();

    public boolean settings;
    public Update update;

    /** Lower case name, id and authors, for the search. */
    public String search = "";

    public boolean krovex() { return KROVEX.equals(id); }

    /** Needs a mod other than Fabric API (which nearly every mod needs) and the game itself. */
    public boolean needsOthers() {
        for (Need n : needs) if (!FABRIC_API.equals(n.owner()) && !BUILT_IN.containsKey(n.id())) return true;
        return false;
    }

    public boolean missingNeed() {
        for (Need n : needs) if (!n.ok()) return true;
        return false;
    }

    /** Ids that are no mods: the game, its runtime and the loader. */
    public static final Map<String, String> BUILT_IN = Map.of("minecraft", "Minecraft", "java", "Java", "fabricloader", "Fabric Loader");
}
