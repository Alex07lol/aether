package dev.aether.fabric.graphics;

import java.nio.ByteBuffer;
import dev.aether.fabric.AetherFabricClient;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.EdgeSmoothingModule;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;

/** A small edge-aware post-process; the copied scene texture avoids framebuffer feedback. */
public final class EdgeSmoothingRenderer {
    private static final String VERTEX =
        "#version 120\n" +
        "varying vec2 uv;\n" +
        "void main() { uv = gl_MultiTexCoord0.st; gl_Position = ftransform(); }\n";
    private static final String FRAGMENT =
        "#version 120\n" +
        "uniform sampler2D scene;\n" +
        "uniform vec2 pixel; uniform int fxaa;\n" +
        "varying vec2 uv;\n" +
        "float luma(vec3 c) { return dot(c, vec3(0.299, 0.587, 0.114)); }\n" +
        "void main() {\n" +
        "  vec4 c = texture2D(scene, uv);\n" +
        "  vec3 n = texture2D(scene, uv + vec2(0.0, pixel.y)).rgb;\n" +
        "  vec3 s = texture2D(scene, uv - vec2(0.0, pixel.y)).rgb;\n" +
        "  vec3 e = texture2D(scene, uv + vec2(pixel.x, 0.0)).rgb;\n" +
        "  vec3 w = texture2D(scene, uv - vec2(pixel.x, 0.0)).rgb;\n" +
        "  float lc = luma(c.rgb), ln = luma(n), ls = luma(s), le = luma(e), lw = luma(w);\n" +
        "  float lo = min(lc, min(min(ln, ls), min(le, lw)));\n" +
        "  float hi = max(lc, max(max(ln, ls), max(le, lw)));\n" +
        "  if (hi - lo < 0.065) { gl_FragColor = c; return; }\n" +
        "  if (fxaa != 0) {\n" +
        "    float nw=luma(texture2D(scene, uv+pixel*vec2(-1.0,-1.0)).rgb);\n" +
        "    float ne=luma(texture2D(scene, uv+pixel*vec2(1.0,-1.0)).rgb);\n" +
        "    float sw=luma(texture2D(scene, uv+pixel*vec2(-1.0,1.0)).rgb);\n" +
        "    float se=luma(texture2D(scene, uv+pixel*vec2(1.0,1.0)).rgb);\n" +
        "    vec2 dir=vec2(sw+se-nw-ne, nw+sw-ne-se);\n" +
        "    float reduce=max((nw+ne+sw+se)*0.03125,0.0078125);\n" +
        "    dir=clamp(dir/(min(abs(dir.x),abs(dir.y))+reduce),-8.0,8.0)*pixel;\n" +
        "    vec3 a=0.5*(texture2D(scene,uv-dir/6.0).rgb+texture2D(scene,uv+dir/6.0).rgb);\n" +
        "    vec3 b=0.5*a+0.25*(texture2D(scene,uv-dir*0.5).rgb+texture2D(scene,uv+dir*0.5).rgb);\n" +
        "    float y=luma(b);\n" +
        "    gl_FragColor=vec4(y<lo || y>hi ? a : b,c.a);\n" +
        "    return;\n" +
        "  }\n" +
        "  float gx = abs(le - lw), gy = abs(ln - ls);\n" +
        "  vec3 smoothColor = gx > gy ? (w + c.rgb * 2.0 + e) * 0.25\n" +
        "                             : (s + c.rgb * 2.0 + n) * 0.25;\n" +
        "  float blend = clamp((hi - lo - 0.065) * 3.0, 0.0, 0.65);\n" +
        "  gl_FragColor = vec4(mix(c.rgb, smoothColor, blend), c.a);\n" +
        "}\n";

    private static int texture;
    private static int width = -1;
    private static int height = -1;
    private static int program;
    private static boolean failed;
    private static final boolean PROGRAMS_ENABLED = !"false".equals(System.getProperty("luka.glslPrograms"))
        && !"0".equals(System.getenv("ASTATINE_GLSL_PROGRAMS"));
    private static int sceneUniform;
    private static int pixelUniform, fxaaUniform;

    private EdgeSmoothingRenderer() {}

    public static boolean isSupported() {
        return AetherFabricClient.isGlRendering() ? Display.isCreated()
            : PROGRAMS_ENABLED;
    }

    public static void render(Minecraft mc) {
        AbstractModule module = AbstractModule.getModule(EdgeSmoothingModule.ID);
        if (module == null || !module.isEnabled() || !isSupported() || failed
            || mc == null || mc.theWorld == null || mc.displayWidth <= 0 || mc.displayHeight <= 0) return;
        try {
            if (program == 0) {
                program = createProgram();
                sceneUniform = GL20.glGetUniformLocation(program, "scene");
                pixelUniform = GL20.glGetUniformLocation(program, "pixel");
                if (pixelUniform < 0) throw new IllegalStateException("Missing pixel size uniform");
            }
            draw(mc.displayWidth, mc.displayHeight);
            if (dev.aether.fabric.debug.UiProbe.HOOKS) dev.aether.fabric.debug.UiProbe.hit("edge smoothing");
        } catch (RuntimeException error) {
            System.err.println("[Aether] edge smoothing disabled: " + error.getMessage());
            failed = true;
            module.disable();
        }
    }

    private static void draw(int targetWidth, int targetHeight) {
        int previousProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int previousActive = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int previousMatrix = GL11.glGetInteger(GL11.GL_MATRIX_MODE);
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        try {
            ensureTexture(targetWidth, targetHeight);
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0,
                targetWidth, targetHeight);
            GL11.glMatrixMode(GL11.GL_PROJECTION);
            GL11.glPushMatrix();
            GL11.glLoadIdentity();
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glPushMatrix();
            GL11.glLoadIdentity();
            try {
                GL11.glDisable(GL11.GL_DEPTH_TEST);
                GL11.glDepthMask(false);
                GL11.glDisable(GL11.GL_ALPHA_TEST);
                GL11.glDisable(GL11.GL_BLEND);
                GL11.glDisable(GL11.GL_CULL_FACE);
                GL11.glDisable(GL11.GL_FOG);
                GL11.glEnable(GL11.GL_TEXTURE_2D);
                GL11.glColor4f(1f, 1f, 1f, 1f);
                GL20.glUseProgram(program);
                GL20.glUniform1i(sceneUniform, 0);
                GL20.glUniform1i(fxaaUniform, VideoProfile.Option.AA.get());
                GL20.glUniform2f(pixelUniform,
                    1.0f / targetWidth, 1.0f / targetHeight);
                GL11.glBegin(GL11.GL_QUADS);
                GL11.glTexCoord2f(0f, 0f); GL11.glVertex2f(-1f, -1f);
                GL11.glTexCoord2f(1f, 0f); GL11.glVertex2f(1f, -1f);
                GL11.glTexCoord2f(1f, 1f); GL11.glVertex2f(1f, 1f);
                GL11.glTexCoord2f(0f, 1f); GL11.glVertex2f(-1f, 1f);
                GL11.glEnd();
            } finally {
                GL11.glMatrixMode(GL11.GL_MODELVIEW);
                GL11.glPopMatrix();
                GL11.glMatrixMode(GL11.GL_PROJECTION);
                GL11.glPopMatrix();
            }
        } finally {
            GL20.glUseProgram(previousProgram);
            GL11.glMatrixMode(previousMatrix);
            GL11.glPopAttrib();
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture);
            GL13.glActiveTexture(previousActive);
        }
    }

    private static void ensureTexture(int targetWidth, int targetHeight) {
        if (texture == 0) texture = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        if (targetWidth == width && targetHeight == height) return;
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 0);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8,
            targetWidth, targetHeight, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
        width = targetWidth;
        height = targetHeight;
    }

    private static int createProgram() {
        int vertex = compile(GL20.GL_VERTEX_SHADER, VERTEX);
        int fragment = compile(GL20.GL_FRAGMENT_SHADER, FRAGMENT);
        int linked = GL20.glCreateProgram();
        try {
            GL20.glAttachShader(linked, vertex);
            GL20.glAttachShader(linked, fragment);
            GL20.glLinkProgram(linked);
            if (GL20.glGetProgrami(linked, GL20.GL_LINK_STATUS) == 0) {
                throw new IllegalStateException(GL20.glGetProgramInfoLog(linked, 4096));
            }
            fxaaUniform=GL20.glGetUniformLocation(linked,"fxaa");
            return linked;
        } catch (RuntimeException error) {
            GL20.glDeleteProgram(linked);
            throw error;
        } finally {
            GL20.glDeleteShader(vertex);
            GL20.glDeleteShader(fragment);
        }
    }

    private static int compile(int kind, String source) {
        int shader = GL20.glCreateShader(kind);
        GL20.glShaderSource(shader, source);
        GL20.glCompileShader(shader);
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == 0) {
            String log = GL20.glGetShaderInfoLog(shader, 4096);
            GL20.glDeleteShader(shader);
            throw new IllegalStateException(log);
        }
        return shader;
    }

    public static void release() {
        if (AetherFabricClient.isGlRendering() && !Display.isCreated()) return;
        if (texture != 0) GL11.glDeleteTextures(texture);
        if (program != 0) GL20.glDeleteProgram(program);
        texture = 0;
        program = 0;
        width = -1;
        height = -1;
    }

    public static void retry() {
        failed = false;
    }
}
