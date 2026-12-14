package dev.basehunter.modules.base;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.GameLeftEvent;
import dev.basehunter.event.TickEvent;
import dev.basehunter.hud.Notifications;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.module.Modules;
import dev.basehunter.settings.*;
import dev.basehunter.util.Dims;
import dev.basehunter.util.FindStore;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Catches coordinates that leak in chat, on signs, in book titles and on renamed items, and logs them
 * as "coords" finds on the Base Map so you can go and check them.
 */
public class CoordWatcher extends Module {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Boolean> chat = sg.add(new BoolSetting.Builder().name("chat").description("Watch chat messages.").defaultValue(true).build());
    private final Setting<Boolean> signs = sg.add(new BoolSetting.Builder().name("signs").description("Read signs in loaded chunks.").defaultValue(true).build());
    private final Setting<Boolean> items = sg.add(new BoolSetting.Builder().name("items").description("Renamed items and book titles in item frames and on the ground.").defaultValue(true).build());
    private final Setting<Integer> minDistance = sg.add(new IntSetting.Builder().name("min-distance")
        .description("Ignore coordinates closer than this to 0,0 (filters out noise like \"100 64 200\").").defaultValue(1000).range(0, 100000).sliderRange(0, 20000).build());
    private final Setting<Boolean> alert = sg.add(new BoolSetting.Builder().name("alert").defaultValue(true).build());

    // x y z  (y between -64 and 320)
    private static final Pattern XYZ = Pattern.compile("(?<![\\d.])(-?\\d{2,8})[\\s,/;:]+(-?\\d{1,3})[\\s,/;:]+(-?\\d{2,8})(?![\\d.])");
    // labelled x ... z
    private static final Pattern LABELLED = Pattern.compile("(?i)\\bx\\s*[:=]?\\s*(-?\\d{2,8})\\b.{0,20}?\\bz\\s*[:=]?\\s*(-?\\d{2,8})\\b");
    // x, z
    private static final Pattern XZ = Pattern.compile("(?<![\\d.])(-?\\d{3,8})\\s*[,/;]\\s*(-?\\d{3,8})(?![\\d.])");

    private final Set<Long> seen = new HashSet<>();
    private final Set<Long> scannedSigns = new HashSet<>();
    private final Set<Integer> scannedEntities = new HashSet<>();
    private int timer;

    public CoordWatcher() {
        super(Category.BaseHunting, "coord-watcher", "Catches coordinates leaked in chat, on signs, in book titles and item names, and puts them on the Base Map.");
    }

    @EventHandler
    private void onLeave(GameLeftEvent e) { seen.clear(); scannedSigns.clear(); scannedEntities.clear(); }

    /** Called from the chat mixin for every message shown. */
    public static void onChat(Component msg) {
        CoordWatcher w = Modules.get().get(CoordWatcher.class);
        if (w == null || !w.isActive() || !w.chat.get() || w.mc.level == null) return;
        String s = msg.getString();
        if (s.startsWith("BH │") || s.startsWith("BH |")) return; // our own messages
        w.check(s, "chat");
    }

    /** Returns the coordinates found in a piece of text as {x, y, z} (y = Integer.MIN_VALUE when unknown). */
    public static List<int[]> parse(String s) {
        List<int[]> out = new ArrayList<>();
        Matcher m = XYZ.matcher(s);
        while (m.find()) {
            int y = Integer.parseInt(m.group(2));
            if (y < -64 || y > 320) continue;
            out.add(new int[]{Integer.parseInt(m.group(1)), y, Integer.parseInt(m.group(3))});
        }
        if (!out.isEmpty()) return out;
        m = LABELLED.matcher(s);
        while (m.find()) out.add(new int[]{Integer.parseInt(m.group(1)), Integer.MIN_VALUE, Integer.parseInt(m.group(2))});
        if (!out.isEmpty()) return out;
        m = XZ.matcher(s);
        while (m.find()) out.add(new int[]{Integer.parseInt(m.group(1)), Integer.MIN_VALUE, Integer.parseInt(m.group(2))});
        return out;
    }

    private void check(String text, String source) {
        for (int[] c : parse(text)) {
            int x = c[0], z = c[2];
            if (Math.abs(x) > 30_000_000 || Math.abs(z) > 30_000_000) continue;
            if ((long) x * x + (long) z * z < (long) minDistance.get() * minDistance.get()) continue;
            long key = ((long) (x >> 4) << 32) ^ ((z >> 4) & 0xffffffffL);
            if (!seen.add(key)) continue;
            int y = c[1] == Integer.MIN_VALUE ? 64 : c[1];
            String snippet = text.length() > 80 ? text.substring(0, 77) + "..." : text;
            FindStore.add(new FindStore.Find("coords", Dims.name(mc.level), x, y, z, 1, source + ": " + snippet, System.currentTimeMillis()));
            if (alert.get()) {
                info("Coords from %s: (highlight)%d %d(default)  \"%s\"", source, x, z, snippet);
                Notifications.push("Coords leaked", source + " · " + x + ", " + z, Notifications.Kind.INFO);
            }
        }
    }

    @EventHandler
    private void onTick(TickEvent.Post e) {
        if (mc.level == null || mc.player == null || ++timer % 40 != 0) return;
        if (signs.get()) {
            int r = mc.options.renderDistance().get() + 1;
            int pcx = mc.player.chunkPosition().x(), pcz = mc.player.chunkPosition().z();
            for (int cx = pcx - r; cx <= pcx + r; cx++) for (int cz = pcz - r; cz <= pcz + r; cz++) {
                if (!mc.level.hasChunk(cx, cz)) continue;
                for (BlockEntity be : mc.level.getChunk(cx, cz).getBlockEntities().values()) {
                    if (!(be instanceof SignBlockEntity sign) || !scannedSigns.add(be.getBlockPos().asLong())) continue;
                    StringBuilder sb = new StringBuilder();
                    for (Component l : sign.getFrontText().getMessages(false)) sb.append(l.getString()).append(' ');
                    for (Component l : sign.getBackText().getMessages(false)) sb.append(l.getString()).append(' ');
                    check(sb.toString().trim(), "sign at " + be.getBlockPos().getX() + " " + be.getBlockPos().getZ());
                }
            }
            if (scannedSigns.size() > 50_000) scannedSigns.clear();
        }
        if (items.get()) {
            for (Entity en : mc.level.entitiesForRendering()) {
                ItemStack st = en instanceof ItemFrame f ? f.getItem() : en instanceof ItemEntity ie ? ie.getItem() : null;
                if (st == null || st.isEmpty() || !scannedEntities.add(en.getId())) continue;
                StringBuilder sb = new StringBuilder();
                if (st.has(DataComponents.CUSTOM_NAME)) sb.append(st.getHoverName().getString()).append(' ');
                var book = st.get(DataComponents.WRITTEN_BOOK_CONTENT);
                if (book != null) {
                    sb.append(book.title().raw()).append(' ');
                    for (var page : book.pages()) sb.append(page.raw().getString()).append(' ');
                }
                if (sb.length() > 0) check(sb.toString(), (en instanceof ItemFrame ? "item frame" : "dropped item") + " at " + en.getBlockX() + " " + en.getBlockZ());
            }
            if (scannedEntities.size() > 20_000) scannedEntities.clear();
        }
    }
}
