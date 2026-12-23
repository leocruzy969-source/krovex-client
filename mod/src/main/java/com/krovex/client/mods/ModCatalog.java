package com.krovex.client.mods;

import com.krovex.client.mods.ModEntry.Dep;
import com.krovex.client.mods.ModEntry.Need;
import com.krovex.client.mods.ModEntry.Part;
import com.krovex.client.mods.ModEntry.State;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.CustomValue;
import net.fabricmc.loader.api.metadata.CustomValue.CvType;
import net.fabricmc.loader.api.metadata.ModDependency;
import net.fabricmc.loader.api.metadata.ModEnvironment;
import net.fabricmc.loader.api.metadata.ModMetadata;
import net.fabricmc.loader.api.metadata.ModOrigin;

/**
 * The list behind the Mod Menu page: the mods Fabric runs right now (whichever launcher started the game), plus the files
 * in the mods folder it does not run. {@link #scan} reads files, so call it off the render thread.
 */
public final class ModCatalog {
    private ModCatalog() {}

    private static final int ICON_SIZE = 128;

    public static Path folder() { return FabricLoader.getInstance().getGameDir().resolve("mods"); }

    public static List<ModEntry> scan() {
        List<ModEntry> mods = new ArrayList<>();
        Map<String, Part> index = new HashMap<>();
        Set<Path> running = new HashSet<>();
        for (ModContainer c : FabricLoader.getInstance().getAllMods()) {
            ModMetadata m = c.getMetadata();
            String owner = c.getContainingMod().isEmpty() ? m.getId() : top(c).getMetadata().getId();
            Part p = part(m, owner);
            index.put(m.getId(), p);
            for (String other : m.getProvides()) index.putIfAbsent(other, p);
            if (c.getContainingMod().isPresent() || ModEntry.BUILT_IN.containsKey(m.getId())) continue;
            ModEntry e = entry(c);
            if (c.getOrigin().getKind() == ModOrigin.Kind.PATH) for (Path f : c.getOrigin().getPaths()) running.add(f.toAbsolutePath().normalize());
            mods.add(e);
        }
        files(mods, index, running);
        link(mods, index);
        return mods;
    }

    private static ModContainer top(ModContainer c) {
        while (c.getContainingMod().isPresent()) c = c.getContainingMod().get();
        return c;
    }

    private static Part part(ModMetadata m, String owner) {
        String built = ModEntry.BUILT_IN.get(m.getId()), name = built != null ? built : ModText.line(m.getName());
        return new Part(m.getId(), name.isEmpty() ? m.getId() : name, m.getVersion().getFriendlyString(), owner);
    }

    private static ModEntry entry(ModContainer c) {
        ModMetadata m = c.getMetadata();
        ModEntry e = new ModEntry();
        e.id = m.getId();
        e.name = ModText.line(m.getName());
        e.version = ModText.line(m.getVersion().getFriendlyString());
        e.description = ModText.clean(m.getDescription());
        e.authors = names(m.getAuthors().stream().map(p -> p.getName()).toList());
        e.contributors = names(m.getContributors().stream().map(p -> p.getName()).toList());
        e.licences = m.getLicense().stream().map(ModText::line).toList();
        e.client = m.getEnvironment() == ModEnvironment.CLIENT;
        List<Dep> deps = new ArrayList<>();
        for (ModDependency d : m.getDependencies())
            if (d.getKind() == ModDependency.Kind.DEPENDS) deps.add(new Dep(d.getModId(), d.getVersionRequirements().stream().map(Object::toString).toList()));
        e.depends = deps;
        e.provides = List.copyOf(m.getProvides());
        List<Part> inside = new ArrayList<>();
        inside(c, e.id, inside);
        e.inside = inside;
        m.getIconPath(ICON_SIZE).flatMap(c::findPath).ifPresent(p -> e.icon = () -> Files.readAllBytes(p));
        if (c.getOrigin().getKind() == ModOrigin.Kind.PATH && !c.getOrigin().getPaths().isEmpty()) {
            Path f = c.getOrigin().getPaths().get(0);
            if (Files.isRegularFile(f)) {
                e.fileName = f.getFileName().toString();
                try { e.fileSize = Files.size(f); } catch (IOException ignored) { /* the size is just not shown */ }
            }
        }
        modMenuValues(e, m);
        finish(e);
        return e;
    }

    private static void inside(ModContainer c, String owner, List<Part> out) {
        for (ModContainer k : c.getContainedMods()) {
            out.add(part(k.getMetadata(), owner));
            inside(k, owner, out);
        }
    }

    /** The "modmenu" block of a mod's metadata: links, badges and the mod it belongs to. */
    private static void modMenuValues(ModEntry e, ModMetadata m) {
        Map<String, String> links = new LinkedHashMap<>();
        Set<String> badges = new HashSet<>();
        CustomValue v = m.getCustomValue("modmenu");
        if (v != null && v.getType() == CvType.OBJECT) {
            CustomValue l = v.getAsObject().get("links"), b = v.getAsObject().get("badges"), p = v.getAsObject().get("parent");
            if (l != null && l.getType() == CvType.OBJECT)
                for (var i : l.getAsObject()) if (i.getValue().getType() == CvType.STRING) links.put(i.getKey(), i.getValue().getAsString());
            if (b != null && b.getType() == CvType.ARRAY)
                for (CustomValue i : b.getAsArray()) if (i.getType() == CvType.STRING) badges.add(i.getAsString());
            if (p != null && p.getType() == CvType.STRING) e.parentId = p.getAsString();
            if (p != null && p.getType() == CvType.OBJECT) {
                CustomValue id = p.getAsObject().get("id"), name = p.getAsObject().get("name");
                if (id != null && id.getType() == CvType.STRING) e.parentId = id.getAsString();
                if (name != null && name.getType() == CvType.STRING) e.parentName = ModText.line(name.getAsString());
            }
        }
        e.library = badges.contains("library") || ModEntry.FABRIC_API.equals(e.id);
        e.deprecated = badges.contains("deprecated");
        e.links = ModText.links(m.getContact().asMap(), links);
    }

    /** Files the game does not run: turned off, or added since it started. */
    private static void files(List<ModEntry> mods, Map<String, Part> index, Set<Path> running) {
        List<Path> found;
        try (Stream<Path> s = Files.list(folder())) {
            found = s.filter(Files::isRegularFile).sorted().toList();
        } catch (IOException e) {
            return;                                                     // no mods folder: nothing to add
        }
        long started = ManagementFactory.getRuntimeMXBean().getStartTime();
        for (Path f : found) {
            String n = f.getFileName().toString().toLowerCase(Locale.ROOT);
            boolean off = n.endsWith(".jar.disabled");
            if (!off && !n.endsWith(".jar") || running.contains(f.toAbsolutePath().normalize())) continue;
            try {
                if (!off && added(f) < started) continue;     // Fabric saw this one and chose not to run it
                ModFiles.ModFile m = ModFiles.read(f);
                if (m == null || !off && index.containsKey(m.entry().id)) continue;
                m.entry().state = off ? State.OFF : State.WAITING;
                mods.add(m.entry());
            } catch (IOException ignored) {
                // half copied or broken: not a mod that can be shown
            }
        }
    }

    /** When the file came into the folder: a copy made by Windows keeps the old change date, but gets a new creation date. */
    private static long added(Path f) throws IOException {
        var a = Files.readAttributes(f, java.nio.file.attribute.BasicFileAttributes.class);
        return Math.max(a.lastModifiedTime().toMillis(), a.creationTime().toMillis());
    }

    /** Fills in what is the same for both sources. */
    static void finish(ModEntry e) {
        if (e.name.isEmpty()) e.name = e.id;
        if (e.parentId.equals(e.id)) { e.parentId = ""; e.parentName = ""; }
        e.search = (e.name + "\n" + e.id + "\n" + String.join("\n", e.authors)).toLowerCase(Locale.ROOT);
    }

    static List<String> names(List<String> raw) { return raw.stream().map(ModText::line).filter(s -> !s.isEmpty()).distinct().toList(); }

    /** Looks up what every mod needs in {@code index} (everything that runs, by id) and turns it around for "needed by". */
    public static void link(List<ModEntry> mods, Map<String, Part> index) {
        Map<String, Map<String, Part>> by = new HashMap<>();
        for (ModEntry e : mods) {
            Map<String, Need> needs = new LinkedHashMap<>(), game = new LinkedHashMap<>();
            for (Dep d : e.depends) {
                Part p = index.get(d.id());
                if (p != null && p.owner().equals(e.id)) continue;                          // brings it along itself
                boolean fabric = p != null && ModEntry.FABRIC_API.equals(p.owner()) || p == null && d.id().startsWith("fabric-") && !index.containsKey(ModEntry.FABRIC_API) || d.id().equals("fabric");
                if (fabric) {                                                               // its many small parts read as one mod
                    Part api = index.get(ModEntry.FABRIC_API);
                    needs.putIfAbsent(ModEntry.FABRIC_API, new Need(ModEntry.FABRIC_API, "Fabric API", "", api == null ? null : api.version(), true, ModEntry.FABRIC_API));
                    continue;
                }
                String built = ModEntry.BUILT_IN.get(d.id());
                // Fabric only starts when the running mods fit each other, so only files need the version check
                boolean fits = p == null || e.state == State.ON || ModFiles.fits(d.ranges(), p.version(), true);
                Need n = new Need(d.id(), built != null ? built : p != null ? p.name() : d.id(), ModText.range(d.ranges()), p == null ? null : p.version(), fits, p == null || built != null ? "" : p.owner());
                (built != null ? game : needs).put(d.id(), n);
            }
            if (e.state == State.ON) for (Need n : needs.values())
                if (!n.owner().isEmpty()) by.computeIfAbsent(n.owner(), k -> new LinkedHashMap<>()).put(e.id, new Part(e.id, e.name, e.version, e.id));
            List<Need> all = new ArrayList<>(needs.values());
            all.addAll(game.values());
            all.sort((a, b) -> Boolean.compare(a.ok(), b.ok()));                             // what is wrong comes first
            e.needs = List.copyOf(all);
        }
        for (ModEntry e : mods) {
            e.neededBy = e.state != State.ON || !by.containsKey(e.id) ? List.of()
                    : by.get(e.id).values().stream().sorted((a, b) -> a.name().compareToIgnoreCase(b.name())).toList();
            if (!e.parentId.isEmpty()) {
                Part p = index.get(e.parentId);
                if (p != null) e.parentName = p.name();
                if (e.parentName.isEmpty()) e.parentName = e.parentId;
            }
        }
    }
}
