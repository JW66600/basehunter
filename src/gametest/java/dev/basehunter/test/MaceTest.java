package dev.basehunter.test;

import dev.basehunter.module.Module;
import dev.basehunter.module.Modules;
import dev.basehunter.modules.combat.Mace;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.List;

/**
 * 1) Falls 12 blocks onto a zombie holding a sword: auto-mace must switch to the mace and smash it dead.
 * 2) Full elytra mace against a zombie 40 blocks away: take off, climb, dive, swap to a chestplate, smash.
 */
public class MaceTest implements FabricClientGameTest {
    private static int zombies(MinecraftServer s, String tag) {
        int n = 0;
        for (var e : s.overworld().getAllEntities()) if (e.isAlive() && e.entityTags().contains(tag)) n++;
        return n;
    }

    @Override
    public void runTest(ClientGameTestContext ctx) {
        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            sp.getConnection().waitForChunksRender();
            TestServerContext s = sp.getServer();
            List<String> fails = new ArrayList<>();
            s.runCommand("gamerule doDaylightCycle false");
            s.runCommand("time set midnight");
            s.runCommand("gamemode survival @a");
            s.runCommand("effect give @a resistance infinite 255 true");
            s.runCommand("effect give @a saturation infinite 255 true");
            ctx.runOnClient(mc -> {
                for (Module m : Modules.get().getAll()) if (m.isActive() && !m.name.equals("hud") && !m.name.equals("menu")) m.toggle();
                Module m = Modules.get().get("mace");
                if (!m.isActive()) m.toggle();
                m.settings.get("mobs").parse("true");
                Module hud = Modules.get().get("mace-hud");
                if (!hud.isActive()) hud.toggle();
            });

            // ---- 1: auto mace from a fall ----
            s.runCommand("clear @a");
            s.runCommand("item replace entity @a hotbar.0 with minecraft:diamond_sword");
            s.runCommand("item replace entity @a hotbar.3 with minecraft:mace");
            s.runCommand("summon minecraft:zombie 100 -60 100 {NoAI:1b,Tags:[\"fall\"],PersistenceRequired:1b}");
            s.runCommand("tp @p 100.5 -48 100.5 0 90");
            ctx.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(0));
            ctx.waitTicks(5);
            ctx.takeScreenshot("mace-falling");
            ctx.waitTicks(40);
            int left1 = s.computeOnServer(srv -> zombies(srv, "fall"));
            String hit1 = ctx.computeOnClient(mc -> Mace.INSTANCE.lastHit() + " | slot now " + mc.player.getInventory().getSelectedSlot());
            System.out.println("[mace-test] fall smash: zombies left " + left1 + ", " + hit1);
            if (left1 != 0) fails.add("fall smash did not kill");
            if (!hit1.contains("blocks")) fails.add("auto-mace did not record a mace hit");

            // ---- 2: elytra mace ----
            s.runCommand("clear @a");
            s.runCommand("item replace entity @a armor.chest with minecraft:elytra");
            s.runCommand("item replace entity @a inventory.0 with minecraft:netherite_chestplate");
            s.runCommand("item replace entity @a hotbar.0 with minecraft:diamond_sword");
            s.runCommand("item replace entity @a hotbar.1 with minecraft:mace");
            s.runCommand("item replace entity @a hotbar.2 with minecraft:firework_rocket 64");
            s.runCommand("summon minecraft:zombie 140 -60 100 {NoAI:1b,Tags:[\"ely\"],PersistenceRequired:1b}");
            s.runCommand("tp @p 100.5 -60 100.5 -90 0");
            ctx.waitTicks(10);
            ctx.runOnClient(mc -> {
                mc.player.getInventory().setSelectedSlot(0);
                Modules.get().get("mace").settings.get("elytra-mace").parse("true");
            });
            int waited = 0;
            boolean shot = false;
            String log = "";
            while (waited < 600) {
                ctx.waitTicks(10);
                waited += 10;
                String ph = ctx.computeOnClient(mc -> Mace.INSTANCE.phase() + " y=" + Math.round(mc.player.getY()) + " fall=" + String.format("%.1f", mc.player.fallDistance)
                    + " gliding=" + mc.player.isFallFlying() + " chest=" + mc.player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).getItem());
                if (!ph.equals(log)) { System.out.println("[mace-test] t=" + waited + " " + ph); log = ph; }
                if (!shot && ph.startsWith("Dive")) { ctx.takeScreenshot("mace-ely-dive"); shot = true; }
                if (s.computeOnServer(srv -> zombies(srv, "ely")) == 0) break;
            }
            int left2 = s.computeOnServer(srv -> zombies(srv, "ely"));
            String hit2 = ctx.computeOnClient(mc -> Mace.INSTANCE.lastHit());
            System.out.println("[mace-test] elytra mace: zombies left " + left2 + " after " + waited + " ticks, last hit: " + hit2);
            if (left2 != 0) fails.add("elytra mace did not kill");
            ctx.takeScreenshot("mace-ely-after");
            ctx.runOnClient(mc -> Modules.get().get("mace").settings.get("elytra-mace").parse("false"));

            System.out.println("[mace-test] " + (fails.isEmpty() ? "ALL PASSED" : "FAILED: " + fails));
            if (!fails.isEmpty()) throw new AssertionError("Mace checks failed: " + fails);
        }
    }
}
