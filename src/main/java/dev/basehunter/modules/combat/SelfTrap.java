package dev.basehunter.modules.combat;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import dev.basehunter.util.InvUtils;
import dev.basehunter.util.PlaceUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/** Boxes in your head with obsidian (sides and/or top), so you can't be crystalled from above or head-hit. */
public class SelfTrap extends Module {
    public enum Mode { Full, Top, Sides }
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Mode> mode = sg.add(new EnumSetting.Builder<Mode>().name("mode").defaultValue(Mode.Full).build());
    private final Setting<Integer> perTick = sg.add(new IntSetting.Builder().name("blocks-per-tick").defaultValue(2).range(1, 5).build());
    private final Setting<Boolean> disableOnMove = sg.add(new BoolSetting.Builder().name("disable-on-move").defaultValue(true).build());

    private BlockPos start;

    public SelfTrap() {
        super(Category.Combat, "self-trap", "Covers your head with obsidian.");
    }

    @Override
    public void onActivate() { start = mc.player == null ? null : mc.player.blockPosition(); }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (disableOnMove.get() && start != null && !mc.player.blockPosition().equals(start)) { toggle(); return; }
        InvUtils.FindItemResult obby = InvUtils.findInHotbar(s -> s.is(Items.OBSIDIAN) || s.is(Items.CRYING_OBSIDIAN));
        if (!obby.found()) { warning("No obsidian in hotbar."); toggle(); return; }
        BlockPos head = mc.player.blockPosition().above();
        List<BlockPos> spots = new ArrayList<>();
        if (mode.get() != Mode.Top) for (Direction d : Direction.Plane.HORIZONTAL) spots.add(head.relative(d));
        if (mode.get() != Mode.Sides) {
            // the top block needs something next to it to be placed against
            boolean support = false;
            for (Direction d : Direction.Plane.HORIZONTAL) if (!PlaceUtils.replaceable(head.relative(d))) support = true;
            if (!support && mode.get() == Mode.Top) spots.add(head.relative(Direction.NORTH));
            spots.add(head.above());
        }
        int placed = 0;
        for (BlockPos p : spots) {
            if (!PlaceUtils.replaceable(p)) continue;
            InvUtils.swap(obby.slot(), true);
            if (PlaceUtils.place(p, obby.getHand(), true)) placed++;
            InvUtils.swapBack();
            if (placed >= perTick.get()) break;
        }
    }
}
