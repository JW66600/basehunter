package dev.basehunter.util;

import net.minecraft.world.entity.Entity;

/** Client-only entities spawned by effects (Kill Effect clones). Every module skips them. */
public final class FakeEntities {
    public static final int ID_START = -4_000_000;
    private FakeEntities() {}

    public static boolean is(Entity e) { return e != null && e.getId() <= ID_START; }
}
