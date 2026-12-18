package dev.aether.fabric.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.UiBlurModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.shader.Framebuffer;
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

    private static final String VERTEX_SHADER =
        "#version 120\n"
        + "void main() {\n"
        + "    gl_TexCoord[0] = gl_MultiTexCoord0;\n"
        + "    gl_Position = gl_Vertex;\n"
        + "}\n";

    private static final String COPY_FRAGMENT =
        "#version 120\n"
        + "uniform sampler2D tex;\n"
        + "void main() {\n"
        + "    gl_FragColor = texture2D(tex, gl_TexCoord[0].st);\n"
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

    private static int copyProgram;
    private static int blurProgram;
    private static int copyTexUniform;
    private static int blurTexUniform;
    private static int blurDirectionUniform;

    private static final int[] TEXTURES = new int[3];
    private static final int[] FBOS = new int[3];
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
        AbstractModule module = AbstractModule.getModule(UiBlurModule.ID);
        if (module == null || !module.isEnabled()) {
            return;
        }
        int amount = Math.max(0, Math.min(100, module.intValue("amount", 52)));
        if (amount <= 0) {
            return;
        }
        int radius = Math.max(1, Math.min(20, module.intValue("radius", 5)));
        int width = mc.displayWidth;
        int height = mc.displayHeight;
        if (width <= 0 || height <= 0) {
            return;
        }
        Framebuffer framebuffer = mc.getFramebuffer();
        if (framebuffer == null || framebuffer.framebufferTexture == 0) {
            return;
        }
        int previousFbo = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        int previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        boolean targetsReady;
        try {
            targetsReady = ensureTargets(width, height);
        } finally {
            // Target creation binds each new FBO and texture. Keep Minecraft's framebuffer
            // active so the blurred frame returns to the same target as the world frame.
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, previousFbo);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture);
        }
        if (!targetsReady) {
            return;
        }
        float spread = radius * (amount / 100.0F);
        GL11.glPushAttrib(ATTRIB_BITS);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        try {
            GL11.glViewport(0, 0, width, height);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_FOG);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_BLEND);
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glColorMask(true, true, true, true);
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);

            // Copy the finished frame into our first texture.
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, FBOS[0]);
            GL20.glUseProgram(copyProgram);
            GL20.glUniform1i(copyTexUniform, 0);
            drawQuad(framebuffer.framebufferTexture);

            // Horizontal blur.
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, FBOS[1]);
            GL20.glUseProgram(blurProgram);
            GL20.glUniform1i(blurTexUniform, 0);
            GL20.glUniform2f(blurDirectionUniform, spread / width, 0.0F);
            drawQuad(TEXTURES[0]);

            // Vertical blur.
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, FBOS[2]);
            GL20.glUniform2f(blurDirectionUniform, 0.0F, spread / height);
            drawQuad(TEXTURES[1]);

            // Draw the blurred frame back over the game view.
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, previousFbo);
            GL20.glUseProgram(copyProgram);
            GL20.glUniform1i(copyTexUniform, 0);
            drawQuad(TEXTURES[2]);
        } catch (Throwable error) {
            failed = true;
            System.out.println("[Aether] UI Blur failed and is now off: " + error);
        } finally {
            GL20.glUseProgram(0);
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, previousFbo);
            GL11.glMatrixMode(GL11.GL_PROJECTION);
            GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }

    private static void drawQuad(int texture) {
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

    private static boolean ensureTargets(int width, int height) {
        if (copyProgram != 0 && targetWidth == width && targetHeight == height) {
            return true;
        }
        try {
            if (copyProgram == 0) {
                copyProgram = linkProgram(VERTEX_SHADER, COPY_FRAGMENT);
                blurProgram = linkProgram(VERTEX_SHADER, BLUR_FRAGMENT);
                copyTexUniform = GL20.glGetUniformLocation(copyProgram, "tex");
                blurTexUniform = GL20.glGetUniformLocation(blurProgram, "tex");
                blurDirectionUniform = GL20.glGetUniformLocation(blurProgram, "direction");
            }
            releaseTargets();
            for (int i = 0; i < 3; i++) {
                TEXTURES[i] = makeTexture(width, height);
                FBOS[i] = GL30.glGenFramebuffers();
                GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, FBOS[i]);
                GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                    GL11.GL_TEXTURE_2D, TEXTURES[i], 0);
                if (GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
                    failed = true;
                    releaseTargets();
                    System.out.println("[Aether] UI Blur framebuffer is not complete");
                    return false;
                }
            }
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
            targetWidth = width;
            targetHeight = height;
            return true;
        } catch (Throwable error) {
            failed = true;
            releaseTargets();
            System.out.println("[Aether] UI Blur could not start: " + error);
            return false;
        }
    }

    private static int makeTexture(int width, int height) {
        int texture = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, width, height, 0,
            GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (java.nio.ByteBuffer) null);
        return texture;
    }

    private static void releaseTargets() {
        for (int i = 0; i < 3; i++) {
            if (FBOS[i] != 0) {
                GL30.glDeleteFramebuffers(FBOS[i]);
                FBOS[i] = 0;
            }
            if (TEXTURES[i] != 0) {
                GL11.glDeleteTextures(TEXTURES[i]);
                TEXTURES[i] = 0;
            }
        }
        targetWidth = -1;
        targetHeight = -1;
    }

    private static int linkProgram(String vertexSource, String fragmentSource) {
        int vertex = compileShader(GL20.GL_VERTEX_SHADER, vertexSource);
        int fragment = compileShader(GL20.GL_FRAGMENT_SHADER, fragmentSource);
        int program = GL20.glCreateProgram();
        GL20.glAttachShader(program, vertex);
        GL20.glAttachShader(program, fragment);
        GL20.glLinkProgram(program);
        if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == 0) {
            String log = GL20.glGetProgramInfoLog(program, 1024);
            GL20.glDeleteProgram(program);
            throw new IllegalStateException("shader link failed: " + log);
        }
        GL20.glDeleteShader(vertex);
        GL20.glDeleteShader(fragment);
        return program;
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
