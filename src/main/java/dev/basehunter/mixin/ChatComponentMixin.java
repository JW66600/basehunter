package dev.basehunter.mixin;

import dev.basehunter.modules.misc.BetterChat;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChatComponent.class)
public abstract class ChatComponentMixin {
    @Inject(method = "addMessage", at = @At("HEAD"), cancellable = true)
    private void basehunter$antiSpam(Component msg, MessageSignature sig, GuiMessageSource source, GuiMessageTag tag, CallbackInfo ci) {
        if (BetterChat.on() && BetterChat.INSTANCE.spam(msg)) { ci.cancel(); return; }
        dev.basehunter.modules.base.CoordWatcher.onChat(msg);
    }

    @ModifyVariable(method = "addMessage", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private Component basehunter$timestamp(Component msg) {
        return BetterChat.on() ? BetterChat.INSTANCE.decorate(msg) : msg;
    }
}
