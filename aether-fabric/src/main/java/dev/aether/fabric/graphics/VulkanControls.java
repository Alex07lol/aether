package dev.aether.fabric.graphics;

import dev.aether.fabric.AetherFabricClient;
import dev.aether.fabric.performance.WorldScale;
import dev.aether.fabric.service.NotificationService;
import dev.aether.module.impl.graphics.WorldShaderModule;
import dev.aether.module.impl.performance.AdaptiveModule;
import net.minecraft.client.Minecraft;
import java.lang.reflect.Method;
import java.util.Objects;

/** Optional client-thread integration with Luka's native scale property and ShaderpackApi. */
public final class VulkanControls {
    private static final String SCALE = "luka.renderScale";
    private static final String SUPPORTED = "luka.renderScaleNative";
    private static String previousScale, appliedScale;
    private static String selected, originalPack, lastRequest, lastError;
    private static Method current, select, error;
    private static boolean unavailable;
    private static int check, lastScale;

    private VulkanControls() {}

    static void scale(int percent) {
        if (percent >= 100 || !Boolean.getBoolean(SUPPORTED)) {
            if (appliedScale != null && appliedScale.equals(System.getProperty(SCALE))) {
                if (previousScale == null) System.clearProperty(SCALE);
                else System.setProperty(SCALE,previousScale);
            }
            appliedScale = previousScale = null;
            lastScale = 0;
            return;
        }
        String value = System.getProperty(SCALE);
        if (percent == lastScale && appliedScale != null && appliedScale.equals(value)) return;
        if (appliedScale == null || !appliedScale.equals(value)) previousScale = value;
        lastScale = percent;
        int cap = 100;
        if (previousScale != null) {
            try {
                int split = previousScale.indexOf(',');
                cap = Math.max(10, Math.round(Float.parseFloat(split < 0 ? previousScale : previousScale.substring(0,split))));
            } catch (NumberFormatException ignored) { return; }
        }
        int target = Math.min(cap,percent);
        String filter = previousScale != null && previousScale.endsWith(",nearest") ? "nearest" : "linear";
        appliedScale = target + "," + filter;
        if (!appliedScale.equals(value)) System.setProperty(SCALE,appliedScale);
    }

    public static void frame(Minecraft mc) {
        if (AetherFabricClient.isGlRendering()) return;
        int percent = AdaptiveModule.worldPercent();
        scale(percent == 100 ? 100 : WorldScale.safePercent(mc.displayWidth,mc.displayHeight,percent));
    }

    static void resolve(Class<?> api) throws ReflectiveOperationException {
        current = api.getMethod("current");
        select = api.getMethod("select",String.class);
        error = api.getMethod("lastError");
    }

    static String apply(String request) throws ReflectiveOperationException {
        String now = (String)current.invoke(null);
        if (selected != null && !selected.equals(now)) {
            selected = originalPack = null;
        }
        if (request == null) {
            if (selected == null) return null;
            request = originalPack;
            selected = originalPack = null;
        } else {
            if (request.equals(now)) return null;
            if (selected == null) originalPack = now;
            String message = (String)select.invoke(null,request);
            if (message == null) selected = request;
            return message;
        }
        return (String)select.invoke(null,new Object[]{request});
    }

    public static void tick() {
        if (AetherFabricClient.isGlRendering() || unavailable) return;
        WorldShaderModule module = WorldShaderModule.enabledInstance();
        String request = module != null && module.boolValue("external",false)
                ? module.stringValue("pack","").trim() : "";
        if (request.isEmpty()) request = null;
        try {
            if (!Objects.equals(request,lastRequest)) {
                if (select == null) resolve(Class.forName("yt.ren.astatine.shaderpack.ShaderpackApi"));
                lastRequest = request;
                lastError = null;
                String message = apply(request);
                if (message != null) warn(message);
            } else if (request != null && ++check >= 20) {
                check = 0;
                String message = (String)error.invoke(null);
                if (message != null && !message.equals(lastError)) warn(message);
                lastError = message;
            }
        } catch (ReflectiveOperationException | LinkageError | RuntimeException failure) {
            unavailable = true;
            System.err.println("[Aether] Astatine shader selection unavailable: " + failure);
            warn("This renderer does not expose the required shader pack API.");
        }
    }

    private static void warn(String message) {
        NotificationService.push(NotificationService.Level.WARNING,"Vulkan shaders",message,5000L);
    }

    public static void shutdown() {
        if (AetherFabricClient.isGlRendering()) return;
        scale(100);
        if (selected != null) {
            try { apply(null); }
            catch (ReflectiveOperationException | LinkageError | RuntimeException failed) {
                System.err.println("[Aether] Could not restore previous shader pack: " + failed);
            }
        }
    }
}
