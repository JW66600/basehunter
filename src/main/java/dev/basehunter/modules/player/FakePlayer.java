package dev.basehunter.modules.player;

import com.mojang.authlib.GameProfile;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.BoolSetting;
import dev.basehunter.settings.Setting;
import dev.basehunter.settings.SettingGroup;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;

import java.util.UUID;

/** Spawns a client-side copy of you to test combat modules, ESP and nametags on. Only you can see it. */
public class FakePlayer extends Module {
    private static final int ID = -3_000_001;
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Boolean> copyGear = sg.add(new BoolSetting.Builder().name("copy-gear").description("Give it your armor and held items.").defaultValue(true).build());

    private RemotePlayer fake;

    public FakePlayer() {
        super(Category.Player, "fake-player", "Spawns a fake player only you can see, for testing combat modules.");
    }

    @Override
    public void onActivate() {
        if (mc.level == null || mc.player == null) { toggle(); return; }
        fake = new RemotePlayer(mc.level, new GameProfile(UUID.randomUUID(), "FakePlayer"));
        fake.setId(ID);
        fake.copyPosition(mc.player);
        fake.setYHeadRot(mc.player.getYHeadRot());
        fake.yBodyRot = mc.player.yBodyRot;
        fake.setHealth(mc.player.getHealth());
        if (copyGear.get()) for (EquipmentSlot slot : EquipmentSlot.values()) fake.setItemSlot(slot, mc.player.getItemBySlot(slot).copy());
        mc.level.addEntity(fake);
        info("Spawned at %d %d %d.", mc.player.getBlockX(), mc.player.getBlockY(), mc.player.getBlockZ());
    }

    @Override
    public void onDeactivate() {
        if (fake != null && mc.level != null) mc.level.removeEntity(ID, Entity.RemovalReason.DISCARDED);
        fake = null;
    }
}
