package dev.aether.fabric.mixin;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.interface_.NumericalEnchantsModule;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.util.StatCollector;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Enchantment.class)
public abstract class EnchantmentMixin {

    @Shadow
    public abstract String getName();

    @Shadow
    public abstract int getMaxLevel();

    @Inject(method = "getTranslatedName", at = @At("RETURN"), cancellable = true, require = 0)
    private void aether$numericalEnchants(int level, CallbackInfoReturnable<String> cir) {
        AbstractModule mod = AbstractModule.getModule(NumericalEnchantsModule.ID);
        if (mod == null || !mod.isEnabled()) {
            return;
        }
        String base = StatCollector.translateToLocal(this.getName());
        if (level == 1 && this.getMaxLevel() == 1) {
            cir.setReturnValue(base);
        } else {
            cir.setReturnValue(base + " " + NumericalEnchantsModule.formatLevel(level));
        }
    }
}
