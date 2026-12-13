package dev.basehunter.util;

import dev.basehunter.BaseHunter;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Remembers every chunk you've loaded on a server, per dimension, with what Chunk Tracker found there
 * (new / old / old generation / recent activity), plus the path you travelled. Saved to
 * .minecraft/basehunter/&lt;server&gt;/map/&lt;dimension&gt;.bin so the Base Map shows your whole search history.
 */
public final class ChunkHistory {
    public static final byte SEEN = 1, NEW = 2, OLD = 4, OLD_GEN = 8, ACTIVITY = 16;
    private static final int MAGIC = 0x42484D50, VERSION = 1, MAX_PATH = 50_000;

    private static final Map<Long, Byte> chunks = new ConcurrentHashMap<>();
    private static final List<int[]> path = new ArrayList<>();
    private static String key;
    private static Path file;
    private static volatile boolean dirty;

    private ChunkHistory() {}

    public static Map<Long, Byte> chunks() { return chunks; }

    public static List<int[]> path() { synchronized (path) { return new ArrayList<>(path); } }

    public static String currentKey() { return key; }

    public static void mark(long chunk, byte flags) {
        Byte old = chunks.get(chunk);
        byte n = (byte) ((old == null ? 0 : old) | flags);
        if (old == null || old != n) { chunks.put(chunk, n); dirty = true; }
    }

    public static void addPathPoint(int x, int z) {
        synchronized (path) {
            if (!path.isEmpty()) {
                int[] last = path.get(path.size() - 1);
                if (Math.abs(last[0] - x) + Math.abs(last[1] - z) < 8) return;
            }
            path.add(new int[]{x, z});
            if (path.size() > MAX_PATH) path.subList(0, path.size() - MAX_PATH).clear();
        }
        dirty = true;
    }

    /** Switches to another server/dimension, saving the current one first. */
    public static synchronized void use(String world, String dimension) {
        String k = world + "/" + dimension;
        if (k.equals(key)) return;
        save();
        chunks.clear();
        synchronized (path) { path.clear(); }
        key = k;
        file = FindStore.folder().resolve("map").resolve(dimension.replaceAll("[^A-Za-z0-9._-]", "_") + ".bin");
        load();
    }

    public static synchronized void clearCurrent() {
        chunks.clear();
        synchronized (path) { path.clear(); }
        dirty = true;
        save();
    }

    private static void load() {
        if (file == null || !Files.exists(file)) return;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file))))) {
            if (in.readInt() != MAGIC) return;
            in.readInt();
            int n = in.readInt();
            for (int i = 0; i < n; i++) chunks.put(in.readLong(), in.readByte());
            int p = in.readInt();
            synchronized (path) { for (int i = 0; i < p; i++) path.add(new int[]{in.readInt(), in.readInt()}); }
            BaseHunter.LOG.info("Loaded {} explored chunks for {}", n, key);
        } catch (Exception e) {
            BaseHunter.LOG.warn("Couldn't read chunk history {}", file, e);
        }
        dirty = false;
    }

    public static synchronized void save() {
        if (!dirty || file == null) return;
        dirty = false;
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(tmp))))) {
                out.writeInt(MAGIC);
                out.writeInt(VERSION);
                Map<Long, Byte> snap = Map.copyOf(chunks);
                out.writeInt(snap.size());
                for (var e : snap.entrySet()) { out.writeLong(e.getKey()); out.writeByte(e.getValue()); }
                List<int[]> p = path();
                out.writeInt(p.size());
                for (int[] pt : p) { out.writeInt(pt[0]); out.writeInt(pt[1]); }
            }
            Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            BaseHunter.LOG.warn("Couldn't save chunk history", e);
        }
    }
}
