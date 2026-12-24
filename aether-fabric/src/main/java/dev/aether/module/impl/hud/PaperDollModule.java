package dev.aether.module.impl.hud;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/** Renders a miniature live player model on the HUD. */
public final class PaperDollModule extends AbstractModule {

    public static final String ID = "hud_paper_doll";

    public PaperDollModule() {
        super(ModuleMetadata.builder(ID, "Paper Doll")
            .category(ModuleCategory.HUD)
            .description("Display a miniature player model on your HUD")
            .build());
        addNumber("xPercent", "X Position (%)", 92, 0, 100, 1);
        addNumber("yPercent", "Y Position (%)", 22, 0, 100, 1);
        addNumber("scale", "Model Scale", 28, 12, 60, 2);
        addBool("followPlayer", "Follow Player Yaw", true);
    }
}
