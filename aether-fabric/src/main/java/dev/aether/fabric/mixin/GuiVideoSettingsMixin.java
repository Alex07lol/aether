package dev.aether.fabric.mixin;

import dev.aether.fabric.ui.GuiAetherVideoSettings;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiVideoSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Both Options and the module sidebar open the same settings. */
@Mixin(GuiVideoSettings.class)
public abstract class GuiVideoSettingsMixin extends GuiScreen {
    @Shadow private GuiScreen parentGuiScreen;
    @Inject(method="initGui",at=@At("HEAD"),cancellable=true,require=1)
    private void aether$video(CallbackInfo ci) {
        mc.displayGuiScreen(new GuiAetherVideoSettings(parentGuiScreen));
        ci.cancel();
    }
}
