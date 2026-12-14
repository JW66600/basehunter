package dev.basehunter.util;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/** Asks GitHub for the latest release once per game session and tells you when there is a newer version. */
public final class UpdateChecker {
    private UpdateChecker() {}

    public static final String REPO = "JW66600/basehunter";
    public static final String RELEASES = "https://github.com/" + REPO + "/releases/latest";

    private enum State { Idle, Checking, UpToDate, Available, Failed }
    private static volatile State state = State.Idle;
    private static volatile String latest, downloadUrl = RELEASES, jarUrl, jarDigest, notes = "";
    private static volatile long jarSize;
    private static volatile boolean announced;

    public static String currentVersion() {
        return FabricLoader.getInstance().getModContainer("basehunter")
            .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("dev");
    }

    public static boolean updateAvailable() { return state == State.Available; }

    /** Short label for the menu's top bar, or null when there is nothing to show. */
    public static String statusShort() {
        if (Updater.stage() == Updater.Stage.Ready) return "↻ Restart to update";
        return switch (state) {
            case Available -> "↑ Update v" + latest;
            case UpToDate -> "✓ Up to date";
            case Checking -> "Checking...";
            default -> null;
        };
    }

    public static void checkAsync() {
        if (state != State.Idle && state != State.Failed) return;
        state = State.Checking;
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NORMAL).build();
        HttpRequest req = HttpRequest.newBuilder(URI.create("https://api.github.com/repos/" + REPO + "/releases/latest"))
            .timeout(Duration.ofSeconds(10))
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "BaseHunter-UpdateChecker")
            .build();
        client.sendAsync(req, HttpResponse.BodyHandlers.ofString()).whenComplete((res, err) -> {
            try {
                if (err != null || res.statusCode() != 200) { state = State.Failed; return; }
                JsonObject o = JsonParser.parseString(res.body()).getAsJsonObject();
                String tag = o.get("tag_name").getAsString().replaceFirst("^[vV]", "");
                latest = tag;
                if (o.has("html_url")) downloadUrl = o.get("html_url").getAsString();
                if (o.has("body") && !o.get("body").isJsonNull()) notes = o.get("body").getAsString();
                if (o.has("assets")) for (var el : o.getAsJsonArray("assets")) {
                    JsonObject a = el.getAsJsonObject();
                    String name = a.get("name").getAsString();
                    if (!name.endsWith(".jar") || name.contains("sources")) continue;
                    jarUrl = a.get("browser_download_url").getAsString();
                    jarSize = a.has("size") ? a.get("size").getAsLong() : 0;
                    jarDigest = a.has("digest") && !a.get("digest").isJsonNull() ? a.get("digest").getAsString() : null;
                    break;
                }
                state = newer(tag, currentVersion()) ? State.Available : State.UpToDate;
                if (state == State.Available && !announced) {
                    announced = true;
                    Minecraft.getInstance().execute(() -> {
                        if (Minecraft.getInstance().player != null)
                            ChatUtils.info("Base Hunter (highlight)v%s(default) is out (you have v%s). Open the menu or type (highlight).update(default) to install it.", tag, currentVersion());
                    });
                }
            } catch (Exception e) {
                state = State.Failed;
            }
        });
    }

    public static String latest() { return latest; }
    public static String jarUrl() { return jarUrl; }
    public static String jarDigest() { return jarDigest; }
    public static long jarSize() { return jarSize; }
    public static String notes() { return notes; }

    public static void openDownloadPage() {
        Util.getPlatform().openUri(downloadUrl);
    }

    /** True if version a is newer than b (numeric parts compared in order). */
    static boolean newer(String a, String b) {
        String[] x = a.split("[.\\-+]"), y = b.split("[.\\-+]");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? num(x[i]) : 0, q = i < y.length ? num(y[i]) : 0;
            if (p != q) return p > q;
        }
        return false;
    }

    private static int num(String s) {
        try { return Integer.parseInt(s.replaceAll("\\D", "")); } catch (NumberFormatException e) { return 0; }
    }
}
