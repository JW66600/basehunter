package dev.basehunter.modules.combat;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.GameLeftEvent;
import dev.basehunter.event.PacketEvent;
import dev.basehunter.event.Render3DEvent;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import dev.basehunter.util.FakeEntities;
import dev.basehunter.util.Friends;
import dev.basehunter.util.InvUtils;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * Offhand manager in the style of LiquidBounce's AutoTotem/Offhand:
 * millisecond timing checked every frame, "inventory constraints" (start, click and close delays, no-move,
 * require open inventory, simulated inventory close), a safe-time offhand item, sword gapple,
 * a hotbar fallback when the inventory can't be clicked, and an instant re-totem after a pop.
 */
public class AutoTotem extends Module {
    public enum Mode { Strict, Smart }
    public enum Method { OffhandKey, Pickup }
    public enum SafeItem { Restore, Nothing, Gapple, Crystal, Shield }

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgSmart = settings.createGroup("Smart Mode");
    private final SettingGroup sgInv = settings.createGroup("Inventory Constraints");
    private final SettingGroup sgSpeed = settings.createGroup("Speed");
    private final SettingGroup sgNotify = settings.createGroup("Notifications");

    // General
    private final Setting<Mode> mode = sgGeneral.add(new EnumSetting.Builder<Mode>().name("mode")
        .description("Strict: always hold a totem. Smart: only when in danger, otherwise hold your safe item.").defaultValue(Mode.Strict).build());
    private final Setting<Method> method = sgGeneral.add(new EnumSetting.Builder<Method>().name("swap-method")
        .description("OffhandKey: one click, same packet as pressing F over a slot. Pickup: classic pick-up/put-down clicks.").defaultValue(Method.OffhandKey).build());
    private final Setting<Boolean> includeHotbar = sgGeneral.add(new BoolSetting.Builder().name("take-from-hotbar")
        .description("Allow taking totems from the hotbar (off keeps hotbar totems for manual use).").defaultValue(true).build());
    private final Setting<Boolean> hotbarFirst = sgGeneral.add(new BoolSetting.Builder().name("hotbar-first").description("Use hotbar totems before inventory ones.").defaultValue(false).visible(includeHotbar::get).build());

    // Smart
    private final Setting<Integer> health = sgSmart.add(new IntSetting.Builder().name("health").description("Hold a totem at or below this health (incl. absorption). 20 = full.").defaultValue(14).range(1, 36).visible(this::smart).build());
    private final Setting<Boolean> elytra = sgSmart.add(new BoolSetting.Builder().name("while-flying").description("Always hold a totem while elytra flying.").defaultValue(true).visible(this::smart).build());
    private final Setting<Double> fallDistance = sgSmart.add(new DoubleSetting.Builder().name("fall-distance").description("Hold a totem when falling further than this (0 = off).").defaultValue(10).min(0).sliderMax(60).visible(this::smart).build());
    private final Setting<Integer> crystalRange = sgSmart.add(new IntSetting.Builder().name("crystal-range").description("Hold a totem when an end crystal is this close (0 = off).").defaultValue(8).range(0, 16).visible(this::smart).build());
    private final Setting<Integer> playerRange = sgSmart.add(new IntSetting.Builder().name("enemy-range").description("Hold a totem when a non-friend player is this close (0 = off).").defaultValue(6).range(0, 32).visible(this::smart).build());
    private final Setting<Integer> safeTicks = sgSmart.add(new IntSetting.Builder().name("safe-ticks").description("How long you must be safe before the safe item goes in.").defaultValue(40).range(0, 200).visible(this::smart).build());
    private final Setting<SafeItem> safeItem = sgSmart.add(new EnumSetting.Builder<SafeItem>().name("safe-item")
        .description("What to hold while safe. Restore: whatever you had before the totem.").defaultValue(SafeItem.Restore).visible(this::smart).build());
    private final Setting<Boolean> swordGapple = sgSmart.add(new BoolSetting.Builder().name("sword-gapple")
        .description("Hold right click with a sword or axe to put a golden apple in your offhand (only while safe).").defaultValue(true).visible(this::smart).build());

    // Inventory constraints (LiquidBounce style)
    private final Setting<Integer> startMin = sgInv.add(new IntSetting.Builder().name("start-delay-min").description("Milliseconds before the first click, like the time it takes to open your inventory.").defaultValue(0).range(0, 1000).sliderRange(0, 500).build());
    private final Setting<Integer> startMax = sgInv.add(new IntSetting.Builder().name("start-delay-max").defaultValue(40).range(0, 1000).sliderRange(0, 500).build());
    private final Setting<Integer> clickMin = sgInv.add(new IntSetting.Builder().name("click-delay-min").description("Milliseconds between clicks in the same inventory session.").defaultValue(50).range(0, 1000).sliderRange(0, 500).build());
    private final Setting<Integer> clickMax = sgInv.add(new IntSetting.Builder().name("click-delay-max").defaultValue(90).range(0, 1000).sliderRange(0, 500).build());
    private final Setting<Integer> closeDelay = sgInv.add(new IntSetting.Builder().name("close-delay").description("Milliseconds the simulated inventory stays open after the last click.").defaultValue(60).range(0, 1000).sliderRange(0, 500).build());
    private final Setting<Boolean> requireOpen = sgInv.add(new BoolSetting.Builder().name("requires-inventory-open").description("Only click while your inventory screen is open (most legit, slowest).").defaultValue(false).build());
    private final Setting<Boolean> noMove = sgInv.add(new BoolSetting.Builder().name("no-move").description("Stop moving and sprinting while the simulated inventory is open.").defaultValue(true).build());
    private final Setting<Boolean> simulate = sgInv.add(new BoolSetting.Builder().name("simulate-inventory").description("Send an inventory close packet after clicking, like a player closing their inventory.").defaultValue(true).build());
    private final Setting<Boolean> pauseUsing = sgInv.add(new BoolSetting.Builder().name("pause-while-using").description("No clicks while eating, drinking, blocking or drawing a bow.").defaultValue(true).build());
    private final Setting<Boolean> pauseScreens = sgInv.add(new BoolSetting.Builder().name("pause-in-other-screens").description("Don't click while a chest or other container is open.").defaultValue(true).build());

    // Speed
    private final Setting<Boolean> popRushSetting = sgSpeed.add(new BoolSetting.Builder().name("instant-after-pop").description("Right after a pop, put the next totem in on the very next frame, ignoring every delay.").defaultValue(true).build());
    private final Setting<Integer> directHp = sgSpeed.add(new IntSetting.Builder().name("send-directly-health").description("At or below this health, skip all delays and no-move.").defaultValue(8).range(0, 36).build());
    private final Setting<Boolean> hotbarFallback = sgSpeed.add(new BoolSetting.Builder().name("hotbar-fallback")
        .description("If the offhand can't be filled (container open, inventory-only), hold a hotbar totem in your main hand while in danger.").defaultValue(true).build());

    // Notifications
    private final Setting<Boolean> popChat = sgNotify.add(new BoolSetting.Builder().name("own-pops").description("Chat message when you pop a totem.").defaultValue(true).build());
    private final Setting<Boolean> otherPops = sgNotify.add(new BoolSetting.Builder().name("other-pops").description("Chat message when players near you pop totems (with their count).").defaultValue(true).build());
    private final Setting<Integer> lowWarn = sgNotify.add(new IntSetting.Builder().name("low-warning").description("Warn when you have this many totems or fewer left (0 = off).").defaultValue(2).range(0, 10).build());

    private final Random random = new Random();
    private final Map<String, Integer> pops = new HashMap<>();

    private boolean danger, popRush, sessionOpen;
    private int safeFor, count, lastWarned = -1, fallbackPrev = -1;
    private long needSince = -1, nextClickAt, sessionCloseAt;
    private Item restoreItem, gappleBack;

    public AutoTotem() {
        super(Category.Combat, "auto-totem", "LiquidBounce-style offhand manager: totem with ms timing, inventory constraints and safe items.");
    }

    private boolean smart() { return mode.get() == Mode.Smart; }

    @Override
    public void onActivate() {
        needSince = -1;
        sessionOpen = false;
        restoreItem = null;
        gappleBack = null;
        popRush = false;
        fallbackPrev = -1;
    }

    @Override
    public void onDeactivate() {
        if (sessionOpen) closeSession();
        endFallback();
    }

    @EventHandler
    private void onLeave(GameLeftEvent event) { pops.clear(); sessionOpen = false; fallbackPrev = -1; }

    // ---------------- state ----------------

    private float hp() { return mc.player.getHealth() + mc.player.getAbsorptionAmount(); }

    private boolean computeDanger() {
        if (!smart()) return true;
        var p = mc.player;
        if (hp() <= health.get()) return true;
        if (elytra.get() && p.isFallFlying()) return true;
        if (fallDistance.get() > 0 && p.fallDistance > fallDistance.get()) return true;
        if (crystalRange.get() > 0 || playerRange.get() > 0) {
            for (Entity e : mc.level.entitiesForRendering()) {
                if (FakeEntities.is(e)) continue;
                if (crystalRange.get() > 0 && e instanceof EndCrystal && e.distanceTo(p) <= crystalRange.get()) return true;
                if (playerRange.get() > 0 && e instanceof Player o && o != p && !Friends.isFriend(o) && o.distanceTo(p) <= playerRange.get()) return true;
            }
        }
        return false;
    }

    private boolean urgent() { return popRush || hp() <= directHp.get(); }

    private boolean canClick() {
        var p = mc.player;
        if (pauseUsing.get() && p.isUsingItem() && !urgent()) return false;
        var screen = mc.gui.screen();
        if (requireOpen.get() && !(screen instanceof InventoryScreen)) return false;
        if (screen != null && !(screen instanceof InventoryScreen) && pauseScreens.get()) return false;
        return p.containerMenu == p.inventoryMenu;
    }

    private long ms(int lo, int hi) {
        int a = Math.min(lo, hi), b = Math.max(lo, hi);
        return (a + (b > a ? random.nextInt(b - a + 1) : 0)) * 1_000_000L;
    }

    private InvUtils.FindItemResult findTotem() {
        if (hotbarFirst.get() && includeHotbar.get()) {
            InvUtils.FindItemResult h = InvUtils.find(s -> s.is(Items.TOTEM_OF_UNDYING), 0, 8);
            if (h.found()) return h;
        }
        return InvUtils.find(s -> s.is(Items.TOTEM_OF_UNDYING), includeHotbar.get() ? 0 : 9, 35);
    }

    private int findItem(Item item) {
        if (item == null) return -1;
        InvUtils.FindItemResult r = InvUtils.find(s -> s.is(item), 0, 35);
        return r.found() ? r.slot() : -1;
    }

    private Item safeTarget() {
        return switch (safeItem.get()) {
            case Restore -> restoreItem;
            case Nothing -> null;
            case Gapple -> InvUtils.find(Items.ENCHANTED_GOLDEN_APPLE).found() ? Items.ENCHANTED_GOLDEN_APPLE : Items.GOLDEN_APPLE;
            case Crystal -> Items.END_CRYSTAL;
            case Shield -> Items.SHIELD;
        };
    }

    /** Inventory index to swap into the offhand right now, or -1. */
    private int wantedSlot() {
        var p = mc.player;
        ItemStack off = p.getOffhandItem();
        boolean holdingTotem = off.is(Items.TOTEM_OF_UNDYING);

        if (danger) {
            gappleBack = null;
            if (holdingTotem) return -1;
            InvUtils.FindItemResult t = findTotem();
            if (!t.found()) return -1;
            if (smart() && !off.isEmpty() && restoreItem == null) restoreItem = off.getItem();
            return t.slot();
        }
        if (!smart()) return -1;

        // Sword gapple: hold use with a weapon while safe
        boolean weapon = p.getMainHandItem().is(ItemTags.SWORDS) || p.getMainHandItem().is(ItemTags.AXES);
        if (swordGapple.get() && weapon && mc.options.keyUse.isDown()) {
            if (off.is(Items.GOLDEN_APPLE) || off.is(Items.ENCHANTED_GOLDEN_APPLE)) return -1;
            int g = findItem(Items.ENCHANTED_GOLDEN_APPLE);
            if (g < 0) g = findItem(Items.GOLDEN_APPLE);
            if (g >= 0 && gappleBack == null) gappleBack = off.isEmpty() ? Items.AIR : off.getItem();
            return g;
        }
        if (gappleBack != null && !p.isUsingItem()) {
            Item back = gappleBack;
            if (back == Items.AIR || off.is(back)) { gappleBack = null; return -1; }
            int s = findItem(back);
            if (s < 0) gappleBack = null;
            return s;
        }

        if (safeFor < safeTicks.get()) return -1;
        Item want = safeTarget();
        if (want == null || off.is(want)) {
            if (want != null && safeItem.get() == SafeItem.Restore) restoreItem = null;
            return -1;
        }
        int s = findItem(want);
        if (s < 0 && safeItem.get() == SafeItem.Restore) restoreItem = null;
        return s;
    }

    // ---------------- clicking ----------------

    private void click(int slot) {
        if (method.get() == Method.OffhandKey) InvUtils.swapToOffhand(slot);
        else InvUtils.move(slot, InvUtils.OFFHAND);
    }

    private void closeSession() {
        sessionOpen = false;
        if (simulate.get() && mc.player != null && mc.gui.screen() == null && mc.player.containerMenu == mc.player.inventoryMenu)
            mc.player.connection.send(new ServerboundContainerClosePacket(mc.player.inventoryMenu.containerId));
    }

    private void endFallback() {
        if (fallbackPrev >= 0 && mc.player != null) mc.player.getInventory().setSelectedSlot(fallbackPrev);
        fallbackPrev = -1;
    }

    private void process() {
        if (mc.player == null || mc.level == null) return;
        long now = System.nanoTime();

        // hold still while the simulated inventory is open
        if (sessionOpen && noMove.get() && !urgent()) InvUtils.freezeTicks = Math.max(InvUtils.freezeTicks, 1);

        int slot = wantedSlot();
        if (slot < 0) {
            needSince = -1;
            if (sessionOpen && now >= sessionCloseAt) closeSession();
            if (fallbackPrev >= 0 && (!danger || mc.player.getOffhandItem().is(Items.TOTEM_OF_UNDYING))) endFallback();
            if (popRush && mc.player.getOffhandItem().is(Items.TOTEM_OF_UNDYING)) popRush = false;
            return;
        }

        if (!canClick()) {
            if (danger && hotbarFallback.get() && urgent()) tryFallback();
            return;
        }

        boolean fast = urgent();
        if (needSince < 0) {
            needSince = now;
            nextClickAt = Math.max(nextClickAt, now + (sessionOpen ? ms(clickMin.get(), clickMax.get()) : ms(startMin.get(), startMax.get())));
        }
        if (!fast && now < nextClickAt) return;

        if (!sessionOpen && noMove.get() && !fast) {
            mc.player.setSprinting(false);
            InvUtils.freezeTicks = Math.max(InvUtils.freezeTicks, 1);
        }
        click(slot);
        sessionOpen = true;
        sessionCloseAt = now + closeDelay.get() * 1_000_000L;
        nextClickAt = now + ms(clickMin.get(), clickMax.get());
        needSince = -1;
        if (danger) { popRush = false; endFallback(); }
    }

    private void tryFallback() {
        var inv = mc.player.getInventory();
        if (mc.player.getMainHandItem().is(Items.TOTEM_OF_UNDYING) || mc.player.isUsingItem()) return;
        InvUtils.FindItemResult h = InvUtils.findInHotbar(Items.TOTEM_OF_UNDYING);
        if (!h.found() || h.isOffhand()) return;
        if (fallbackPrev < 0) fallbackPrev = inv.getSelectedSlot();
        inv.setSelectedSlot(h.slot());
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        var p = mc.player;
        boolean holding = p.getOffhandItem().is(Items.TOTEM_OF_UNDYING);
        count = InvUtils.find(s -> s.is(Items.TOTEM_OF_UNDYING), 0, 35).count() + (holding ? p.getOffhandItem().getCount() : 0);
        if (lowWarn.get() > 0 && count <= lowWarn.get() && count != lastWarned) {
            warning("Only (highlight)%d(default) totem%s left!", count, count == 1 ? "" : "s");
            lastWarned = count;
        } else if (count > lowWarn.get()) lastWarned = -1;

        danger = computeDanger();
        safeFor = danger ? 0 : safeFor + 1;
        process();
    }

    /** Checked every frame too, so millisecond delays and pop rushes aren't rounded up to whole ticks. */
    @EventHandler
    private void onFrame(Render3DEvent event) { process(); }

    @EventHandler
    private void onReceive(PacketEvent.Receive event) {
        if (!(event.packet instanceof ClientboundEntityEventPacket pkt) || pkt.getEventId() != 35 || mc.level == null) return;
        Entity e = pkt.getEntity(mc.level);
        if (!(e instanceof Player pl)) return;
        String name = pl.getName().getString();
        int n = pops.merge(name, 1, Integer::sum);
        if (pl == mc.player) {
            if (popChat.get()) warning("You popped a totem! (%d this session)", n);
            if (popRushSetting.get()) popRush = true;
            danger = true;
            safeFor = 0;
        } else if (otherPops.get()) {
            info("(highlight)%s(default) popped %d totem%s", name, n, n == 1 ? "" : "s");
        }
    }

    @Override
    public String getInfoString() { return String.valueOf(count); }
}
