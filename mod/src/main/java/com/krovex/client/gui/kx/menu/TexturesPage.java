package com.krovex.client.gui.kx.menu;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.screens.PackGroupStore;
import net.minecraft.client.MinecraftClient;
import net.minecraft.resource.ResourcePackProfile;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Textures (Main.dc.html isList for Textures): order and turn on the resource packs already in the resourcepacks
 * folder, open that folder. Rows like the design (name, priority, action). Kept from the old tab: Apply / Undo changes
 * (one resource reload for all changes), pack groups (save / use / delete), and the same rule for which packs are
 * listed (files in resourcepacks, not the ones mods hide). Pack Maker is a separate feature and has no link here.
 */
final class TexturesPage implements Page {
    private static final String[] MOD_MANAGED = {"bauloo_styles:", "bauloo_upload_", "bauloo_cloud_", "bauloo_anchor_glow", "bauloo_crystal_core", "bauloo_glint"};
    private final MinecraftClient game = MinecraftClient.getInstance();
    private final List<String> selected = new ArrayList<>();
    private final Map<String, Boolean> listed = new HashMap<>();
    private boolean dirty;

    @Override public void shown() { if (!dirty) reset(); }

    private void reset() {
        var manager = game.getResourcePackManager();
        manager.scanPacks();
        listed.clear();
        selected.clear();
        selected.addAll(manager.getEnabledIds());
        dirty = false;
    }

    private boolean isTexturePack(ResourcePackProfile pack) {
        return listed.computeIfAbsent(pack.getId(), id -> {
            if (!id.startsWith("file/") || pack.isPinned() || pack.isRequired()) return false;
            String lower = id.toLowerCase(Locale.ROOT);
            for (String marker : MOD_MANAGED) if (lower.contains(marker)) return false;
            if (com.krovex.client.gui.kx.KxPacks.modManaged(id, pack.getDisplayName().getString(), pack.getDescription().getString(),
                    pack.getInformationText(true).getString())) return false;
            try {
                Object hidden = pack.getClass().getMethod("fabric_isHidden").invoke(pack);
                if (Boolean.TRUE.equals(hidden)) return false;
            } catch (ReflectiveOperationException | RuntimeException ignored) { }
            try { return Files.exists(game.getResourcePackDir().resolve(id.substring(5))); } catch (RuntimeException e) { return true; }
        });
    }

    /** Enabled packs, top priority first. */
    private List<ResourcePackProfile> active() {
        var manager = game.getResourcePackManager();
        return selected.reversed().stream().map(manager::getProfile).filter(Objects::nonNull).filter(this::isTexturePack).toList();
    }

    private List<ResourcePackProfile> available() {
        return game.getResourcePackManager().getProfiles().stream().filter(this::isTexturePack).filter(p -> !selected.contains(p.getId())).toList();
    }

    private void setOrder(List<String> topToBottom) {
        var manager = game.getResourcePackManager();
        List<String> hidden = selected.stream().filter(id -> { var p = manager.getProfile(id); return p == null || !isTexturePack(p); }).toList();
        selected.clear();
        selected.addAll(hidden);
        selected.addAll(topToBottom.reversed());
        dirty = true;
    }

    private void apply() {
        var manager = game.getResourcePackManager();
        manager.setEnabledProfiles(selected);
        game.options.refreshResourcePacks(manager);
        dirty = false;
        Kx.toast("Resource packs applied");
    }

    @Override
    public void draw(KxMenuScreen menu, float x, float y, float w, float h, float t) {
        if (selected.isEmpty() && !dirty) reset();
        List<ResourcePackProfile> on = active(), off = available();
        // toolbar: apply / undo when there are changes, pack groups
        float bx = x;
        if (dirty) {
            if (Ui.whitePill("tex-apply", "Apply changes", bx, y, Ui.pillW("Apply changes"), 44)) apply();
            bx += Ui.pillW("Apply changes") + 8;
            if (Ui.smallPill("tex-undo", "Undo changes", bx, y, Ui.pillW("Undo changes"), 44)) reset();
            bx += Ui.pillW("Undo changes") + 8;
        } else {
            Kx.text("Top of the list wins. Changes apply when you press Apply.", x, y + 14, Kx.sz(13), 500, Kx.SUB);
        }
        groups(x, y, w);
        // rows
        float ly = y + 44 + 12, lh = y + h - ly, rh = 70;
        int rows = on.size() + off.size() + 1 + (off.isEmpty() ? 0 : 1);
        float off2 = Kx.beginScroll("tex-list", x - 4, ly - 4, w + 8, lh + 8, rows * (rh + 12) + 30);
        float ry = ly - off2;
        List<String> order = new ArrayList<>(on.stream().map(ResourcePackProfile::getId).toList());
        for (int i = 0; i < on.size(); i++) {
            ResourcePackProfile p = on.get(i);
            Kx.enter(t - Math.min(i * .045f, .6f), .5f, 12, .97f, x + w / 2, ry + rh / 2);
            Kx.glass(x, ry, w, rh, 22);
            Kx.text(Kx.fit(p.getDisplayName().getString(), w - 420, 15, 800), x + 18, ry + rh / 2 - 18, 15, 800, 0xFFFFFFFF);
            Kx.text(i == 0 ? "Top priority" : "Priority " + (i + 1), x + 18, ry + rh / 2 + 2, Kx.sz(13), 500, Kx.SUB);
            float ax = x + w - 18;
            float rw = Ui.pillW("Turn off");
            ax -= rw;
            if (Ui.smallPill("tex-off-" + p.getId(), "Turn off", ax, ry + (rh - 44) / 2, rw, 44)) { order.remove(p.getId()); setOrder(order); }
            ax -= 8 + Ui.pillW("Move down");
            if (i < on.size() - 1 && Ui.smallPill("tex-down-" + p.getId(), "Move down", ax, ry + (rh - 44) / 2, Ui.pillW("Move down"), 44)) {
                order.remove(i); order.add(i + 1, p.getId()); setOrder(order);
            }
            ax -= 8 + Ui.pillW("Move up");
            if (i > 0 && Ui.smallPill("tex-up-" + p.getId(), "Move up", ax, ry + (rh - 44) / 2, Ui.pillW("Move up"), 44)) {
                order.remove(i); order.add(i - 1, p.getId()); setOrder(order);
            }
            Kx.endEnter();
            ry += rh + 12;
        }
        if (!off.isEmpty()) { Ui.label("IN YOUR FOLDER, NOT ON", x + 4, ry + 6); ry += 30; }
        for (ResourcePackProfile p : off) {
            Kx.glass(x, ry, w, rh, 22);
            Kx.text(Kx.fit(p.getDisplayName().getString(), w - 200, 15, 800), x + 18, ry + rh / 2 - 18, 15, 800, 0xFFFFFFFF);
            Kx.text(Kx.fit(p.getDescription().getString(), w - 200, Kx.sz(13), 500), x + 18, ry + rh / 2 + 2, Kx.sz(13), 500, Kx.SUB);
            float tw = Ui.pillW("Turn on");
            if (Ui.smallPill("tex-on-" + p.getId(), "Turn on", x + w - 18 - tw, ry + (rh - 44) / 2, tw, 44)) { order.add(0, p.getId()); setOrder(order); }
            ry += rh + 12;
        }
        if (Ui.buttonRow("tex-open", "Open resource pack folder", "Add packs here", "Open", x, ry, w, rh)) {
            try {
                Files.createDirectories(game.getResourcePackDir());
                net.minecraft.util.Util.getOperatingSystem().open(game.getResourcePackDir());
            } catch (Exception e) { Kx.toastFailed("Could not open the folder"); }
        }
        Kx.endScroll();
    }

    private String groupName = "";

    /** Pack groups (old Textures tab): save the current order under a name, use or delete a saved group. */
    private void groups(float x, float y, float w) {
        var store = PackGroupStore.get();
        float gx = x + w;
        float sw = Ui.pillW("Save group");
        gx -= sw;
        if (Ui.smallPill("tex-gsave", "Save group", gx, y, sw, 44)) {
            String n = groupName.isBlank() ? "Group " + (store.groups().size() + 1) : groupName.strip();
            store.put(n, active().reversed().stream().map(ResourcePackProfile::getId).toList());
            Kx.toast("Saved group " + n);
            groupName = "";
        }
        gx -= 8 + 160;
        groupName = Kx.field("tex-gname", groupName, "Group name", gx, y, 160, 44, 22, null, 24);
        for (var g : store.groups().reversed()) {
            float bw = Ui.pillW(g.name());
            if (gx - 8 - bw - 30 < x + 420) break;
            gx -= 8 + 30;
            if (Ui.smallPill("tex-gdel-" + g.name(), "✕", gx, y + 7, 30, 30))
                Kx.confirmDanger("Delete " + g.name() + "?", "Only the saved group is removed. The packs stay in your folder.", "Delete group", () -> store.remove(g.name()));
            gx -= 4 + bw;
            if (Ui.smallPill("tex-guse-" + g.name(), g.name(), gx, y, bw, 44)) useGroup(g);
        }
    }

    private void useGroup(PackGroupStore.Group group) {
        var manager = game.getResourcePackManager();
        manager.scanPacks();
        listed.clear();
        List<String> wanted = group.packs().stream().filter(id -> { var p = manager.getProfile(id); return p != null && isTexturePack(p); }).toList();
        selected.clear();
        selected.addAll(manager.getEnabledIds().stream().filter(id -> { var p = manager.getProfile(id); return p == null || !isTexturePack(p); }).toList());
        selected.addAll(wanted);
        apply();
        Kx.toast("Switched to " + group.name());
    }
}
