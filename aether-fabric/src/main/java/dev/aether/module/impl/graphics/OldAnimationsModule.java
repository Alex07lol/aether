package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Old Animations module - 1.7 style combat feel on 1.8.9.
 * <p>
 * Block Hitting swings your arm while you block, eat or drink, and lets you use an item while
 * you mine. Always Swing swings on every attack click. The swing is visual only: Aether sets
 * the swing fields on the player and never sends a packet, so the server sees normal 1.8.9
 * behaviour. Hooks live in {@code MinecraftMixin}; the rules live in {@code effect/OldAnimations.java}.
 * <p>
 * Not ported: the 1.7 enchantment glint, 1.7 item angles in first and third person, smooth
 * sneaking, and 1.7 health flashing.
 */
public class OldAnimationsModule extends AbstractModule {

    public static final String ID = "old_animations";

    public OldAnimationsModule() {
        super(ModuleMetadata.builder(ID, "Old Animations")
            .category(ModuleCategory.GRAPHICS)
            .description("1.7 block hitting and always-swing on 1.8.9")
            .build());
        addBool("blockHitting", "Block Hitting", true)
            .description("Swing your arm while using an item, and use items while mining");
        addBool("alwaysSwing", "Always Swing", false)
            .description("Swing on every attack click, even when 1.8.9 skips it");
        addKeybind("keybind", "Keybind", Keyboard.KEY_Y);
    }
}
