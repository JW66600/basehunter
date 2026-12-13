package dev.basehunter.util.maps;

import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.level.saveddata.maps.MapId;

public record MapTooltipData(MapId id) implements TooltipComponent {}
