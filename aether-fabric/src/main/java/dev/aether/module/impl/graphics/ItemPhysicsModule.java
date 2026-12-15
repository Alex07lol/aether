package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Item Physics module - dropped items lie flat on the ground and spin at a steady speed.
 * <p>
 * A non-block dropped item is turned -90 degrees on X so its picture lies flat, blocks get a
 * small lift, and the vanilla wobble spin is replaced with a spin that depends only on the
 * module's Spin Speed. Written for Aether; the hook points follow the 1.8.9 dropped item draw
 * code.
 */
public class ItemPhysicsModule extends AbstractModule {

    public static final String ID = "item_physics";

    public ItemPhysicsModule() {
        super(ModuleMetadata.builder(ID, "Item Physics")
            .category(ModuleCategory.GRAPHICS)
            .description("Dropped items lie flat and spin on the ground")
            .build());
        addNumber("speed", "Spin Speed", 45, 0, 360, 5)
            .description("Spin of a dropped item in degrees per second; 0 stops the spin");
        addKeybind("keybind", "Keybind", Keyboard.KEY_NONE);
    }
}
