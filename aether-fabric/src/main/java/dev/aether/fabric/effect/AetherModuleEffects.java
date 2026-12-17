package dev.aether.fabric.effect;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.FullbrightModule;
import dev.aether.module.impl.graphics.ParticlesModule;
import dev.aether.module.impl.graphics.SkyCustomizationModule;
import dev.aether.module.impl.graphics.TimeChangerModule;
import dev.aether.module.impl.performance.FpsOptimizerModule;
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
    private static Integer originalClouds;
    private static Boolean originalFancyGraphics;
    private static Boolean originalUseVbo;
    private static Integer originalAmbientOcclusion;
    private static long nextMemoryCleanup;
    private static int forcedSneakKey = Keyboard.KEY_NONE;
    private static boolean forcedSprint;

    private AetherModuleEffects() {}

    public static void tick(Minecraft mc, boolean allowMovement) {
        if (mc == null || mc.gameSettings == null) return;
        applyFullbright(mc);
        applyParticles(mc);
        applyFpsOptimizer(mc);
        applySkyClouds(mc);
        if (mc.theWorld != null && enabled(TimeChangerModule.ID)) {
            mc.theWorld.setWorldTime(setting(TimeChangerModule.ID).intValue("time", 0));
        }
        applySneak(mc, allowMovement);
        applySprint(mc, allowMovement);
        if (allowMovement) applySnaplook(mc);
        applyRawInput(mc, allowMovement);
        HitEffects.tick(mc);
        FreelookState.sync(mc);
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

    private static void applyParticles(Minecraft mc) {
        AbstractModule module = setting(ParticlesModule.ID);
        boolean disabled = module != null && module.isEnabled() && module.boolValue("disabled", false);
        boolean reduced = module != null && module.isEnabled() && module.boolValue("reduced", true);
        if (disabled || reduced) {
            if (originalParticles == null) originalParticles = mc.gameSettings.particleSetting;
            mc.gameSettings.particleSetting = disabled ? 2 : 1;
        } else if (originalParticles != null) {
            mc.gameSettings.particleSetting = originalParticles;
            originalParticles = null;
        }
    }

    /** FPS Optimizer: applies video options while on and restores each one when switched off. */
    private static void applyFpsOptimizer(Minecraft mc) {
        AbstractModule module = setting(FpsOptimizerModule.ID);
        boolean on = module != null && module.isEnabled();
        if (on && module.boolValue("fastGraphics", false)) {
            if (originalFancyGraphics == null) originalFancyGraphics = mc.gameSettings.fancyGraphics;
            mc.gameSettings.fancyGraphics = false;
        } else if (originalFancyGraphics != null) {
            mc.gameSettings.fancyGraphics = originalFancyGraphics;
            originalFancyGraphics = null;
        }
        if (on && module.boolValue("useVbo", false)) {
            if (originalUseVbo == null) originalUseVbo = mc.gameSettings.useVbo;
            mc.gameSettings.useVbo = true;
        } else if (originalUseVbo != null) {
            mc.gameSettings.useVbo = originalUseVbo;
            originalUseVbo = null;
        }
        if (on && module.boolValue("fastLighting", false)) {
            if (originalAmbientOcclusion == null) {
                originalAmbientOcclusion = mc.gameSettings.ambientOcclusion;
            }
            mc.gameSettings.ambientOcclusion = 0;
        } else if (originalAmbientOcclusion != null) {
            mc.gameSettings.ambientOcclusion = originalAmbientOcclusion;
            originalAmbientOcclusion = null;
        }
        if (on && module.boolValue("memoryCleanup", false)) {
            long now = System.currentTimeMillis();
            if (now >= nextMemoryCleanup) {
                nextMemoryCleanup = now + 45000L;
                Runtime runtime = Runtime.getRuntime();
                long used = runtime.totalMemory() - runtime.freeMemory();
                if (used > runtime.totalMemory() * 70L / 100L) {
                    System.gc();
                }
            }
        }
    }

    /** Sky Customization: cloud style override, restored when the module is off or on Vanilla. */
    private static void applySkyClouds(Minecraft mc) {
        AbstractModule module = setting(SkyCustomizationModule.ID);
        String clouds = module != null && module.isEnabled()
            ? module.stringValue("clouds", "Vanilla") : "Vanilla";
        int wanted;
        if ("Off".equalsIgnoreCase(clouds)) {
            wanted = 0;
        } else if ("Fast".equalsIgnoreCase(clouds)) {
            wanted = 1;
        } else if ("Fancy".equalsIgnoreCase(clouds)) {
            wanted = 2;
        } else {
            if (originalClouds != null) {
                mc.gameSettings.clouds = originalClouds;
                originalClouds = null;
            }
            return;
        }
        if (originalClouds == null) originalClouds = mc.gameSettings.clouds;
        mc.gameSettings.clouds = wanted;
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
