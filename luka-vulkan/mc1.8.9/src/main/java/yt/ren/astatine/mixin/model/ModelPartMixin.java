package yt.ren.astatine.mixin.model;

import yt.ren.astatine.render.GL;
import yt.ren.astatine.shaderpack.Shaderpacks;
import yt.ren.astatine.compat.GLCompat;
import net.minecraft.client.render.model.ModelPart;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import yt.ren.astatine.shaderpack.WorldDraws;
import yt.ren.astatine.extension.MeshHolder;
import yt.ren.astatine.render.geometry.ModelBaker;
import yt.ren.astatine.render.geometry.SkinnedPart;
import yt.ren.astatine.render.geometry.WeightedRig;

@Mixin(ModelPart.class)
public abstract class ModelPartMixin implements MeshHolder, SkinnedPart {
	@Unique private WeightedRig astatine$rig;
	@Unique private boolean astatine$limb;
	@Unique private boolean astatine$authored;
	@Unique private static final boolean astatine$autoSkin = !Boolean.getBoolean("astatine.rigidLimbs");

	@Override
	public void astatine$markLimb() {
		astatine$limb = astatine$autoSkin;
	}

	@Override
	public void astatine$bindRig(WeightedRig rig) {
		if (rig != null && rig.vertexCount() != ModelBaker.vertexCount((ModelPart)(Object)this))
			throw new IllegalArgumentException("Rig vertex count differs from the baked model");
		astatine$authored = rig != null;
		astatine$rig = rig;
	}

	@Shadow
	private boolean compiled;

	@Unique
	private long astatine$mesh;

	@Override
	public long astatine$mesh() {
		return this.astatine$mesh;
	}

	@Override
	public void astatine$mesh(long mesh) {
		this.astatine$mesh = mesh;
	}

	// Shared baked parts are instanced by the native entity pass.

	/**
	 * @author Ren
	 * @reason We bake the model into a mesh
	 */
	@Overwrite
	private void compile(float scale) {
		if (!astatine$authored) astatine$rig = null;
		this.astatine$mesh = ModelBaker.bake((ModelPart) (Object) this, scale);
		this.compiled = true;
	}

	@org.spongepowered.asm.mixin.Shadow public float x, y, z, rotationX, rotationY, rotationZ, translateX, translateY, translateZ;
	@org.spongepowered.asm.mixin.Shadow public boolean visible, invisible;
	@org.spongepowered.asm.mixin.Shadow public java.util.List<ModelPart> children;

	/** luka: the rotated case of render(), which is nearly every limb of every player, with one matrix step instead of four. */
	@org.spongepowered.asm.mixin.injection.Inject(method = "render", at = @At("HEAD"), cancellable = true)
	private void astatine$renderFast(float scale, org.spongepowered.asm.mixin.injection.callback.CallbackInfo callback) {
		if (this.invisible || !this.visible) return;
		if (astatine$authored && !this.compiled) compile(scale);
		if ((!astatine$authored && !yt.ren.astatine.compat.RigFlags.FAST_PARTS) || !this.compiled) return;
		if (!astatine$authored && this.rotationX == 0.0F && this.rotationY == 0.0F && this.rotationZ == 0.0F) return;
		if (this.astatine$mesh != 0 && (children == null || children.isEmpty())
				&& !Shaderpacks.isWorldActive() && !GLCompat.isCompiling() && GLCompat.glGetInteger(0x8B8D) == 0) {
			if (astatine$limb && astatine$rig == null) astatine$rig = ModelBaker.limb((ModelPart)(Object)this);
			if (astatine$rig != null) {
				if (!astatine$authored) {
					astatine$rig.localPose(0).translation(x * scale + translateX, y * scale + translateY, z * scale + translateZ);
					astatine$rig.localPose(1).rotationZYX(rotationZ, rotationY, rotationX);
				}
				astatine$rig.upload();
			} else {
				GL.bone(x * scale + translateX, y * scale + translateY, z * scale + translateZ, rotationZ, rotationY, rotationX);
			}
			try {
				WorldDraws.drawMesh(astatine$mesh, GL11.GL_QUADS);
			} finally {
				GL.endBone();
			}
			callback.cancel();
			return;
		}
		boolean moved = this.translateX != 0.0F || this.translateY != 0.0F || this.translateZ != 0.0F;
		if (moved) net.minecraft.client.render.platform.GlStateManager.translatef(this.translateX, this.translateY, this.translateZ);
		net.minecraft.client.render.platform.GlStateManager.pushMatrix();
		yt.ren.astatine.render.GL.partTransform(this.x * scale, this.y * scale, this.z * scale, this.rotationZ, this.rotationY, this.rotationX);
		if (this.astatine$mesh != 0L) WorldDraws.drawMesh(this.astatine$mesh, GL11.GL_QUADS);
		if (this.children != null) for (int i = 0; i < this.children.size(); i++) this.children.get(i).render(scale);
		net.minecraft.client.render.platform.GlStateManager.popMatrix();
		if (moved) net.minecraft.client.render.platform.GlStateManager.translatef(-this.translateX, -this.translateY, -this.translateZ);
		callback.cancel();
	}

	@Redirect(method = {"render", "renderForceTransform"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/platform/GlStateManager;callList(I)V"))
	private void astatine$draw(int list) {
		if (this.astatine$mesh != 0L) {
			WorldDraws.drawMesh(this.astatine$mesh, GL11.GL_QUADS);
		}
	}
}
