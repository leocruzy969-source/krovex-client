package com.krovex.launcher.ui;

import com.krovex.theme.json.Json;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Base64;

/**
 * The Windows File Explorer "choose a folder" window (the system's own IFileOpenDialog in folder mode) with its confirm
 * button at the bottom labelled "Done". It is opened through a hidden PowerShell that compiles a few lines of C# to reach the
 * Windows COM dialog (the stock .NET folder dialog cannot rename its button). Blocks until the player presses the button or
 * cancels, so call it from a background thread.
 */
public final class FolderPicker {
    private static final String SCRIPT = """
            $ErrorActionPreference = 'Stop'
            $ProgressPreference = 'SilentlyContinue'
            [Console]::OutputEncoding = [System.Text.UTF8Encoding]::new($false)
            Add-Type -AssemblyName System.Windows.Forms
            Add-Type -TypeDefinition @'
            using System;
            using System.Runtime.InteropServices;
            public static class KrovexFolderPicker {
                [ComImport, Guid("DC1C5A9C-E88A-4dde-A5A1-60F82A20AEF7")] class FileOpenDialogCoClass { }
                [ComImport, Guid("42f85136-db7e-439c-85f1-e4075d135fc8"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
                interface IFileDialog {
                    [PreserveSig] int Show(IntPtr parent);
                    void SetFileTypes(uint cFileTypes, IntPtr rgFilterSpec);
                    void SetFileTypeIndex(uint iFileType);
                    void GetFileTypeIndex(out uint piFileType);
                    void Advise(IntPtr pfde, out uint pdwCookie);
                    void Unadvise(uint dwCookie);
                    void SetOptions(uint fos);
                    void GetOptions(out uint pfos);
                    void SetDefaultFolder(IShellItem psi);
                    void SetFolder(IShellItem psi);
                    void GetFolder(out IShellItem ppsi);
                    void GetCurrentSelection(out IShellItem ppsi);
                    void SetFileName([MarshalAs(UnmanagedType.LPWStr)] string pszName);
                    void GetFileName([MarshalAs(UnmanagedType.LPWStr)] out string pszName);
                    void SetTitle([MarshalAs(UnmanagedType.LPWStr)] string pszTitle);
                    void SetOkButtonLabel([MarshalAs(UnmanagedType.LPWStr)] string pszText);
                    void SetFileNameLabel([MarshalAs(UnmanagedType.LPWStr)] string pszLabel);
                    void GetResult(out IShellItem ppsi);
                    void AddPlace(IShellItem psi, int fdap);
                    void SetDefaultExtension([MarshalAs(UnmanagedType.LPWStr)] string pszDefaultExtension);
                    void Close(int hr);
                    void SetClientGuid(ref Guid guid);
                    void ClearClientData();
                    void SetFilter(IntPtr pFilter);
                }
                [ComImport, Guid("43826d1e-e718-42ee-bc55-a1e261c37bfe"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
                interface IShellItem {
                    void BindToHandler(IntPtr pbc, ref Guid bhid, ref Guid riid, out IntPtr ppv);
                    void GetParent(out IShellItem ppsi);
                    void GetDisplayName(uint sigdnName, [MarshalAs(UnmanagedType.LPWStr)] out string ppszName);
                    void GetAttributes(uint sfgaoMask, out uint psfgaoAttribs);
                    void Compare(IShellItem psi, uint hint, out int piOrder);
                }
                [DllImport("shell32.dll", CharSet = CharSet.Unicode, PreserveSig = false)]
                static extern void SHCreateItemFromParsingName(string path, IntPtr pbc, ref Guid riid, out IShellItem item);
                public static string Pick(string title, string start, string ok, IntPtr owner) {
                    IFileDialog dialog = (IFileDialog)new FileOpenDialogCoClass();
                    uint options;
                    dialog.GetOptions(out options);
                    dialog.SetOptions(options | 0x20u | 0x40u | 0x800u);
                    dialog.SetTitle(title);
                    dialog.SetOkButtonLabel(ok);
                    if (!string.IsNullOrEmpty(start) && System.IO.Directory.Exists(start)) {
                        Guid iid = new Guid("43826d1e-e718-42ee-bc55-a1e261c37bfe");
                        IShellItem folder;
                        SHCreateItemFromParsingName(start, IntPtr.Zero, ref iid, out folder);
                        dialog.SetFolder(folder);
                    }
                    if (dialog.Show(owner) != 0) return "";
                    IShellItem item;
                    dialog.GetResult(out item);
                    string path;
                    item.GetDisplayName(0x80058000u, out path);
                    return path;
                }
            }
            '@
            $owner = [System.Windows.Forms.Form]::new()
            $owner.TopMost = $true
            $owner.ShowInTaskbar = $false
            $owner.Opacity = 0
            $owner.StartPosition = 'CenterScreen'
            $owner.Width = 1
            $owner.Height = 1
            $owner.Show()
            [Console]::WriteLine("KROVEX_PICKER_READY")
            $chosen = [KrovexFolderPicker]::Pick($env:KROVEX_PICKER_TITLE, $env:KROVEX_PICKER_DIR, $env:KROVEX_PICKER_OK, $owner.Handle)
            $owner.Close()
            ConvertTo-Json -InputObject $chosen -Compress
            """;

    private FolderPicker() {}

    /** The chosen folder, or null if the player cancelled. Throws if the Windows window could not be opened. */
    public static Path pick(String title, Path startFolder, String okLabel) throws IOException, InterruptedException {
        if (!System.getProperty("os.name", "").startsWith("Windows")) throw new IOException("Not Windows");
        String systemRoot = System.getenv("SystemRoot");
        String executable = systemRoot == null || systemRoot.isBlank() ? "powershell.exe"
                : Path.of(systemRoot, "System32", "WindowsPowerShell", "v1.0", "powershell.exe").toString();
        String encoded = Base64.getEncoder().encodeToString(SCRIPT.getBytes(StandardCharsets.UTF_16LE));
        ProcessBuilder builder = new ProcessBuilder(executable, "-NoProfile", "-NonInteractive", "-STA",
                "-WindowStyle", "Hidden", "-EncodedCommand", encoded);
        builder.environment().put("KROVEX_PICKER_TITLE", title);
        builder.environment().put("KROVEX_PICKER_DIR", startFolder == null ? "" : startFolder.toString());
        builder.environment().put("KROVEX_PICKER_OK", okLabel);
        Process process = builder.redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try {
            String output;
            try (var reader = process.inputReader(StandardCharsets.UTF_8)) {
                var ready = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                    try { return reader.readLine(); }
                    catch (IOException error) { return null; }
                });
                try {
                    if (!"KROVEX_PICKER_READY".equals(ready.get(20, java.util.concurrent.TimeUnit.SECONDS))) {
                        throw new IOException("The Windows folder window did not initialize.");
                    }
                } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException error) {
                    process.destroyForcibly();
                    throw new IOException("The Windows folder window did not initialize.", error);
                }
                StringBuilder response = new StringBuilder();
                for (String line; (line = reader.readLine()) != null;) response.append(line);
                output = response.toString().strip();
            }
            if (process.waitFor() != 0) throw new IOException("The Windows folder window failed.");
            if (output.startsWith("﻿")) output = output.substring(1);
            if (!(Json.parse(output) instanceof String chosen)) throw new IOException("The Windows folder window returned an unexpected answer.");
            return chosen.isBlank() ? null : Path.of(chosen);
        } finally {
            if (process.isAlive()) process.destroy();
        }
    }
}
