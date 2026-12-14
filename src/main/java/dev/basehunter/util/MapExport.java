package dev.basehunter.util;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;

/**
 * Exports the Base Map: a PNG of every chunk in the history (new/old/old-gen/activity, your flight path and finds),
 * and the finds as Xaero's Minimap waypoints for the current server and dimension.
 */
public final class MapExport {
    private MapExport() {}

    /** Writes the PNG and returns its path. maxSize caps the image's longest side in pixels. */
    public static Path png(int maxSize) throws IOException {
        Map<Long, Byte> chunks = new HashMap<>(ChunkHistory.chunks());
        List<int[]> path = ChunkHistory.path();
        Minecraft mc = Minecraft.getInstance();
        String dim = mc.level == null ? "overworld" : Dims.name(mc.level);
        List<FindStore.Find> finds = FindStore.FINDS.stream().filter(f -> f.dimension().equals(dim)).toList();
        if (chunks.isEmpty() && finds.isEmpty()) throw new IOException("The Base Map is empty in this dimension.");

        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (long k : chunks.keySet()) {
            int cx = (int) k, cz = (int) (k >> 32);
            minX = Math.min(minX, cx); maxX = Math.max(maxX, cx); minZ = Math.min(minZ, cz); maxZ = Math.max(maxZ, cz);
        }
        for (FindStore.Find f : finds) {
            minX = Math.min(minX, f.x() >> 4); maxX = Math.max(maxX, f.x() >> 4); minZ = Math.min(minZ, f.z() >> 4); maxZ = Math.max(maxZ, f.z() >> 4);
        }
        minX -= 4; minZ -= 4; maxX += 4; maxZ += 4;
        int cw = maxX - minX + 1, ch = maxZ - minZ + 1;
        // pixels per chunk: up to 4, down to a fraction for huge maps
        double ppc = Math.min(4.0, maxSize / (double) Math.max(cw, ch));
        int w = Math.max(64, (int) Math.ceil(cw * ppc)), h = Math.max(64, (int) Math.ceil(ch * ppc));
        BufferedImage img = new BufferedImage(w, h + 28, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(12, 12, 12));
        g.fillRect(0, 0, w, h + 28);
        int px = Math.max(1, (int) Math.ceil(ppc));
        for (Map.Entry<Long, Byte> e : chunks.entrySet()) {
            int cx = (int) (long) e.getKey(), cz = (int) (e.getKey() >> 32);
            byte f = e.getValue();
            Color c;
            if ((f & ChunkHistory.ACTIVITY) != 0) c = new Color(255, 255, 255);
            else if ((f & ChunkHistory.OLD) != 0) c = new Color(170, 170, 170);
            else if ((f & ChunkHistory.OLD_GEN) != 0) c = new Color(110, 110, 110);
            else if ((f & ChunkHistory.NEW) != 0) c = new Color(48, 48, 48);
            else c = new Color(30, 30, 30);
            g.setColor(c);
            g.fillRect((int) ((cx - minX) * ppc), (int) ((cz - minZ) * ppc), px, px);
        }
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(200, 200, 200, 120));
        g.setStroke(new BasicStroke(1f));
        int[] last = null;
        for (int[] p : path) {
            if (last != null && Math.abs(p[0] - last[0]) + Math.abs(p[1] - last[1]) < 4096)
                g.drawLine(sx(last[0], minX, ppc), sx(last[1], minZ, ppc), sx(p[0], minX, ppc), sx(p[1], minZ, ppc));
            last = p;
        }
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
        for (FindStore.Find f : finds) {
            int x = sx(f.x(), minX, ppc), y = sx(f.z(), minZ, ppc);
            g.setColor(Color.BLACK);
            g.fillOval(x - 5, y - 5, 10, 10);
            g.setColor(Color.WHITE);
            g.drawOval(x - 5, y - 5, 10, 10);
            g.fillOval(x - 2, y - 2, 4, 4);
            String label = f.type() + " " + f.x() + "," + f.z();
            g.setColor(Color.BLACK);
            g.drawString(label, x + 8, y + 5);
            g.setColor(Color.WHITE);
            g.drawString(label, x + 7, y + 4);
        }
        g.setColor(new Color(24, 24, 24));
        g.fillRect(0, h, w, 28);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        g.setColor(Color.WHITE);
        g.drawString("Base Hunter map · " + FindStore.worldName() + " " + dim + " · X " + (minX << 4) + ".." + (maxX << 4)
            + " Z " + (minZ << 4) + ".." + (maxZ << 4) + " · " + chunks.size() + " chunks · " + finds.size() + " finds", 6, h + 12);
        g.setColor(new Color(170, 170, 170));
        g.drawString("white = activity   light = old   mid = old gen   dark = new   line = your path", 6, h + 24);
        g.dispose();
        Path out = FindStore.folder().resolve("exports").resolve("map-" + dim + "-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")) + ".png");
        Files.createDirectories(out.getParent());
        ImageIO.write(img, "png", out.toFile());
        return out;
    }

    private static int sx(int block, int minChunk, double ppc) { return (int) ((block / 16.0 - minChunk) * ppc); }

    /** Xaero dimension folder names. */
    private static String xaeroDim(String dim) {
        return switch (dim) { case "nether" -> "dim%-1"; case "end" -> "dim%1"; default -> "dim%0"; };
    }

    /** Xaero's folder for this server or world, or null when Xaero's Minimap isn't installed. */
    public static Path xaeroFolder() {
        Path root = FabricLoader.getInstance().getGameDir().resolve("xaero").resolve("minimap");
        if (!Files.isDirectory(root)) return null;
        Minecraft mc = Minecraft.getInstance();
        String name;
        if (mc.getSingleplayerServer() != null) name = mc.getSingleplayerServer().getWorldData().getLevelName().replaceAll("[\\\\/:*?\"<>|]", "_");
        else if (mc.getCurrentServer() != null) name = "Multiplayer_" + mc.getCurrentServer().ip.replace(':', '_');
        else return null;
        return root.resolve(name);
    }

    /**
     * Adds every find in this dimension to Xaero's waypoints (in a "BaseHunter" set, so your own waypoints are untouched).
     * Returns the number added. Xaero reads the file when you rejoin or switch worlds.
     */
    public static int xaero() throws IOException {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) throw new IOException("Not in a world.");
        Path folder = xaeroFolder();
        if (folder == null) throw new IOException("Xaero's Minimap folder not found.");
        String dim = Dims.name(mc.level);
        List<FindStore.Find> finds = FindStore.FINDS.stream().filter(f -> f.dimension().equals(dim)).toList();
        Path dir = folder.resolve(xaeroDim(dim));
        int n = writeXaero(dir, finds);
        // Xaero keeps its waypoints in memory and saves them over the file, so write again once you've left the world.
        synchronized (PENDING) { PENDING.add(() -> { try { writeXaero(dir, finds); } catch (IOException ignored) {} }); }
        return n;
    }

    private static final List<Runnable> PENDING = new ArrayList<>();

    /** Called when you leave a world: re-applies exports a few seconds after Xaero has saved. */
    public static void onLeave() {
        List<Runnable> jobs;
        synchronized (PENDING) { jobs = new ArrayList<>(PENDING); PENDING.clear(); }
        if (jobs.isEmpty()) return;
        Thread t = new Thread(() -> {
            try { Thread.sleep(3000); } catch (InterruptedException ignored) {}
            jobs.forEach(Runnable::run);
        }, "BaseHunter-XaeroExport");
        t.setDaemon(true);
        t.start();
    }

    private static int writeXaero(Path dir, List<FindStore.Find> finds) throws IOException {
        Files.createDirectories(dir);
        Path file;
        try (var s = Files.list(dir)) {
            file = s.filter(p -> p.getFileName().toString().matches("mw.*\\.txt")).findFirst().orElse(dir.resolve("mw0,1,0_1.txt"));
        }
        List<String> lines = Files.exists(file) ? new ArrayList<>(Files.readAllLines(file, StandardCharsets.UTF_8)) : new ArrayList<>(List.of(
            "#", "#waypoint:name:initials:x:y:z:color:disabled:type:set:rotate_on_tp:tp_yaw:visibility_type:destination", "#"));
        if (lines.stream().noneMatch(l -> l.startsWith("sets:"))) lines.add(0, "sets:gui.xaero_default:BaseHunter");
        else for (int i = 0; i < lines.size(); i++) {
            String l = lines.get(i);
            if (l.startsWith("sets:") && !Arrays.asList(l.substring(5).split(":")).contains("BaseHunter")) lines.set(i, l + ":BaseHunter");
        }
        Set<String> existing = new HashSet<>();
        for (String l : lines) {
            String[] p = l.split(":");
            if (p.length > 9 && p[0].equals("waypoint") && p[9].equals("BaseHunter")) existing.add(p[3] + "," + p[5]);
        }
        int added = 0;
        for (FindStore.Find f : finds) {
            if (!existing.add(f.x() + "," + f.z())) continue;
            String name = (f.type() + " " + f.score()).replace(":", "");
            String initials = f.type().isEmpty() ? "B" : f.type().substring(0, 1).toUpperCase();
            int color = switch (f.type()) { case "stash" -> 14; case "coords" -> 11; case "portal" -> 5; default -> 15; };
            lines.add("waypoint:" + name + ":" + initials + ":" + f.x() + ":" + f.y() + ":" + f.z() + ":" + color + ":false:0:BaseHunter:false:0:0:false");
            added++;
        }
        Files.write(file, lines, StandardCharsets.UTF_8);
        return added;
    }
}
