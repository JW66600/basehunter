package dev.basehunter.modules.fun;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/** Local-only emote sounds: one sound when an emote starts, and a beat while dancing. */
final class EmoteSounds {
    private EmoteSounds() {}

    private static void play(SoundEvent s, float pitch, float vol) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(s, pitch, vol));
    }

    static void start(Emotes.Emote e) {
        switch (e) {
            case Cheer, FistPump -> play(SoundEvents.PLAYER_LEVELUP, 1.2f, 0.4f);
            case Laugh -> play(SoundEvents.WITCH_CELEBRATE, 1.3f, 0.6f);
            case Chicken -> play(SoundEvents.CHICKEN_AMBIENT_BABY.value(), 1f, 0.7f);
            case Zombie -> play(SoundEvents.ZOMBIE_AMBIENT, 1f, 0.5f);
            case Facepalm -> play(SoundEvents.VILLAGER_NO, 1f, 0.6f);
            case Shrug -> play(SoundEvents.VILLAGER_AMBIENT, 1f, 0.6f);
            case Salute, Bow -> play(SoundEvents.NOTE_BLOCK_BELL.value(), 1f, 0.5f);
            case TPose -> play(SoundEvents.NOTE_BLOCK_BIT.value(), 0.5f, 0.6f);
            case Wave -> play(SoundEvents.NOTE_BLOCK_CHIME.value(), 1.4f, 0.4f);
            case Point -> play(SoundEvents.NOTE_BLOCK_PLING.value(), 1.6f, 0.4f);
            case Victory -> play(SoundEvents.PLAYER_LEVELUP, 1.0f, 0.4f);
            case GG -> play(SoundEvents.NOTE_BLOCK_BELL.value(), 1.3f, 0.5f);
            case Cry -> play(SoundEvents.VILLAGER_NO, 0.8f, 0.6f);
            case LTaunt -> play(SoundEvents.NOTE_BLOCK_DIDGERIDOO.value(), 0.8f, 0.5f);
            default -> {}
        }
    }

    /** Called every tick while an emote plays. */
    static void tick(Emotes.Emote e, int t) {
        if (e == null) return;
        switch (e) {
            case Twerk, Floss, Disco, HeadBang, Robot, JumpingJacks, Kick -> {
                // 120 bpm: kick on the beat, hi-hat between
                if (t % 10 == 0) play(SoundEvents.NOTE_BLOCK_BASEDRUM.value(), 1f, 0.5f);
                else if (t % 10 == 5) play(SoundEvents.NOTE_BLOCK_HAT.value(), 1.2f, 0.3f);
                if (e == Emotes.Emote.Disco && t % 40 == 20) play(SoundEvents.NOTE_BLOCK_BIT.value(), 1.5f, 0.3f);
            }
            case Clap -> { if (t % 4 == 0) play(SoundEvents.NOTE_BLOCK_HAT.value(), 1.6f, 0.35f); }
            case Rain -> { if (t % 5 == 0) play(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2f + (t % 15) / 30f, 0.25f); }
            case Chicken -> { if (t % 30 == 0 && t > 0) play(SoundEvents.CHICKEN_AMBIENT_BABY.value(), 1f, 0.5f); }
            case Laugh -> { if (t % 40 == 0 && t > 0) play(SoundEvents.WITCH_CELEBRATE, 1.3f, 0.5f); }
            default -> {}
        }
    }
}
