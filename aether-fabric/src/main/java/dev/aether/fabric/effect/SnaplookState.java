package dev.aether.fabric.effect;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.movement.SnaplookModule;
import net.minecraft.client.Minecraft;
import org.lwjgl.input.Keyboard;

/**
 * CloudClient-style Snaplook: while the module is enabled and its key is held, the game switches
 * to third person so you can see your own model. Releasing the key restores the previous view.
 * Freelook has priority if both are active.
 */
public final class SnaplookState {

    private static Integer originalThirdPerson;

    private SnaplookState() {
    }

    public static synchronized void sync(Minecraft mc, boolean allowMovement) {
        AbstractModule module = AbstractModule.getModule(SnaplookModule.ID);
        boolean held = module != null && module.isEnabled() && mc != null
            && mc.thePlayer != null && mc.gameSettings != null && allowMovement
            && mc.currentScreen == null;
        if (held) {
            int key = module.keybind();
            held = key == Keyboard.KEY_NONE || Keyboard.isKeyDown(key);
        }
        if (held) {
            if (FreelookState.isActive()) {
                return;
            }
            if (originalThirdPerson == null) {
                originalThirdPerson = Integer.valueOf(mc.gameSettings.thirdPersonView);
            }
            mc.gameSettings.thirdPersonView = 1;
        } else if (originalThirdPerson != null && !FreelookState.isActive()
            && mc != null && mc.gameSettings != null) {
            mc.gameSettings.thirdPersonView = originalThirdPerson.intValue();
            originalThirdPerson = null;
        }
    }
}
