package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;
import net.minecraft.client.Minecraft;

import org.lwjgl.input.Keyboard;

/**
 * Sky Customization module - controls the stars, sun and moon.
 * <p>
 * Stars are skipped in {@code RenderGlobalMixin.renderStars}; the sun and moon are hidden by
 * binding a transparent texture in {@code RenderGlobal.renderSky}. Cloud style stays in the
 * vanilla video settings.
 */
public class SkyCustomizationModule extends AbstractModule {

    public static final String ID = "sky_customization";

    public SkyCustomizationModule() {
        super(ModuleMetadata.builder(ID, "Sky Customization")
            .category(ModuleCategory.GRAPHICS)
            .description("Show or hide the stars, sun and moon")
            .build());
        addBool("packSky", "Resource Pack Skies (GL)", false)
            .description("Show compatible OptiFine and MCPatcher Overworld sky layers before the sun and moon.");
        addBool("stars", "Show Stars", true)
            .description("Toggle star rendering")
            .onChange(this::refreshSky);
        addBool("sun", "Show Sun", true)
            .description("Toggle the sun");
        addBool("moon", "Show Moon", true)
            .description("Toggle the moon");
        addBool("precipitation", "Show Rain and Snow", true)
            .description("Render rain and snow while keeping their game effects");
        addBool("fog", "Show Fog", true)
            .description("Render distance, underwater and lava fog");
        addKeybind("keybind", "Keybind", Keyboard.KEY_O);
    }

    @Override
    protected void onEnable() {
        refreshSky();
    }

    @Override
    protected void onDisable() {
        refreshSky();
    }

    /** Vanilla compiles stars into a display list, so a setting change needs a rebuild. */
    private void refreshSky() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null && mc.renderGlobal != null && mc.theWorld != null) {
            mc.renderGlobal.loadRenderers();
        }
    }
}
