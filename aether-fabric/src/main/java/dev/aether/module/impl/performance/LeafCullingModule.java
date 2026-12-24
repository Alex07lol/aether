package dev.aether.module.impl.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;
import net.minecraft.client.Minecraft;

/**
 * Leaf Culling module.
 * <p>
 * Modes:
 * <ul>
 *   <li>Fast: cull faces between leaves of the same block type, as vanilla Fast graphics does.</li>
 *   <li>Hollow: cull faces between any two leaf blocks, even with Fancy graphics.</li>
 *   <li>Enclosed: Hollow, plus skip leaf blocks surrounded on all six sides by leaves or solid cubes.</li>
 * </ul>
 * The hook is in {@code BlockLeavesBase.shouldSideBeRendered}; Astatine's terrain builder calls
 * the same method when it rebuilds a section, so the setting applies under Vulkan too.
 */
public class LeafCullingModule extends AbstractModule {

    public static final String ID = "leaf_culling";

    public LeafCullingModule() {
        super(ModuleMetadata.builder(ID, "Leaf Culling")
            .category(ModuleCategory.PERFORMANCE)
            .description("Hides leaf faces that cannot be seen")
            .build());

        addChoice("mode", "Leaf Culling", "Hollow", "Fast", "Hollow", "Enclosed")
            .description("Fast culls same-type leaf faces; Hollow culls all leaf-to-leaf faces; Enclosed also skips fully surrounded leaves")
            .onChange(this::reloadWorld);
    }

    @Override
    protected void onEnable() {
        reloadWorld();
    }

    @Override
    protected void onDisable() {
        reloadWorld();
    }

    /** Chunk meshes store the culled faces, so rebuild them when the mode changes. */
    private void reloadWorld() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null && mc.renderGlobal != null && mc.theWorld != null) {
            mc.renderGlobal.loadRenderers();
        }
    }
}
