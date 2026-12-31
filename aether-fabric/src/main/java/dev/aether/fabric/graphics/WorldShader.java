package dev.aether.fabric.graphics;

import dev.aether.module.impl.graphics.WorldShaderModule;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;

/** A single composite pass, using the world texture directly even at reduced resolution. */
final class WorldShader {
    private static final String FRAGMENT =
            "#version 120\n"
            + "uniform sampler2D scene;\n"
            + "uniform vec2 stepUV;\n"
            + "uniform vec3 controls;\n"
            + "void main() {\n"
            + "    vec2 uv = gl_TexCoord[0].xy;\n"
            + "    vec4 original = texture2D(scene, uv);\n"
            + "    vec3 rgb = original.rgb;\n"
            + "    if (controls.z > 0.0) {\n"
            + "        vec2 dx = vec2(stepUV.x, 0.0), dy = vec2(0.0, stepUV.y);\n"
            + "        vec3 sum = texture2D(scene, uv+dx).rgb + texture2D(scene, uv-dx).rgb\n"
            + "                 + texture2D(scene, uv+dy).rgb + texture2D(scene, uv-dy).rgb;\n"
            + "        rgb += controls.z * clamp(rgb - 0.25 * sum, -0.15, 0.15);\n"
            + "    }\n"
            + "    float gray = dot(rgb, vec3(0.2126, 0.7152, 0.0722));\n"
            + "    rgb = mix(vec3(gray), rgb, controls.x);\n"
            + "    rgb = (rgb - 0.5) * controls.y + 0.5;\n"
            + "    gl_FragColor = vec4(clamp(rgb, 0.0, 1.0), original.a);\n"
            + "}\n";
    private static int program, sampler, step, controls;
    private static float saturation, contrast, sharpness;
    private static boolean failed, external;
    private WorldShader() {}

    static boolean requested() {
        WorldShaderModule mod = WorldShaderModule.enabledInstance();
        external = ExternalShader.select(mod != null && mod.boolValue("external", false)
                ? mod.stringValue("pack", "").trim() : "");
        if (mod == null || (failed && !external)) return false;
        saturation = mod.intValue("saturation", 100) / 100F;
        contrast = mod.intValue("contrast", 100) / 100F;
        sharpness = mod.intValue("sharpness", 0) / 100F;
        return external || saturation != 1 || contrast != 1 || sharpness != 0;
    }

    static boolean composite(int texture, int w, int h, int outputW, int outputH) {
        int previous = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int unit = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int bound = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT
                | GL11.GL_CURRENT_BIT | GL11.GL_VIEWPORT_BIT);
        try {
            if (!external && program == 0) {
                program = UiBlurRenderer.linkProgram(UiBlurRenderer.VERTEX_SHADER, FRAGMENT);
                sampler = GL20.glGetUniformLocation(program, "scene");
                step = GL20.glGetUniformLocation(program, "stepUV");
                controls = GL20.glGetUniformLocation(program, "controls");
            }
            GL11.glViewport(0, 0, outputW, outputH);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_BLEND);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glColorMask(true, true, true, true);
            if (external) {
                ExternalShader.bind(w, h, saturation, contrast, sharpness);
            } else {
                GL20.glUseProgram(program);
                GL20.glUniform1i(sampler, 0);
                GL20.glUniform2f(step, 1F / w, 1F / h);
                GL20.glUniform3f(controls, saturation, contrast, sharpness);
            }
            UiBlurRenderer.drawQuad(texture);
            return true;
        } catch (RuntimeException | LinkageError error) {
            failed = true;
            System.err.println("[Aether] World shader disabled: " + error);
            return false;
        } finally {
            GL20.glUseProgram(previous);
            GL11.glPopAttrib();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, bound);
            GL13.glActiveTexture(unit);
        }
    }

    static void shutdown() {
        ExternalShader.release();
        if (program != 0) GL20.glDeleteProgram(program);
        program = 0;
    }
}
