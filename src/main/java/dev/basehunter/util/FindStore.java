package dev.basehunter.util;

import dev.basehunter.BaseHunter;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Shared state between Base Hunter modules: every base find, plus simple session stats.
 * Finds are appended to .minecraft/basehunter/&lt;server&gt;/finds.csv
 */
public final class FindStore {
    public record Find(String type, String dimension, int x, int y, int z, int score, String details, long time) {
        public double distanceTo(double px, double pz) {
            return Math.hypot(x - px, z - pz);
        }
    }

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public static final List<Find> FINDS = new CopyOnWriteArrayList<>();
    private static final List<Consumer<Find>> LISTENERS = new CopyOnWriteArrayList<>();

    public static int chunksScanned;
    public static int newChunks, oldChunks, oldGenChunks;
    public static int playersSeen, signsLogged;

    private FindStore() {}

    public static void onFind(Consumer<Find> listener) {
        LISTENERS.add(listener);
    }

    public static void add(Find find) {
        ensureLoaded();
        FINDS.add(find);
        saveFinds();
        appendLine("finds.csv", "time,type,dimension,x,y,z,score,details",
            String.join(",", now(), find.type(), find.dimension(),
                String.valueOf(find.x()), String.valueOf(find.y()), String.valueOf(find.z()),
                String.valueOf(find.score()), csv(find.details())));
        for (Consumer<Find> l : LISTENERS) {
            try {
                l.accept(find);
            } catch (Exception e) {
                BaseHunter.LOG.error("Find listener failed", e);
            }
        }
    }

    /** Swaps an existing find for an updated one (bigger score / better centre). Logged to disk only when asked. */
    public static void replace(Find old, Find updated, boolean log) {
        int i = FINDS.indexOf(old);
        if (i >= 0) FINDS.set(i, updated);
        else FINDS.add(updated);
        saveFinds();
        if (log) appendLine("finds.csv", "time,type,dimension,x,y,z,score,details",
            String.join(",", now(), updated.type() + " (updated)", updated.dimension(),
                String.valueOf(updated.x()), String.valueOf(updated.y()), String.valueOf(updated.z()),
                String.valueOf(updated.score()), csv(updated.details())));
    }

    public static void remove(Find f) {
        if (FINDS.remove(f)) saveFinds();
    }

    public static Optional<Find> nearest(double px, double pz) {
        return FINDS.stream().min(Comparator.comparingDouble(f -> f.distanceTo(px, pz)));
    }

    public static void clear() {
        FINDS.clear();
        saveFinds();
    }

    // ---- Saving finds between sessions (finds.db, rewritten on every change) ----

    private static String loadedFor;

    /** Loads this server's saved finds and marks the first time it's called in a world. */
    public static synchronized void ensureLoaded() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        String w = worldName();
        if (w.equals(loadedFor)) return;
        loadedFor = w;
        FINDS.clear();
        Path folder;
        try { folder = folder(); } catch (Exception e) { return; }
        Path p = folder.resolve("finds.db");
        if (Files.exists(p)) {
            try {
                for (String line : Files.readAllLines(p, StandardCharsets.UTF_8)) {
                    String[] f = line.split("\\|", -1);
                    if (f.length < 8) continue;
                    try {
                        FINDS.add(new Find(f[0], f[1], Integer.parseInt(f[2]), Integer.parseInt(f[3]), Integer.parseInt(f[4]),
                            Integer.parseInt(f[5]), f[6], Long.parseLong(f[7])));
                    } catch (Exception ignored) {
                    }
                }
            } catch (IOException e) {
                BaseHunter.LOG.error("Failed reading finds.db", e);
            }
        }
        BaseMarks.load(folder);
    }

    private static void saveFinds() {
        if (loadedFor == null) return; // never overwrite the file before it was read
        List<String> lines = new ArrayList<>();
        for (Find f : FINDS) lines.add(String.join("|", BaseMarks.clean(f.type()), f.dimension(), String.valueOf(f.x()), String.valueOf(f.y()),
            String.valueOf(f.z()), String.valueOf(f.score()), BaseMarks.clean(f.details()), String.valueOf(f.time())));
        writeWhole("finds.db", lines);
    }

    /** Replaces a whole file in this server's folder, on the writer thread. */
    static void writeWhole(String file, List<String> lines) {
        Path path;
        try { path = folder().resolve(file); } catch (Exception e) { return; }
        WRITER.execute(() -> {
            try { BaseMarks.atomicWrite(path, lines); }
            catch (IOException e) { BaseHunter.LOG.error("Failed writing " + file, e); }
        });
    }

    public static void resetSession() {
        chunksScanned = newChunks = oldChunks = oldGenChunks = 0;
    }

    public static String now() {
        return LocalDateTime.now().format(TS);
    }

    public static String csv(String s) {
        if (s == null) return "";
        String cleaned = s.replace("\"", "'").replace("\n", " ").replace("\r", " ");
        return "\"" + cleaned + "\"";
    }

    public static Path folder() {
        return FabricLoader.getInstance().getGameDir().resolve("basehunter").resolve(worldName());
    }

    public static String worldName() {
        Minecraft mc = Minecraft.getInstance();
        try {
            if (mc.getSingleplayerServer() != null) return "singleplayer-" + mc.getSingleplayerServer().getWorldData().getLevelName().replaceAll("[^A-Za-z0-9._-]", "_");
            if (mc.getCurrentServer() != null) return mc.getCurrentServer().ip.replace(':', '_').replaceAll("[^A-Za-z0-9._-]", "_");
        } catch (Exception ignored) {
        }
        return "unknown";
    }

    /** Appends a line to a file in this server's folder, writing a header first if the file is new. */
    private static final java.util.concurrent.ExecutorService WRITER = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "BaseHunter-FileWriter");
        t.setDaemon(true);
        return t;
    });

    /** Queues the write on a background thread so busy areas never stall the game. */
    public static void appendLine(String file, String header, String line) {
        Path path;
        try { path = folder().resolve(file); } catch (Exception e) { return; }
        WRITER.execute(() -> write(path, file, header, line));
    }

    private static void write(Path path, String file, String header, String line) {
        try {
            Files.createDirectories(path.getParent());
            List<String> lines = new ArrayList<>(2);
            if (!Files.exists(path) && header != null) lines.add(header);
            lines.add(line);
            Files.write(path, lines, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            BaseHunter.LOG.error("Failed writing " + file, e);
        }
    }
}
