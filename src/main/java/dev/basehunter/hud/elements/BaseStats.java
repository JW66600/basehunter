package dev.basehunter.hud.elements;

import dev.basehunter.hud.HudElement;
import dev.basehunter.module.Modules;
import dev.basehunter.modules.base.BaseFinder;
import dev.basehunter.modules.base.SearchPilot;
import dev.basehunter.settings.*;
import dev.basehunter.util.Dims;
import dev.basehunter.util.FindStore;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Base hunting dashboard: finds, nearest bases with arrows, chunk counts, autopilot state. */
public class BaseStats extends HudElement {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Integer> nearest = sg.add(new IntSetting.Builder().name("nearest-finds").description("How many of the closest finds to list.").defaultValue(3).range(0, 10).build());
    private final Setting<Boolean> chunks = sg.add(new BoolSetting.Builder().name("chunk-counts").defaultValue(true).build());
    private final Setting<Boolean> session = sg.add(new BoolSetting.Builder().name("players-and-signs").defaultValue(true).build());

    public BaseStats() { super("base-stats", "Base hunting dashboard: finds, nearest bases, chunk stats, autopilot.", 0, 0.08, true); }

    @Override
    public boolean draw(GuiGraphicsExtractor g, float pt) {
        List<String> lines = new ArrayList<>();
        lines.add("§fBases found §7" + FindStore.FINDS.size());
        String dim = Dims.name(mc.level);
        double px = mc.player.getX(), pz = mc.player.getZ();
        String[] arrows = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};
        FindStore.FINDS.stream().filter(f -> f.dimension().equals(dim))
            .sorted(Comparator.comparingDouble(f -> f.distanceTo(px, pz))).limit(nearest.get())
            .forEach(f -> {
                double yaw = Math.toDegrees(Math.atan2(f.z() + 0.5 - pz, f.x() + 0.5 - px)) - 90;
                int idx = Math.floorMod(Math.round((float) net.minecraft.util.Mth.wrapDegrees(yaw - mc.player.getYRot()) / 45f), 8);
                lines.add("§f" + arrows[idx] + " " + BaseFinder.label(f) + " §7" + f.x() + ", " + f.z() + " §f" + (int) f.distanceTo(px, pz) + "m");
            });
        if (chunks.get()) lines.add("§7Chunks §f" + FindStore.chunksScanned + " §8new/old/oldgen §f" + FindStore.newChunks + "/" + FindStore.oldChunks + "/" + FindStore.oldGenChunks);
        if (session.get()) lines.add("§7Players seen §f" + FindStore.playersSeen + " §7Signs §f" + FindStore.signsLogged);
        SearchPilot pilot = Modules.get().get(SearchPilot.class);
        if (pilot != null && pilot.isActive() && pilot.getInfoString() != null) lines.add("§7Pilot §f" + pilot.getInfoString());
        int bw = 0;
        for (String l : lines) bw = Math.max(bw, tw(l));
        size(bw + 8, lines.size() * lh() + 5);
        panel(g, 0, 0, w, h);
        for (int i = 0; i < lines.size(); i++) text(g, lines.get(i), 4, 3 + i * lh(), -1);
        return true;
    }
}
