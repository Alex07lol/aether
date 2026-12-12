package dev.aether.fabric.mixin;

import dev.aether.fabric.ui.AetherMainMenuScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Swaps the vanilla title screen for {@link AetherMainMenuScreen} whenever the game asks for a
 * {@link GuiMainMenu}. The swap happens inside {@code displayGuiScreen} so every entry point -
 * start-up, "back to title" from a world, or a disconnect - lands on the Aether menu.
 * <p>
 * A re-entry flag guards the nested call: the replacement is itself displayed through the same
 * method, and without the flag that call would recurse.
 */
@Mixin(Minecraft.class)
public abstract class MainMenuMixin {

    private boolean aether$replacingMenu;

    @Inject(method = "displayGuiScreen", at = @At("HEAD"), cancellable = true, require = 0)
    private void aether$replaceMainMenu(GuiScreen screen, CallbackInfo ci) {
        if (aether$replacingMenu || !(screen instanceof GuiMainMenu)) {
            return;
        }
        aether$replacingMenu = true;
        try {
            ((Minecraft) (Object) this).displayGuiScreen(new AetherMainMenuScreen());
            ci.cancel();
        } finally {
            aether$replacingMenu = false;
        }
    }
}
