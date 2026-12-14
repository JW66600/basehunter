package dev.basehunter.test;

import dev.basehunter.module.Module;
import dev.basehunter.module.Modules;
import dev.basehunter.modules.base.HiddenBases;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds hidden-base set-ups and natural look-alikes, then checks the tiers Hidden Bases gives them:
 * a lone ender chest (medium), a shulker boxed in obsidian deep in stone (very high), a dug room (medium+),
 * a dug tunnel (low), and things that must NOT be flagged: a lone crafting table, a village and lava-made obsidian.
 */
public class HiddenBasesTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext ctx) {
        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            sp.getConnection().waitForChunksRender();
            TestServerContext s = sp.getServer();
            s.runCommand("gamemode spectator @a");
            // forceload is capped at 256 chunks per command, so load each site on its own
            for (String area : new String[]{"3990 4190 4010 4210", "4090 4090 4150 4150", "3990 4390 4010 4410", "4280 3990 4320 4010", "3990 4590 4010 4610"})
                s.runCommand("forceload add " + area);
            ctx.waitTicks(40);

            // A: one ender chest on its own
            s.runCommand("setblock 4000 -60 4200 minecraft:ender_chest");
            // B: a solid stone hill, 40 tall, to dig into
            for (int y = -60; y < -20; y += 10) s.runCommand("fill 4100 " + y + " 4100 4140 " + (y + 9) + " 4140 minecraft:stone");
            //    B1: shulker boxed in obsidian, ~29 below the surface
            s.runCommand("fill 4108 -51 4108 4110 -49 4110 minecraft:obsidian");
            s.runCommand("setblock 4109 -50 4109 minecraft:white_shulker_box");
            //    B2: dug room 5x3x5 with a chest and a furnace
            s.runCommand("fill 4126 -45 4126 4130 -43 4130 minecraft:air");
            s.runCommand("setblock 4126 -45 4126 minecraft:chest");
            s.runCommand("setblock 4127 -45 4126 minecraft:furnace");
            //    B3: a 1x2 tunnel 12 long, far from the rest
            s.runCommand("fill 4137 -57 4120 4137 -56 4131 minecraft:air");
            // C: a lone crafting table
            s.runCommand("setblock 4000 -60 4400 minecraft:crafting_table");
            // D: village look-alike: bell, dirt paths, chests, furnaces, crafting table
            s.runCommand("setblock 4300 -60 4000 minecraft:bell");
            s.runCommand("fill 4290 -61 4004 4310 -61 4004 minecraft:dirt_path");
            s.runCommand("fill 4302 -60 4000 4303 -60 4000 minecraft:chest");
            s.runCommand("fill 4302 -60 4002 4304 -60 4002 minecraft:furnace");
            s.runCommand("setblock 4305 -60 4002 minecraft:crafting_table");
            // E: obsidian next to lava and water (what lava meeting water makes)
            s.runCommand("fill 4000 -61 4600 4004 -61 4600 minecraft:obsidian");
            s.runCommand("fill 4000 -61 4601 4004 -61 4601 minecraft:lava");
            ctx.waitTicks(10);

            ctx.runOnClient(mc -> {
                for (Module m : Modules.get().getAll()) if (m.isActive() && !m.name.equals("hud") && !m.name.equals("menu")) m.toggle();
                Module m = Modules.get().get("hidden-bases");
                if (!m.isActive()) m.toggle();
            });
            for (String site : new String[]{"4000 -40 4200", "4120 -10 4120", "4000 -40 4400", "4300 -40 4000", "4000 -40 4600", "4120 -10 4120"}) {
                s.runCommand("tp @p " + site);
                ctx.waitTicks(100);
            }

            List<String> fails = new ArrayList<>();
            String report = ctx.computeOnClient(mc -> {
                StringBuilder sb = new StringBuilder("chunks scanned=" + HiddenBases.INSTANCE.chunksScanned() + "\n" + HiddenBases.INSTANCE.debugSummary() + "\n");
                var direct = dev.basehunter.modules.base.HiddenScan.scan(mc.level, mc.level.getChunk(4000 >> 4, 4200 >> 4), true);
                sb.append("direct scan of ender chest chunk: ").append(direct.evidence().size()).append(" evidence, block there=")
                    .append(mc.level.getBlockState(new net.minecraft.core.BlockPos(4000, -60, 4200))).append(", loaded=").append(mc.level.hasChunk(250, 262)).append('\n');
                sb.append("same instance=").append(HiddenBases.INSTANCE == Modules.get().get("hidden-bases")).append(" active=").append(HiddenBases.INSTANCE.isActive()).append('\n');
                for (HiddenBases.Location l : HiddenBases.INSTANCE.locations())
                    sb.append("  ").append(l.tier()).append(' ').append(Math.round(l.score())).append(' ').append(l.type())
                        .append(" @ ").append(l.x()).append(' ').append(l.y()).append(' ').append(l.z()).append(" | ").append(String.join("; ", l.evidence())).append('\n');
                check(fails, "lone ender chest is medium", near(4000, 4200, HiddenBases.Tier.Medium, HiddenBases.Tier.Medium));
                check(fails, "obsidian-boxed shulker is very high", near(4109, 4109, HiddenBases.Tier.VeryHigh, HiddenBases.Tier.VeryHigh));
                check(fails, "dug room is medium or more", near(4128, 4128, HiddenBases.Tier.Medium, HiddenBases.Tier.VeryHigh));
                check(fails, "tunnel is low", near(4137, 4125, HiddenBases.Tier.Low, HiddenBases.Tier.Low));
                check(fails, "lone crafting table is not flagged", absent(4000, 4400));
                check(fails, "village is below medium", below(4302, 4001, HiddenBases.Tier.Medium));
                check(fails, "lava obsidian is not flagged", absent(4002, 4600));
                return sb.toString();
            });
            System.out.println("[hidden-bases-test]\n" + report + (fails.isEmpty() ? "ALL PASSED" : "FAILED: " + fails));

            s.runCommand("tp @p 4116 -47 4116 135 20");
            ctx.waitTicks(30);
            ctx.takeScreenshot("hidden-bases-obsidian");
            if (!fails.isEmpty()) throw new AssertionError("Hidden Bases checks failed: " + fails);
        }
    }

    private static void check(List<String> fails, String name, boolean ok) { if (!ok) fails.add(name); }

    private static HiddenBases.Location at(int x, int z) {
        for (HiddenBases.Location l : HiddenBases.INSTANCE.locations())
            if (x >= l.minX() - 3 && x <= l.maxX() + 3 && z >= l.minZ() - 3 && z <= l.maxZ() + 3) return l;
        return null;
    }

    private static boolean near(int x, int z, HiddenBases.Tier lo, HiddenBases.Tier hi) {
        HiddenBases.Location l = at(x, z);
        return l != null && l.tier().ordinal() >= lo.ordinal() && l.tier().ordinal() <= hi.ordinal();
    }

    private static boolean absent(int x, int z) { return at(x, z) == null; }

    private static boolean below(int x, int z, HiddenBases.Tier t) {
        HiddenBases.Location l = at(x, z);
        return l == null || l.tier().ordinal() < t.ordinal();
    }
}
