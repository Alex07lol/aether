package dev.aether.module.impl.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;
import net.minecraft.client.Minecraft;

public final class TerrainMesherModule extends AbstractModule {
    private static volatile int mode;

    public TerrainMesherModule() {
        super(ModuleMetadata.builder("terrain_mesher", "Terrain Mesher")
                .category(ModuleCategory.PERFORMANCE)
                .description("Build simple opaque terrain faces directly. Other models use the standard path.").build());
        addBool("flat", "Flat Lighting on Simple Blocks", false)
                .description("Allow the fast path even with smooth lighting enabled. Removes ambient shading on eligible blocks.")
                .onChange(() -> { if (isEnabled()) refresh(true); });
    }

    public static int mode() { return mode; }
    @Override protected void onEnable() { refresh(true); }
    @Override protected void onDisable() { refresh(false); }

    private void refresh(boolean on) {
        mode = !on ? 0 : boolValue("flat",false) ? 2 : 1;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null && mc.theWorld != null && mc.renderGlobal != null) mc.renderGlobal.loadRenderers();
    }
}
