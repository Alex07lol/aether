package dev.aether.fabric.mixin;

import dev.aether.fabric.debug.UiProbe;
import dev.aether.fabric.performance.ItemModelCache;
import net.minecraft.client.renderer.ItemMeshDefinition;
import net.minecraft.client.renderer.ItemModelMesher;
import net.minecraft.client.resources.model.IBakedModel;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

/**
 * Item Model Cache: serves {@code getItemModel(ItemStack)} from the cache when it can, keeps
 * vanilla's answer on a miss, and drops everything when the model table changes.
 */
@Mixin(ItemModelMesher.class)
public abstract class ItemModelMesherMixin {

    @Shadow @Final private Map<Item, ItemMeshDefinition> shapers;

    @Inject(
        method = "getItemModel(Lnet/minecraft/item/ItemStack;)Lnet/minecraft/client/resources/model/IBakedModel;",
        at = @At("HEAD"), cancellable = true, require = 1
    )
    private void aether$cachedModel(ItemStack stack, CallbackInfoReturnable<IBakedModel> cir) {
        if (stack == null || !ItemModelCache.enabled()) {
            return;
        }
        Item item = stack.getItem();
        if (item == null) {
            return;
        }
        int meta = stack.isItemStackDamageable() ? 0 : stack.getMetadata();
        IBakedModel kept = ItemModelCache.find(item, meta);
        if (kept != null) {
            if (UiProbe.HOOKS) UiProbe.hit("item model cache hit");
            cir.setReturnValue(kept);
        }
    }

    @Inject(
        method = "getItemModel(Lnet/minecraft/item/ItemStack;)Lnet/minecraft/client/resources/model/IBakedModel;",
        at = @At("RETURN"), require = 1
    )
    private void aether$storeModel(ItemStack stack, CallbackInfoReturnable<IBakedModel> cir) {
        if (stack == null || !ItemModelCache.enabled()) {
            return;
        }
        Item item = stack.getItem();
        if (item == null) {
            return;
        }
        int meta = stack.isItemStackDamageable() ? 0 : stack.getMetadata();
        ItemModelCache.store(item, meta, cir.getReturnValue(), shapers);
    }

    @Inject(
        method = {
            "rebuildCache",
            "register(Lnet/minecraft/item/Item;ILnet/minecraft/client/resources/model/ModelResourceLocation;)V",
            "register(Lnet/minecraft/item/Item;Lnet/minecraft/client/renderer/ItemMeshDefinition;)V"
        },
        at = @At("RETURN"), require = 1
    )
    private void aether$tableChanged(CallbackInfo ci) {
        ItemModelCache.invalidate();
    }
}
