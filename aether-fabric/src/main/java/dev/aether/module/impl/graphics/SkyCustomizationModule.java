package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;
import net.minecraft.client.Minecraft;

import org.lwjgl.input.Keyboard;

/**
 * Sky Customization module - controls the stars, sun, moon and clouds.
 * <p>
 * Stars are skipped in {@code RenderGlobalMixin.renderStars}; the sun and moon are hidden by
 * binding a transparent texture in {@code RenderGlobal.renderSky}; the cloud style is applied
 * to the game's cloud setting while the module is on.
 */
public class SkyCustomizationModule extends AbstractModule {

    public static final String ID = "sky_customization";

    public SkyCustomizationModule() {
        super(ModuleMetadata.builder(ID, "Sky Customization")
            .category(ModuleCategory.GRAPHICS)
            .description("Show or hide the stars, sun, moon and clouds")
            .build());
        addBool("stars", "Show Stars", true)
            .description("Toggle star rendering")
            .onChange(this::refreshSky);
        addBool("sun", "Show Sun", true)
            .description("Toggle the sun");
        addBool("moon", "Show Moon", true)
            .description("Toggle the moon");
        addChoice("clouds", "Clouds", "Vanilla", "Vanilla", "Off", "Fast", "Fancy")
            .description("Cloud style while the module is on; Vanilla leaves your video setting alone");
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
