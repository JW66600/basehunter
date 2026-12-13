package dev.basehunter.modules.misc;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.util.Friends;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;

public class MiddleClickFriend extends Module {
    private boolean wasDown;

    public MiddleClickFriend() {
        super(Category.Misc, "middle-click-friend", "Middle-click a player to add or remove them as a friend.");
        showInArrayList = false;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        boolean down = mc.options.keyPickItem.isDown();
        if (down && !wasDown && mc.gui.screen() == null && mc.hitResult instanceof EntityHitResult ehr && ehr.getEntity() instanceof Player p) {
            String name = p.getName().getString();
            if (Friends.isFriend(p)) { Friends.remove(name); info("Removed (highlight)%s(default) from friends.", name); }
            else { Friends.add(name); info("Added (highlight)%s(default) as a friend.", name); }
        }
        wasDown = down;
    }
}
