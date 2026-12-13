package dev.basehunter.util.maps;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

/** Saves map pictures to disk (per server) so they can be shown when the server doesn't send them. */
public final class MapCache {
    public record Entry(byte scale, boolean locked, byte[] colors) {}

    static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "BaseHunter-Maps");
        t.setDaemon(true);
        return t;
    });
    private static final Map<String, Integer> savedHash = new ConcurrentHashMap<>();
    private static final Map<String, Optional<Entry>> loaded = new HashMap<>();
    private static final Map<String, Identifier> textures = new HashMap<>();

    private MapCache() {}

    /** Folder name for the current server, or null in singleplayer / not connected. */
    static String serverKey() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.isLocalServer() || mc.getCurrentServer() == null) return null;
        return mc.getCurrentServer().ip.toLowerCase().replaceAll("[^a-z0-9._-]", "_");
    }

    private static Path file(String server, MapId id) {
        return Minecraft.getInstance().gameDirectory.toPath()
            .resolve("basehunter-maps").resolve(server).resolve(id.id() + ".dat");
    }

    private static boolean blank(byte[] colors) {
        for (byte b : colors) if (b != 0) return false;
        return true;
    }

    /** Called with live map data from the server. Writes it to disk if it changed. */
    public static void remember(MapId id, MapItemSavedData data) {
        if (!dev.basehunter.modules.render.MapPreview.INSTANCE.cache.get() || data == null || data.colors == null) return;
        String server = serverKey();
        if (server == null || blank(data.colors)) return;
        String key = server + "/" + id.id();
        byte[] colors = data.colors.clone();
        int hash = Arrays.hashCode(colors) * 31 + data.scale * 2 + (data.locked ? 1 : 0);
        Integer old = savedHash.put(key, hash);
        if (old != null && old == hash) return;

        Entry entry = new Entry(data.scale, data.locked, colors);
        loaded.put(key, Optional.of(entry));
        Identifier tex = textures.remove(key);
        if (tex != null) Minecraft.getInstance().getTextureManager().release(tex);

        Path path = file(server, id);
        IO.submit(() -> {
            try {
                Files.createDirectories(path.getParent());
                try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(path)))) {
                    out.writeByte(1); // format version
                    out.writeByte(entry.scale());
                    out.writeBoolean(entry.locked());
                    out.write(entry.colors());
                }
            } catch (Exception e) {
                dev.basehunter.BaseHunter.LOG.warn("Could not cache map {}", key, e);
            }
        });
    }

    /** Cached picture for this map on the current server, if one was saved before. */
    public static Entry get(MapId id) {
        if (!dev.basehunter.modules.render.MapPreview.INSTANCE.cache.get()) return null;
        String server = serverKey();
        if (server == null) return null;
        return loaded.computeIfAbsent(server + "/" + id.id(), k -> read(file(server, id))).orElse(null);
    }

    private static Optional<Entry> read(Path path) {
        if (!Files.exists(path)) return Optional.empty();
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(Files.newInputStream(path)))) {
            if (in.readByte() != 1) return Optional.empty();
            byte scale = in.readByte();
            boolean locked = in.readBoolean();
            byte[] colors = new byte[128 * 128];
            in.readFully(colors);
            return Optional.of(new Entry(scale, locked, colors));
        } catch (Exception e) {
            dev.basehunter.BaseHunter.LOG.warn("Could not read cached map {}", path, e);
            return Optional.empty();
        }
    }

    /** GPU texture for a cached map, created on first use. */
    public static Identifier texture(MapId id, Entry entry) {
        String key = serverKey() + "/" + id.id();
        return textures.computeIfAbsent(key, k -> {
            DynamicTexture tex = new DynamicTexture(() -> "basehunter cached map " + k, toImage(entry.colors()));
            tex.upload();
            Identifier loc = Identifier.fromNamespaceAndPath("basehunter",
                "cache/" + k.replaceAll("[^a-z0-9/._-]", "_"));
            Minecraft.getInstance().getTextureManager().register(loc, tex);
            return loc;
        });
    }

    public static NativeImage toImage(byte[] colors) {
        NativeImage img = new NativeImage(128, 128, false);
        for (int y = 0; y < 128; y++)
            for (int x = 0; x < 128; x++)
                img.setPixel(x, y, MapColor.getColorFromPackedId(colors[x + y * 128] & 0xFF));
        return img;
    }
}
