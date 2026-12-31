package dev.aether.fabric.mixin;

import dev.aether.module.impl.graphics.SlotHighlightModule;
import net.minecraft.client.gui.inventory.GuiContainer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(GuiContainer.class)
public abstract class SlotHighlightMixin {
    // Both ends of vanilla's hovered-slot gradient use translucent white.
    @ModifyConstant(method = "drawScreen", constant = @Constant(intValue = 0x80FFFFFF), require = 0)
    private int aether$slotTint(int original) {
        return SlotHighlightModule.tint(original);
    }
}
