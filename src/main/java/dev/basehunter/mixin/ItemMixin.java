package dev.basehunter.mixin;

import dev.basehunter.modules.render.MapPreview;
import dev.basehunter.util.maps.MapTooltipData;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapId;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

@Mixin(Item.class)
public class ItemMixin {
    @Inject(method = "getTooltipImage", at = @At("HEAD"), cancellable = true)
    private void basehunter$mapPreview(ItemStack stack, CallbackInfoReturnable<Optional<TooltipComponent>> cir) {
        Optional<TooltipComponent> shulker = dev.basehunter.modules.render.ShulkerPreview.tooltip(stack);
        if (shulker != null) { cir.setReturnValue(shulker); return; }
        if (!MapPreview.on() || !(stack.getItem() instanceof MapItem)) return;
        MapId id = stack.get(DataComponents.MAP_ID);
        if (id != null) cir.setReturnValue(Optional.of(new MapTooltipData(id)));
    }
}
