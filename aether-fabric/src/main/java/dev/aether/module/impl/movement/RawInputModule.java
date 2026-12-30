package dev.aether.module.impl.movement;

import dev.aether.fabric.input.RawMouseInput;
import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;
import net.minecraft.client.Minecraft;

import org.lwjgl.input.Keyboard;

/** Native SDL/GLFW input where available, with JInput as a relative-motion fallback. */
public class RawInputModule extends AbstractModule {

    public static final String ID = "raw_input";

    public RawInputModule() {
        super(ModuleMetadata.builder(ID, "Raw Input")
            .category(ModuleCategory.PVP)
            .description("Bypass OS acceleration and use Minecraft sensitivity")
            .build());
        addBool("fastPoll", "Short JInput Poll Interval", false)
                .description("Requests 0.5 ms sleeps on the fallback reader. May use more CPU.");
        addKeybind("keybind", "Keybind", Keyboard.KEY_P);
    }

    @Override
    protected void onEnable() {
        RawMouseInput.enable(Minecraft.getMinecraft());
    }

    @Override
    protected void onDisable() {
        RawMouseInput.disable(Minecraft.getMinecraft());
    }
}
