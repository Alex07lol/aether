package dev.aether.module.impl.movement;

import dev.aether.fabric.input.RawMouseInput;
import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;
import net.minecraft.client.Minecraft;

import org.lwjgl.input.Keyboard;

/**
 * Raw Input module - reads the mouse straight from the device.
 * <p>
 * On, the camera turns by the movement the mouse reports, without Windows pointer speed or
 * "Enhance pointer precision". Off, the game's normal mouse path applies. The reader swaps
 * {@code mc.mouseHelper} for {@code RawMouseHelper}; {@code AetherModuleEffects} syncs it each
 * tick. Needs JInput and its Windows native library; without them the module does nothing and
 * logs one line.
 */
public class RawInputModule extends AbstractModule {

    public static final String ID = "raw_input";

    public RawInputModule() {
        super(ModuleMetadata.builder(ID, "Raw Input")
            .category(ModuleCategory.PVP)
            .description("Mouse movement straight from the device, without OS acceleration")
            .build());
        addNumber("sensitivity", "Sensitivity", 100, 10, 300, 10)
            .description("Raw movement multiplier in percent (10-300)");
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
