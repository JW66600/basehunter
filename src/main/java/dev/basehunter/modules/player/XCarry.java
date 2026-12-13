package dev.basehunter.modules.player;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.PacketEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;

/** Keeps items in your 2x2 crafting grid as 4 extra slots by never telling the server you closed your inventory. */
public class XCarry extends Module {
    public XCarry() {
        super(Category.Player, "x-carry", "Use the inventory crafting grid as 4 extra storage slots.");
    }

    @EventHandler
    private void onSend(PacketEvent.Send event) {
        if (event.packet instanceof ServerboundContainerClosePacket p && p.getContainerId() == 0) event.cancel();
    }

    @Override
    public void onDeactivate() {
        if (mc.getConnection() != null && mc.player != null)
            mc.getConnection().send(new ServerboundContainerClosePacket(mc.player.inventoryMenu.containerId));
    }
}
