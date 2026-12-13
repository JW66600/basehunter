package dev.basehunter.modules.render;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.Render3DEvent;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.renderer.ShapeMode;
import dev.basehunter.settings.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.List;

/** Highlights 1x1 holes walled in by bedrock/obsidian: the safe spots in crystal PvP. */
public class HoleESP extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Integer> range = sgGeneral.add(new IntSetting.Builder().name("range").defaultValue(10).range(3, 24).build());
    private final Setting<Integer> vRange = sgGeneral.add(new IntSetting.Builder().name("vertical-range").defaultValue(5).range(1, 16).build());
    private final Setting<Double> height = sgGeneral.add(new DoubleSetting.Builder().name("box-height").defaultValue(0.15).min(0).max(1).sliderRange(0, 1).build());
    private final Setting<ShapeMode> shape = sgGeneral.add(new EnumSetting.Builder<ShapeMode>().name("shape-mode").defaultValue(ShapeMode.Both).build());
    private final Setting<Boolean> showMixed = sgGeneral.add(new BoolSetting.Builder().name("show-mixed").description("Holes made of both bedrock and obsidian.").defaultValue(true).build());
    private final Setting<Boolean> showObby = sgGeneral.add(new BoolSetting.Builder().name("show-obsidian").defaultValue(true).build());
    private final Setting<SettingColor> bedrock = sgGeneral.add(new ColorSetting.Builder().name("bedrock-color").defaultValue(new SettingColor(90, 255, 120, 200)).build());
    private final Setting<SettingColor> mixed = sgGeneral.add(new ColorSetting.Builder().name("mixed-color").defaultValue(new SettingColor(255, 220, 80, 200)).build());
    private final Setting<SettingColor> obby = sgGeneral.add(new ColorSetting.Builder().name("obsidian-color").defaultValue(new SettingColor(255, 90, 90, 200)).build());

    private record Hole(BlockPos pos, int type) {} // 0 bedrock, 1 mixed, 2 obsidian
    private List<Hole> holes = new ArrayList<>();
    private int timer;

    public HoleESP() {
        super(Category.Render, "hole-esp", "Shows safe bedrock/obsidian holes for crystal PvP.");
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (timer-- > 0) return;
        timer = 5;
        List<Hole> found = new ArrayList<>();
        BlockPos me = mc.player.blockPosition();
        int r = range.get(), v = vRange.get();
        for (int x = -r; x <= r; x++) for (int y = -v; y <= v; y++) for (int z = -r; z <= r; z++) {
            BlockPos p = me.offset(x, y, z);
            if (!mc.level.getBlockState(p).isAir() || !mc.level.getBlockState(p.above()).isAir() || !mc.level.getBlockState(p.above(2)).isAir()) continue;
            int bed = 0, ob = 0;
            boolean ok = true;
            for (Direction d : new Direction[]{Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
                var s = mc.level.getBlockState(p.relative(d));
                if (s.is(Blocks.BEDROCK)) bed++;
                else if (s.is(Blocks.OBSIDIAN) || s.is(Blocks.CRYING_OBSIDIAN) || s.is(Blocks.RESPAWN_ANCHOR) || s.is(Blocks.ENDER_CHEST) || s.is(Blocks.NETHERITE_BLOCK)) ob++;
                else { ok = false; break; }
            }
            if (!ok) continue;
            int type = ob == 0 ? 0 : bed == 0 ? 2 : 1;
            if (type == 1 && !showMixed.get() || type == 2 && !showObby.get()) continue;
            found.add(new Hole(p, type));
        }
        holes = found;
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        for (Hole h : holes) {
            SettingColor c = switch (h.type) { case 0 -> bedrock.get(); case 1 -> mixed.get(); default -> obby.get(); };
            SettingColor side = c.copy();
            side.a = c.a / 4;
            BlockPos p = h.pos;
            event.renderer.box(p.getX(), p.getY(), p.getZ(), p.getX() + 1, p.getY() + Math.max(0.01, height.get()), p.getZ() + 1, side, c, shape.get(), 0);
        }
    }

    @Override
    public String getInfoString() { return String.valueOf(holes.size()); }
}
