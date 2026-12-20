package com.krovex.client.modules;

import com.krovex.client.config.ConfigFiles;
import com.krovex.theme.json.Json;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Persists enabled/favorite/keybind-override state for every module in {@link ModuleRegistry}. */
public final class ModuleStateStore {

    private final Path file;
    private final Map<String, ModuleState> states = new LinkedHashMap<>();

    public ModuleStateStore(Path modConfigDir) {
        this.file = modConfigDir.resolve("modules.json");
    }

    public void initializeIfNeeded() {
        load();
        boolean freshInstall = states.isEmpty();         // no modules.json yet, or nothing usable in it: the shipped defaults apply
        for (ModuleDefinition def : ModuleRegistry.all()) {
            states.computeIfAbsent(def.id(), freshInstall ? ModuleState::new : ModuleState::forExistingInstall);
        }
        save();
    }

    @SuppressWarnings("unchecked")
    public void load() {
        states.clear();
        if (!Files.exists(file)) return;
        try {
            Map<String, Object> root = Json.parseObject(ConfigFiles.readText(file));
            Object list = root.get("modules");
            if (list instanceof List<?> l) {
                for (Object o : l) {
                    if (o instanceof Map<?, ?> m && m.get("moduleId") instanceof String) {
                        ModuleState s = ModuleState.fromMap((Map<String, Object>) m);
                        states.put(s.moduleId(), s);
                    }
                }
            }
        } catch (IOException | RuntimeException e) {   // unreadable file: defaults, never a crash at start-up
            states.clear();
            ConfigFiles.keepBroken(file, e);
        }
    }

    public void save() {
        Map<String, Object> root = new LinkedHashMap<>();
        List<Object> list = new ArrayList<>();
        for (ModuleState s : states.values()) list.add(s.toMap());
        root.put("modules", list);
        ConfigFiles.save(file, Json.write(root, true));
    }

    public ModuleState stateFor(String moduleId) {
        return states.computeIfAbsent(moduleId, ModuleState::new);
    }

    public List<ModuleState> all() { return List.copyOf(states.values()); }

    /** Replaces a module's whole state (profiles and share codes load a saved snapshot through this). */
    public void put(ModuleState state) { states.put(state.moduleId(), state); }
}
