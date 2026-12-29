package dev.aether.fabric.mixin;

import static dev.aether.fabric.graphics.VideoProfile.Option.*;

import dev.aether.fabric.debug.UiProbe;
import dev.aether.fabric.effect.CloudRenderer;
import dev.aether.fabric.performance.EntityTickCull;
import dev.aether.fabric.performance.PerfDiagnostics;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.SkyCustomizationModule;
import dev.aether.module.impl.movement.BlockOverlayModule;
import dev.aether.module.impl.performance.ChunkBudgetModule;
import dev.aether.module.impl.performance.FastCloudsModule;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.culling.ICamera;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;
import net.minecraft.client.renderer.GlStateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.awt.image.BufferedImage;

/**
 * World-render hooks for the block overlay, the star toggle, the sun/moon toggle and the entity
 * render pass counter used by Entity Tick Cull.
 */
@Mixin(RenderGlobal.class)
public abstract class RenderGlobalMixin {

    @Shadow private int cloudTickCounter;

    private static ResourceLocation aether$transparent;
    private static AbstractModule aether$cachedBudget;
    private static AbstractModule aether$cachedLazy;
    @Unique private long aether$chunkStartNs;
    @Unique private boolean aether$chunkCapped;

    /** Chunk Budget: caps per-frame chunk upload finish deadline; may trade pop-in speed for steadier frame pacing. */
    @ModifyVariable(method = "updateChunks(J)V", at = @At("HEAD"), argsOnly = true, require = 0)
    private long aether$capChunkBudget(long finishTimeNano) {
        boolean diagOn = PerfDiagnostics.isEnabled();
        AbstractModule budget = aether$cachedBudget;
        if (budget == null) budget = aether$cachedBudget = AbstractModule.getModule(ChunkBudgetModule.ID);
        AbstractModule lazy = aether$cachedLazy;
        if (lazy == null) lazy = aether$cachedLazy = AbstractModule.getModule(dev.aether.module.impl.performance.LazyChunkLoadingModule.ID);
        boolean budgetOn = budget != null && budget.isEnabled();
        boolean lazyOn = lazy != null && lazy.isEnabled();
        int adaptive = dev.aether.module.impl.performance.AdaptiveModule.chunkMs();
        if (!diagOn && !budgetOn && !lazyOn && adaptive == 0) {
            aether$chunkStartNs = 0L;
            aether$chunkCapped = false;
            return finishTimeNano;
        }
        aether$chunkStartNs = System.nanoTime();
        aether$chunkCapped = false;
        if (budgetOn || lazyOn || adaptive > 0) {
            int ms = budgetOn ? Math.max(1, budget.intValue("budgetMs", 4)) : (lazyOn ? 2 : adaptive);
            if (adaptive > 0) ms = Math.min(ms, adaptive);
            if (lazyOn && ms > 2) ms = 2;
            long capDeadline = aether$chunkStartNs + ms * 1_000_000L;
            if (finishTimeNano > capDeadline) {
                aether$chunkCapped = true;
                return capDeadline;
            }
        }
        return finishTimeNano;
    }

    @Inject(method = "updateChunks(J)V", at = @At("RETURN"), require = 0)
    private void aether$recordChunkPass(long finishTimeNano, CallbackInfo ci) {
        if (aether$chunkStartNs != 0L) {
            PerfDiagnostics.recordChunkUpdatePass(System.nanoTime() - aether$chunkStartNs, aether$chunkCapped);
            aether$chunkStartNs = 0L;
        }
    }

    /** Entity Tick Cull: one render pass per RenderGlobal.renderEntities call. */
    @Inject(method = "renderEntities", at = @At("HEAD"), require = 1)
    private void aether$beginEntityPass(Entity renderViewEntity, ICamera camera, float partialTicks,
                                        CallbackInfo ci) {
        EntityTickCull.beginPass();
        dev.aether.fabric.performance.ItemOcclusion.begin(renderViewEntity);
    }

    @Inject(method = "renderEntities", at = @At("RETURN"), require = 1)
    private void aether$finishEntityPass(CallbackInfo ci) {
        dev.aether.fabric.performance.ItemOcclusion.end();
    }

    /**
     * Fast Clouds: replaces the vanilla fancy cloud pass with a batched renderer that sends
     * one draw call per pass instead of one per cloud cell. Vanilla draw calls only.
     */
    @Inject(method = "renderCloudsFancy(FI)V", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$fastClouds(float partialTicks, int pass, CallbackInfo ci) {
        AbstractModule module = AbstractModule.getModule(FastCloudsModule.ID);
        if (module == null || !module.isEnabled()) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.theWorld == null || mc.getTextureManager() == null) {
            return;
        }
        if (UiProbe.HOOKS) UiProbe.hit("fancy cloud pass");
        CloudRenderer.renderFancy(mc, mc.theWorld, mc.getTextureManager(), cloudTickCounter,
            partialTicks, pass, module.boolValue("simple", false));
        ci.cancel();
    }

    /** Replaces the vanilla black outline of the block in view with the module's outline and fill. */
    @Inject(method = "drawSelectionBox", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$blockOverlay(EntityPlayer player, MovingObjectPosition target, int pass,
                                     float partialTicks, CallbackInfo ci) {
        AbstractModule module = AbstractModule.getModule(BlockOverlayModule.ID);
        Minecraft mc = Minecraft.getMinecraft();
        if (module == null || !module.isEnabled() || mc.theWorld == null || target == null
            || target.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) {
            return;
        }
        BlockPos pos = target.getBlockPos();
        if (pos == null) {
            return;
        }
        boolean outline = module.boolValue("outline", true);
        boolean fill = module.boolValue("fill", false);
        if (!outline && !fill) {
            ci.cancel();
            return;
        }
        IBlockState state = mc.theWorld.getBlockState(pos);
        Block block = state.getBlock();
        block.setBlockBoundsBasedOnState(mc.theWorld, pos);
        AxisAlignedBB bounds = block.getSelectedBoundingBox(mc.theWorld, pos);
        if (bounds == null) return;
        // Selection geometry is submitted relative to the interpolated camera.
        AxisAlignedBB box = bounds.expand(0.002D, 0.002D, 0.002D).offset(
            -player.lastTickPosX - (player.posX - player.lastTickPosX) * partialTicks,
            -player.lastTickPosY - (player.posY - player.lastTickPosY) * partialTicks,
            -player.lastTickPosZ - (player.posZ - player.lastTickPosZ) * partialTicks);
        boolean throughWalls = module.boolValue("throughWalls", false);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.disableTexture2D();
        GlStateManager.depthMask(false);
        if (throughWalls) GlStateManager.disableDepth();
        try {
            if (fill) drawFill(box, module.intValue("fillColor", 0x4452BEEB));
            if (outline) {
                int color = module.intValue("color", 0x8852BEEB);
                GL11.glLineWidth(module.intValue("thickness", 2));
                RenderGlobal.drawOutlinedBoundingBox(box,
                    color >> 16 & 255, color >> 8 & 255, color & 255, color >>> 24);
            }
        } finally {
            if (outline) GL11.glLineWidth(1.0F);
            if (throughWalls) GlStateManager.enableDepth();
            GlStateManager.depthMask(true);
            GlStateManager.enableTexture2D();
            GlStateManager.disableBlend();
            GlStateManager.color(1, 1, 1, 1);
        }
        ci.cancel();
    }

    private static void drawFill(AxisAlignedBB box, int color) {
        int r = color >> 16 & 255;
        int g = color >> 8 & 255;
        int b = color & 255;
        int a = color >>> 24 & 255;
        Tessellator tessellator = Tessellator.getInstance();
        WorldRenderer renderer = tessellator.getWorldRenderer();
        renderer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        // Bottom and top.
        quad(renderer, box.minX, box.minY, box.minZ, box.maxX, box.minY, box.minZ,
            box.maxX, box.minY, box.maxZ, box.minX, box.minY, box.maxZ, r, g, b, a);
        quad(renderer, box.minX, box.maxY, box.minZ, box.minX, box.maxY, box.maxZ,
            box.maxX, box.maxY, box.maxZ, box.maxX, box.maxY, box.minZ, r, g, b, a);
        // North and south.
        quad(renderer, box.minX, box.minY, box.minZ, box.minX, box.maxY, box.minZ,
            box.maxX, box.maxY, box.minZ, box.maxX, box.minY, box.minZ, r, g, b, a);
        quad(renderer, box.maxX, box.minY, box.maxZ, box.maxX, box.maxY, box.maxZ,
            box.minX, box.maxY, box.maxZ, box.minX, box.minY, box.maxZ, r, g, b, a);
        // West and east.
        quad(renderer, box.minX, box.minY, box.maxZ, box.minX, box.maxY, box.maxZ,
            box.minX, box.maxY, box.minZ, box.minX, box.minY, box.minZ, r, g, b, a);
        quad(renderer, box.maxX, box.minY, box.minZ, box.maxX, box.maxY, box.minZ,
            box.maxX, box.maxY, box.maxZ, box.maxX, box.minY, box.maxZ, r, g, b, a);
        tessellator.draw();
    }

    private static void quad(WorldRenderer renderer, double x1, double y1, double z1,
                             double x2, double y2, double z2, double x3, double y3, double z3,
                             double x4, double y4, double z4, int r, int g, int b, int a) {
        renderer.pos(x1, y1, z1).color(r, g, b, a).endVertex();
        renderer.pos(x2, y2, z2).color(r, g, b, a).endVertex();
        renderer.pos(x3, y3, z3).color(r, g, b, a).endVertex();
        renderer.pos(x4, y4, z4).color(r, g, b, a).endVertex();
    }

    /** Skips the star field when the sky module turns stars off. */
    @Inject(method = "renderStars", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$stars(WorldRenderer renderer, CallbackInfo ci) {
        AbstractModule module = AbstractModule.getModule(SkyCustomizationModule.ID);
        if (module != null && module.isEnabled()
            && !module.boolValue("stars", true)) {
            ci.cancel();
        }
    }

    /** Hides the sun by binding a transparent texture in place of the sun texture. */
    @Redirect(
        method = "renderSky(FI)V",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/texture/TextureManager;bindTexture(Lnet/minecraft/util/ResourceLocation;)V",
            ordinal = 0),
        require = 0
    )
    private void aether$sun(TextureManager manager, ResourceLocation location, float partial, int pass) {
        AbstractModule module = AbstractModule.getModule(SkyCustomizationModule.ID);
        if (module != null && module.isEnabled() && module.boolValue("packSky", false)) {
            dev.aether.fabric.graphics.PackSky.draw(manager, partial);
        }
        if (module != null && module.isEnabled() && !module.boolValue("sun", true)) {
            manager.bindTexture(aether$transparent());
        } else {
            manager.bindTexture(location);
        }
    }

    /** Hides the moon by binding a transparent texture in place of the moon texture. */
    @Redirect(
        method = "renderSky(FI)V",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/texture/TextureManager;bindTexture(Lnet/minecraft/util/ResourceLocation;)V",
            ordinal = 1),
        require = 0
    )
    private void aether$moon(TextureManager manager, ResourceLocation location) {
        AbstractModule module = AbstractModule.getModule(SkyCustomizationModule.ID);
        if (module != null && module.isEnabled() && !module.boolValue("moon", true)) {
            manager.bindTexture(aether$transparent());
        } else {
            manager.bindTexture(location);
        }
    }

    private static ResourceLocation aether$transparent() {
        if (aether$transparent == null) {
            BufferedImage image = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
            aether$transparent = Minecraft.getMinecraft().getTextureManager()
                .getDynamicTextureLocation("aether_transparent", new DynamicTexture(image));
        }
        return aether$transparent;
    }

    @Redirect(method={"renderClouds","renderCloudsFancy"},at=@At(value="INVOKE",
        target="Lnet/minecraft/world/WorldProvider;getCloudHeight()F"),require=2)
    private float aether$cloudHeight(net.minecraft.world.WorldProvider provider) {
        return provider.getCloudHeight()+HEIGHT.get();
    }

    @Redirect(method="renderBlockLayer",at=@At(value="INVOKE",
        target="Lnet/minecraft/client/renderer/chunk/ChunkRenderDispatcher;updateTransparencyLater(Lnet/minecraft/client/renderer/chunk/RenderChunk;)Z"))
    private boolean aether$sort(net.minecraft.client.renderer.chunk.ChunkRenderDispatcher dispatcher,
                               net.minecraft.client.renderer.chunk.RenderChunk chunk) {
        return TRANSLUCENT.get()==1 || dispatcher.updateTransparencyLater(chunk);
    }
}
