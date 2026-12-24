package dev.aether.module.impl.hud;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;
import dev.aether.fabric.effect.CpsCounter;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.client.resources.I18n;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityTNTPrimed;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.MovingObjectPosition;
import org.lwjgl.input.Mouse;

/** A compact, configurable readout for one piece of live client information. */
public final class HudTextModule extends AbstractModule {
    public enum Kind { FPS, COORDINATES, SPEED, MEMORY, CLOCK, DIRECTION, PING, SERVER,
        KEYSTROKES, CPS, POTIONS, ARMOR, DAY, BLOCK, TARGET, MOUSE,
        SATURATION, POTION_COUNT, ITEMS, STOPWATCH, TNT, REACH, COMBO }

    private static final DateTimeFormatter CLOCK_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final String[] DIRECTIONS = {"South", "West", "North", "East"};
    private final Kind kind;
    private long stopwatchBase;
    private int comboCount;
    private long lastComboMillis;
    private double lastReach;

    public HudTextModule(Kind kind, String id, String name, int xPercent, int yPercent) {
        super(ModuleMetadata.builder(id, name).category(ModuleCategory.HUD)
            .description("Show " + name.toLowerCase(Locale.ROOT) + " on the game HUD").build());
        this.kind = kind;
        addNumber("xPercent", "Horizontal Position", xPercent, 0, 100, 1)
            .description("Distance from the left edge, as a screen percentage");
        addNumber("yPercent", "Vertical Position", yPercent, 0, 100, 1)
            .description("Distance from the top edge, as a screen percentage");
        addColor("color", "Text Color", 0xFFFFFFFF);
        addBool("background", "Background", false);
        if (kind == Kind.COMBO) {
            addNumber("resetMillis", "Reset Delay", 2000, 250, 5000, 250)
                .description("Time between attacks before the combo returns to zero");
        }
        if (kind == Kind.KEYSTROKES) {
            addBool("mouseButtons", "Mouse Buttons", true)
                .description("Draw LMB and RMB key boxes with the movement keys");
            addBool("showCps", "Show CPS", true)
                .description("Show clicks per second on the mouse keys");
        }
    }

    public Kind kind() {
        return kind;
    }

    public double lastReach() {
        return lastReach;
    }

    @Override
    protected void onDisable() {
        stopwatchBase = 0L;
        comboCount = 0;
        lastComboMillis = 0L;
    }

    /** Counts combo attacks and records Reach Display range on entity attacks. */
    public static void onAttack(Entity target) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null && mc.thePlayer != null && mc.objectMouseOver != null
            && mc.objectMouseOver.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY
            && mc.objectMouseOver.hitVec != null && mc.getRenderViewEntity() != null) {
            AbstractModule reach = AbstractModule.getModule("hud_reach");
            if (reach instanceof HudTextModule) {
                double distance = mc.objectMouseOver.hitVec.distanceTo(
                    mc.getRenderViewEntity().getPositionEyes(1.0F));
                ((HudTextModule) reach).lastReach = distance;
            }
        }
        AbstractModule module = AbstractModule.getModule("hud_combo");
        if (!(module instanceof HudTextModule) || !module.isEnabled()
            || !(target instanceof EntityLivingBase)) return;
        HudTextModule counter = (HudTextModule) module;
        long now = System.currentTimeMillis();
        counter.comboCount = now - counter.lastComboMillis <= counter.intValue("resetMillis", 2000)
            ? counter.comboCount + 1 : 1;
        counter.lastComboMillis = now;
    }

    public String text(Minecraft mc) {
        if (mc == null || mc.thePlayer == null) return "";
        switch (kind) {
            case FPS:
                return "FPS  " + Minecraft.getDebugFPS();
            case COORDINATES:
                return String.format(Locale.ROOT, "XYZ  %.0f / %.0f / %.0f",
                    mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ);
            case SPEED:
                double dx = mc.thePlayer.posX - mc.thePlayer.lastTickPosX;
                double dz = mc.thePlayer.posZ - mc.thePlayer.lastTickPosZ;
                return String.format(Locale.ROOT, "Speed  %.1f b/s",
                    Math.sqrt(dx * dx + dz * dz) * 20.0);
            case MEMORY:
                Runtime runtime = Runtime.getRuntime();
                long used = (runtime.totalMemory() - runtime.freeMemory()) / (1024L * 1024L);
                return "Memory  " + used + " / " + runtime.maxMemory() / (1024L * 1024L) + " MB";
            case CLOCK:
                return "Time  " + LocalTime.now().format(CLOCK_FORMAT);
            case DIRECTION:
                int index = (int) Math.floor(mc.thePlayer.rotationYaw / 90.0F + 0.5F) & 3;
                return "Facing  " + DIRECTIONS[index];
            case PING:
                if (mc.isSingleplayer()) return "Ping  local";
                NetworkPlayerInfo info = mc.thePlayer.sendQueue.getPlayerInfo(mc.thePlayer.getUniqueID());
                return info == null ? "Ping  --" : "Ping  " + info.getResponseTime() + " ms";
            case SERVER:
                return mc.getCurrentServerData() == null ? "Server  Singleplayer"
                    : "Server  " + mc.getCurrentServerData().serverIP;
            case KEYSTROKES:
                return ""; // Drawn as a key grid by AetherHud.
            case CPS:
                return "CPS  " + CpsCounter.left() + " L  /  " + CpsCounter.right() + " R";
            case POTIONS:
                StringBuilder effects = new StringBuilder("Effects");
                int shown = 0;
                for (Object raw : mc.thePlayer.getActivePotionEffects()) {
                    PotionEffect effect = (PotionEffect) raw;
                    Potion potion = Potion.potionTypes[effect.getPotionID()];
                    if (potion == null) continue;
                    if (shown++ == 3) break;
                    effects.append("  ").append(I18n.format(potion.getName()))
                        .append(" ").append(Potion.getDurationString(effect));
                }
                return shown == 0 ? "Effects  none" : effects.toString();
            case ARMOR:
                StringBuilder armor = new StringBuilder("Armor");
                for (int slot = 3; slot >= 0; slot--) {
                    ItemStack piece = mc.thePlayer.inventory.armorInventory[slot];
                    if (piece == null) continue;
                    armor.append("  ").append(piece.getDisplayName());
                    if (piece.isItemStackDamageable()) {
                        armor.append(" ").append(Math.max(0, piece.getMaxDamage() - piece.getItemDamage()));
                    }
                }
                return armor.length() == 5 ? "Armor  none" : armor.toString();
            case DAY:
                return "Day: " + (mc.theWorld.getWorldTime() / 24000L);
            case BLOCK:
                MovingObjectPosition hit = mc.objectMouseOver;
                return hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK
                    ? "Block  " + mc.theWorld.getBlockState(hit.getBlockPos()).getBlock().getLocalizedName()
                    : "Block  --";
            case TARGET:
                MovingObjectPosition target = mc.objectMouseOver;
                return target != null && target.entityHit != null
                    ? "Target  " + target.entityHit.getName() : "Target  --";
            case MOUSE:
                return "Mouse  " + key("LMB", Mouse.isButtonDown(0)) + "  "
                    + key("RMB", Mouse.isButtonDown(1));
            case SATURATION:
                return String.format(Locale.ROOT, "Saturation  %.1f  Food  %d",
                    mc.thePlayer.getFoodStats().getSaturationLevel(),
                    mc.thePlayer.getFoodStats().getFoodLevel());
            case POTION_COUNT:
                return "Potions  " + mc.thePlayer.getActivePotionEffects().size();
            case ITEMS: {
                int arrows = 0;
                int pearls = 0;
                for (ItemStack stack : mc.thePlayer.inventory.mainInventory) {
                    if (stack == null) continue;
                    if (stack.getItem() == Items.arrow) arrows += stack.stackSize;
                    else if (stack.getItem() == Items.ender_pearl) pearls += stack.stackSize;
                }
                return "Arrows  " + arrows + "  Pearls  " + pearls;
            }
            case STOPWATCH: {
                if (stopwatchBase == 0L) stopwatchBase = System.currentTimeMillis();
                long seconds = (System.currentTimeMillis() - stopwatchBase) / 1000L;
                return String.format(Locale.ROOT, "Timer  %02d:%02d", seconds / 60L, seconds % 60L);
            }
            case TNT: {
                EntityTNTPrimed nearest = null;
                double nearestDistance = Double.MAX_VALUE;
                if (mc.theWorld != null) {
                    for (Entity entity : mc.theWorld.loadedEntityList) {
                        if (!(entity instanceof EntityTNTPrimed)) continue;
                        double distance = entity.getDistanceToEntity(mc.thePlayer);
                        if (distance < nearestDistance) {
                            nearestDistance = distance;
                            nearest = (EntityTNTPrimed) entity;
                        }
                    }
                }
                if (nearest == null) return "TNT  none";
                return String.format(Locale.ROOT, "TNT  %.1fs  (%.0fm)",
                    nearest.fuse / 20.0, nearestDistance);
            }
            case REACH: {
                double rounded = Math.round(lastReach * 100.0D) / 100.0D;
                return rounded + " Blocks";
            }
            case COMBO:
                if (System.currentTimeMillis() - lastComboMillis > intValue("resetMillis", 2000)) {
                    comboCount = 0;
                }
                return "Combo  " + comboCount;
            default:
                return "";
        }
    }

    private static String key(String label, boolean pressed) {
        return pressed ? "[" + label + "]" : label;
    }

}

