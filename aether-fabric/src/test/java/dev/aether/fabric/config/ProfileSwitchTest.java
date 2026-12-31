package dev.aether.fabric.config;

import dev.aether.module.impl.interface_.ServerProfilesModule;
import dev.aether.module.impl.graphics.CustomCrosshairModule;
import java.nio.file.Files;

public final class ProfileSwitchTest {
    public static void main(String[] args) throws Exception {
        ServerProfilesModule profiles = new ServerProfilesModule();
        CustomCrosshairModule hud = new CustomCrosshairModule();
        java.io.File root = Files.createTempDirectory("aether-profile-test").toFile();
        FabricModuleConfig.load(root);
        hud.setNumberValue("size", 7);
        profiles.enable();
        FabricModuleConfig.switchServer("Alpha.example:25565");
        hud.setNumberValue("size", 13);
        hud.enable();
        FabricModuleConfig.flush();
        FabricModuleConfig.switchServer("beta.example");
        if (hud.isEnabled() || hud.intValue("size", 0) != 7) throw new AssertionError("global baseline");
        FabricModuleConfig.switchServer("alpha.example:25565");
        if (!hud.isEnabled() || hud.intValue("size", 0) != 13) throw new AssertionError("profile");
        profiles.disable();
        FabricModuleConfig.switchServer("alpha.example:25565");
        if (hud.isEnabled() || hud.intValue("size", 0) != 7) throw new AssertionError("restore");
        FabricModuleConfig.flush();
    }
}
