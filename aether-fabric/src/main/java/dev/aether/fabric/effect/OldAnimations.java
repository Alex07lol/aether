package dev.aether.fabric.effect;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.OldAnimationsModule;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.item.EnumAction;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.util.MovingObjectPosition;

/**
 * Rules for {@link OldAnimationsModule}. Written for Aether from the behaviour of the 1.8.9
 * Old Animations mod as described in luka's hooks; no code is copied. Each method is safe to
 * call every tick or every click and falls back to vanilla when the module is off.
 */
public final class OldAnimations {

    /** Vanilla arm swing length for a player without Haste (EntityLivingBase.getArmSwingAnimationEnd). */
    private static final int ARM_SWING_END = 6;

    /** Vanilla swing length adjusted for Haste and Slowness, matching getArmSwingAnimationEnd. */
    private static int armSwingEnd(net.minecraft.entity.EntityLivingBase player) {
        int end = ARM_SWING_END;
        if (player.isPotionActive(Potion.digSpeed)) {
            end -= 1 + player.getActivePotionEffect(Potion.digSpeed).getAmplifier();
        }
        if (player.isPotionActive(Potion.digSlowdown)) {
            end += (1 + player.getActivePotionEffect(Potion.digSlowdown).getAmplifier()) * 2;
        }
        return end;
    }

    /** Frame time fraction, stored by EntityRendererMixin at the head of renderWorldPass. */
    private static volatile float partialTicks;

    private OldAnimations() {
    }

    /** The module when it is on, otherwise null. */
    public static AbstractModule active() {
        AbstractModule module = AbstractModule.getModule(OldAnimationsModule.ID);
        return module != null && module.isEnabled() ? module : null;
    }

    /** True when Block Hitting is on. */
    public static boolean blockHitting() {
        AbstractModule module = active();
        return module != null && module.boolValue("blockHitting", true);
    }

    /** True when the 1.7 bow draw curve is on. */
    public static boolean bowAnimation() {
        AbstractModule module = active();
        return module != null && module.boolValue("bowAnimation", true);
    }

    /** True when the 1.7 held rod pose is on. */
    public static boolean rodAnimation() {
        AbstractModule module = active();
        return module != null && module.boolValue("rodAnimation", false);
    }

    /** True when the 1.7 heart flashing is on. */
    public static boolean healthFlashing() {
        AbstractModule module = active();
        return module != null && module.boolValue("healthFlashing", true);
    }

    /** True while the damage cooldown should blink the hearts. */
    public static boolean shouldBlink(net.minecraft.entity.player.EntityPlayer player) {
        if (!healthFlashing() || player == null) {
            return false;
        }
        int timer = player.hurtResistantTime;
        return timer >= 10 && (timer / 3) % 2 == 1;
    }

    /**
     * Partial tick that makes vanilla's bow easing reach the 1.7 squared easing instead.
     * Vanilla computes the draw fraction as (elapsed - 1 + partialTicks) / 20 and then eases it
     * with (f^2 + 2f) / 3. 1.7 used f^2. Solving (f'^2 + 2f') / 3 = f^2 gives
     * f' = -1 + sqrt(1 + 3f^2); the returned partial tick makes vanilla read that f'.
     */
    public static float legacyBowPartialTicks(AbstractClientPlayer player, float partialTicks) {
        if (player == null || !player.isUsingItem()) {
            return partialTicks;
        }
        float elapsed = player.getItemInUseDuration();
        float fraction = clamp01((elapsed - 1.0F + partialTicks) / 20.0F);
        if (fraction <= 0.0F || fraction >= 1.0F) {
            return partialTicks;
        }
        float eased = fraction * fraction;
        float wanted = (float) (-1.0D + Math.sqrt(1.0D + 3.0D * eased));
        return partialTicks + 20.0F * (wanted - fraction);
    }

    private static float clamp01(float value) {
        if (value < 0.0F) {
            return 0.0F;
        }
        return value > 1.0F ? 1.0F : value;
    }

    /**
     * Starts a client-side arm swing when the player is not already swinging.
     * Sets the same fields the game's own swing sets before it sends a packet.
     */
    public static void swing(EntityPlayerSP player) {
        if (player == null) {
            return;
        }
        if (!player.isSwingInProgress || player.swingProgressInt >= armSwingEnd(player) / 2
            || player.swingProgressInt < 0) {
            player.swingProgressInt = -1;
            player.isSwingInProgress = true;
        }
    }

    /** Head of Minecraft.clickMouse: Always Swing starts a swing before vanilla decides. */
    public static void onClickMouse(Minecraft mc) {
        AbstractModule module = active();
        if (mc == null || mc.thePlayer == null || module == null
            || !module.boolValue("alwaysSwing", false)) {
            return;
        }
        swing(mc.thePlayer);
    }

    /**
     * Head of Minecraft.sendClickBlockToController: while the attack key is held on a block and
     * an item is in use, keep swinging the arm so the block-hit pose stays alive.
     */
    public static void onSendClickBlockToController(Minecraft mc, boolean holdingAttack,
                                                    int leftClickCounter) {
        if (mc == null || mc.thePlayer == null || mc.theWorld == null || !blockHitting()) {
            return;
        }
        if (!holdingAttack || leftClickCounter > 0 || !mc.thePlayer.isUsingItem()) {
            return;
        }
        MovingObjectPosition target = mc.objectMouseOver;
        if (target == null || target.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) {
            return;
        }
        Block block = mc.theWorld.getBlockState(target.getBlockPos()).getBlock();
        if (block.getMaterial() != Material.air) {
            swing(mc.thePlayer);
        }
    }

    /** Called once per world render pass; the same value vanilla hands the item renderer. */
    public static void setPartialTicks(float value) {
        partialTicks = value;
    }

    /**
     * Swing argument for ItemRenderer.transformFirstPersonItem. While an item is in use the
     * vanilla call passes 0 and only the use pose shows; Block Hitting puts the arm swing over
     * that pose instead, the way 1.7 did when you hit with a raised sword.
     */
    public static float firstPersonSwing(float original) {
        if (!blockHitting()) {
            return original;
        }
        EntityPlayerSP player = Minecraft.getMinecraft().thePlayer;
        if (player == null || player.getItemInUseCount() <= 0) {
            return original;
        }
        return player.getSwingProgress(partialTicks);
    }

    /**
     * Replaces the "is hitting a block" answer in Minecraft.rightClickMouse. With Block Hitting
     * on, a block or an item with no use action does not stop the right click from using the
     * held item, so you can eat or block while you mine.
     */
    public static boolean allowUseWhileMining(boolean original) {
        if (!original || !blockHitting()) {
            return original;
        }
        EntityPlayerSP player = Minecraft.getMinecraft().thePlayer;
        ItemStack held = player == null ? null : player.getCurrentEquippedItem();
        return held == null
            || (held.getItemUseAction() == EnumAction.NONE && !(held.getItem() instanceof ItemBlock));
    }
}
