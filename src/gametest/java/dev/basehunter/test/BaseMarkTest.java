package dev.basehunter.test;

import dev.basehunter.module.Module;
import dev.basehunter.module.Modules;
import dev.basehunter.modules.base.BaseMarking;
import dev.basehunter.modules.render.Freecam;
import dev.basehunter.util.BaseMarks;
import dev.basehunter.util.FindStore;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * New base finder detectors (sky build, placed bedrock, bubble elevator, certain blocks, item frame, lit portal,
 * animal pen) and free cam marking: good / destroyed / not a base, suppression of rejected spots, learning, saving.
 */
public class BaseMarkTest implements FabricClientGameTest {
    record Site(String name, int x, int y, int z) {}

    @Override
    public void runTest(ClientGameTestContext ctx) {
        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            sp.getConnection().waitForChunksRender();
            TestServerContext s = sp.getServer();
            s.runCommand("gamemode spectator @a");
            s.runCommand("gamerule doMobSpawning false");
            List<Site> sites = List.of(
                new Site("sky build", 6000, 280, 6000), new Site("placed bedrock", 6400, -50, 6000), new Site("bubble elevator", 6800, -55, 6000),
                new Site("certain blocks", 6000, -60, 6400), new Site("item frame", 6400, -59, 6400), new Site("lit portal", 6800, -58, 6400),
                new Site("animal pen", 6000, -60, 6800), new Site("lone shulker (must NOT be found)", 6400, -60, 6800));
            for (Site site : sites) s.runCommand("forceload add " + (site.x - 8) + " " + (site.z - 8) + " " + (site.x + 8) + " " + (site.z + 8));
            ctx.waitTicks(40);

            s.runCommand("fill 5998 280 5998 6002 280 6002 minecraft:glass");
            s.runCommand("fill 6400 -50 6000 6402 -50 6000 minecraft:bedrock");
            s.runCommand("fill 6799 -61 5999 6801 -50 6001 minecraft:glass");
            s.runCommand("setblock 6800 -61 6000 minecraft:soul_sand");
            s.runCommand("fill 6800 -60 6000 6800 -50 6000 minecraft:water");
            s.runCommand("setblock 6000 -60 6400 minecraft:white_shulker_box");
            s.runCommand("setblock 6002 -60 6401 minecraft:ender_chest");
            s.runCommand("setblock 6400 -59 6399 minecraft:stone");
            s.runCommand("summon minecraft:item_frame 6400 -59 6400 {Facing:3b,Item:{id:\"minecraft:diamond_sword\",count:1}}");
            s.runCommand("fill 6799 -60 6400 6802 -56 6400 minecraft:obsidian");
            s.runCommand("fill 6800 -59 6400 6801 -57 6400 minecraft:air");
            s.runCommand("fill 6800 -59 6400 6801 -57 6400 minecraft:nether_portal");
            for (int i = 0; i < 14; i++) s.runCommand("summon minecraft:cow " + (5996 + i % 5 * 2) + " -60 " + (6796 + i / 5 * 3) + " {NoAI:1b}");
            s.runCommand("setblock 6400 -60 6800 minecraft:white_shulker_box");
            ctx.waitTicks(20);

            ctx.runOnClient(mc -> {
                for (Module m : Modules.get().getAll()) if (m.isActive() && !m.name.equals("hud") && !m.name.equals("menu")) m.toggle();
                Module bf = Modules.get().get("base-finder");
                bf.settings.get("min-distance-from-spawn").parse("0");
                if (!bf.isActive()) bf.toggle();
            });
            for (Site site : sites) {
                s.runCommand("tp @p " + site.x + " " + Math.max(-40, Math.min(site.y + 20, 300)) + " " + (site.z - 30));
                ctx.waitTicks(150);
            }

            List<String> fails = new ArrayList<>();
            String report = ctx.computeOnClient(mc -> {
                StringBuilder sb = new StringBuilder();
                for (FindStore.Find f : FindStore.FINDS) sb.append("  ").append(f.type()).append(" ").append(f.score()).append(" @ ").append(f.x()).append(' ').append(f.y()).append(' ').append(f.z()).append(" | ").append(f.details()).append('\n');
                return sb.toString();
            });
            System.out.println("[BaseMarkTest] finds:\n" + report);
            for (Site site : sites) {
                boolean must = !site.name.contains("NOT");
                boolean found = ctx.computeOnClient(mc -> findNear(site.x, site.z) != null);
                if (found != must) fails.add(site.name + (must ? " was not found" : " was found but shouldn't be"));
            }

            // ---- marking from free cam ----
            ctx.runOnClient(mc -> { Module fc = Modules.get().get("freecam"); if (!fc.isActive()) fc.toggle(); });
            ctx.waitTicks(2);
            String good = mark(ctx, 6000, 6000, 0, BaseMarks.Status.GOOD);
            if (good != null) fails.add(good);
            ctx.takeScreenshot("mark-good");
            String destroyed = mark(ctx, 6400, 6000, 2, BaseMarks.Status.DESTROYED);
            if (destroyed != null) fails.add(destroyed);
            String rejected = mark(ctx, 6000, 6400, 1, BaseMarks.Status.NOT_BASE);
            if (rejected != null) fails.add(rejected);
            ctx.takeScreenshot("mark-not-a-base");
            boolean gone = ctx.computeOnClient(mc -> findNear(6000, 6400) == null);
            if (!gone) fails.add("'not a base' find still listed");

            // same button again = unmark
            String undo = ctx.computeOnClient(mc -> {
                BaseMarking.Target t = aimAt(mc, 6400, -50, 6000);
                if (t == null) return "could not aim at destroyed base for undo";
                BaseMarking.click(2);
                return BaseMarks.near("overworld", 6400, 6000, 16) == null ? null : "middle click twice didn't remove the mark";
            });
            if (undo != null) fails.add(undo);
            ctx.runOnClient(mc -> BaseMarking.click(2)); // put it back: destroyed

            // learning: the shulker box was in a rejected find, so it should count for less now
            double pen = ctx.computeOnClient(mc -> BaseMarks.penalty(BuiltInRegistries.BLOCK.getValue(Identifier.tryParse("minecraft:white_shulker_box"))));
            if (pen >= 1) fails.add("no learning from 'not a base' (shulker penalty " + pen + ")");

            // rescan everything: the rejected spot must not come back, the others must stay
            ctx.runOnClient(mc -> { Modules.get().get("freecam").toggle(); Module bf = Modules.get().get("base-finder"); bf.toggle(); bf.toggle(); });
            s.runCommand("tp @p 6000 -40 6370");
            ctx.waitTicks(200);
            boolean back = ctx.computeOnClient(mc -> findNear(6000, 6400) != null);
            if (back) fails.add("rejected spot was reported again after a rescan");

            // saved to disk
            ctx.waitTicks(20);
            String disk = ctx.computeOnClient(mc -> {
                try {
                    var p = FindStore.folder().resolve("marks.db");
                    var lines = java.nio.file.Files.readAllLines(p);
                    var f = java.nio.file.Files.readAllLines(FindStore.folder().resolve("finds.db"));
                    return lines.size() == 3 && !f.isEmpty() ? null : "marks.db has " + lines.size() + " lines, finds.db " + f.size();
                } catch (Exception e) { return "marks not saved: " + e; }
            });
            if (disk != null) fails.add(disk);

            // ---- review screen ----
            ctx.runOnClient(mc -> mc.gui.setScreen(new dev.basehunter.gui.MarksScreen(null)));
            ctx.waitTicks(10);
            ctx.takeScreenshot("marks-review");
            String review = ctx.computeOnClient(mc -> {
                // "not a base" -> good from the list brings the find back
                BaseMarks.Mark no = BaseMarks.near("overworld", 6000, 6400, 24);
                if (no == null || no.status() != BaseMarks.Status.NOT_BASE) return "rejected mark missing before review";
                BaseMarking.changeStatus(no, BaseMarks.Status.GOOD);
                if (findNear(6000, 6400) == null) return "changing 'not a base' to good didn't bring the find back";
                BaseMarks.Mark now = BaseMarks.near("overworld", 6000, 6400, 24);
                if (now == null || now.status() != BaseMarks.Status.GOOD) return "status change from the list didn't stick";
                // good -> not a base hides it again
                BaseMarking.changeStatus(now, BaseMarks.Status.NOT_BASE);
                if (findNear(6000, 6400) != null) return "changing to 'not a base' from the list didn't hide the find";
                // delete
                BaseMarks.Mark d = BaseMarks.near("overworld", 6400, 6000, 24);
                BaseMarking.deleteMark(d);
                if (BaseMarks.near("overworld", 6400, 6000, 24) != null) return "delete from the list didn't work";
                BaseMarks.set(findNear(6400, 6000), BaseMarks.Status.DESTROYED);
                return null;
            });
            if (review != null) fails.add(review);
            ctx.runOnClient(mc -> mc.gui.setScreen(dev.basehunter.gui.BaseMapScreen.focused(6400, 6200)));
            ctx.waitTicks(10);
            ctx.takeScreenshot("marks-on-map");
            ctx.runOnClient(mc -> mc.gui.setScreen(null));

            System.out.println("[BaseMarkTest] marks: "+ ctx.computeOnClient(mc -> BaseMarks.MARKS.toString()));
            if (!fails.isEmpty()) throw new AssertionError("BaseMarkTest failed:\n - " + String.join("\n - ", fails) + "\nFinds:\n" + report);
            System.out.println("[BaseMarkTest] ALL PASSED");
        }
    }

    private static FindStore.Find findNear(int x, int z) {
        for (FindStore.Find f : FindStore.FINDS) if (Math.abs(f.x() - x) <= 24 && Math.abs(f.z() - z) <= 24) return f;
        return null;
    }

    /** Puts the free cam 40 blocks south-up of the find, looks at it, clicks. */
    private static String mark(ClientGameTestContext ctx, int x, int z, int button, BaseMarks.Status want) {
        String pre = ctx.computeOnClient(mc -> {
            FindStore.Find f = findNear(x, z);
            if (f == null) return "no find at " + x + " " + z + " to mark";
            aimAt(mc, f.x(), f.y(), f.z());
            return null;
        });
        if (pre != null) return pre;
        ctx.waitTicks(3); // camera moves on the next frame
        return ctx.computeOnClient(mc -> {
            FindStore.Find f = findNear(x, z);
            BaseMarking.Target t = BaseMarking.aimed();
            if (t == null || t.find() == null || !t.find().equals(f)) return "crosshair not on the find at " + x + " " + z + " (target " + t + ")";
            BaseMarking.click(button);
            BaseMarks.Mark m = BaseMarks.near("overworld", x, z, 24);
            return m != null && m.status() == want ? null : "mark at " + x + " " + z + " is " + (m == null ? "missing" : m.status()) + ", wanted " + want;
        });
    }

    private static BaseMarking.Target aimAt(net.minecraft.client.Minecraft mc, int x, int y, int z) {
        Freecam fc = Freecam.INSTANCE;
        Vec3 target = new Vec3(x + 0.5, y + 0.5, z + 0.5);
        Vec3 cam = target.add(12, 25, 35);
        fc.pos = fc.prevPos = cam;
        Vec3 d = target.subtract(cam);
        fc.yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
        fc.pitch = (float) -Math.toDegrees(Math.asin(d.y / d.length()));
        return BaseMarking.aimed();
    }
}
