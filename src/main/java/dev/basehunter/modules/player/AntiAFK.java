package dev.basehunter.modules.player;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import net.minecraft.world.InteractionHand;

import java.util.List;
import java.util.Random;

public class AntiAFK extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Integer> interval = sgGeneral.add(new IntSetting.Builder().name("interval-seconds").defaultValue(30).min(5).sliderMax(300).build());
    private final Setting<Boolean> randomize = sgGeneral.add(new BoolSetting.Builder().name("randomize-interval").description("Varies the interval by up to 50%.").defaultValue(true).build());
    private final Setting<Boolean> jump = sgGeneral.add(new BoolSetting.Builder().name("jump").defaultValue(true).build());
    private final Setting<Boolean> spin = sgGeneral.add(new BoolSetting.Builder().name("turn").defaultValue(true).build());
    private final Setting<Boolean> swing = sgGeneral.add(new BoolSetting.Builder().name("swing-hand").defaultValue(false).build());
    private final Setting<Boolean> sneak = sgGeneral.add(new BoolSetting.Builder().name("sneak").description("Crouches briefly.").defaultValue(false).build());
    private final Setting<Boolean> chat = sgGeneral.add(new BoolSetting.Builder().name("send-chat").description("Sends one of the messages below.").defaultValue(false).build());
    private final Setting<List<String>> messages = sgGeneral.add(new StringListSetting.Builder().name("messages").defaultValue("brb", "afk").visible(chat::get).build());

    private final Random random = new Random();
    private int timer, next, sneakTicks;

    public AntiAFK() {
        super(Category.Player, "anti-afk", "Does small actions now and then so you don't get kicked for being AFK.");
    }

    @Override
    public void onDeactivate() {
        if (sneakTicks > 0) mc.options.keyShift.setDown(false);
        sneakTicks = 0;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (sneakTicks > 0 && --sneakTicks == 0) mc.options.keyShift.setDown(false);
        if (next == 0) next = interval.get() * 20 * (randomize.get() ? 50 + random.nextInt(101) : 100) / 100;
        if (++timer < next) return;
        timer = 0;
        next = 0;
        if (jump.get() && mc.player.onGround()) mc.player.jumpFromGround();
        if (spin.get()) mc.player.setYRot(mc.player.getYRot() + 45 + random.nextFloat() * 135);
        if (swing.get()) mc.player.swing(InteractionHand.MAIN_HAND);
        if (sneak.get()) { mc.options.keyShift.setDown(true); sneakTicks = 5; }
        if (chat.get() && !messages.get().isEmpty() && mc.getConnection() != null)
            mc.getConnection().sendChat(messages.get().get(random.nextInt(messages.get().size())));
    }
}
