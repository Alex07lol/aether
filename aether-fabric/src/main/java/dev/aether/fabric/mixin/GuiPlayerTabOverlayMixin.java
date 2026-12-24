package dev.aether.fabric.mixin;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.interface_.TabListCustomizerModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiPlayerTabOverlay;
import net.minecraft.client.network.NetworkPlayerInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Renders color-coded numerical ping in the tab list when {@link TabListCustomizerModule} is enabled. */
@Mixin(GuiPlayerTabOverlay.class)
public abstract class GuiPlayerTabOverlayMixin {

    @Inject(method = "drawPing", at = @At("HEAD"), cancellable = true, require = 0)
    private void aether$numericalPing(int width, int x, int y, NetworkPlayerInfo info, CallbackInfo ci) {
        AbstractModule mod = AbstractModule.getModule(TabListCustomizerModule.ID);
        if (mod == null || !mod.isEnabled() || !mod.boolValue("numericalPing", true) || info == null) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        FontRenderer font = mc != null ? mc.fontRendererObj : null;
        if (font == null) return;
        int ping = info.getResponseTime();
        String text = ping >= 0 ? (ping + "ms") : "?";
        int color = ping < 0 ? 0xFF9298A5
            : ping < 80 ? 0xFF76DC91
            : ping < 150 ? 0xFFE5C07B
            : 0xFFEF6464;
        font.drawStringWithShadow(text, x + width - font.getStringWidth(text) - 1, y, color);
        ci.cancel();
    }
}
