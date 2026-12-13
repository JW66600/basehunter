package dev.basehunter.modules.combat;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import dev.basehunter.util.FakeEntities;
import dev.basehunter.util.Friends;
import dev.basehunter.util.InvUtils;
import dev.basehunter.util.PlaceUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/** Fills safe holes near enemies with obsidian so they can't hide in them. */
public class HoleFiller extends Module {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Integer> range = sg.add(new IntSetting.Builder().name("place-range").defaultValue(4).range(1, 6).build());
    private final Setting<Integer> enemyRange = sg.add(new IntSetting.Builder().name("enemy-range")
        .description("Only fill holes within this distance of an enemy. 0 = fill every hole in range.").defaultValue(4).range(0, 12).build());
    private final Setting<Integer> perTick = sg.add(new IntSetting.Builder().name("blocks-per-tick").defaultValue(1).range(1, 4).build());
    private final Setting<Boolean> webs = sg.add(new BoolSetting.Builder().name("use-cobwebs").description("Fill with cobwebs if you have no obsidian.").defaultValue(false).build());

    public HoleFiller() {
        super(Category.Combat, "hole-filler", "Fills holes near enemies with obsidian.");
    }

    private boolean hard(BlockPos p) {
        var b = mc.level.getBlockState(p).getBlock();
        return b == Blocks.OBSIDIAN || b == Blocks.BEDROCK || b == Blocks.CRYING_OBSIDIAN || b == Blocks.RESPAWN_ANCHOR || b == Blocks.ENDER_CHEST;
    }

    private boolean isHole(BlockPos p) {
        if (!mc.level.getBlockState(p).isAir() || !mc.level.getBlockState(p.above()).isAir() || !hard(p.below())) return false;
        for (Direction d : Direction.Plane.HORIZONTAL) if (!hard(p.relative(d))) return false;
        return true;
    }

    private boolean nearEnemy(BlockPos p) {
        if (enemyRange.get() == 0) return true;
        double r = enemyRange.get() * enemyRange.get();
        for (Player pl : mc.level.players()) {
            if (pl == mc.player || pl.isDeadOrDying() || pl.isSpectator() || Friends.isFriend(pl) || FakeEntities.is(pl)) continue;
            if (pl.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(p)) <= r) return true;
        }
        return false;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        InvUtils.FindItemResult item = InvUtils.findInHotbar(s -> s.is(Items.OBSIDIAN) || (webs.get() && s.is(Items.COBWEB)));
        if (!item.found()) return;
        BlockPos me = mc.player.blockPosition();
        int r = range.get(), placed = 0;
        for (int x = -r; x <= r && placed < perTick.get(); x++) for (int y = -r; y <= r && placed < perTick.get(); y++) for (int z = -r; z <= r && placed < perTick.get(); z++) {
            BlockPos p = me.offset(x, y, z);
            if (p.equals(me) || !isHole(p) || !nearEnemy(p)) continue;
            if (mc.player.getEyePosition().distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(p)) > (r + 0.5) * (r + 0.5)) continue;
            if (!mc.level.getEntities(null, new net.minecraft.world.phys.AABB(p)).isEmpty()) continue;
            InvUtils.swap(item.slot(), true);
            if (PlaceUtils.place(p, item.getHand(), true)) placed++;
            InvUtils.swapBack();
        }
    }
}
