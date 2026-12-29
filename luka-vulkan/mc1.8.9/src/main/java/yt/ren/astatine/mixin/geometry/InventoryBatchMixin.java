package yt.ren.astatine.mixin.geometry;

import net.minecraft.client.gui.screen.game.inventory.InventoryMenuScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yt.ren.astatine.render.GL;

@Mixin(InventoryMenuScreen.class)
public abstract class InventoryBatchMixin {
	@Inject(method = "render", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/render/platform/GLX;multiTexCoord2f(IFF)V", ordinal = 0, shift = At.Shift.AFTER))
	private void astatine$begin(int x, int y, float delta, CallbackInfo ci) {
		GL.guiItems(true);
	}

	@Inject(method = "render", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/screen/game/inventory/InventoryMenuScreen;renderLabels(II)V"))
	private void astatine$end(int x, int y, float delta, CallbackInfo ci) {
		GL.guiItems(false);
	}
}
