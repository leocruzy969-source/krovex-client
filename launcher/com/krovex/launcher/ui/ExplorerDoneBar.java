package com.krovex.launcher.ui;

import java.awt.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import javax.swing.*;

/**
 * Uses the normal File Explorer window as the folder chooser. A hidden PowerShell opens Explorer on the start folder and
 * keeps reporting where that window is and which folder it shows; this class docks a "Done" bar along the bottom of that
 * Explorer window (it follows the window when it moves or resizes). Pressing Done reports the folder the window is showing.
 * Closing the Explorer window cancels. If Explorer's window cannot be tracked, {@link Listener#unavailable()} is called.
 */
public final class ExplorerDoneBar {
    public interface Listener {
        void done(Path folder);
        void cancelled();
        void unavailable();
    }

    private static final int BAR_HEIGHT = 46;

    private static final String SCRIPT = """
            $ErrorActionPreference = 'SilentlyContinue'
            [Console]::OutputEncoding = [System.Text.UTF8Encoding]::new($false)
            Add-Type -TypeDefinition @'
            using System;
            using System.Runtime.InteropServices;
            public static class KrovexWin {
                [DllImport("user32.dll")] public static extern bool SetProcessDPIAware();
                [DllImport("user32.dll")] static extern bool IsIconic(IntPtr h);
                [DllImport("user32.dll")] static extern bool IsWindowVisible(IntPtr h);
                [DllImport("dwmapi.dll")] static extern int DwmGetWindowAttribute(IntPtr hwnd, int attr, out RECT rect, int size);
                public struct RECT { public int L, T, R, B; }
                public static string Rect(long hwnd) {
                    RECT r;
                    IntPtr h = new IntPtr(hwnd);
                    if (DwmGetWindowAttribute(h, 9, out r, Marshal.SizeOf(typeof(RECT))) != 0) return "";
                    return r.L + "," + r.T + "," + r.R + "," + r.B + "," + (IsIconic(h) ? 1 : 0) + "," + (IsWindowVisible(h) ? 1 : 0);
                }
            }
            '@
            [void][KrovexWin]::SetProcessDPIAware()
            $shell = New-Object -ComObject Shell.Application
            function Snapshot {
                $found = @()
                foreach ($w in $shell.Windows()) { try { $p = $w.Document.Folder.Self.Path; if ($p) { $found += ([string]$w.HWND + '|' + $p) } } catch { } }
                return $found
            }
            $start = $env:KROVEX_START
            $before = Snapshot
            Start-Process -FilePath 'explorer.exe' -ArgumentList ('"' + $start + '"')
            $hwnd = $null
            for ($i = 0; $i -lt 14 -and -not $hwnd; $i++) {
                Start-Sleep -Milliseconds 350
                foreach ($e in (Snapshot)) { if ($before -notcontains $e) { $hwnd = $e.Split('|')[0]; break } }
            }
            if (-not $hwnd) {
                foreach ($e in $before) { if ($e.Substring($e.IndexOf('|') + 1) -eq $start) { $hwnd = $e.Split('|')[0]; break } }
            }
            if (-not $hwnd) { [Console]::WriteLine('NOWINDOW'); exit }
            [Console]::WriteLine('OPENED|' + $hwnd)
            $seen = @{}
            $current = $start
            while ($true) {
                $paths = @()
                $alive = $false
                foreach ($w in $shell.Windows()) {
                    try { if ([string]$w.HWND -eq $hwnd) { $alive = $true; $p = $w.Document.Folder.Self.Path; if ($p) { $paths += $p } } } catch { }
                }
                if (-not $alive) { [Console]::WriteLine('CLOSED'); break }
                $fresh = $paths | Where-Object { -not $seen.ContainsKey($_) }
                foreach ($p in $paths) { $seen[$p] = $true }
                if ($fresh) { $current = @($fresh)[0] } elseif ($paths -and ($paths -notcontains $current)) { $current = $paths[0] }
                [Console]::WriteLine('STATE|' + [KrovexWin]::Rect([long]$hwnd) + '|' + $current)
                Start-Sleep -Milliseconds 250
            }
            """;

    private final Listener listener;
    private final Process process;
    private JWindow bar;
    private JLabel pathLabel;
    private volatile String path = "";
    private volatile String window = "";
    private volatile boolean finished;

    private ExplorerDoneBar(Path startFolder, Listener listener) throws IOException {
        this.listener = listener;
        this.path = startFolder.toString();
        String systemRoot = System.getenv("SystemRoot");
        String executable = systemRoot == null || systemRoot.isBlank() ? "powershell.exe"
                : Path.of(systemRoot, "System32", "WindowsPowerShell", "v1.0", "powershell.exe").toString();
        String encoded = Base64.getEncoder().encodeToString(SCRIPT.getBytes(StandardCharsets.UTF_16LE));
        ProcessBuilder builder = new ProcessBuilder(executable, "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-EncodedCommand", encoded);
        builder.environment().put("KROVEX_START", startFolder.toString());
        process = builder.redirectError(ProcessBuilder.Redirect.DISCARD).start();
        Thread reader = new Thread(this::read, "krovex-explorer-bar");
        reader.setDaemon(true);
        reader.start();
    }

    /** Opens Explorer and docks the Done bar to it. Returns right away; the listener is told what happens (on the UI thread). */
    public static ExplorerDoneBar start(Path startFolder, Listener listener) {
        try {
            return new ExplorerDoneBar(startFolder, listener);
        } catch (IOException error) {
            SwingUtilities.invokeLater(listener::unavailable);
            return null;
        }
    }

    /** Presses Done (for tests). */
    public void pressDone() { SwingUtilities.invokeLater(this::done); }

    /** Where the bar is on screen right now (for tests), or null. */
    public Rectangle debugBounds() { return bar == null || !bar.isVisible() ? null : bar.getBounds(); }

    /** Stops tracking and removes the bar (the Explorer window itself is left open). */
    public void close() {
        finish();
    }

    private void read() {
        try (var in = process.inputReader(StandardCharsets.UTF_8)) {
            for (String line; (line = in.readLine()) != null && !finished;) {
                line = line.strip();
                if (line.startsWith("﻿")) line = line.substring(1);
                if (line.startsWith("OPENED")) {
                    int bar = line.indexOf('|');
                    if (bar > 0) window = line.substring(bar + 1);
                    SwingUtilities.invokeLater(this::build);
                }
                else if (line.equals("NOWINDOW")) { end(false); return; }
                else if (line.equals("CLOSED")) { end(true); return; }
                else if (line.startsWith("STATE|")) {
                    String[] parts = line.split("\\|", 3);
                    if (parts.length == 3) {
                        if (!parts[2].isBlank()) path = parts[2];
                        String bounds = parts[1];
                        SwingUtilities.invokeLater(() -> place(bounds));
                    }
                }
            }
        } catch (IOException ignored) {
            // the helper ended
        }
        if (!finished) end(false);
    }

    private void end(boolean cancelled) {
        if (finished) return;
        finish();
        SwingUtilities.invokeLater(cancelled ? listener::cancelled : listener::unavailable);
    }

    private synchronized void finish() {
        finished = true;
        if (process.isAlive()) process.destroyForcibly();
        SwingUtilities.invokeLater(() -> { if (bar != null) { bar.setVisible(false); bar.dispose(); bar = null; } });
    }

    // ------------------------------------------------------------------ the bar

    private void build() {
        if (finished || bar != null) return;
        bar = new JWindow();
        bar.setAlwaysOnTop(true);
        bar.setFocusableWindowState(false);
        JPanel content = new JPanel(new BorderLayout(14, 0)) {
            /** Dark glass (the launcher's popup look): purple gradient, light hairline on top, a thin accent line under it. */
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                int w = getWidth(), h = getHeight();
                g.setPaint(new GradientPaint(0, 0, Glass.c(0xFF28125A), w * .35f, h, Glass.c(0xFF160934)));
                g.fillRect(0, 0, w, h);
                g.setPaint(new GradientPaint(0, 0, Glass.c(0x1FFFFFFF), 0, h, Glass.c(0x05FFFFFF)));
                g.fillRect(0, 0, w, h);
                g.setPaint(new GradientPaint(0, 0, Glass.c(0x00C4B5FD), w / 2f, 0, Glass.c(0xCCC4B5FD), true));
                g.fillRect(0, 0, w, 2);
                g.setColor(Glass.c(0x33FFFFFF));
                g.fillRect(0, 2, w, 1);
                g.dispose();
            }
        };
        content.setOpaque(true);
        content.setBorder(BorderFactory.createEmptyBorder(6, 14, 6, 10));
        pathLabel = new JLabel();
        pathLabel.putClientProperty("html.disable", true);
        pathLabel.setForeground(Glass.ink());
        pathLabel.setFont(Glass.body(true, 14));
        pathLabel.setIcon(MockupChrome.icon("brand", 20));
        pathLabel.setIconTextGap(10);
        pathLabel.setMinimumSize(new Dimension(0, 0));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        JButton cancel = LauncherStyle.button("Cancel", false, () -> { finish(); listener.cancelled(); });
        JButton done = LauncherStyle.button("Done", true, this::done);
        for (JButton button : new JButton[] {cancel, done}) {
            button.setFont(Glass.body(true, 13));
            button.setBorder(BorderFactory.createEmptyBorder(0, 18, 0, 18));
            button.setPreferredSize(new Dimension(Math.max(button == done ? 96 : 86, button.getPreferredSize().width), BAR_HEIGHT - 14));
        }
        buttons.add(cancel);
        buttons.add(done);
        JPanel buttonsHolder = new JPanel(new GridBagLayout());      // centres the buttons vertically in the bar
        buttonsHolder.setOpaque(false);
        buttonsHolder.add(buttons);
        content.add(pathLabel);
        content.add(buttonsHolder, BorderLayout.EAST);
        bar.setContentPane(content);
        bar.setSize(600, BAR_HEIGHT);
        bar.setVisible(false);
    }

    private void done() {
        Path folder;
        try {
            folder = Path.of(path);
            if (!Files.isDirectory(folder)) folder = null;
        } catch (RuntimeException error) {
            folder = null;
        }
        finish();
        closeExplorer(folder);
        if (folder == null) {
            folder = Path.of(System.getProperty("user.home"), "Downloads");
            if (!Files.isDirectory(folder)) folder = Path.of(System.getProperty("user.home"));
        }
        listener.done(folder);
    }

    /** Pressing Done also closes the Explorer window (only the tab that showed the chosen folder, so other tabs of the player stay). */
    private void closeExplorer(Path chosen) {
        if (window.isBlank() || chosen == null) return;
        String systemRoot = System.getenv("SystemRoot");
        String executable = systemRoot == null || systemRoot.isBlank() ? "powershell.exe"
                : Path.of(systemRoot, "System32", "WindowsPowerShell", "v1.0", "powershell.exe").toString();
        String script = "$ErrorActionPreference = 'SilentlyContinue'; $shell = New-Object -ComObject Shell.Application; "
                + "foreach ($w in $shell.Windows()) { try { if (([string]$w.HWND) -eq $env:KROVEX_HWND -and $w.Document.Folder.Self.Path -eq $env:KROVEX_PATH) { $w.Quit() } } catch { } }";
        String encoded = Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE));
        try {
            ProcessBuilder builder = new ProcessBuilder(executable, "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-EncodedCommand", encoded);
            builder.environment().put("KROVEX_HWND", window);
            builder.environment().put("KROVEX_PATH", chosen.toString());
            builder.redirectError(ProcessBuilder.Redirect.DISCARD).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        } catch (IOException ignored) { }
    }

    /** Puts the bar along the bottom of the Explorer window; hides it while that window is minimized. */
    private void place(String bounds) {
        if (finished || bar == null) return;
        String[] v = bounds.split(",");
        if (v.length < 6) return;
        try {
            int left = Integer.parseInt(v[0]), top = Integer.parseInt(v[1]), right = Integer.parseInt(v[2]), bottom = Integer.parseInt(v[3]);
            boolean minimized = v[4].equals("1"), visible = v[5].equals("1");
            boolean show = visible && !minimized && right - left > 200;
            double scale = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice().getDefaultConfiguration().getDefaultTransform().getScaleX();
            if (show) {
                int x = (int) Math.round(left / scale), width = (int) Math.round((right - left) / scale);
                int y = (int) Math.round(bottom / scale) - BAR_HEIGHT;
                if (bar.getX() != x || bar.getY() != y || bar.getWidth() != width) bar.setBounds(x, y, width, BAR_HEIGHT);
            }
            if (bar.isVisible() != show) { bar.setVisible(show); if (show) bar.toFront(); }
            pathLabel.setText("Go to where you want to save your modpack, then press Done!");
        } catch (NumberFormatException ignored) { }
    }
}
