package dev.aether.fabric.effect;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.FullbrightModule;
import dev.aether.fabric.input.RawMouseInput;
import dev.aether.module.impl.movement.RawInputModule;
import dev.aether.module.impl.movement.ToggleSneakModule;
import dev.aether.module.impl.movement.ToggleSprintModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import org.lwjgl.input.Keyboard;

/** Applies simple module effects to the live game, preserving the player's original options. */
public final class AetherModuleEffects {
    private static Float originalGamma;
    private static int forcedSneakKey = Keyboard.KEY_NONE;
    private static int forcedSprintKey = Keyboard.KEY_NONE;

    private AetherModuleEffects() {}

    public static void tick(Minecraft mc, boolean allowMovement) {
        if (mc == null || mc.gameSettings == null) return;
        applyFullbright(mc);
        applySneak(mc, allowMovement);
        applySprint(mc, allowMovement);
        applyRawInput(mc, allowMovement);
        HitEffects.tick(mc);
        FreelookState.sync(mc, allowMovement);
        SnaplookState.sync(mc, allowMovement);
    }

    /** Raw Input keeps the vanilla helper whenever a screen is open or the game is not focused. */
    private static void applyRawInput(Minecraft mc, boolean allowMovement) {
        AbstractModule raw = setting(RawInputModule.ID);
        boolean on = allowMovement && raw != null && raw.isEnabled() && !RawMouseInput.isUnavailable();
        if (on) {
            RawMouseInput.enable(mc);
        } else {
            RawMouseInput.disable(mc);
        }
    }

    private static void applyFullbright(Minecraft mc) {
        AbstractModule module = setting(FullbrightModule.ID);
        if (module != null && module.isEnabled()) {
            if (originalGamma == null) originalGamma = mc.gameSettings.gammaSetting;
            int brightness = Math.max(0, Math.min(100, module.intValue("brightness", 100)));
            mc.gameSettings.gammaSetting = brightness <= 0 ? originalGamma
                : 1.0F + (brightness / 100.0F) * 15.0F;
        } else if (originalGamma != null) {
            mc.gameSettings.gammaSetting = originalGamma;
            originalGamma = null;
        }
    }

    private static void applySneak(Minecraft mc, boolean allowMovement) {
        int sneakKey = mc.gameSettings.keyBindSneak.getKeyCode();
        boolean force = allowMovement && mc.thePlayer != null && enabled(ToggleSneakModule.ID)
            && sneakKey > Keyboard.KEY_NONE;
        if (forcedSneakKey != Keyboard.KEY_NONE && (!force || forcedSneakKey != sneakKey)) {
            KeyBinding.setKeyBindState(forcedSneakKey,
                Keyboard.isCreated() && Keyboard.isKeyDown(forcedSneakKey));
            forcedSneakKey = Keyboard.KEY_NONE;
        }
        if (force) {
            KeyBinding.setKeyBindState(sneakKey, true);
            forcedSneakKey = sneakKey;
        }
    }

    private static void applySprint(Minecraft mc, boolean allowMovement) {
        AbstractModule module = setting(ToggleSprintModule.ID);
        boolean on = allowMovement && module != null && module.isEnabled()
            && mc.thePlayer != null;
        int sprintKey = mc.gameSettings.keyBindSprint.getKeyCode();
        if (forcedSprintKey != Keyboard.KEY_NONE && (!on || forcedSprintKey != sprintKey)) {
            KeyBinding.setKeyBindState(forcedSprintKey,
                Keyboard.isCreated() && Keyboard.isKeyDown(forcedSprintKey));
            forcedSprintKey = Keyboard.KEY_NONE;
        }
        if (on && sprintKey > Keyboard.KEY_NONE) {
            KeyBinding.setKeyBindState(sprintKey, true);
            forcedSprintKey = sprintKey;
        }
    }

    public static AbstractModule setting(String id) {
        AbstractModule module = AbstractModule.getModule(id);
        return module != null && module.isEnabled() ? module : null;
    }

    private static boolean enabled(String id) {
        AbstractModule module = AbstractModule.getModule(id);
        return module != null && module.isEnabled();
    }
}
