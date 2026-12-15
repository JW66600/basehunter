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
 * Mace checks with real fall damage (no Resistance): a miss that isn't caught kills you and fails the test.
 * Targets: standing, sprinting, zig-zagging, under a roof (must be skipped), vanishing mid-dive (must pull up and live),
 * and a 300 HP runner for the Wind Burst combo. Plus a plain fall smash and Assist mode.
 */
public class MaceTest implements FabricClientGameTest {
    private ClientGameTestContext ctx;
    private TestServerContext s;
    private final List<String> fails = new ArrayList<>();
    private float minHealth = 20;
    private static final String ONLY = System.getenv().getOrDefault("MACE_ONLY", "");
    private static boolean on(String name) { return ONLY.isEmpty() || java.util.Arrays.asList(ONLY.split(",")).contains(name); }
    private int deaths;

    private static int alive(MinecraftServer srv, String tag) {
        int n = 0;
        for (var e : srv.overworld().getAllEntities()) if (e.isAlive() && e.entityTags().contains(tag)) n++;
        return n;
    }

    private void set(String name, String value) {
        ctx.runOnClient(mc -> Modules.get().get("mace").settings.get(name).parse(value));
    }

    private void kit(String mace) {
        s.runCommand("clear @a");
        s.runCommand("effect clear @a");
        s.runCommand("effect give @a saturation infinite 255 true");
        s.runCommand("item replace entity @a armor.head with minecraft:netherite_helmet");
        s.runCommand("item replace entity @a armor.legs with minecraft:netherite_leggings");
        s.runCommand("item replace entity @a armor.feet with minecraft:netherite_boots");
        s.runCommand("item replace entity @a armor.chest with minecraft:elytra");
        s.runCommand("item replace entity @a inventory.0 with minecraft:netherite_chestplate");
        s.runCommand("item replace entity @a hotbar.0 with minecraft:diamond_sword");
        s.runCommand("item replace entity @a hotbar.1 with " + mace);
        s.runCommand("item replace entity @a hotbar.2 with minecraft:firework_rocket 64");
        s.runCommand("effect give @a instant_health 1 10 true");
    }

    /** Watches health every tick; a death counts as a failure and respawns you. */
    private boolean watch() {
        float h = ctx.computeOnClient(mc -> mc.player.getHealth());
        minHealth = Math.min(minHealth, h);
        if (h <= 0 || ctx.computeOnClient(mc -> mc.player.isDeadOrDying())) {
            deaths++;
            ctx.runOnClient(mc -> mc.player.respawn());
            ctx.waitTicks(20);
            return true;
        }
        return false;
    }

    /**
     * Runs elytra mace (Auto) against the tagged target until it's dead or time runs out.
     * mover: command run every tick to move the target (null = stands still); onTick can react mid-run.
     */
    private int run(String name, String tag, int maxTicks, String mover, java.util.function.IntConsumer onTick) {
        int hits0 = ctx.computeOnClient(mc -> Mace.INSTANCE.hits());
        int esc0 = ctx.computeOnClient(mc -> Mace.INSTANCE.escapes());
        int deaths0 = deaths;
        ctx.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(0));
        set("mode", "Auto");
        set("elytra-mace", "true");
        String prev = "";
        int t = 0;
        for (; t < maxTicks; t++) {
            if (mover != null) s.runCommand(mover);
            ctx.waitTick();
            if (onTick != null) onTick.accept(t);
            if (watch()) break;
            if (t % 5 == 0) {
                String st = ctx.computeOnClient(mc -> Mace.INSTANCE.phase() + " " + Mace.INSTANCE.status());
                if (!st.equals(prev)) { System.out.println("[mace-test] " + name + " t=" + t + " " + st); prev = st; }
            }
            if (s.computeOnServer(srv -> alive(srv, tag)) == 0) break;
        }
        set("elytra-mace", "false");
        int left = s.computeOnServer(srv -> alive(srv, tag));
        int hits = ctx.computeOnClient(mc -> Mace.INSTANCE.hits()) - hits0;
        int esc = ctx.computeOnClient(mc -> Mace.INSTANCE.escapes()) - esc0;
        String last = ctx.computeOnClient(mc -> Mace.INSTANCE.lastHit());
        System.out.println("[mace-test] " + name + ": " + (left == 0 ? "KILLED" : "alive") + " in " + t + " ticks, hits " + hits
            + ", pull-ups " + esc + ", deaths " + (deaths - deaths0) + ", last hit " + last);
        for (int i = 0; i < 40; i++) { ctx.waitTick(); if (watch()) break; } // land
        return left;
    }

    @Override
    public void runTest(ClientGameTestContext ctx) {
        this.ctx = ctx;
        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            sp.getConnection().waitForChunksRender();
            s = sp.getServer();
            s.runCommand("gamerule doDaylightCycle false");
            s.runCommand("gamerule doImmediateRespawn true");
            s.runCommand("gamerule doMobSpawning false");
            s.runCommand("kill @e[type=!player]");
            s.runCommand("time set midnight");
            s.runCommand("gamemode survival @a");
            ctx.runOnClient(mc -> {
                for (Module m : Modules.get().getAll()) if (m.isActive() && !m.name.equals("hud") && !m.name.equals("menu")) m.toggle();
                Module m = Modules.get().get("mace");
                if (!m.isActive()) m.toggle();
                m.settings.get("mobs").parse("true");
                Module hud = Modules.get().get("mace-hud");
                if (!hud.isActive()) hud.toggle();
            });
            set("fly-height", "40");

            if (on("fall")) {
            // ---- 1: plain fall smash with auto mace ----
            kit("minecraft:mace");
            s.runCommand("tp @p 100.5 -48 100.5 0 90");
            ctx.waitTicks(10);
            s.runCommand("summon minecraft:zombie 100 -60 100 {NoAI:1b,Tags:[\"fall\"],PersistenceRequired:1b}");
            for (int i = 0; i < 45; i++) { ctx.waitTick(); watch(); }
            int f1 = s.computeOnServer(srv -> alive(srv, "fall"));
            System.out.println("[mace-test] fall smash: " + (f1 == 0 ? "KILLED" : "alive") + ", " + ctx.computeOnClient(mc -> Mace.INSTANCE.lastHit()));
            if (f1 != 0) fails.add("fall smash");
            }
            if (on("stand")) {
            // ---- 2: standing target ----
            kit("minecraft:mace");
            s.runCommand("tp @p 120.5 -60 100.5 -90 0");
            ctx.waitTicks(10);
            s.runCommand("summon minecraft:zombie 160 -60 100 {NoAI:1b,Tags:[\"stand\"],PersistenceRequired:1b}");
            ctx.waitTicks(10);
            if (run("standing", "stand", 600, null, null) != 0) fails.add("standing target");
            }
            if (on("sprint")) {
            // ---- 3: sprinting target (straight line, sprint speed) ----
            kit("minecraft:mace");
            s.runCommand("tp @p 200.5 -60 160.5 -90 0");
            ctx.waitTicks(10);
            s.runCommand("summon minecraft:zombie 240 -60 160 {NoAI:1b,Tags:[\"sprint\"],PersistenceRequired:1b}");
            ctx.waitTicks(10);
            if (run("sprinting", "sprint", 900, "execute as @e[tag=sprint] at @s run tp @s ~0.28 ~ ~", null) != 0) fails.add("sprinting target");
            }
            if (on("zig")) {
            // ---- 4: zig-zag target (changes direction every 1.5 s) ----
            kit("minecraft:mace");
            s.runCommand("tp @p 200.5 -60 240.5 -90 0");
            ctx.waitTicks(10);
            s.runCommand("summon minecraft:zombie 240 -60 240 {NoAI:1b,Tags:[\"zig\"],PersistenceRequired:1b}");
            ctx.waitTicks(10);
            int[] dir = {1};
            int z = run("zig-zag", "zig", 900, null, t -> {
                if (t % 30 == 0) dir[0] = -dir[0];
                s.runCommand("execute as @e[tag=zig] at @s run tp @s ~0.2 ~ ~" + (dir[0] * 0.2));
            });
            if (z != 0) fails.add("zig-zag target");
            }
            if (on("roof")) {
            // ---- 5: target under a roof must be skipped; then the roof goes and it must be killed ----
            kit("minecraft:mace");
            s.runCommand("tp @p 300.5 -60 100.5 -90 0");
            ctx.waitTicks(10);
            s.runCommand("summon minecraft:zombie 330 -60 100 {NoAI:1b,Tags:[\"roof\"],PersistenceRequired:1b}");
            s.runCommand("fill 327 -57 97 333 -57 103 minecraft:stone");
            ctx.waitTicks(10);
            set("mode", "Auto");
            set("elytra-mace", "true");
            ctx.waitTicks(60);
            String roofStatus = ctx.computeOnClient(mc -> Mace.INSTANCE.phase() + " " + Mace.INSTANCE.status());
            boolean took = ctx.computeOnClient(mc -> mc.player.isFallFlying() || !mc.player.onGround());
            System.out.println("[mace-test] covered: " + roofStatus + (took ? " (took off!)" : " (stayed put)"));
            if (took) fails.add("dove at a covered target");
            set("elytra-mace", "false");
            s.runCommand("fill 327 -57 97 333 -57 103 minecraft:air");
            ctx.waitTicks(5);
            if (run("roof removed", "roof", 600, null, null) != 0) fails.add("uncovered target");
            }
            if (on("vanish")) {
            // ---- 6: target vanishes during the dive: must pull up and live ----
            kit("minecraft:mace");
            s.runCommand("tp @p 400.5 -60 100.5 -90 0");
            ctx.waitTicks(10);
            s.runCommand("summon minecraft:zombie 440 -60 100 {NoAI:1b,Tags:[\"gone\"],PersistenceRequired:1b}");
            ctx.waitTicks(10);
            boolean[] removed = {false};
            int deathsBefore = deaths;
            run("vanish", "gone", 500, null, t -> {
                if (removed[0]) return;
                boolean close = ctx.computeOnClient(mc -> Mace.INSTANCE.phase() == Mace.Phase.Dive && mc.player.fallDistance > 15);
                if (close) { s.runCommand("tp @e[tag=gone] 440 -200 100"); removed[0] = true; System.out.println("[mace-test] vanish: target removed mid-dive"); }
            });
            for (int i = 0; i < 80; i++) { ctx.waitTick(); if (watch()) break; }
            System.out.println("[mace-test] vanish: removed=" + removed[0] + " health now " + ctx.computeOnClient(mc -> mc.player.getHealth()) + " deaths " + (deaths - deathsBefore));
            if (!removed[0]) fails.add("vanish scenario never reached the dive");
            if (deaths > deathsBefore) fails.add("died when the target vanished");
            }
            if (on("combo")) {
            // ---- 7: Wind Burst combo on a 300 HP runner ----
            kit("minecraft:mace[enchantments={\"minecraft:wind_burst\":3}]");
            s.runCommand("tp @p 520.5 -60 100.5 -90 0");
            ctx.waitTicks(10);
            s.runCommand("summon minecraft:zombie 560 -60 100 {NoAI:1b,Tags:[\"combo\"],PersistenceRequired:1b,attributes:[{id:\"minecraft:max_health\",base:300}],Health:300f}");
            ctx.waitTicks(10);
            set("return-speed", "7");
            int[] best = {0};
            int c = run("wind burst combo", "combo", 1400, "execute as @e[tag=combo] at @s run tp @s ~0.15 ~ ~0.05",
                t -> best[0] = Math.max(best[0], ctx.computeOnClient(mc -> Mace.INSTANCE.combo())));
            System.out.println("[mace-test] wind burst: best combo " + best[0]);
            if (c != 0) fails.add("wind burst runner");
            if (best[0] < 2) fails.add("wind burst combo did not chain");
            }
            if (on("assist")) {
            // ---- 8: Assist: you glide in looking 40 degrees off; it aims, swaps and smashes ----
            kit("minecraft:mace");
            s.runCommand("tp @p 686.5 -60 100.5 -50 50");
            ctx.waitTicks(20);
            s.runCommand("summon minecraft:zombie 700 -60 100 {NoAI:1b,Tags:[\"assist\"],PersistenceRequired:1b}");
            s.runCommand("tp @p 686.5 -30 100.5 -50 50");
            ctx.waitTicks(3);
            set("mode", "Assist");
            set("elytra-mace", "true");
            ctx.waitTicks(4);
            ctx.runOnClient(mc -> {
                if (mc.player.tryToStartFallFlying()) mc.getConnection().send(new net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket(mc.player,
                    net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
            });
            int w = 0;
            String pa = "";
            while (w < 200 && s.computeOnServer(srv -> alive(srv, "assist")) > 0) {
                ctx.waitTick(); w++;
                if (watch()) break;
                String st = ctx.computeOnClient(mc -> Mace.INSTANCE.phase() + " " + Mace.INSTANCE.status() + String.format(" | y=%.0f vy=%.2f pitch=%.0f glide=%b", mc.player.getY(), mc.player.getDeltaMovement().y, mc.player.getXRot(), mc.player.isFallFlying()));
                if (w % 3 == 0 && !st.equals(pa)) { System.out.println("[mace-test] assist t=" + w + " " + st); pa = st; }
            }
            int a = s.computeOnServer(srv -> alive(srv, "assist"));
            System.out.println("[mace-test] assist: " + (a == 0 ? "KILLED" : "alive") + " in " + w + " ticks, " + ctx.computeOnClient(mc -> Mace.INSTANCE.lastHit()));
            if (a != 0) fails.add("assist");
            set("elytra-mace", "false");
            for (int i = 0; i < 40; i++) { ctx.waitTick(); if (watch()) break; }
            }
                        ctx.takeScreenshot("mace-end");

            System.out.println("[mace-test] deaths " + deaths + ", lowest health " + minHealth);
            if (deaths > 0) fails.add(deaths + " death(s)");
            System.out.println("[mace-test] " + (fails.isEmpty() ? "ALL PASSED" : "FAILED: " + fails));
            if (!fails.isEmpty()) throw new AssertionError("Mace checks failed: " + fails);
        }
    }
}
