package dev.aether.fabric.graphics;

import dev.aether.module.AbstractModule;
import java.util.*;
import java.util.function.*;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.IBakedModel;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.*;
import net.minecraft.world.IBlockAccess;

/** Publish immutable light snapshots and a grass model factory to both chunk builders. */
public final class TerrainDetails {
    private static final int[] EMPTY=new int[0];
    private static volatile int[] lights=EMPTY;
    private static volatile int grass;
    private static final EnumFacing[] SIDES=EnumFacing.values();
    private static final Map<IBakedModel,IBakedModel[]> MODELS=new IdentityHashMap<>();
    private static int ticks;
    private static boolean loggedLight, loggedGrass;
    private static final boolean VERIFY=Boolean.getBoolean("aether.verifyTerrain");
    private TerrainDetails() {}

    public static void register() {
        net.fabricmc.loader.api.ObjectShare share=FabricLoader.getInstance().getObjectShare();
        share.put("aether:lights",(Supplier<int[]>)()->lights);
        share.put("aether:grass_mask",(ToIntBiFunction<IBlockAccess,BlockPos>)TerrainDetails::mask);
        share.put("aether:grass_model",(BiFunction<IBakedModel,Integer,IBakedModel>)TerrainDetails::variant);
    }
    private static int mode(String id) {
        AbstractModule m=AbstractModule.getModule(id);
        if (m==null || !m.isEnabled()) return 0;
        String v=m.stringValue("mode","Fast");
        return "Fancy".equals(v)?2:"Fast".equals(v)?1:0;
    }
    public static void tick(Minecraft mc) {
        int next=mode("better_grass");
        if (next!=grass) {
            grass=next;
            if (mc.theWorld!=null) mc.renderGlobal.loadRenderers();
        }
        if (mc.theWorld==null || mc.thePlayer==null) {lights=EMPTY;return;}
        int quality=mode("dynamic_lights");
        if (quality==0 && lights.length==0) return;
        if (quality!=0 && ++ticks%(quality==1?6:3)!=0) return;
        int[] sources=new int[32];
        int size=0;
        if (quality!=0) {
            size=add(sources,0,mc.thePlayer,mc.thePlayer.isBurning()?15:level(mc.thePlayer.getHeldItem()),1.2);
            if (quality==2) for (Entity e:mc.theWorld.loadedEntityList) {
                if (size>=sources.length) break;
                if (e==mc.thePlayer || e.isDead || e.getDistanceSqToEntity(mc.thePlayer)>32*32) continue;
                int light=e.isBurning()?15:e instanceof EntityItem?level(((EntityItem)e).getEntityItem()):0;
                size=add(sources,size,e,light,0.25);
            }
        }
        int[] old=lights, current=size==0?EMPTY:Arrays.copyOf(sources,size);
        if (Arrays.equals(old,current)) return;
        lights=current;
        dirty(mc,old,current);
        dirty(mc,current,old);
    }
    private static int level(ItemStack stack) {
        if (stack==null) return 0;
        if (stack.getItem()==Items.lava_bucket || stack.getItem()==Items.glowstone_dust) return 15;
        Block b=Block.getBlockFromItem(stack.getItem());
        return b==null?0:Math.min(15,b.getLightValue());
    }
    private static int add(int[] out,int i,Entity e,int level,double y) {
        if (level<=0) return i;
        out[i++]=(int)Math.floor(e.posX);
        out[i++]=(int)Math.floor(e.posY+y);
        out[i++]=(int)Math.floor(e.posZ);
        out[i++]=level;
        return i;
    }
    private static void dirty(Minecraft mc,int[] changed,int[] other) {
        outer:for (int i=0;i<changed.length;i+=4) {
            int x=changed[i],y=changed[i+1],z=changed[i+2],r=changed[i+3];
            for (int j=0;j<other.length;j+=4)
                if (other[j]==x && other[j+1]==y && other[j+2]==z && other[j+3]==r) continue outer;
            mc.renderGlobal.markBlockRangeForRenderUpdate(x-r,y-r,z-r,x+r,y+r,z+r);
        }
    }
    public static int light(BlockPos pos,int base) {
        int[] snapshot=lights;
        for (int i=0;i<snapshot.length;i+=4) {
            base=Math.max(base,snapshot[i+3]-Math.abs(pos.getX()-snapshot[i])
                -Math.abs(pos.getY()-snapshot[i+1])-Math.abs(pos.getZ()-snapshot[i+2]));
        }
        if (VERIFY && !loggedLight && snapshot.length>0 && base>0) {
            loggedLight=true;System.out.println("[Aether] dynamic light sampled "+base);
        }
        return base;
    }
    public static int mask(IBlockAccess world,BlockPos pos) {
        int mode=grass;
        if (mode==0 || world.getBlockState(pos.up()).getBlock().getMaterial()==net.minecraft.block.material.Material.snow
                || world.getBlockState(pos.up()).getBlock()==Blocks.snow_layer) return 0;
        int mask=0;
        for (int i=2;i<6;i++) {
            if (mode==1 || world.getBlockState(pos.offset(SIDES[i]).down()).getBlock()==Blocks.grass)
                mask|=1<<(i-2);
        }
        if (VERIFY && mask!=0 && !loggedGrass) {loggedGrass=true;System.out.println("[Aether] grass mask "+mask);}
        return mask;
    }
    public static IBakedModel model(IBakedModel base,IBlockAccess world,BlockPos pos) {
        int mask=mask(world,pos);
        if (mask==0) return base;
        synchronized (MODELS) {
            if (MODELS.size()>64) MODELS.clear();
            IBakedModel[] variants=MODELS.computeIfAbsent(base,key->new IBakedModel[16]);
            if (variants[mask]==null) variants[mask]=variant(base,mask);
            return variants[mask];
        }
    }
    public static void invalidate() { synchronized (MODELS) {MODELS.clear();} }
    private static IBakedModel variant(IBakedModel base,int mask) {
        if (mask==0 || base.getFaceQuads(EnumFacing.UP).isEmpty()) return base;
        TextureAtlasSprite top=Minecraft.getMinecraft().getTextureMapBlocks().getAtlasSprite("minecraft:blocks/grass_top");
        List<List<BakedQuad>> faces=new ArrayList<>();
        for (EnumFacing side:SIDES) {
            List<BakedQuad> original=base.getFaceQuads(side);
            if (side.ordinal()<2 || (mask & (1<<(side.ordinal()-2)))==0 || original.isEmpty()
                    || original.get(0).getVertexData().length!=28) {
                faces.add(original);continue;
            }
            int[] data=original.get(0).getVertexData().clone();
            for (int i=0;i<28;i+=7) {
                float x=Float.intBitsToFloat(data[i]),y=Float.intBitsToFloat(data[i+1]),z=Float.intBitsToFloat(data[i+2]);
                float u=side.getAxis()==EnumFacing.Axis.X ? z : x;
                if (side==EnumFacing.NORTH || side==EnumFacing.EAST) u=1-u;
                data[i+4]=Float.floatToRawIntBits(top.getInterpolatedU(0.01+15.98*u));
                data[i+5]=Float.floatToRawIntBits(top.getInterpolatedV(0.01+15.98*(1-y)));
            }
            faces.add(Collections.singletonList(new BakedQuad(data,0,side)));
        }
        return new SimpleBakedModel(base.getGeneralQuads(),faces,base.isAmbientOcclusion(),base.isGui3d(),
                base.getParticleTexture(),base.getItemCameraTransforms());
    }
}
