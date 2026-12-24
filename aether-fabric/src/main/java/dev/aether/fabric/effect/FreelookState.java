package dev.aether.fabric.effect;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.movement.FreelookModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.util.Vec3;
import org.lwjgl.input.Keyboard;

/**
 * Camera state for {@link FreelookModule}. While the module is enabled and its key is held, the
 * camera moves to third person and follows the mouse using vanilla's sensitivity curve, while
 * the player's body rotation stays frozen. Releasing the key restores the previous third-person
 * view. The camera yaw is stored in vanilla's third-person base orientation (player yaw + 180),
 * which is what EntityRenderer.orientCamera builds from the player's yaw.
 */
public final class FreelookState {

    private static final float DEGREES_PER_MOUSE_UNIT = 0.15F;

    private static boolean active;
    private static float yaw;
    private static float pitch;
    private static int deltaX;
    private static int deltaY;
    private static Integer originalThirdPerson;

    private FreelookState() {
    }

    public static boolean isActive() {
        return active;
    }

    public static float cameraYaw() {
        return yaw;
    }

    public static float cameraPitch() {
        return pitch;
    }

    /** Effective view-entity yaw used by orientCamera and render billboards during Freelook. */
    public static float renderYaw() {
        return yaw - 180.0F;
    }

    public static float renderPitch() {
        return pitch;
    }

    /** Effective view look vector for fog/sunrise color during Freelook. */
    public static Vec3 lookVector() {
        double yawRad = Math.toRadians(renderYaw());
        double pitchRad = Math.toRadians(renderPitch());
        double cosPitch = Math.cos(pitchRad);
        return new Vec3(-Math.sin(yawRad) * cosPitch, -Math.sin(pitchRad),
            Math.cos(yawRad) * cosPitch);
    }

    /** Called by MouseHelperMixin once per frame with the raw mouse delta. */
    public static void addDelta(int dx, int dy) {
        if (!active) {
            return;
        }
        deltaX += dx;
        deltaY += dy;
    }

    /**
     * Starts or stops freelook from the module state and its held key. Called once per client
     * tick. Returns true while the camera is active.
     */
    public static synchronized boolean sync(Minecraft mc, boolean allowMovement) {
        AbstractModule module = AbstractModule.getModule(FreelookModule.ID);
        boolean on = module != null && module.isEnabled() && mc != null && mc.thePlayer != null
            && allowMovement && mc.currentScreen == null;
        if (on) {
            int key = module.keybind();
            on = key == Keyboard.KEY_NONE || Keyboard.isKeyDown(key);
        }
        if (on) {
            if (!active) {
                start(mc.thePlayer);
            }
            if (mc.gameSettings.thirdPersonView != 1) {
                if (originalThirdPerson == null) {
                    originalThirdPerson = Integer.valueOf(mc.gameSettings.thirdPersonView);
                }
                mc.gameSettings.thirdPersonView = 1;
            }
        } else {
            stop(mc);
        }
        return active;
    }

    private static void start(EntityPlayerSP player) {
        active = true;
        yaw = wrapDegrees(player.rotationYaw + 180.0F);
        pitch = clamp(player.rotationPitch, -90.0F, 90.0F);
        deltaX = 0;
        deltaY = 0;
    }

    private static void stop(Minecraft mc) {
        active = false;
        deltaX = 0;
        deltaY = 0;
        if (originalThirdPerson != null && mc != null && mc.gameSettings != null) {
            mc.gameSettings.thirdPersonView = originalThirdPerson.intValue();
            originalThirdPerson = null;
        }
    }

    /** Applies the frame's mouse delta. Returns true while the camera should override vanilla. */
    public static boolean update(Minecraft mc) {
        if (!active || mc == null || mc.thePlayer == null) {
            deltaX = 0;
            deltaY = 0;
            return false;
        }
        AbstractModule module = AbstractModule.getModule(FreelookModule.ID);
        if (module == null || !module.isEnabled()) {
            return false;
        }
        int dx = deltaX;
        int dy = deltaY;
        deltaX = 0;
        deltaY = 0;
        if (dx != 0 || dy != 0) {
            float slider = clamp(mc.gameSettings.mouseSensitivity, 0.0F, 1.0F) * 0.6F + 0.2F;
            float mouseScale = slider * slider * slider * 8.0F * DEGREES_PER_MOUSE_UNIT;
            float scale = clamp(module.intValue("sensitivity", 100), 10, 300) / 100.0F;
            boolean invertX = module.boolValue("invertX", false);
            boolean invertY = module.boolValue("invertY", false) ^ mc.gameSettings.invertMouse;
            float yawDelta = dx * mouseScale * scale;
            yaw = wrapDegrees(yaw + (invertX ? -yawDelta : yawDelta));
            float pitchDelta = dy * mouseScale * scale;
            pitch = clamp(invertY ? pitch + pitchDelta : pitch - pitchDelta, -90.0F, 90.0F);
        }
        return true;
    }

    private static float wrapDegrees(float degrees) {
        float wrapped = degrees % 360.0F;
        if (wrapped >= 180.0F) {
            wrapped -= 360.0F;
        }
        if (wrapped < -180.0F) {
            wrapped += 360.0F;
        }
        return wrapped;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
