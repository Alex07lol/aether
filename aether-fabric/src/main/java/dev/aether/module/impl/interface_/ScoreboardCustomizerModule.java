package dev.aether.module.impl.interface_;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/** Customizes sidebar scoreboard scale, position, numbers, background, and line limits. */
public final class ScoreboardCustomizerModule extends AbstractModule {

    public static final String ID = "interface_scoreboard_customizer";

    public ScoreboardCustomizerModule() {
        super(ModuleMetadata.builder(ID, "Scoreboard Customizer")
            .category(ModuleCategory.INTERFACE)
            .description("Customize scoreboard scale, position, background, and score numbers")
            .build());
        addBool("hideNumbers", "Hide Red Numbers", true);
        addNumber("scalePercent", "Scale (%)", 100, 50, 150, 5);
        addNumber("maxLines", "Max Visible Lines", 15, 3, 15, 1);
        addBool("background", "Show Background", true);
        addColor("backgroundColor", "Background Color", 0x66000000);
        addBool("textShadow", "Text Shadow", false);
        addNumber("offsetX", "Offset X", 0, -400, 400, 4);
        addNumber("offsetY", "Offset Y", 0, -300, 300, 4);
    }
}
