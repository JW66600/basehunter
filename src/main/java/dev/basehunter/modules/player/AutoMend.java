package dev.basehunter.modules.player;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import dev.basehunter.util.InvUtils;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Items;

/** Throws XP bottles at your feet until your Mending armor is repaired. Works great as a hold-key module. */
public class AutoMend extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Integer> stopAt = sgGeneral.add(new IntSetting.Builder().name("stop-at-percent").description("Stop once every armor piece is at least this repaired.").defaultValue(100).range(10, 100).build());
    private final Setting<Integer> delay = sgGeneral.add(new IntSetting.Builder().name("throw-delay").description("Ticks between bottles.").defaultValue(1).range(0, 10).build());
    private final Setting<Integer> perThrow = sgGeneral.add(new IntSetting.Builder().name("bottles-per-throw").defaultValue(1).range(1, 4).build());
    private final Setting<Boolean> lookDown = sgGeneral.add(new BoolSetting.Builder().name("look-down").description("Looks straight down while throwing, then puts your view back.").defaultValue(true).build());
    private final Setting<Boolean> disableWhenDone = sgGeneral.add(new BoolSetting.Builder().name("disable-when-done").defaultValue(true).build());
    private final Setting<Boolean> pauseNearEnemies = sgGeneral.add(new BoolSetting.Builder().name("pause-near-enemies").defaultValue(false).build());

    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private float savedPitch;
    private int timer;

    public AutoMend() {
        super(Category.Player, "auto-mend", "Throws XP bottles until your Mending armor is fixed.");
    }

    @Override
    public void onActivate() {
        if (mc.player != null) savedPitch = mc.player.getXRot();
    }

    @Override
    public void onDeactivate() {
        if (mc.player != null && lookDown.get()) mc.player.setXRot(savedPitch);
    }

    private boolean needsRepair() {
        for (EquipmentSlot s : SLOTS) {
            var it = mc.player.getItemBySlot(s);
            if (it.isEmpty() || !it.isDamageableItem()) continue;
            int pct = 100 - it.getDamageValue() * 100 / it.getMaxDamage();
            if (pct < stopAt.get()) return true;
        }
        return false;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (!needsRepair()) {
            if (disableWhenDone.get()) { info("Armor repaired."); toggle(); }
            return;
        }
        if (pauseNearEnemies.get()) {
            for (var p : mc.level.players()) if (p != mc.player && !dev.basehunter.util.FakeEntities.is(p) && mc.player.distanceTo(p) < 8 && !dev.basehunter.util.Friends.isFriend(p)) return;
        }
        if (timer-- > 0) return;
        timer = delay.get();
        InvUtils.FindItemResult xp = InvUtils.findInHotbar(s -> s.is(Items.EXPERIENCE_BOTTLE));
        if (!xp.found()) { warning("No XP bottles in your hotbar."); toggle(); return; }
        if (lookDown.get()) mc.player.setXRot(90);
        InvUtils.swap(xp.slot(), true);
        for (int i = 0; i < perThrow.get(); i++) mc.gameMode.useItem(mc.player, xp.getHand());
        InvUtils.swapBack();
    }
}
