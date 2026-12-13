package dev.basehunter.modules.combat;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;

public class AutoWeapon extends Module {
    public enum Prefer { Sword, Axe }

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Prefer> prefer = sgGeneral.add(new EnumSetting.Builder<Prefer>().name("prefer").description("Axes disable shields and hit harder; swords swing faster.").defaultValue(Prefer.Sword).build());

    public AutoWeapon() {
        super(Category.Combat, "auto-weapon", "Switches to your best weapon when you're about to hit something.");
    }

    private double score(ItemStack s) {
        boolean sword = s.is(ItemTags.SWORDS), axe = s.is(ItemTags.AXES);
        if (!sword && !axe) return -1;
        double v = s.getMaxDamage() + s.getEnchantments().size() * 20;
        if ((prefer.get() == Prefer.Sword && sword) || (prefer.get() == Prefer.Axe && axe)) v += 10000;
        return v;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (!(mc.hitResult instanceof EntityHitResult ehr) || !(ehr.getEntity() instanceof LivingEntity)) return;
        if (!mc.options.keyAttack.isDown()) return;
        var inv = mc.player.getInventory();
        int best = -1;
        double bestScore = score(inv.getItem(inv.getSelectedSlot()));
        for (int i = 0; i < 9; i++) {
            double sc = score(inv.getItem(i));
            if (sc > bestScore) { bestScore = sc; best = i; }
        }
        if (best >= 0) inv.setSelectedSlot(best);
    }
}
