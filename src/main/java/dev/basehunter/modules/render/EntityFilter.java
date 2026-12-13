package dev.basehunter.modules.render;

import dev.basehunter.util.Friends;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;

/** Shared entity categories for ESP / Tracers / KillAura. */
public final class EntityFilter {
    public enum Kind { PLAYER, FRIEND, HOSTILE, PASSIVE, ITEM, OTHER }

    private EntityFilter() {}

    public static Kind kind(Entity e) {
        if (e instanceof Player p) return Friends.isFriend(p) ? Kind.FRIEND : Kind.PLAYER;
        if (e instanceof Enemy) return Kind.HOSTILE;
        if (e instanceof Animal) return Kind.PASSIVE;
        if (e instanceof ItemEntity) return Kind.ITEM;
        return Kind.OTHER;
    }

    public static boolean isSelf(Entity e) {
        Minecraft mc = Minecraft.getInstance();
        return e == mc.player || e == mc.getCameraEntity() || dev.basehunter.util.FakeEntities.is(e);
    }
}
