package dev.aether.fabric.graphics;

import dev.aether.fabric.service.NotificationService;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL20;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/** Reads at most one local file at a time. Only the render thread accesses the GL program. */
public final class ExternalShader {
    private static final String VERTEX = "#version 120\nvarying vec2 texcoord;\nvoid main() {\n    gl_Position = gl_Vertex;\n    gl_TexCoord[0] = gl_MultiTexCoord0;\n    texcoord = gl_MultiTexCoord0.xy;\n}\n";
    private static volatile int revision;
    private static int seen;
    private static String selected = "";
    private static CompletableFuture<String> pending;
    private static boolean start;
    private static int program, scene, gcolor, color0, step, controls, viewWidth, viewHeight, time;

    private ExternalShader() {}

    public static void reload() { revision++; }

    static boolean select(String name) {
        int version = revision;
        boolean changed = version != seen || !name.equals(selected);
        if (changed) {
            seen = version;
            selected = name;
            release();
            start = !name.isEmpty();
        }
        if (pending != null) {
            if (!pending.isDone()) return false;
            CompletableFuture<String> done = pending;
            pending = null;
            if (!start && !selected.isEmpty()) {
                try {
                    install(done.join());
                    NotificationService.push(NotificationService.Level.SUCCESS, "World Shader",
                            "Loaded " + selected, 2500L);
                } catch (RuntimeException | LinkageError error) {
                    release();
                    Throwable cause = error instanceof CompletionException ? error.getCause() : error;
                    System.err.println("[Aether] Shader pack " + selected + " failed: " + cause);
                    NotificationService.push(NotificationService.Level.WARNING, "World Shader",
                            "Could not load " + selected + ". Using built-in settings. See log.", 5000L);
                }
            }
        }
        if (start) {
            start = false;
            final Path game = Minecraft.getMinecraft().mcDataDir.toPath();
            final String pack = selected;
            pending = CompletableFuture.supplyAsync(() -> {
                try { return LocalShaderPack.read(game, pack); }
                catch (java.io.IOException error) { throw new CompletionException(error); }
            });
        }
        return program != 0;
    }

    private static void install(String fragment) {
        program = UiBlurRenderer.linkProgram(VERTEX, fragment);
        int count = GL20.glGetProgrami(program, GL20.GL_ACTIVE_UNIFORMS);
        for (int i = 0; i < count; i++) {
            String key = GL20.glGetActiveUniform(program, i, 256);
            int expected;
            switch (key) {
                case "scene": case "colortex0": case "gcolor": expected = GL20.GL_SAMPLER_2D; break;
                case "controls": expected = GL20.GL_FLOAT_VEC3; break;
                case "stepUV": expected = GL20.GL_FLOAT_VEC2; break;
                case "viewWidth": case "viewHeight": case "frameTimeCounter":
                    expected = org.lwjgl.opengl.GL11.GL_FLOAT; break;
                default: throw new IllegalArgumentException("Unsupported shader uniform " + key);
            }
            if (GL20.glGetActiveUniformType(program, i) != expected)
                throw new IllegalArgumentException("Wrong uniform type for " + key);
        }
        scene = GL20.glGetUniformLocation(program, "scene");
        color0 = GL20.glGetUniformLocation(program, "colortex0");
        gcolor = GL20.glGetUniformLocation(program, "gcolor");
        if (scene < 0 && color0 < 0 && gcolor < 0)
            throw new IllegalArgumentException("Shader must sample the world texture");
        step = GL20.glGetUniformLocation(program, "stepUV");
        controls = GL20.glGetUniformLocation(program, "controls");
        viewWidth = GL20.glGetUniformLocation(program, "viewWidth");
        viewHeight = GL20.glGetUniformLocation(program, "viewHeight");
        time = GL20.glGetUniformLocation(program, "frameTimeCounter");
    }

    static void bind(int w, int h, float saturation, float contrast, float sharpness) {
        GL20.glUseProgram(program);
        if (scene >= 0) GL20.glUniform1i(scene, 0);
        if (color0 >= 0) GL20.glUniform1i(color0, 0);
        if (gcolor >= 0) GL20.glUniform1i(gcolor, 0);
        if (step >= 0) GL20.glUniform2f(step, 1F / w, 1F / h);
        if (controls >= 0) GL20.glUniform3f(controls, saturation, contrast, sharpness);
        if (viewWidth >= 0) GL20.glUniform1f(viewWidth, w);
        if (viewHeight >= 0) GL20.glUniform1f(viewHeight, h);
        if (time >= 0) GL20.glUniform1f(time, Math.floorMod(System.nanoTime(), 3600000000000L) / 1.0e9F);
    }

    static void release() {
        if (program != 0) GL20.glDeleteProgram(program);
        program = 0;
    }
}
