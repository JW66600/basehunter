package dev.basehunter.util;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.util.Util;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;

/**
 * Downloads the newest release into the mods folder and swaps it in when the game closes.
 * The new jar waits as "basehunter-X.jar.pending" (Fabric ignores it) until Minecraft exits;
 * then the old jar is removed and the new one renamed, so there are never two copies loaded.
 * If the swap can't finish (for example the game was killed), it is tried again next time.
 */
public final class Updater {
    private Updater() {}

    public enum Stage { Idle, Downloading, Ready, Failed }
    private static volatile Stage stage = Stage.Idle;
    private static volatile float progress;
    private static volatile String error = "";
    private static volatile Path pending, target, oldJar;
    private static boolean hookAdded;

    public static Stage stage() { return stage; }
    public static float progress() { return progress; }
    public static String error() { return error; }

    /** The jar this mod was loaded from, or null when running from a dev folder. */
    public static Path ownJar() {
        try {
            var paths = FabricLoader.getInstance().getModContainer("basehunter").orElseThrow().getOrigin().getPaths();
            if (paths.size() != 1) return null;
            Path p = paths.get(0);
            return Files.isRegularFile(p) && p.getFileName().toString().endsWith(".jar") ? p : null;
        } catch (Exception e) {
            return null;
        }
    }

    public static boolean canInstall() { return ownJar() != null && UpdateChecker.jarUrl() != null; }

    public static void start() {
        if (stage == Stage.Downloading || stage == Stage.Ready) return;
        Path jar = ownJar();
        if (jar == null || UpdateChecker.jarUrl() == null) { fail("Can't update automatically here. Use the download page."); return; }
        stage = Stage.Downloading;
        progress = 0;
        Thread t = new Thread(() -> download(jar), "BaseHunter-Updater");
        t.setDaemon(true);
        t.start();
    }

    private static void fail(String msg) { error = msg; stage = Stage.Failed; }

    private static void download(Path jar) {
        String url = UpdateChecker.jarUrl();
        String name = url.substring(url.lastIndexOf('/') + 1);
        Path mods = jar.getParent();
        Path tmp = mods.resolve(name + ".download");
        try {
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NORMAL).build();
            HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofMinutes(2)).header("User-Agent", "BaseHunter-Updater").build();
            HttpResponse<InputStream> res = client.send(req, HttpResponse.BodyHandlers.ofInputStream());
            if (res.statusCode() != 200) { fail("Download failed (HTTP " + res.statusCode() + ")."); return; }
            long total = res.headers().firstValueAsLong("content-length").orElse(UpdateChecker.jarSize());
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            long read = 0;
            try (InputStream in = res.body(); OutputStream out = Files.newOutputStream(tmp)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    sha.update(buf, 0, n);
                    read += n;
                    if (total > 0) progress = Math.min(1f, read / (float) total);
                }
            }
            String digest = UpdateChecker.jarDigest();
            if (digest != null && digest.startsWith("sha256:")
                && !digest.substring(7).equalsIgnoreCase(HexFormat.of().formatHex(sha.digest()))) {
                Files.deleteIfExists(tmp);
                fail("The download was damaged (checksum didn't match). Try again.");
                return;
            }
            byte[] head = new byte[2];
            try (InputStream in = Files.newInputStream(tmp)) { in.read(head); }
            if (read < 1000 || head[0] != 'P' || head[1] != 'K') { Files.deleteIfExists(tmp); fail("The download wasn't a mod file. Try again."); return; }

            Path finalJar = mods.resolve(name);
            if (finalJar.equals(jar)) { Files.deleteIfExists(tmp); fail("You already have this version."); return; }
            Path pend = mods.resolve(name + ".pending");
            Files.move(tmp, pend, StandardCopyOption.REPLACE_EXISTING);
            schedule(jar, pend, finalJar);
            progress = 1;
            stage = Stage.Ready;
        } catch (Exception e) {
            try { Files.deleteIfExists(tmp); } catch (Exception ignored) {}
            fail("Download failed: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
        }
    }

    /** Downloads synchronously as if fakeJar were the installed copy. Used by the in-game test. */
    public static void testInstall(Path fakeJar) { stage = Stage.Downloading; download(fakeJar); }

    /** Runs the swap when the game closes. */
    private static synchronized void schedule(Path old, Path pend, Path finalJar) {
        oldJar = old.toAbsolutePath(); pending = pend.toAbsolutePath(); target = finalJar.toAbsolutePath();
        if (hookAdded) return;
        hookAdded = true;
        Runtime.getRuntime().addShutdownHook(new Thread(Updater::swapOnExit, "BaseHunter-UpdateSwap"));
    }

    private static void swapOnExit() {
        if (pending == null || !Files.exists(pending)) return;
        try {
            if (Util.getPlatform() == Util.OS.WINDOWS) {
                // Windows keeps our own jar locked until the JVM is gone, so a tiny script finishes the job.
                Path script = Files.createTempFile("basehunter-update", ".cmd");
                Path log = Path.of(System.getProperty("java.io.tmpdir"), "basehunter-update.log");
                String s = "@echo off\r\n"
                    + "echo %date% %time% updating > \"" + log + "\"\r\n"
                    + "for /l %%i in (1,1,120) do (\r\n"
                    + "  if exist \"" + oldJar + "\" del /f /q \"" + oldJar + "\" >nul 2>&1\r\n"
                    + "  if not exist \"" + oldJar + "\" if exist \"" + pending + "\" move /y \"" + pending + "\" \"" + target + "\" >> \"" + log + "\" 2>&1\r\n"
                    + "  if not exist \"" + oldJar + "\" if not exist \"" + pending + "\" goto done\r\n"
                    + "  ping -n 2 127.0.0.1 >nul\r\n"
                    + ")\r\n"
                    + "echo gave up >> \"" + log + "\"\r\n"
                    + "exit /b 1\r\n"
                    + ":done\r\n"
                    + "echo done >> \"" + log + "\"\r\n"
                    + "del \"%~f0\"\r\n";
                Files.writeString(script, s, StandardCharsets.US_ASCII);
                // Started through WMI so it isn't closed together with the game's process tree.
                String cmd = "cmd.exe /c \"" + script + "\"";
                Process p = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-Command",
                    "Invoke-CimMethod -ClassName Win32_Process -MethodName Create -Arguments @{CommandLine='" + cmd.replace("'", "''") + "'} | Out-Null")
                    .redirectErrorStream(true).start();
                if (!p.waitFor(15, java.util.concurrent.TimeUnit.SECONDS) || p.exitValue() != 0) {
                    p.destroy();
                    new ProcessBuilder("cmd.exe", "/c", "start", "\"\"", "/min", "cmd.exe", "/c", script.toString()).start();
                }
            } else {
                Files.deleteIfExists(oldJar);
                Files.move(pending, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception ignored) {
        }
    }

    /** At startup: if an earlier update didn't finish swapping, set it up again for this exit. */
    public static void resumePending() {
        Path jar = ownJar();
        if (jar == null) return;
        try (var files = Files.list(jar.getParent())) {
            for (Path p : (Iterable<Path>) files::iterator) {
                String n = p.getFileName().toString();
                if (!n.startsWith("basehunter") || !n.endsWith(".jar.pending")) continue;
                Path finalJar = p.resolveSibling(n.substring(0, n.length() - ".pending".length()));
                if (finalJar.equals(jar)) { Files.deleteIfExists(p); continue; }
                schedule(jar, p, finalJar);
                stage = Stage.Ready;
            }
        } catch (Exception ignored) {
        }
    }
}
