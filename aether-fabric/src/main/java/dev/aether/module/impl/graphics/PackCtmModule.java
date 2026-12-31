package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;
import net.minecraft.client.Minecraft;

public final class PackCtmModule extends AbstractModule {
    private static volatile boolean active;
    public PackCtmModule() {
        super(ModuleMetadata.builder("pack_ctm", "Pack Connected Textures")
                .category(ModuleCategory.GRAPHICS)
                .description("Load compatible CTM pack tiles for full blocks. Toggling reloads resources.").build());
    }

    public static boolean active() { return active; }
    @Override protected void onEnable() { reload(true); }
    @Override protected void onDisable() { reload(false); }

    private void reload(boolean on) {
        active = on;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null && mc.getResourceManager() != null && mc.getTextureMapBlocks() != null)
            mc.scheduleResourcesRefresh();
    }
}
