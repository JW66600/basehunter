package dev.basehunter.hud.elements;

import dev.basehunter.hud.HudElement;
import dev.basehunter.module.Modules;
import dev.basehunter.modules.base.ChunkTracker;
import dev.basehunter.settings.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayList;
import java.util.List;

/** Chunk and region coordinates, position inside the chunk, biome, light, and Chunk Tracker's verdict. */
public class ChunkInfo extends HudElement {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Boolean> region = sg.add(new BoolSetting.Builder().name("region-file").defaultValue(true).build());
    private final Setting<Boolean> biome = sg.add(new BoolSetting.Builder().name("biome").defaultValue(true).build());
    private final Setting<Boolean> light = sg.add(new BoolSetting.Builder().name("light").defaultValue(true).build());
    private final Setting<Boolean> tracker = sg.add(new BoolSetting.Builder().name("new-old-chunk").description("Chunk Tracker's new/old verdict for the chunk you're in.").defaultValue(true).build());

    public ChunkInfo() { super("chunk-info", "Chunk, region, biome and light where you stand.", 0, 0.30, false); }

    @Override
    public boolean draw(GuiGraphicsExtractor g, float pt) {
        BlockPos p = mc.player.blockPosition();
        ChunkPos c = ChunkPos.containing(p);
        List<String> lines = new ArrayList<>();
        lines.add("§7Chunk §f" + c.x() + ", " + c.z() + " §8in-chunk §7" + (p.getX() & 15) + ", " + (p.getZ() & 15));
        if (region.get()) lines.add("§7Region §fr." + (c.x() >> 5) + "." + (c.z() >> 5) + ".mca");
        if (biome.get()) lines.add("§7Biome §f" + mc.level.getBiome(p).unwrapKey().map(k -> dev.basehunter.settings.Setting.titleOf(k.identifier().getPath())).orElse("?"));
        if (light.get()) lines.add("§7Light §f" + mc.level.getMaxLocalRawBrightness(p) + " §8sky §7" + mc.level.getEffectiveSkyBrightness(p));
        if (tracker.get()) {
            ChunkTracker ct = Modules.get().get(ChunkTracker.class);
            String v = ct == null || !ct.isActive() ? "§8(Chunk Tracker off)" : ct.verdict(c);
            lines.add("§7Chunk age §f" + v);
        }
        int maxW = 0;
        for (String l : lines) maxW = Math.max(maxW, tw(l));
        size(maxW + 8, lines.size() * lh() + 5);
        panel(g, 0, 0, w, h);
        for (int i = 0; i < lines.size(); i++) text(g, lines.get(i), 4, 3 + i * lh(), -1);
        return true;
    }
}
