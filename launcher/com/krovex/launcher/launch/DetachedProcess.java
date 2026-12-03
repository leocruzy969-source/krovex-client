package com.krovex.launcher.launch;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Starts the game so it keeps running after the launcher closes.
 *
 * The installed launcher (jpackage exe) runs inside a Windows job object that kills every process in it when the
 * launcher exits, and a normal {@code ProcessBuilder.start()} puts the game in that job too. Windows' WMI
 * (Win32_Process.Create) creates the process on its own, outside the job. It runs javaw.exe (no console window). stdout is not captured this way: the game's own logs/latest.log has everything.
 */
final class DetachedProcess extends Process {
    private final ProcessHandle handle;   // null = the process had already ended when we looked it up
    private final long pid;

    private DetachedProcess(ProcessHandle handle, long pid) { this.handle = handle; this.pid = pid; }

    private CompletableFuture<ProcessHandle> exit() {
        return handle == null ? CompletableFuture.completedFuture(null) : handle.onExit();
    }

    /** Returns the started game, or null when WMI could not start it (the caller then falls back to the normal way). */
    static Process start(ProcessBuilder command) {
        if (!System.getProperty("os.name", "").startsWith("Windows")) return null;
        Path argsFile = null;
        try {
            List<String> args = new java.util.ArrayList<>(command.command());
            if (args.isEmpty()) return null;
            // javaw.exe = same JVM without a console window (java.exe would open an empty console here)
            Path exe = Path.of(args.get(0));
            if (exe.getFileName().toString().equalsIgnoreCase("java.exe")) {
                Path windowless = exe.resolveSibling("javaw.exe");
                if (Files.isRegularFile(windowless)) args.set(0, windowless.toString());
            }
            StringBuilder line = new StringBuilder();
            for (String arg : args) line.append(line.length() == 0 ? "" : " ").append(quote(arg));
            if (line.length() > 32000) return null;
            argsFile = Files.createTempFile("krovex-launch", ".txt");
            Files.writeString(argsFile, line.toString(), StandardCharsets.UTF_8);
            String dir = command.directory() == null ? System.getProperty("user.dir") : command.directory().getAbsolutePath();
            String script = "$ErrorActionPreference='Stop';$ProgressPreference='SilentlyContinue';"
                    + "$cl=[IO.File]::ReadAllText(" + ps(argsFile.toString()) + ");"
                    + "$r=Invoke-CimMethod -ClassName Win32_Process -MethodName Create -Arguments @{CommandLine=$cl;CurrentDirectory="
                    + ps(dir) + "};"
                    + "[Console]::Out.Write(\"KROVEX|$($r.ReturnValue)|$($r.ProcessId)\")";
            String shell = Path.of(System.getenv().getOrDefault("SystemRoot", "C:\\Windows"), "System32", "WindowsPowerShell",
                    "v1.0", "powershell.exe").toString();
            Process ps = new ProcessBuilder(List.of(shell, "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass",
                    "-WindowStyle", "Hidden", "-EncodedCommand",
                    Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE))))
                    .redirectErrorStream(true).start();
            ps.getOutputStream().close();
            CompletableFuture<String> out = CompletableFuture.supplyAsync(() -> {
                try (InputStream in = ps.getInputStream()) { return new String(in.readAllBytes(), StandardCharsets.UTF_8); }
                catch (IOException error) { return ""; }
            });
            if (!ps.waitFor(30, TimeUnit.SECONDS)) { ps.destroyForcibly(); return null; }
            String text = out.get(5, TimeUnit.SECONDS);
            var match = java.util.regex.Pattern.compile("KROVEX\\|(\\d+)\\|(\\d+)").matcher(text);
            if (!match.find() || !match.group(1).equals("0")) return null;
            // From here on the game IS running: never return null, or the caller would start a second copy.
            long pid = Long.parseLong(match.group(2));
            ProcessHandle game = ProcessHandle.of(pid).orElse(null);   // null = it already ended
            note(command, "Minecraft was started outside the launcher (process " + pid
                    + ") so it keeps running when the launcher closes. Game output is in the instance's logs\\latest.log.");
            return new DetachedProcess(game, pid);
        } catch (IOException | RuntimeException | ExecutionException | TimeoutException error) {
            return null;
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            return null;
        } finally {
            if (argsFile != null) try { Files.deleteIfExists(argsFile); } catch (IOException ignored) { }
        }
    }

    private static void note(ProcessBuilder command, String text) {
        try {
            var target = command.redirectOutput();
            if (target.type() == ProcessBuilder.Redirect.Type.WRITE && target.file() != null) {
                Files.writeString(target.file().toPath(), text + System.lineSeparator(), StandardCharsets.UTF_8);
            }
        } catch (IOException | RuntimeException ignored) { }
    }

    /** One argument quoted the way CommandLineToArgvW / the Java launcher read it back. */
    static String quote(String arg) {
        if (!arg.isEmpty() && arg.chars().noneMatch(c -> c == ' ' || c == '\t' || c == '"')) return arg;
        StringBuilder sb = new StringBuilder("\"");
        int slashes = 0;
        for (char c : arg.toCharArray()) {
            if (c == '\\') { slashes++; continue; }
            if (c == '"') { sb.append("\\".repeat(slashes * 2 + 1)).append('"'); slashes = 0; continue; }
            sb.append("\\".repeat(slashes)).append(c);
            slashes = 0;
        }
        return sb.append("\\".repeat(slashes * 2)).append('"').toString();
    }

    private static String ps(String text) { return "'" + text.replace("'", "''") + "'"; }

    @Override public OutputStream getOutputStream() { return OutputStream.nullOutputStream(); }
    @Override public InputStream getInputStream() { return InputStream.nullInputStream(); }
    @Override public InputStream getErrorStream() { return InputStream.nullInputStream(); }

    @Override public int waitFor() throws InterruptedException {
        try { exit().get(); } catch (ExecutionException ignored) { }
        return 0;
    }

    @Override public boolean waitFor(long timeout, TimeUnit unit) throws InterruptedException {
        try { exit().get(timeout, unit); return true; }
        catch (TimeoutException error) { return false; }
        catch (ExecutionException error) { return true; }
    }

    /** The exit code of a process we did not create directly is not available on Windows; 0 once it has ended. */
    @Override public int exitValue() {
        if (isAlive()) throw new IllegalThreadStateException("still running");
        return 0;
    }

    @Override public void destroy() { if (handle != null) handle.destroy(); }
    @Override public Process destroyForcibly() { if (handle != null) handle.destroyForcibly(); return this; }
    @Override public boolean isAlive() { return handle != null && handle.isAlive(); }
    @Override public long pid() { return pid; }
    @Override public ProcessHandle toHandle() { return handle != null ? handle : ProcessHandle.current(); }
    @Override public boolean supportsNormalTermination() { return false; }
    @Override public CompletableFuture<Process> onExit() { return exit().thenApply(h -> this); }
}
