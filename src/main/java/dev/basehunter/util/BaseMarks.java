package dev.basehunter.util;

import dev.basehunter.BaseHunter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Your verdicts on finds: good base, destroyed base, or not a base. Saved per server in marks.db.
 * <ul>
 *   <li>"Not a base" hides the find and stops the base finder from reporting that spot again.</li>
 *   <li>The base finder learns from them: block types that keep showing up in rejected finds count for less,
 *   block types in confirmed bases get their weight back.</li>
 * </ul>
 */
public final class BaseMarks {
    public enum Status {
        GOOD("good base", 0xFF55FF55), DESTROYED("destroyed base", 0xFFFFAA33), NOT_BASE("not a base", 0xFFFF4444);

        public final String label;
        public final int argb;
        Status(String label, int argb) { this.label = label; this.argb = argb; }
    }

    /** One verdict. {@code blocks} = the block ids that made the finder report it (for learning). */
    public record Mark(String dimension, int x, int y, int z, Status status, long time, String type, String blocks) {
        public double distanceTo(double px, double pz) { return Math.hypot(x - px, z - pz); }
    }

    public static final List<Mark> MARKS = new CopyOnWriteArrayList<>();
    private static final Pattern BLOCK = Pattern.compile("(\\d+)x ([a-z0-9_]+)");
    private static Map<Block, Double> penalties = Map.of();

    private BaseMarks() {}

    /** Called by FindStore when the world changes. */
    static void load(Path folder) {
        MARKS.clear();
        Path p = folder.resolve("marks.db");
        if (Files.exists(p)) {
            try {
                for (String line : Files.readAllLines(p, StandardCharsets.UTF_8)) {
                    String[] f = line.split("\\|", -1);
                    if (f.length < 8) continue;
                    try {
                        MARKS.add(new Mark(f[0], Integer.parseInt(f[1]), Integer.parseInt(f[2]), Integer.parseInt(f[3]),
                            Status.valueOf(f[4]), Long.parseLong(f[5]), f[6], f[7]));
                    } catch (Exception ignored) {
                    }
                }
            } catch (Exception e) {
                BaseHunter.LOG.error("Failed reading marks.db", e);
            }
        }
        rebuildPenalties();
    }

    private static void save() {
        List<String> lines = new ArrayList<>();
        for (Mark m : MARKS) lines.add(String.join("|", m.dimension(), String.valueOf(m.x()), String.valueOf(m.y()), String.valueOf(m.z()),
            m.status().name(), String.valueOf(m.time()), clean(m.type()), clean(m.blocks())));
        FindStore.writeWhole("marks.db", lines);
    }

    static String clean(String s) {
        return s == null ? "" : s.replace('|', '/').replace('\n', ' ').replace('\r', ' ');
    }

    /** The mark closest to x,z within radius blocks, or null. */
    public static Mark near(String dim, double x, double z, double radius) {
        FindStore.ensureLoaded();
        Mark best = null;
        double bd = radius;
        for (Mark m : MARKS) {
            if (!m.dimension().equals(dim)) continue;
            double d = m.distanceTo(x, z);
            if (d <= bd) { bd = d; best = m; }
        }
        return best;
    }

    /** Marks a find (replacing any mark within 16 blocks of it). */
    public static Mark set(FindStore.Find f, Status s) {
        return set(f.dimension(), f.x(), f.y(), f.z(), s, f.type(), blockIds(f.details()));
    }

    public static Mark set(String dim, int x, int y, int z, Status s, String type, String blocks) {
        FindStore.ensureLoaded();
        MARKS.removeIf(m -> m.dimension().equals(dim) && m.distanceTo(x, z) <= 16);
        Mark m = new Mark(dim, x, y, z, s, System.currentTimeMillis(), type == null ? "" : type, blocks == null ? "" : blocks);
        MARKS.add(m);
        rebuildPenalties();
        save();
        FindStore.appendLine("marks.csv", "time,status,dimension,x,y,z,type,blocks",
            String.join(",", FindStore.now(), s.name(), dim, String.valueOf(x), String.valueOf(y), String.valueOf(z), FindStore.csv(type), FindStore.csv(blocks)));
        return m;
    }

    public static void remove(Mark m) {
        if (MARKS.remove(m)) {
            rebuildPenalties();
            save();
        }
    }

    public static Status statusOf(FindStore.Find f) {
        Mark m = near(f.dimension(), f.x(), f.z(), 16);
        return m == null ? null : m.status();
    }

    /** "3x white_concrete, 2x hopper" -> "white_concrete,hopper". */
    public static String blockIds(String details) {
        if (details == null) return "";
        Matcher m = BLOCK.matcher(details);
        StringJoiner j = new StringJoiner(",");
        while (m.find()) j.add(m.group(2));
        return j.toString();
    }

    /**
     * Weight multiplier for a block, learnt from your marks: each "not a base" it was part of costs 35%,
     * each confirmed base it was part of gives one back. Never below 0.2.
     */
    public static double penalty(Block b) {
        Double p = penalties.get(b);
        return p == null ? 1.0 : p;
    }

    private static void rebuildPenalties() {
        Map<String, Integer> score = new HashMap<>();
        for (Mark m : MARKS) {
            if (m.blocks().isEmpty()) continue;
            int d = m.status() == Status.NOT_BASE ? 1 : -1;
            for (String id : m.blocks().split(",")) if (!id.isBlank()) score.merge(id.trim(), d, Integer::sum);
        }
        Map<Block, Double> out = new HashMap<>();
        for (var e : score.entrySet()) {
            if (e.getValue() <= 0) continue;
            var id = net.minecraft.resources.Identifier.tryParse("minecraft:" + e.getKey());
            if (id == null) continue;
            Block b = BuiltInRegistries.BLOCK.getValue(id);
            out.put(b, Math.max(0.2, Math.pow(0.65, e.getValue())));
        }
        penalties = out;
    }

    public static int count(Status s) {
        int n = 0;
        for (Mark m : MARKS) if (m.status() == s) n++;
        return n;
    }

    /** Used by FindStore.writeWhole for crash-safe saves. */
    static void atomicWrite(Path path, List<String> lines) throws java.io.IOException {
        Files.createDirectories(path.getParent());
        Path tmp = path.resolveSibling(path.getFileName() + ".tmp");
        Files.write(tmp, lines, StandardCharsets.UTF_8);
        Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }
}
