package dev.basehunter.modules.player;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import dev.basehunter.util.InvUtils;
import dev.basehunter.util.PlaceUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;

public class Scaffold extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Boolean> tower = sgGeneral.add(new BoolSetting.Builder().name("tower").description("Hold jump to build straight up fast.").defaultValue(true).build());
    private final Setting<Boolean> swapBack = sgGeneral.add(new BoolSetting.Builder().name("swap-back").defaultValue(true).build());
    private final Setting<Integer> extend = sgGeneral.add(new IntSetting.Builder().name("extend").description("Also place this many blocks ahead.").defaultValue(0).range(0, 3).build());

    public Scaffold() {
        super(Category.Player, "scaffold", "Places blocks under your feet as you walk.");
    }

    private boolean good(ItemStack s) {
        return s.getItem() instanceof BlockItem bi && bi.getBlock().defaultBlockState().isSolidRender();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        var p = mc.player;
        BlockPos below = BlockPos.containing(p.getX(), p.getY() - 0.5, p.getZ());
        InvUtils.FindItemResult block = InvUtils.findInHotbar(this::good);
        if (!block.found()) return;
        boolean placedAny = false;
        for (int i = 0; i <= extend.get(); i++) {
            BlockPos target = i == 0 ? below : below.offset((int) Math.round(-Math.sin(Math.toRadians(p.getYRot())) * i), 0, (int) Math.round(Math.cos(Math.toRadians(p.getYRot())) * i));
            if (!PlaceUtils.replaceable(target)) continue;
            InvUtils.swap(block.slot(), swapBack.get());
            placedAny |= PlaceUtils.place(target, block.getHand(), true);
        }
        if (swapBack.get()) InvUtils.swapBack();
        if (tower.get() && mc.options.keyJump.isDown() && placedAny && !dev.basehunter.util.MoveUtils.moving()) {
            var v = p.getDeltaMovement();
            p.setDeltaMovement(v.x, 0.42, v.z);
        }
    }
}
