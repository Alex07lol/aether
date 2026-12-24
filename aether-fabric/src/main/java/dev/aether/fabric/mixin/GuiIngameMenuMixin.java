package dev.aether.fabric.mixin;

import dev.aether.fabric.ui.AetherModsScreen;
import dev.aether.fabric.ui.GuiAetherStudio;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.interface_.ConfirmDisconnectModule;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds an "Aether Mods" button to the in-game pause menu ({@link GuiIngameMenu})
 * so players can open {@link AetherModsScreen} directly from the pause screen.
 */
@Mixin(GuiIngameMenu.class)
public abstract class GuiIngameMenuMixin extends GuiScreen {

    private static final int AETHER_MODS_BUTTON_ID = 9101;
    private static final int AETHER_STUDIO_BUTTON_ID = 9103;
    private static final String AETHER_MODS_LABEL = "Aether Mods";

    @Unique
    private long aether$confirmDisconnectUntilMs = 0L;

    @Inject(method = "initGui", at = @At("TAIL"), require = 0)
    private void aether$addModsButton(CallbackInfo ci) {
        if (this.buttonList == null) {
            return;
        }
        for (GuiButton button : this.buttonList) {
            if (button.id == AETHER_MODS_BUTTON_ID || AETHER_MODS_LABEL.equals(button.displayString)) {
                return;
            }
        }
        int x = this.width / 2 - 100;
        int preferredY = this.height / 4 + 72 - 16;
        int belowY = this.height / 4 + 144 - 16;
        int aboveY = this.height / 4 - 20;

        if (!overlapsAny(x, preferredY, 200, 20)) {
            this.buttonList.add(new GuiButton(AETHER_MODS_BUTTON_ID, x, preferredY, 200, 20, AETHER_MODS_LABEL));
        } else if (belowY + 20 <= this.height - 4 && !overlapsAny(x, belowY, 200, 20)) {
            this.buttonList.add(new GuiButton(AETHER_MODS_BUTTON_ID, x, belowY, 200, 20, AETHER_MODS_LABEL));
        } else if (aboveY >= 4 && !overlapsAny(x, aboveY, 200, 20)) {
            this.buttonList.add(new GuiButton(AETHER_MODS_BUTTON_ID, x, aboveY, 200, 20, AETHER_MODS_LABEL));
        } else if (this.width / 2 + 104 + 98 <= this.width - 4
            && !overlapsAny(this.width / 2 + 104, preferredY, 98, 20)) {
            this.buttonList.add(new GuiButton(AETHER_MODS_BUTTON_ID,
                this.width / 2 + 104, preferredY, 98, 20, AETHER_MODS_LABEL));
        } else {
            this.buttonList.add(new GuiButton(AETHER_MODS_BUTTON_ID, x, belowY, 200, 20, AETHER_MODS_LABEL));
        }
        int studioX = this.width / 2 + 104;
        if (studioX + 54 <= this.width - 4 && !overlapsAny(studioX, preferredY, 54, 20)) {
            this.buttonList.add(new GuiButton(AETHER_STUDIO_BUTTON_ID, studioX, preferredY, 54, 20, "Studio"));
        }
    }

    private boolean overlapsAny(int x, int y, int w, int h) {
        for (GuiButton b : this.buttonList) {
            int bw = b.getButtonWidth();
            int bh = 20;
            if (x < b.xPosition + bw && x + w > b.xPosition
                && y < b.yPosition + bh && y + h > b.yPosition) {
                return true;
            }
        }
        return false;
    }

    @Inject(method = "actionPerformed", at = @At("HEAD"), cancellable = true, require = 0)
    private void aether$openModsScreen(GuiButton button, CallbackInfo ci) {
        if (button == null) {
            return;
        }
        if (button.id == AETHER_MODS_BUTTON_ID) {
            this.mc.displayGuiScreen(new AetherModsScreen(this));
            ci.cancel();
            return;
        }
        if (button.id == AETHER_STUDIO_BUTTON_ID) {
            this.mc.displayGuiScreen(new GuiAetherStudio(this));
            ci.cancel();
            return;
        }
        if (button.id == 1 && this.mc != null && !this.mc.isIntegratedServerRunning()) {
            AbstractModule confirm = AbstractModule.getModule(ConfirmDisconnectModule.ID);
            if (confirm != null && confirm.isEnabled()) {
                long now = System.currentTimeMillis();
                if (now > aether$confirmDisconnectUntilMs) {
                    aether$confirmDisconnectUntilMs = now + 4000L;
                    button.displayString = "\u00A7cClick again to disconnect";
                    ci.cancel();
                }
            }
        }
    }
}
