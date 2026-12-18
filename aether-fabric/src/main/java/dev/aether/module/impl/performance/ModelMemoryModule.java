package dev.aether.module.impl.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;
import net.minecraft.client.Minecraft;

/** Opt-in sharing of identical vanilla baked-quad vertex arrays. */
public final class ModelMemoryModule extends AbstractModule {
    public static final String ID = "model_memory";

    public ModelMemoryModule() {
        super(ModuleMetadata.builder(ID, "Model Memory")
            .category(ModuleCategory.PERFORMANCE)
            .description("Share identical baked model vertex arrays after resource loading")
            .build());
    }

    @Override protected void onEnable() { reloadIfReady(); }
    @Override protected void onDisable() { reloadIfReady(); }

    private static void reloadIfReady() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null && (mc.theWorld != null || mc.currentScreen != null)) {
            mc.refreshResources();
        }
    }
}
