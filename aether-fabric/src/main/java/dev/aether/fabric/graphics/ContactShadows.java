package dev.aether.fabric.graphics;

import dev.aether.module.impl.graphics.WorldShaderModule;
import net.minecraft.client.Minecraft;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;
import java.nio.FloatBuffer;

/** Sample a copy of the world depth before vanilla clears it for the hand. */
final class ContactShadows {
    private static final String FRAGMENT = "#version 120\n"
            + "uniform sampler2D depthMap;\n"
            + "uniform vec4 projection;\n"
            + "uniform vec3 sunlight;\n"
            + "uniform float strength;\n"
            + "float distanceAt(vec2 p) {\n"
            + "    float ndc = 2.0 * texture2D(depthMap, p).r - 1.0;\n"
            + "    return projection.w / (ndc + projection.z);\n"
            + "}\n"
            + "void main() {\n"
            + "    vec2 uv = gl_TexCoord[0].xy;\n"
            + "    float d = distanceAt(uv);\n"
            + "    if (d < 0.2 || d > 40.0) discard;\n"
            + "    vec3 origin = vec3((uv * 2.0 - 1.0) * d / projection.xy, -d);\n"
            + "    float visibility = 0.0;\n"
            + "    for (int i = 1; i <= 8; ++i) {\n"
            + "        float t = float(i) * 0.125;\n"
            + "        vec3 q = origin + sunlight * (t * t * 2.0 + 0.04);\n"
            + "        if (q.z > -0.1) break;\n"
            + "        vec2 pos = 0.5 - 0.5 * projection.xy * q.xy / q.z;\n"
            + "        if (any(lessThan(pos, vec2(0.0))) || any(greaterThan(pos, vec2(1.0)))) break;\n"
            + "        float gap = -q.z - distanceAt(pos);\n"
            + "        if (gap > 0.035 + d * 0.002 && gap < 0.38) {\n"
            + "            visibility = 1.0 - 0.65 * t;\n"
            + "            break;\n"
            + "        }\n"
            + "    }\n"
            + "    gl_FragColor = vec4(0.0, 0.0, 0.0, strength * visibility * (1.0 - smoothstep(24.0, 40.0, d)));\n"
            + "}\n";
    private static final FloatBuffer projection = BufferUtils.createFloatBuffer(16);
    private static final FloatBuffer model = BufferUtils.createFloatBuffer(16);
    private static int texture, program, width, height, depthUniform, matrixUniform, lightUniform, strengthUniform;
    private static boolean failed;
    private static float strength;
    private ContactShadows() {}

    static boolean requested() {
        WorldShaderModule mod = WorldShaderModule.enabledInstance();
        strength = mod == null || failed ? 0 : mod.intValue("contact",0) * .01F;
        if (strength <= 0 && texture != 0) release();
        return strength > 0;
    }

    static void draw(int w, int h, float partial) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null || mc.thePlayer == null || mc.thePlayer.dimension != 0 || failed) return;
        double angle = mc.theWorld.getCelestialAngle(partial) * Math.PI * 2;
        float sx = -(float)Math.sin(angle), sy = (float)Math.cos(angle);
        float light = strength * Math.min(1F, sy * 4) * (1 - mc.theWorld.getRainStrength(partial));
        if (light <= .001F || GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM) != 0) return;
        GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX,projection);
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX,model);
        if (projection.get(11) != -1F || projection.get(14) >= 0F) return;
        int unit = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int previous = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_CURRENT_BIT);
        try {
            if (program == 0) {
                program = UiBlurRenderer.linkProgram(UiBlurRenderer.VERTEX_SHADER, FRAGMENT);
                depthUniform = GL20.glGetUniformLocation(program,"depthMap");
                matrixUniform = GL20.glGetUniformLocation(program,"projection");
                lightUniform = GL20.glGetUniformLocation(program,"sunlight");
                strengthUniform = GL20.glGetUniformLocation(program,"strength");
            }
            if (texture == 0) texture = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D,texture);
            if (width != w || height != h) {
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MAG_FILTER,GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_WRAP_S,GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_WRAP_T,GL12.GL_CLAMP_TO_EDGE);
                GL11.glCopyTexImage2D(GL11.GL_TEXTURE_2D,0,GL14.GL_DEPTH_COMPONENT24,0,0,w,h,0);
                width = w; height = h;
            } else GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D,0,0,0,0,0,w,h);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA,GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glColorMask(true,true,true,false);
            GL20.glUseProgram(program);
            GL20.glUniform1i(depthUniform,0);
            GL20.glUniform4f(matrixUniform,projection.get(0),projection.get(5),projection.get(10),projection.get(14));
            GL20.glUniform3f(lightUniform,model.get(0)*sx+model.get(4)*sy,
                    model.get(1)*sx+model.get(5)*sy,model.get(2)*sx+model.get(6)*sy);
            GL20.glUniform1f(strengthUniform,light);
            UiBlurRenderer.drawQuad(texture);
        } catch (RuntimeException | LinkageError error) {
            failed = true;
            System.err.println("[Aether] Contact shadows disabled: " + error);
        } finally {
            GL20.glUseProgram(0);
            GL11.glPopAttrib();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D,previous);
            GL13.glActiveTexture(unit);
        }
    }

    static void release() {
        if (texture != 0) GL11.glDeleteTextures(texture);
        if (program != 0) GL20.glDeleteProgram(program);
        texture = program = width = height = 0;
    }
}
