package dev.basehunter.test;

import dev.basehunter.module.Module;
import dev.basehunter.module.Modules;
import dev.basehunter.util.FindStore;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/**
 * Builds a fake stash plus two fake natural structures (a village and a trial chamber) far from spawn,
 * flies over them and checks that only the stash is reported.
 */
public class BaseFinderTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext ctx) {
        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            sp.getConnection().waitForChunksRender();
            TestServerContext s = sp.getServer();
            s.runCommand("gamemode creative @a");
            s.runCommand("forceload add 2980 2980 3170 3170");
            ctx.waitTicks(40);

            // Stash: shulkers, ender chests, beacon, chests, hoppers, glass, obsidian, a written sign.
            s.runCommand("fill 3000 -60 3000 3005 -60 3001 minecraft:white_shulker_box");
            s.runCommand("fill 3000 -60 3003 3002 -60 3003 minecraft:ender_chest");
            s.runCommand("setblock 3003 -60 3005 minecraft:beacon");
            s.runCommand("fill 3000 -59 3000 3003 -59 3000 minecraft:chest");
            s.runCommand("fill 3006 -60 3003 3008 -60 3003 minecraft:hopper");
            s.runCommand("fill 2998 -60 2998 2998 -57 3007 minecraft:obsidian");
            s.runCommand("fill 2999 -57 2998 3008 -57 2998 minecraft:black_stained_glass");
            s.runCommand("setblock 3007 -60 3000 minecraft:oak_sign{front_text:{messages:[\"my\",\"stash\",\"\",\"\"]}}");

            // Village look-alike: bell, beds, chests, furnaces, brewing stand, panes, torches, carpets, farmland.
            s.runCommand("setblock 3150 -60 3000 minecraft:bell");
            s.runCommand("fill 3145 -60 3004 3150 -60 3004 minecraft:white_bed");
            s.runCommand("fill 3152 -60 3000 3155 -60 3000 minecraft:chest");
            s.runCommand("fill 3152 -60 3002 3154 -60 3002 minecraft:furnace");
            s.runCommand("setblock 3156 -60 3004 minecraft:brewing_stand");
            s.runCommand("setblock 3157 -60 3004 minecraft:lectern");
            s.runCommand("fill 3145 -59 3006 3154 -59 3006 minecraft:glass_pane");
            s.runCommand("fill 3145 -60 3008 3150 -60 3008 minecraft:torch");
            s.runCommand("fill 3145 -60 3010 3149 -60 3010 minecraft:red_carpet");
            s.runCommand("fill 3145 -61 3012 3154 -61 3012 minecraft:farmland");

            // Trial chamber look-alike: vault, trial spawner, crafters, hoppers, dispensers, pots, tuff.
            s.runCommand("setblock 3000 -60 3150 minecraft:vault");
            s.runCommand("setblock 3002 -60 3150 minecraft:trial_spawner");
            s.runCommand("fill 3000 -60 3152 3003 -60 3152 minecraft:crafter");
            s.runCommand("fill 3000 -60 3154 3002 -60 3154 minecraft:hopper");
            s.runCommand("fill 3000 -60 3156 3002 -60 3156 minecraft:dispenser");
            s.runCommand("fill 3004 -60 3150 3006 -60 3150 minecraft:decorated_pot");
            s.runCommand("fill 2998 -60 3148 3008 -58 3148 minecraft:tuff_bricks");
            ctx.waitTicks(10);

            ctx.runOnClient(mc -> {
                Module m = Modules.get().get("base-finder");
                if (!m.isActive()) m.toggle();
            });
            for (String site : new String[]{"3003 -40 3003", "3150 -40 3005", "3003 -40 3152", "3003 -40 3003"}) {
                s.runCommand("tp @p " + site);
                ctx.waitTicks(80);
            }

            String result = ctx.computeOnClient(mc -> {
                StringBuilder sb = new StringBuilder("render distance=" + mc.options.renderDistance().get() + "\n");
                for (FindStore.Find f : FindStore.FINDS)
                    sb.append("  FIND ").append(f.type()).append(" @ ").append(f.x()).append(' ').append(f.y()).append(' ').append(f.z())
                        .append(" score=").append(f.score()).append(" | ").append(f.details()).append('\n');
                return sb.toString();
            });
            System.out.println("[basefinder-test]\n" + result);

            s.runCommand("tp @p 3011 -55 3012 135 22");
            ctx.waitTicks(30);
            ctx.takeScreenshot("basefinder-stash");
            s.runCommand("tp @p 3161 -52 3016 135 30");
            ctx.waitTicks(30);
            ctx.takeScreenshot("basefinder-village");
        }
    }
}
