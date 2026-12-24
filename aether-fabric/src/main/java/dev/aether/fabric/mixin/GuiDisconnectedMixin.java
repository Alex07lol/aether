package dev.aether.fabric.mixin;

import dev.aether.fabric.net.AutoReconnectState;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.interface_.AutoReconnectModule;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiDisconnected;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.multiplayer.GuiConnecting;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.util.IChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Bounded auto-reconnect on {@link GuiDisconnected} when {@link AutoReconnectModule} is enabled.
 */
@Mixin(GuiDisconnected.class)
public abstract class GuiDisconnectedMixin extends GuiScreen {

    @Unique
    private static final int AETHER_RECONNECT_BUTTON_ID = 9102;

    @Shadow
    private IChatComponent message;

    @Shadow
    private GuiScreen parentScreen;

    @Unique
    private long aether$reconnectAtMs;

    @Unique
    private boolean aether$autoActive;

    @Unique
    private GuiButton aether$reconnectBtn;

    @Inject(method = "initGui", at = @At("TAIL"), require = 0)
    private void aether$initReconnect(CallbackInfo ci) {
        if (this.mc != null && this.mc.getCurrentServerData() != null) {
            AutoReconnectState.recordServer(this.mc.getCurrentServerData());
        }
        ServerData server = AutoReconnectState.lastServer();
        aether$autoActive = false;
        aether$reconnectAtMs = 0L;
        if (server == null) {
            return;
        }
        int btnY = Math.min(this.height - 28, this.height / 2 + 64);
        aether$reconnectBtn = new GuiButton(AETHER_RECONNECT_BUTTON_ID,
            this.width / 2 - 100, btnY, 200, 20, "Reconnect");
        if (this.buttonList != null) {
            this.buttonList.add(aether$reconnectBtn);
        }
        AbstractModule mod = AbstractModule.getModule(AutoReconnectModule.ID);
        String msgText = this.message != null ? this.message.getUnformattedText() : "";
        if (mod != null && mod.isEnabled() && !AutoReconnectModule.shouldAbortForReason(msgText)) {
            int maxAttempts = mod.intValue("maxAttempts", 3);
            int attempts = AutoReconnectState.attempts();
            if (attempts < maxAttempts) {
                int baseDelay = mod.intValue("delaySeconds", 5);
                long delaySec = Math.min(60L, (long) baseDelay * (1L << Math.min(4, attempts)));
                aether$reconnectAtMs = System.currentTimeMillis() + delaySec * 1000L;
                aether$autoActive = true;
            }
        }
    }

    @Override
    public void updateScreen() {
        super.updateScreen();
        ServerData server = AutoReconnectState.lastServer();
        if (!aether$autoActive || server == null || this.mc == null) {
            return;
        }
        long remainingMs = aether$reconnectAtMs - System.currentTimeMillis();
        if (remainingMs <= 0L) {
            aether$autoActive = false;
            AutoReconnectState.incrementAttempts();
            this.mc.displayGuiScreen(new GuiConnecting(this.parentScreen, this.mc, server));
        } else if (aether$reconnectBtn != null) {
            int sec = (int) ((remainingMs + 999L) / 1000L);
            aether$reconnectBtn.displayString = "Reconnecting in " + sec + "s...";
        }
    }

    @Inject(method = "actionPerformed", at = @At("HEAD"), cancellable = true, require = 0)
    private void aether$onReconnectClick(GuiButton button, CallbackInfo ci) {
        ServerData server = AutoReconnectState.lastServer();
        if (button != null && button.id == AETHER_RECONNECT_BUTTON_ID && server != null && this.mc != null) {
            aether$autoActive = false;
            AutoReconnectState.resetAttempts();
            this.mc.displayGuiScreen(new GuiConnecting(this.parentScreen, this.mc, server));
            ci.cancel();
        }
    }
}
