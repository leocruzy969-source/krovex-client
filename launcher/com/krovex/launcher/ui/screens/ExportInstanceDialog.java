package com.krovex.launcher.ui.screens;

import com.krovex.launcher.model.Installation;
import com.krovex.launcher.modpack.ContentCategory;
import com.krovex.launcher.modpack.KrovexPackExporter;
import com.krovex.launcher.modpack.KrovexSettingsBundle;
import com.krovex.launcher.ui.ExportToast;
import com.krovex.theme.KrovexTheme;
import com.krovex.theme.ThemeStore;
import java.awt.Frame;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.Set;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/**
 * Keeps the old entry point ({@code new ExportInstanceDialog(...).setVisible(true)}, which the instance page calls) but
 * no longer opens a window: the export page appears inside the launcher window, and exporting shows a progress card in
 * the top-right corner while the player lands back on the instance.
 */
public final class ExportInstanceDialog extends JDialog {
    private final Frame ownerFrame;
    private final KrovexTheme theme;
    private final Installation installation;
    private final ThemeStore themeStore;

    public ExportInstanceDialog(Frame owner, KrovexTheme theme, Installation installation, ThemeStore themeStore) {
        super(owner, "Export Modpack", false);
        this.ownerFrame = owner;
        this.theme = theme;
        this.installation = installation;
        this.themeStore = themeStore;
    }

    @Override public void setVisible(boolean visible) {
        if (!visible) { super.setVisible(false); return; }
        ExportModpackPanel panel = new ExportModpackPanel(installation, this::backToInstance, this::start);
        if (!call("setCenter", new Class<?>[] {JComponent.class}, panel)) {
            // not inside the launcher window (should not happen): show the same page in a small window
            setContentPane(panel);
            setSize(560, 640);
            setLocationRelativeTo(ownerFrame);
            super.setVisible(true);
        }
    }

    /** Leaves the export page and goes back to the instance the export was started from. */
    private void backToInstance() {
        if (!call("openInstance", new Class<?>[] {Installation.class}, installation)) dispose();
    }

    private void start(Set<ContentCategory> selected, Set<String> excluded, Path destination) {
        ExportToast toast = ownerFrame instanceof JFrame frame ? ExportToast.show(frame, destination.getFileName().toString()) : null;
        backToInstance();
        KrovexSettingsBundle bundle = selected.contains(ContentCategory.KROVEX_SETTINGS)
                ? KrovexSettingsBundle.themeOnly(themeStore.getActiveTheme()) : null;
        Thread worker = new Thread(() -> {
            try {
                new KrovexPackExporter().export(installation, selected, excluded, bundle, destination,
                        (done, total) -> { if (toast != null) toast.progress(done, total); });
                if (toast != null) toast.finished(destination);
            } catch (Exception error) {
                if (toast != null) toast.failed(error.getMessage());
            }
        }, "krovex-export");
        worker.setDaemon(true);
        worker.start();
    }

    /** MainWindow's page switching is private; this is the one place that reaches it. */
    private boolean call(String method, Class<?>[] parameters, Object argument) {
        try {
            Method target = ownerFrame.getClass().getDeclaredMethod(method, parameters);
            target.setAccessible(true);
            if (SwingUtilities.isEventDispatchThread()) target.invoke(ownerFrame, argument);
            else SwingUtilities.invokeLater(() -> {
                try { target.invoke(ownerFrame, argument); } catch (ReflectiveOperationException ignored) { }
            });
            return true;
        } catch (ReflectiveOperationException | RuntimeException error) {
            return false;
        }
    }
}
