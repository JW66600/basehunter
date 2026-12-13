package dev.basehunter.modules.misc;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;

import java.util.List;
import java.util.Random;

public class Spammer extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<List<String>> messages = sgGeneral.add(new StringListSetting.Builder().name("messages").defaultValue("Base Hunter on top").build());
    private final Setting<Integer> delay = sgGeneral.add(new IntSetting.Builder().name("delay-seconds").defaultValue(30).range(1, 600).build());
    private final Setting<Boolean> random = sgGeneral.add(new BoolSetting.Builder().name("random-order").defaultValue(true).build());
    private final Setting<Boolean> antiSpam = sgGeneral.add(new BoolSetting.Builder().name("anti-spam-bypass").description("Adds a few random characters so the server doesn't block repeats.").defaultValue(true).build());

    private final Random rng = new Random();
    private int timer, index;

    public Spammer() {
        super(Category.Misc, "spammer", "Sends chat messages on a timer.");
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (++timer < delay.get() * 20 || messages.get().isEmpty() || mc.getConnection() == null) return;
        timer = 0;
        List<String> m = messages.get();
        String msg = random.get() ? m.get(rng.nextInt(m.size())) : m.get(index++ % m.size());
        if (antiSpam.get()) msg += " " + Integer.toString(rng.nextInt(46656), 36);
        mc.getConnection().sendChat(msg);
    }
}
