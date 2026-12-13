package dev.basehunter.modules.combat;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import dev.basehunter.util.Friends;
import dev.basehunter.util.InvUtils;
import dev.basehunter.util.PlaceUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/** Boxes the nearest enemy in with obsidian so they can't run from your crystals. */
public class AutoTrap extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Double> range = sgGeneral.add(new DoubleSetting.Builder().name("target-range").defaultValue(4.5).min(1).sliderMax(6).build());
    private final Setting<Integer> perTick = sgGeneral.add(new IntSetting.Builder().name("blocks-per-tick").defaultValue(1).range(1, 4).build());
    private final Setting<Integer> delay = sgGeneral.add(new IntSetting.Builder().name("delay").description("Ticks between placements.").defaultValue(1).range(0, 10).build());
    private final Setting<Boolean> top = sgGeneral.add(new BoolSetting.Builder().name("top").description("Block above their head.").defaultValue(true).build());
    private final Setting<Boolean> head = sgGeneral.add(new BoolSetting.Builder().name("head-sides").defaultValue(true).build());
    private final Setting<Boolean> feet = sgGeneral.add(new BoolSetting.Builder().name("feet-sides").description("Usually off: leaves room for your crystals.").defaultValue(false).build());
    private final Setting<Boolean> disableWhenDone = sgGeneral.add(new BoolSetting.Builder().name("disable-when-done").defaultValue(false).build());

    private int timer;

    public AutoTrap() {
        super(Category.Combat, "auto-trap", "Traps the nearest enemy in obsidian.");
    }

    private Player target() {
        Player best = null;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (dev.basehunter.util.FakeEntities.is(e)) continue;
            if (!(e instanceof Player p) || p == mc.player || !p.isAlive() || Friends.isFriend(p) || p.isCreative() || p.isSpectator()) continue;
            if (mc.player.distanceTo(p) > range.get()) continue;
            if (best == null || mc.player.distanceTo(p) < mc.player.distanceTo(best)) best = p;
        }
        return best;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (timer > 0) { timer--; return; }
        Player t = target();
        if (t == null) return;
        InvUtils.FindItemResult obsidian = InvUtils.findInHotbar(s -> s.is(Items.OBSIDIAN));
        if (!obsidian.found()) return;
        BlockPos base = t.blockPosition();
        List<BlockPos> spots = new ArrayList<>();
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (feet.get()) spots.add(base.relative(d));
            if (head.get()) spots.add(base.above().relative(d));
        }
        if (top.get()) {
            spots.add(base.above(2).relative(Direction.NORTH)); // support so the top block has something to attach to
            spots.add(base.above(2));
        }
        int placed = 0;
        boolean any = false;
        for (BlockPos p : spots) {
            if (!PlaceUtils.replaceable(p)) continue;
            any = true;
            if (mc.player.getEyePosition().distanceTo(net.minecraft.world.phys.Vec3.atCenterOf(p)) > 5) continue;
            InvUtils.swap(obsidian.slot(), true);
            boolean ok = PlaceUtils.place(p, obsidian.getHand(), true);
            InvUtils.swapBack();
            if (ok && ++placed >= perTick.get()) break;
        }
        timer = delay.get();
        if (!any && disableWhenDone.get()) { info("Trapped %s.", t.getName().getString()); toggle(); }
    }
}
