package dev.aether.module.impl.interface_;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/** Controls Aether Studio replay recording and privacy defaults. */
public final class AetherStudioModule extends AbstractModule {

    public static final String ID = "studio_replay";

    public AetherStudioModule() {
        super(ModuleMetadata.builder(ID, "Aether Studio")
            .category(ModuleCategory.INTERFACE)
            .description("Bounded replay recording, instant replay ring, and studio manager")
            .build());
        addBool("autoRecord", "Auto-Record Multiplayer", false);
        addBool("replayBuffer", "Replay Buffer Mode", false);
        addNumber("instantReplaySeconds", "Replay Clip Length (s)", 60, 15, 300, 5);
        addNumber("recordingFps", "Recording FPS", 60, 15, 240, 5);
        addKeybind("recordKey", "Start / Stop Recording", org.lwjgl.input.Keyboard.KEY_F10);
        addKeybind("saveClipKey", "Save Replay Clip Key", org.lwjgl.input.Keyboard.KEY_F9);
        addBool("privacyMaskNames", "Mask Names During Capture", false)
            .description("Masks known player names on screen in new recordings. Existing video is unchanged.");
    }
}
