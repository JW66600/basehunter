package dev.basehunter.modules.misc;

import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.module.Modules;
import dev.basehunter.settings.*;

import java.util.ArrayList;
import java.util.List;

/** Bind this to a key: pressing it turns every module off at once. ".panic restore" turns them back on. */
public class Panic extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Boolean> keepHud = sgGeneral.add(new BoolSetting.Builder().name("keep-hud").defaultValue(false).build());
    private final Setting<Boolean> keepRender = sgGeneral.add(new BoolSetting.Builder().name("keep-render-modules").description("Leave ESP, Fullbright etc. on (they never send anything to the server).").defaultValue(false).build());
    private final Setting<Boolean> silent = sgGeneral.add(new BoolSetting.Builder().name("silent").description("No chat message.").defaultValue(true).build());

    private static final List<Module> lastOff = new ArrayList<>();
    private static Panic instance;

    public Panic() {
        super(Category.Misc, "panic", "Press to turn every module off instantly. .panic restore brings them back.");
        instance = this;
        chatFeedback = false;
    }

    @Override
    public void onActivate() {
        run(false);
        toggle(); // one-shot
    }

    public static void run(boolean restore) {
        if (restore) {
            int n = 0;
            for (Module m : lastOff) if (!m.isActive()) { m.toggle(); n++; }
            lastOff.clear();
            if (instance != null) instance.info("Restored %d modules.", n);
            return;
        }
        lastOff.clear();
        for (Module m : Modules.get().getAll()) {
            if (!m.isActive() || m == instance) continue;
            if (instance != null && instance.keepHud.get() && m.name.equals("hud")) continue;
            if (instance != null && instance.keepRender.get() && m.category == Category.Render) continue;
            m.toggle();
            lastOff.add(m);
        }
        if (instance == null || !instance.silent.get()) {
            if (instance != null) instance.info("Panic: %d modules off. (highlight).panic restore(default) to undo.", lastOff.size());
        }
    }
}
