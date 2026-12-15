package dev.aether.fabric.mixin;

import dev.aether.fabric.effect.ClickEffect;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Forwards mouse button presses on open GUI screens to the Click Effect. */
@Mixin(GuiScreen.class)
public abstract class GuiScreenMixin {

    @Inject(method = "handleMouseInput", at = @At("HEAD"), require = 1)
    private void aether$clickEffectScreen(CallbackInfo ci) {
        if (Mouse.getEventButtonState() && Mouse.getEventButton() >= 0) {
            ClickEffect.screenClick();
        }
    }
}
