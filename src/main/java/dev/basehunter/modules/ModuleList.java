package dev.basehunter.modules;

import dev.basehunter.module.Modules;
import dev.basehunter.modules.base.*;
import dev.basehunter.modules.combat.*;
import dev.basehunter.modules.movement.*;
import dev.basehunter.modules.misc.*;
import dev.basehunter.modules.player.*;
import dev.basehunter.modules.render.*;

public final class ModuleList {
    private ModuleList() {}

    public static void registerAll() {
        Modules m = Modules.get();
        // Base hunting
        m.add(new BaseFinder());
        m.add(new ChunkTracker());
        m.add(new SearchPilot());
        m.add(new PlayerRadar());
        m.add(new SignLogger());
        m.add(new TrailFollower());
        m.add(new EventRadar());
        m.add(new PortalFinder());
        m.add(new ElytraGuard());
        // Render
        m.add(new HudModule());
        m.add(new ESP());
        m.add(new Tracers());
        m.add(new StorageESP());
        m.add(new Fullbright());
        m.add(new WaypointsModule());
        m.add(new Breadcrumbs());
        m.add(new Xray());
        m.add(new Freecam());
        m.add(new Search());
        m.add(new Nametags());
        m.add(new KillEffect());
        m.add(new HoleESP());
        m.add(new Trajectories());
        m.add(new LogoutSpots());
        m.add(new Zoom());
        m.add(new NoWeather());
        m.add(new MapPreview());
        // Movement
        m.add(new ElytraFly());
        m.add(new Flight());
        m.add(new NoFall());
        m.add(new AutoSprint());
        m.add(new Velocity());
        m.add(new Step());
        m.add(new Spider());
        m.add(new Jesus());
        m.add(new BoatFly());
        m.add(new Speed());
        m.add(new HighJump());
        m.add(new AutoWalk());
        m.add(new SafeWalk());
        m.add(new Parkour());
        m.add(new AirJump());
        m.add(new Glide());
        m.add(new Blink());
        m.add(new FastLadder());
        m.add(new Sneak());
        // Combat
        m.add(new KillAura());
        m.add(new AutoTotem());
        m.add(new AutoCrystal());
        m.add(new AutoTrap());
        m.add(new BowAimbot());
        m.add(new Criticals());
        m.add(new TriggerBot());
        m.add(new AimAssist());
        m.add(new AutoArmor());
        m.add(new Surround());
        m.add(new AutoWeapon());
        // Player
        m.add(new AutoEat());
        m.add(new ArmorAlert());
        m.add(new AutoMend());
        m.add(new AutoLog());
        m.add(new AutoRespawn());
        m.add(new AntiAFK());
        m.add(new AutoTool());
        m.add(new FastPlace());
        m.add(new ChestStealer());
        m.add(new AutoReplenish());
        m.add(new AutoFish());
        m.add(new AutoMine());
        m.add(new Scaffold());
        m.add(new NoBreakDelay());
        // Misc
        m.add(new AutoReconnect());
        m.add(new Panic());
        m.add(new ServerGuard());
        m.add(new Spammer());
        m.add(new MiddleClickFriend());
    }
}
