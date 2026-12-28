package dev.aether.fabric.mixin;

import net.minecraft.client.resources.SimpleReloadableResourceManager;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** TextureMap prepends textures/ to every sprite. Pack CTM tiles live outside that directory. */
@Mixin(SimpleReloadableResourceManager.class)
public abstract class CtmResourceMixin {
    @ModifyVariable(method = "getResource", at = @At("HEAD"), argsOnly = true, require = 0)
    private ResourceLocation aether$ctmLocation(ResourceLocation key) {
        String path = key.getResourcePath();
        String prefix = "textures/aether_ctm/";
        if (!path.startsWith(prefix) || !"minecraft".equals(key.getResourceDomain())) return key;
        String tile = path.substring(prefix.length());
        if ((!tile.startsWith("optifine/ctm/") && !tile.startsWith("mcpatcher/ctm/"))
                || tile.contains("..") || !tile.endsWith(".png")) return key;
        return new ResourceLocation(tile);
    }
}
