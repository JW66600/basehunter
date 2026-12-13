package dev.basehunter.modules.render;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.Render3DEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.renderer.ShapeMode;
import dev.basehunter.settings.*;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Draws where your arrow, pearl, trident, potion or other throwable will fly and land. */
public class Trajectories extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Boolean> bows = sgGeneral.add(new BoolSetting.Builder().name("bows-crossbows").defaultValue(true).build());
    private final Setting<Boolean> pearls = sgGeneral.add(new BoolSetting.Builder().name("ender-pearls").defaultValue(true).build());
    private final Setting<Boolean> throwables = sgGeneral.add(new BoolSetting.Builder().name("snowballs-eggs-wind").defaultValue(true).build());
    private final Setting<Boolean> potions = sgGeneral.add(new BoolSetting.Builder().name("potions-xp").defaultValue(true).build());
    private final Setting<Boolean> tridents = sgGeneral.add(new BoolSetting.Builder().name("tridents").defaultValue(true).build());
    private final Setting<Boolean> entityHits = sgGeneral.add(new BoolSetting.Builder().name("show-entity-hits").description("Highlight the mob or player it would hit.").defaultValue(true).build());
    private final Setting<SettingColor> lineColor = sgGeneral.add(new ColorSetting.Builder().name("line-color").defaultValue(new SettingColor(255, 255, 255, 200)).build());
    private final Setting<SettingColor> hitColor = sgGeneral.add(new ColorSetting.Builder().name("hit-color").defaultValue(new SettingColor(255, 80, 80, 220)).build());

    private record Proj(double speed, double gravity, double drag, float pitchOffset) {}

    public Trajectories() {
        super(Category.Render, "trajectories", "Shows where projectiles you're holding will land.");
    }

    private Proj projFor(ItemStack s) {
        if (bows.get() && s.is(Items.BOW)) {
            if (!mc.player.isUsingItem()) return null;
            float p = BowItem.getPowerForTime(mc.player.getTicksUsingItem());
            return p < 0.1f ? null : new Proj(p * 3.0, 0.05, 0.99, 0);
        }
        if (bows.get() && s.is(Items.CROSSBOW) && CrossbowItem.isCharged(s)) return new Proj(3.15, 0.05, 0.99, 0);
        if (pearls.get() && s.is(Items.ENDER_PEARL)) return new Proj(1.5, 0.03, 0.99, 0);
        if (throwables.get() && (s.is(Items.SNOWBALL) || s.is(Items.EGG))) return new Proj(1.5, 0.03, 0.99, 0);
        if (throwables.get() && s.is(Items.WIND_CHARGE)) return new Proj(1.5, 0.0, 1.0, 0);
        if (potions.get() && s.is(Items.EXPERIENCE_BOTTLE)) return new Proj(0.7, 0.07, 0.99, -20);
        if (potions.get() && (s.is(Items.SPLASH_POTION) || s.is(Items.LINGERING_POTION))) return new Proj(0.5, 0.05, 0.99, -20);
        if (tridents.get() && s.is(Items.TRIDENT) && mc.player.isUsingItem()) return new Proj(2.5, 0.05, 0.99, 0);
        return null;
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (mc.player == null) return;
        Proj proj = projFor(mc.player.getMainHandItem());
        if (proj == null) proj = projFor(mc.player.getOffhandItem());
        if (proj == null) return;

        float pt = event.tickDelta;
        float yaw = mc.player.getYRot(pt), pitch = mc.player.getXRot(pt);
        float yr = yaw * Mth.DEG_TO_RAD, pr = (pitch + proj.pitchOffset()) * Mth.DEG_TO_RAD;
        Vec3 vel = new Vec3(-Mth.sin(yr) * Mth.cos(pr), -Mth.sin(pr), Mth.cos(yr) * Mth.cos(pr)).normalize().scale(proj.speed());
        Vec3 m = mc.player.getDeltaMovement();
        vel = vel.add(m.x, mc.player.onGround() ? 0 : m.y, m.z);
        Vec3 pos = mc.player.getEyePosition(pt).subtract(0, 0.1, 0);

        Entity hitEntity = null;
        Vec3 land = null;
        for (int i = 0; i < 300; i++) {
            Vec3 next = pos.add(vel);
            var bhr = mc.level.clip(new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
            if (bhr.getType() != HitResult.Type.MISS) next = bhr.getLocation();
            if (entityHits.get()) {
                AABB sweep = new AABB(pos, next).inflate(0.3);
                for (Entity e : mc.level.getEntities(mc.player, sweep, en -> en.isPickable() && !en.isSpectator())) {
                    var hit = e.getBoundingBox().inflate(0.3).clip(pos, next);
                    if (hit.isPresent()) { hitEntity = e; next = hit.get(); break; }
                }
            }
            event.renderer.line(pos.x, pos.y, pos.z, next.x, next.y, next.z, lineColor.get());
            pos = next;
            if (hitEntity != null || bhr.getType() != HitResult.Type.MISS) { land = pos; break; }
            vel = vel.scale(proj.drag()).subtract(0, proj.gravity(), 0);
            if (pos.y < mc.level.getMinY() - 16) break;
        }
        SettingColor side = hitColor.get().copy();
        side.a = hitColor.get().a / 4;
        if (hitEntity != null) event.renderer.box(hitEntity.getBoundingBox(), side, hitColor.get(), ShapeMode.Both, 0);
        else if (land != null) event.renderer.box(land.x - 0.25, land.y - 0.02, land.z - 0.25, land.x + 0.25, land.y + 0.02, land.z + 0.25, side, hitColor.get(), ShapeMode.Both, 0);
    }
}
