package dev.aether.fabric.mixin;

import dev.aether.fabric.effect.HitEffects;
import dev.aether.fabric.studio.autoclip.AutoClipService;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.ParticleModifierModule;
import dev.aether.module.impl.hud.HudTextModule;
import net.minecraft.block.BlockBed;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerControllerMP;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumParticleTypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Forwards player attacks & bed breaks to Hit Effects, Particle Modifier, and AutoClip. */
@Mixin(PlayerControllerMP.class)
public abstract class PlayerControllerMPMixin {

    @Unique private boolean aether$breakingBed;

    @Inject(method = "attackEntity", at = @At("HEAD"), require = 1)
    private void aether$hitEffects(EntityPlayer player, Entity target, CallbackInfo ci) {
        HitEffects.onAttack(target);
        HudTextModule.onAttack(target);
        AutoClipService.instance().onAttackEntity(target);
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.effectRenderer == null || target == null || player != mc.thePlayer) return;
        AbstractModule modifier = AbstractModule.getModule(ParticleModifierModule.ID);
        if (modifier == null || !modifier.isEnabled()) return;
        if (modifier.boolValue("alwaysSharpness", false) && modifier.boolValue("showSharpness", true)) {
            mc.effectRenderer.emitParticleAtEntity(target, EnumParticleTypes.CRIT_MAGIC);
        }
        if (modifier.boolValue("alwaysCriticals", false) && modifier.boolValue("showCriticals", true)) {
            mc.effectRenderer.emitParticleAtEntity(target, EnumParticleTypes.CRIT);
        }
    }

    @Inject(method = "onPlayerDestroyBlock(Lnet/minecraft/util/BlockPos;Lnet/minecraft/util/EnumFacing;)Z",
        at = @At("HEAD"), require = 0)
    private void aether$checkBedBeforeBreak(BlockPos pos, EnumFacing side, CallbackInfoReturnable<Boolean> cir) {
        Minecraft mc = Minecraft.getMinecraft();
        aether$breakingBed = mc != null && mc.theWorld != null && pos != null
            && mc.theWorld.getBlockState(pos).getBlock() instanceof BlockBed;
    }

    @Inject(method = "onPlayerDestroyBlock(Lnet/minecraft/util/BlockPos;Lnet/minecraft/util/EnumFacing;)Z",
        at = @At("RETURN"), require = 0)
    private void aether$recordBedBreak(BlockPos pos, EnumFacing side, CallbackInfoReturnable<Boolean> cir) {
        if (aether$breakingBed && cir.getReturnValueZ() && pos != null) {
            AutoClipService.instance().onLocalBedBroken(pos.getX(), pos.getY(), pos.getZ());
        }
        aether$breakingBed = false;
    }
}
