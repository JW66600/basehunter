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

public class Surround extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Integer> perTick = sgGeneral.add(new IntSetting.Builder().name("blocks-per-tick").defaultValue(2).range(1, 4).build());
    private final Setting<Boolean> cryingObsidian = sgGeneral.add(new BoolSetting.Builder().name("allow-crying-obsidian").defaultValue(true).build());
    private final Setting<Boolean> ender = sgGeneral.add(new BoolSetting.Builder().name("allow-ender-chests").defaultValue(true).build());
    private final Setting<Boolean> center = sgGeneral.add(new BoolSetting.Builder().name("center").description("Snap to the middle of the block first.").defaultValue(true).build());
    private final Setting<Boolean> disableOnMove = sgGeneral.add(new BoolSetting.Builder().name("disable-on-move").defaultValue(true).build());
    private final Setting<Boolean> disableOnJump = sgGeneral.add(new BoolSetting.Builder().name("disable-on-jump").defaultValue(true).build());

    private BlockPos startPos;

    public Surround() {
        super(Category.Combat, "surround", "Surrounds your feet with obsidian to block crystal damage.");
    }

    @Override
    public void onActivate() {
        if (mc.player == null) return;
        startPos = mc.player.blockPosition();
        if (center.get()) {
            mc.player.setPos(startPos.getX() + 0.5, mc.player.getY(), startPos.getZ() + 0.5);
            mc.player.setDeltaMovement(0, mc.player.getDeltaMovement().y, 0);
        }
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        var p = mc.player;
        if (disableOnJump.get() && mc.options.keyJump.isDown()) { toggle(); return; }
        if (disableOnMove.get() && !p.blockPosition().equals(startPos)) { toggle(); return; }
        InvUtils.FindItemResult block = InvUtils.findInHotbar(s -> s.is(Items.OBSIDIAN) || (cryingObsidian.get() && s.is(Items.CRYING_OBSIDIAN)) || (ender.get() && s.is(Items.ENDER_CHEST)));
        if (!block.found()) { warning("No obsidian in hotbar."); toggle(); return; }
        int placed = 0;
        BlockPos feet = p.blockPosition();
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos pos = feet.relative(d);
            if (!PlaceUtils.replaceable(pos)) continue;
            if (PlaceUtils.replaceable(pos.below())) PlaceUtils.place(pos.below(), block.getHand(), true); // support block
            InvUtils.swap(block.slot(), true);
            if (PlaceUtils.place(pos, block.getHand(), true)) placed++;
            InvUtils.swapBack();
            if (placed >= perTick.get()) break;
        }
    }
}
