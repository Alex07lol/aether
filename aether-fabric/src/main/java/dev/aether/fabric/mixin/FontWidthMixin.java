package dev.aether.fabric.mixin;

import dev.aether.fabric.debug.UiProbe;
import net.minecraft.client.gui.FontRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Cache vanilla measurements for recurring name tags and HUD labels. */
@Mixin(FontRenderer.class)
public abstract class FontWidthMixin {
    @Unique private final String[] aether$labels = new String[512];
    @Unique private final Integer[] aether$widths = new Integer[512];
    @Unique private final Thread aether$owner = Thread.currentThread();

    @Inject(method = "getStringWidth", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$lookup(String text, CallbackInfoReturnable<Integer> result) {
        if (text == null || text.length() > 128 || Thread.currentThread() != aether$owner) return;
        int slot = text.hashCode() & 511;
        if (text.equals(aether$labels[slot])) {
            if (UiProbe.HOOKS) UiProbe.hit("label width cache hit");
            result.setReturnValue(aether$widths[slot]);
        }
    }

    @Inject(method = "getStringWidth", at = @At("RETURN"), require = 1)
    private void aether$remember(String text, CallbackInfoReturnable<Integer> result) {
        if (text == null || text.length() > 128 || Thread.currentThread() != aether$owner) return;
        int slot = text.hashCode() & 511;
        aether$widths[slot] = result.getReturnValue();
        aether$labels[slot] = text;
    }

    @Inject(method = {"onResourceManagerReload", "setUnicodeFlag", "setBidiFlag"}, at = @At("RETURN"), require = 3)
    private void aether$invalidate(CallbackInfo callback) {
        java.util.Arrays.fill(aether$labels, null);
        dev.aether.fabric.font.AetherFontManager.invalidateAll();
    }
}
