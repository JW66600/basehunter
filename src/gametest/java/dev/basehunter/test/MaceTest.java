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
                Modules.get().get("mace").settings.get("mode").parse("Auto");
                Modules.get().get("mace").settings.get("fly-height").parse("60");
                Modules.get().get("mace").settings.get("elytra-mace").parse("true");
            });
            int waited = 0;
            boolean shot = false;
            String log = "";
            while (waited < 600) {
                ctx.waitTicks(4);
                waited += 4;
                String ph = ctx.computeOnClient(mc -> Mace.INSTANCE.phase() + " y=" + Math.round(mc.player.getY()) + " fall=" + String.format("%.1f", mc.player.fallDistance)
                    + " dist=" + (Mace.INSTANCE.target() == null ? -1 : Math.round(mc.player.distanceTo(Mace.INSTANCE.target()))) + " held=" + mc.player.getMainHandItem().getItem() + " gliding=" + mc.player.isFallFlying() + " chest=" + mc.player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).getItem());
                if (!ph.equals(log)) { System.out.println("[mace-test] t=" + waited + " " + ph); log = ph; }
                if (!shot && ph.startsWith("Dive")) { ctx.takeScreenshot("mace-ely-dive"); shot = true; }
                if (s.computeOnServer(srv -> zombies(srv, "ely")) == 0) break;
                if (ph.startsWith("Recover") && waited > 40) { }
            }
            int left2 = s.computeOnServer(srv -> zombies(srv, "ely"));
            String hit2 = ctx.computeOnClient(mc -> Mace.INSTANCE.lastHit());
            System.out.println("[mace-test] elytra mace: zombies left " + left2 + " after " + waited + " ticks, last hit: " + hit2);
            if (left2 != 0) fails.add("elytra mace did not kill");
            ctx.takeScreenshot("mace-ely-after");
            ctx.runOnClient(mc -> Modules.get().get("mace").settings.get("elytra-mace").parse("false"));

            // ---- 3: elytra mace Assist: "you" glide in looking 40 degrees off; it must pull the camera on, swap and smash ----
            s.runCommand("clear @a");
            s.runCommand("item replace entity @a armor.chest with minecraft:elytra");
            s.runCommand("item replace entity @a inventory.0 with minecraft:netherite_chestplate");
            s.runCommand("item replace entity @a hotbar.0 with minecraft:diamond_sword");
            s.runCommand("item replace entity @a hotbar.1 with minecraft:mace");
            s.runCommand("summon minecraft:zombie 200 -60 100 {NoAI:1b,Tags:[\"assist\"],PersistenceRequired:1b}");
            s.runCommand("tp @p 186.5 -30 100.5 -50 50");
            ctx.waitTicks(3);
            ctx.runOnClient(mc -> {
                mc.player.getInventory().setSelectedSlot(0);
                Modules.get().get("mace").settings.get("mode").parse("Assist");
                Modules.get().get("mace").settings.get("elytra-mace").parse("true");
            });
            ctx.waitTicks(4);
            ctx.runOnClient(mc -> {
                if (mc.player.tryToStartFallFlying()) mc.getConnection().send(new net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket(mc.player,
                    net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
            });
            int w3 = 0;
            String log3 = "";
            boolean shot3 = false;
            while (w3 < 200 && s.computeOnServer(srv -> zombies(srv, "assist")) > 0) {
                ctx.waitTicks(5);
                w3 += 5;
                String st = ctx.computeOnClient(mc -> Mace.INSTANCE.status() + " | yaw=" + Math.round(mc.player.getYRot()) + " pitch=" + Math.round(mc.player.getXRot())
                    + " y=" + Math.round(mc.player.getY()) + " gliding=" + mc.player.isFallFlying());
                if (!st.equals(log3)) { System.out.println("[mace-test] assist t=" + w3 + " " + st); log3 = st; }
                if (!shot3 && w3 >= 10) { ctx.takeScreenshot("mace-assist"); shot3 = true; }
            }
            int left3 = s.computeOnServer(srv -> zombies(srv, "assist"));
            String after3 = ctx.computeOnClient(mc -> Mace.INSTANCE.lastHit() + " chest=" + mc.player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).getItem());
            System.out.println("[mace-test] assist: zombies left " + left3 + " after " + w3 + " ticks, " + after3);
            if (left3 != 0) fails.add("assist mode did not kill");
            ctx.runOnClient(mc -> Modules.get().get("mace").settings.get("elytra-mace").parse("false"));

            // ---- 4: Wind Burst combo on a 300 HP zombie: after the first smash it must go straight back down, again and again ----
            s.runCommand("clear @a");
            s.runCommand("item replace entity @a armor.chest with minecraft:elytra");
            s.runCommand("item replace entity @a inventory.0 with minecraft:netherite_chestplate");
            s.runCommand("item replace entity @a hotbar.0 with minecraft:diamond_sword");
            s.runCommand("item replace entity @a hotbar.1 with minecraft:mace[enchantments={\"minecraft:wind_burst\":3}]");
            s.runCommand("item replace entity @a hotbar.2 with minecraft:firework_rocket 64");
            s.runCommand("summon minecraft:zombie 260 -60 100 {NoAI:1b,Tags:[\"combo\"],PersistenceRequired:1b,attributes:[{id:\"minecraft:max_health\",base:300}],Health:300f}");
            s.runCommand("tp @p 230.5 -60 100.5 -90 0");
            ctx.waitTicks(10);
            int hits0 = ctx.computeOnClient(mc -> Mace.INSTANCE.hits());
            ctx.runOnClient(mc -> {
                mc.player.getInventory().setSelectedSlot(0);
                Modules.get().get("mace").settings.get("mode").parse("Auto");
                Modules.get().get("mace").settings.get("fly-height").parse("40");
                Modules.get().get("mace").settings.get("return-speed").parse("10");
                Modules.get().get("mace").settings.get("elytra-mace").parse("true");
            });
            int w4 = 0, climbsAfterHit = 0, maxCombo = 0;
            String prev4 = "";
            while (w4 < 900 && s.computeOnServer(srv -> zombies(srv, "combo")) > 0) {
                ctx.waitTicks(4);
                w4 += 4;
                String st = ctx.computeOnClient(mc -> Mace.INSTANCE.phase() + " combo=" + Mace.INSTANCE.combo() + " y=" + Math.round(mc.player.getY()));
                int c = ctx.computeOnClient(mc -> Mace.INSTANCE.combo());
                maxCombo = Math.max(maxCombo, c);
                if (!st.equals(prev4)) { System.out.println("[mace-test] combo t=" + w4 + " " + st); prev4 = st; }
                if (st.startsWith("Climb") && c > 0) climbsAfterHit++;
            }
            int hits4 = ctx.computeOnClient(mc -> Mace.INSTANCE.hits()) - hits0;
            int left4 = s.computeOnServer(srv -> zombies(srv, "combo"));
            System.out.println("[mace-test] wind burst: hits " + hits4 + ", best combo " + maxCombo + ", zombies left " + left4 + " after " + w4 + " ticks");
            if (maxCombo < 2) fails.add("wind burst combo did not chain (best " + maxCombo + ")");
            ctx.runOnClient(mc -> Modules.get().get("mace").settings.get("elytra-mace").parse("false"));

            System.out.println("[mace-test] " + (fails.isEmpty() ? "ALL PASSED" : "FAILED: " + fails));
            if (!fails.isEmpty()) throw new AssertionError("Mace checks failed: " + fails);
        }
    }
}
