package dev.aether.fabric.effect;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.FullbrightModule;
import dev.aether.module.impl.graphics.ParticlesModule;
import dev.aether.module.impl.graphics.TimeChangerModule;
import dev.aether.fabric.input.RawMouseInput;
import dev.aether.module.impl.movement.RawInputModule;
import dev.aether.module.impl.movement.SnaplookModule;
import dev.aether.module.impl.movement.ToggleSneakModule;
import dev.aether.module.impl.movement.ToggleSprintModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import org.lwjgl.input.Keyboard;

/** Applies simple module effects to the live game, preserving the player's original options. */
public final class AetherModuleEffects {
    private static Float originalGamma;
    private static Integer originalParticles;
    private static int forcedSneakKey = Keyboard.KEY_NONE;
    private static boolean forcedSprint;

    private AetherModuleEffects() {}

    public static void tick(Minecraft mc, boolean allowMovement) {
        if (mc == null || mc.gameSettings == null) return;
        applyFullbright(mc);
        applyParticles(mc);
        if (mc.theWorld != null && enabled(TimeChangerModule.ID)) {
            mc.theWorld.setWorldTime(setting(TimeChangerModule.ID).intValue("time", 0));
        }
        applySneak(mc, allowMovement);
        applySprint(mc, allowMovement);
        if (allowMovement) applySnaplook(mc);
        applyRawInput(mc, allowMovement);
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

    /** One-shot: turns the camera to the direction the player is moving, then switches off. */
    private static void applySnaplook(Minecraft mc) {
        AbstractModule snap = setting(SnaplookModule.ID);
        if (snap == null || !snap.isEnabled() || mc.thePlayer == null) return;
        double dx = mc.thePlayer.motionX;
        double dz = mc.thePlayer.motionZ;
        if (dx * dx + dz * dz > 1.0E-4) {
            float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90.0F;
            mc.thePlayer.rotationYaw = yaw;
            mc.thePlayer.prevRotationYaw = yaw;
            mc.thePlayer.rotationPitch = 0.0F;
            mc.thePlayer.prevRotationPitch = 0.0F;
            mc.thePlayer.rotationYawHead = yaw;
            mc.thePlayer.renderYawOffset = yaw;
        }
        snap.disable();
    }

    private static void applyFullbright(Minecraft mc) {
        if (enabled(FullbrightModule.ID)
            && setting(FullbrightModule.ID).boolValue("enabled", true)) {
            if (originalGamma == null) originalGamma = mc.gameSettings.gammaSetting;
            mc.gameSettings.gammaSetting = 16.0F;
        } else if (originalGamma != null) {
            mc.gameSettings.gammaSetting = originalGamma;
            originalGamma = null;
        }
    }

    private static void applyParticles(Minecraft mc) {
        AbstractModule module = setting(ParticlesModule.ID);
        if (module != null && module.isEnabled()
            && (module.boolValue("disabled", false) || module.boolValue("reduced", true))) {
            if (originalParticles == null) originalParticles = mc.gameSettings.particleSetting;
            mc.gameSettings.particleSetting = 2;
        } else if (originalParticles != null) {
            mc.gameSettings.particleSetting = originalParticles;
            originalParticles = null;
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
        boolean sprint = allowMovement && mc.thePlayer != null
            && enabled(ToggleSprintModule.ID)
            && mc.thePlayer.movementInput != null
            && mc.thePlayer.movementInput.moveForward > 0.0F
            && !mc.thePlayer.isSneaking()
            && !mc.thePlayer.isCollidedHorizontally
            && mc.thePlayer.getFoodStats().getFoodLevel() > 6;
        if (sprint) {
            mc.thePlayer.setSprinting(true);
            forcedSprint = true;
        } else if (forcedSprint) {
            if (mc.thePlayer != null) mc.thePlayer.setSprinting(false);
            forcedSprint = false;
        }
    }

    public static boolean enabled(String id) {
        AbstractModule module = setting(id);
        return module != null && module.isEnabled();
    }

    public static AbstractModule setting(String id) {
        return AbstractModule.getModule(id);
    }
}
