package dev.aether.fabric.mixin;

import dev.aether.fabric.ui.GuiAetherVideoSettings;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiVideoSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Adds a vanilla-textured entry to Aether's video controls. */
@Mixin(GuiVideoSettings.class)
public abstract class GuiVideoSettingsMixin extends GuiScreen {
    private static final int AETHER_BUTTON = 8091;

    @Inject(method = "initGui", at = @At("TAIL"))
    private void aether$addVideoButton(CallbackInfo ci) {
        buttonList.add(new GuiButton(AETHER_BUTTON, width - 158, 6, 150, 20,
            "Aether Settings..."));
    }

    @Inject(method = "actionPerformed", at = @At("HEAD"), cancellable = true)
    private void aether$openVideoButton(GuiButton button, CallbackInfo ci) {
        if (button.id == AETHER_BUTTON) {
            mc.displayGuiScreen(new GuiAetherVideoSettings((GuiScreen) (Object) this));
            ci.cancel();
        }
    }
}
