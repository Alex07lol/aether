package dev.aether.fabric.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.UiBlurModule;
import net.minecraft.client.Minecraft;
import dev.aether.fabric.AetherFabricClient;
import dev.aether.fabric.debug.UiProbe;
import java.io.InputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

/**
 * Screen-space blur for {@link UiBlurModule}. Called after the world is drawn and before the
 * open GUI screen is drawn. The current framebuffer is copied into a texture, blurred with a
 * separable 5-tap gaussian pass (horizontal then vertical) and drawn back over the frame. All
 * GL state is saved and restored, and a shader or framebuffer failure turns the pass off
 * instead of crashing the game.
 */
public final class UiBlurRenderer {

    private static final int ATTRIB_BITS = GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT
        | GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_CURRENT_BIT | GL11.GL_TEXTURE_BIT
        | GL11.GL_VIEWPORT_BIT | GL11.GL_TRANSFORM_BIT | GL11.GL_LIGHTING_BIT
        | GL11.GL_FOG_BIT | GL11.GL_SCISSOR_BIT;

    static final String VERTEX_SHADER =
        "#version 120\n"
        + "void main() {\n"
        + "    gl_TexCoord[0] = gl_MultiTexCoord0;\n"
        + "    gl_Position = gl_Vertex;\n"
        + "}\n";

    private static final String BLUR_FRAGMENT =
        "#version 120\n"
        + "uniform sampler2D tex;\n"
        + "uniform vec2 direction;\n"
        + "void main() {\n"
        + "    vec2 uv = gl_TexCoord[0].st;\n"
        + "    vec3 sum = texture2D(tex, uv).rgb * 0.227027;\n"
        + "    sum += texture2D(tex, uv + direction * 1.384615).rgb * 0.316216;\n"
        + "    sum += texture2D(tex, uv - direction * 1.384615).rgb * 0.316216;\n"
        + "    sum += texture2D(tex, uv + direction * 3.230769).rgb * 0.070270;\n"
        + "    sum += texture2D(tex, uv - direction * 3.230769).rgb * 0.070270;\n"
        + "    gl_FragColor = vec4(sum, 1.0);\n"
        + "}\n";

    private static int blurProgram;
    private static int blurTexUniform;
    private static int blurDirectionUniform;

    private static int scene;
    private static int horizontal;
    private static int target;
    private static int sceneWidth;
    private static int sceneHeight;
    private static int targetWidth = -1;
    private static int targetHeight = -1;
    private static boolean failed;

    private UiBlurRenderer() {
    }

    /** Blurs the current frame when an enabled UI Blur module is on and a screen is open. */
    public static void render(Minecraft mc) {
        if (failed || mc == null || mc.currentScreen == null || mc.theWorld == null
            || mc.thePlayer == null) {
            return;
        }
        if (mc.currentScreen instanceof dev.aether.fabric.ui.WorldCover
                && ((dev.aether.fabric.ui.WorldCover) mc.currentScreen).coversWorld()) return;
        AbstractModule module = AbstractModule.getModule(UiBlurModule.ID);
        if (module == null || !module.isEnabled()) {
            return;
        }
        int amount = Math.max(0, Math.min(100, module.intValue("amount", 52)));
        if (amount <= 0) {
            return;
        }
        int radius = Math.max(0, Math.min(20, module.intValue("radius", 5)));
        int width = mc.displayWidth;
        int height = mc.displayHeight;
        if (width <= 0 || height <= 0 || radius == 0) return;
        int scale = module.boolValue("quarter_resolution", false) ? 4
                : module.boolValue("half_resolution", false) ? 2 : 1;
        int previousFbo = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        int previousProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        float spread = radius * (amount / 100.0F);
        GL11.glPushAttrib(ATTRIB_BITS);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        try {
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            if (!ensureTargets(width, height, scale)) return;
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_FOG);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_BLEND);
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glColorMask(true, true, true, true);
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            // Astatine can render straight to the surface with no Minecraft framebuffer texture.
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, previousFbo);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, scene);
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);
            if (target != 0) GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, target);
            GL11.glViewport(0, 0, targetWidth, targetHeight);
            GL20.glUseProgram(blurProgram);
            GL20.glUniform1i(blurTexUniform, 0);
            GL20.glUniform2f(blurDirectionUniform, spread / width, 0.0F);
            drawQuad(scene);

            if (target == 0) {
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, horizontal);
                GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, targetWidth, targetHeight);
            } else {
                GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, previousFbo);
            }
            GL11.glViewport(0, 0, width, height);
            GL20.glUniform2f(blurDirectionUniform, 0.0F, spread / height);
            drawQuad(horizontal);
            if (UiProbe.HOOKS) UiProbe.hit("UI blur " + targetWidth + "x" + targetHeight);
        } catch (Throwable error) {
            failed = true;
            releaseTargets();
            System.out.println("[Aether] UI Blur failed and is now off: " + error);
        } finally {
            GL20.glUseProgram(previousProgram);
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, previousFbo);
            GL11.glMatrixMode(GL11.GL_PROJECTION);
            GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }

    static void drawQuad(int texture) {
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glTexCoord2f(0.0F, 0.0F);
        GL11.glVertex2f(-1.0F, -1.0F);
        GL11.glTexCoord2f(1.0F, 0.0F);
        GL11.glVertex2f(1.0F, -1.0F);
        GL11.glTexCoord2f(1.0F, 1.0F);
        GL11.glVertex2f(1.0F, 1.0F);
        GL11.glTexCoord2f(0.0F, 1.0F);
        GL11.glVertex2f(-1.0F, 1.0F);
        GL11.glEnd();
    }

    private static String shader(String extension, String fallback) throws IOException {
        if (AetherFabricClient.isGlRendering()) return fallback;
        String path = "/assets/iris/shaders/aether/blur." + extension;
        try (InputStream input = UiBlurRenderer.class.getResourceAsStream(path)) {
            if (input == null) return fallback;
            InputStreamReader reader = new InputStreamReader(input, StandardCharsets.UTF_8);
            StringBuilder source = new StringBuilder();
            char[] buffer = new char[1024];
            int n;
            while ((n = reader.read(buffer)) != -1) source.append(buffer, 0, n);
            return source.toString();
        }
    }

    private static boolean ensureTargets(int width, int height, int scale) throws IOException {
        int w = Math.max(1, width / scale);
        int h = Math.max(1, height / scale);
        if (scene != 0 && sceneWidth == width && sceneHeight == height
            && targetWidth == w && targetHeight == h) return true;
        if (blurProgram == 0) {
            blurProgram = linkProgram(shader("vsh", VERTEX_SHADER), shader("fsh", BLUR_FRAGMENT));
            blurTexUniform = GL20.glGetUniformLocation(blurProgram, "tex");
            blurDirectionUniform = GL20.glGetUniformLocation(blurProgram, "direction");
        }
        releaseTargets();
        scene = makeTexture(width, height);
        horizontal = makeTexture(w, h);
        // Astatine uses the current surface as scratch, then copies the horizontal pass.
        if (AetherFabricClient.isGlRendering()) {
            target = GL30.glGenFramebuffers();
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, target);
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                GL11.GL_TEXTURE_2D, horizontal, 0);
            if (GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
                releaseTargets();
                throw new IllegalStateException("Incomplete UI blur framebuffer");
            }
        }
        sceneWidth = width;
        sceneHeight = height;
        targetWidth = w;
        targetHeight = h;
        return true;
    }

    static int makeTexture(int width, int height) {
        int texture = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 0);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, width, height, 0,
            GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (java.nio.ByteBuffer) null);
        return texture;
    }

    private static void releaseTargets() {
        if (target != 0) GL30.glDeleteFramebuffers(target);
        if (horizontal != 0) GL11.glDeleteTextures(horizontal);
        if (scene != 0) GL11.glDeleteTextures(scene);
        target = horizontal = scene = 0;
        targetWidth = -1;
        targetHeight = -1;
    }

    static int linkProgram(String vertexSource, String fragmentSource) {
        int vertex = compileShader(GL20.GL_VERTEX_SHADER, vertexSource);
        int fragment = 0, program = 0;
        try {
            fragment = compileShader(GL20.GL_FRAGMENT_SHADER, fragmentSource);
            program = GL20.glCreateProgram();
            GL20.glAttachShader(program, vertex);
            GL20.glAttachShader(program, fragment);
            GL20.glLinkProgram(program);
            if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == 0)
                throw new IllegalStateException("shader link failed: " + GL20.glGetProgramInfoLog(program, 1024));
            return program;
        } catch (RuntimeException | LinkageError failure) {
            if (program != 0) GL20.glDeleteProgram(program);
            throw failure;
        } finally {
            GL20.glDeleteShader(vertex);
            if (fragment != 0) GL20.glDeleteShader(fragment);
        }
    }

    private static int compileShader(int type, String source) {
        int shader = GL20.glCreateShader(type);
        GL20.glShaderSource(shader, source);
        GL20.glCompileShader(shader);
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == 0) {
            String log = GL20.glGetShaderInfoLog(shader, 1024);
            GL20.glDeleteShader(shader);
            throw new IllegalStateException("shader compile failed: " + log);
        }
        return shader;
    }
}
