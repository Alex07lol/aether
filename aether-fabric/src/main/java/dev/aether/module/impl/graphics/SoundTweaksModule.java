package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Sound Tweaks module - volume sliders for groups of sounds, on top of the vanilla category
 * volumes.
 * <p>
 * Each slider is a percentage of the vanilla volume. 100 % leaves the sound as vanilla. Steps
 * are split into your own and other players' steps; explosions include the fuse hiss before
 * TNT or a creeper goes off. The other sliders cover player sounds, eating, mobs, blocks,
 * containers, weather, music, jukebox records, portals, menu clicks, note blocks, bows,
 * liquids, fire, anvils, item pickups, experience, fireworks and minecarts.
 */
public class SoundTweaksModule extends AbstractModule {

    public static final String ID = "sound_tweaks";

    public SoundTweaksModule() {
        super(ModuleMetadata.builder(ID, "Sound Tweaks")
            .category(ModuleCategory.GRAPHICS)
            .description("Volume sliders for steps, explosions and other sound groups")
            .build());
        addNumber("ownSteps", "Own Steps %", 100, 0, 200, 5)
            .description("Volume of your own step sounds, in percent");
        addNumber("otherSteps", "Other Steps %", 100, 0, 200, 5)
            .description("Volume of step sounds not at your position, in percent");
        addNumber("explosions", "Explosions %", 100, 0, 200, 5)
            .description("Volume of explosions and fuse hisses, in percent");
        addNumber("players", "Player Sounds %", 100, 0, 200, 5)
            .description("Volume of player hurt, death and attack sounds, in percent");
        addNumber("mobs", "Mob Sounds %", 100, 0, 200, 5)
            .description("Volume of mob sounds, in percent");
        addNumber("blocks", "Block Sounds %", 100, 0, 200, 5)
            .description("Volume of block break and place sounds, in percent");
        addNumber("containers", "Chests and Doors %", 100, 0, 200, 5)
            .description("Volume of chest, door and trapdoor sounds, in percent");
        addNumber("weather", "Weather %", 100, 0, 200, 5)
            .description("Volume of rain and thunder sounds, in percent");
        addNumber("music", "Music %", 100, 0, 200, 5)
            .description("Volume of background music, in percent");
        addNumber("records", "Jukebox Records %", 100, 0, 200, 5)
            .description("Volume of jukebox record music, in percent");
        addNumber("portals", "Portals %", 100, 0, 200, 5)
            .description("Volume of portal sounds, in percent");
        addNumber("ui", "Menu Sounds %", 100, 0, 200, 5)
            .description("Volume of button and menu click sounds, in percent");
        addNumber("notes", "Note Blocks %", 100, 0, 200, 5)
            .description("Volume of note block sounds, in percent");
        addNumber("bow", "Bow and Arrow %", 100, 0, 200, 5)
            .description("Volume of bow shoot and arrow hit sounds, in percent");
        addNumber("fire", "Fire and Fizz %", 100, 0, 200, 5)
            .description("Volume of fire and fizz sounds, in percent");
        addNumber("liquids", "Water and Lava %", 100, 0, 200, 5)
            .description("Volume of water and lava sounds, in percent");
        addNumber("anvils", "Anvils %", 100, 0, 200, 5)
            .description("Volume of anvil sounds, in percent");
        addNumber("pickups", "Item Pickups %", 100, 0, 200, 5)
            .description("Volume of item pickup sounds, in percent");
        addNumber("xp", "Experience %", 100, 0, 200, 5)
            .description("Volume of experience orb sounds, in percent");
        addNumber("fireworks", "Fireworks %", 100, 0, 200, 5)
            .description("Volume of firework sounds, in percent");
        addNumber("minecarts", "Minecarts %", 100, 0, 200, 5)
            .description("Volume of minecart sounds, in percent");
        addBool("allowLouder", "Allow Above 100%", false)
            .description("Let a boosted sound go past the vanilla loudest; off caps the result at 100 %");
        addKeybind("keybind", "Keybind", Keyboard.KEY_NONE);
    }
}
