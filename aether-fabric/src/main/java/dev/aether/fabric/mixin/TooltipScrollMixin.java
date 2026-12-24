package dev.aether.fabric.mixin;

import dev.aether.fabric.ui.TooltipScrollState;
import java.util.List;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.input.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Allows scrolling tall item tooltips with the mouse wheel without breaking inventory controls. */
@Mixin(GuiScreen.class)
public abstract class TooltipScrollMixin {

    @Shadow public int height;

    @Inject(method = "drawHoveringText(Ljava/util/List;II)V", at = @At("HEAD"), require = 0)
    private void aether$beginTooltipScroll(List<String> textLines, int x, int y, CallbackInfo ci) {
        int count = textLines == null ? 0 : textLines.size();
        TooltipScrollState.onDraw(count, height);
        int sy = TooltipScrollState.scrollY();
        GlStateManager.pushMatrix();
        if (sy > 0) {
            GlStateManager.translate(0.0F, -sy, 0.0F);
        }
    }

    @Inject(method = "drawHoveringText(Ljava/util/List;II)V", at = @At("RETURN"), require = 0)
    private void aether$endTooltipScroll(List<String> textLines, int x, int y, CallbackInfo ci) {
        GlStateManager.popMatrix();
    }

    @Inject(method = "handleMouseInput", at = @At("HEAD"), require = 0)
    private void aether$scrollTooltipWheel(CallbackInfo ci) {
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0 && TooltipScrollState.isActive()) {
            TooltipScrollState.onWheel(wheel, height);
        }
    }
}
