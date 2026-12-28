package dev.aether.module.impl.hud;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;
import dev.aether.fabric.effect.CpsCounter;
import dev.aether.fabric.service.CombatSessionTracker;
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
import net.minecraft.item.ItemPotion;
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
    // Store IDs only, so an old world's entities cannot keep its chunks alive.
    private int[] tntIds;
    private int tntCount;
    private int tntTick;
    private int entityCount;
    private java.lang.ref.WeakReference<net.minecraft.world.World> tntWorld;
    private long stopwatchBase;
    private int comboCount;
    private long lastComboMillis;
    private double lastReach;
    private long lastClockMs;
    private String cachedClock = "";
    private long lastMemMs;
    private String cachedMem = "";

    public HudTextModule(Kind kind, String id, String name, int xPercent, int yPercent) {
        super(ModuleMetadata.builder(id, name).category(ModuleCategory.HUD)
            .description("Show " + name.toLowerCase(Locale.ROOT) + " on the game HUD").build());
        this.kind = kind;
        addNumber("xPercent", "Horizontal Position", xPercent, 0, 100, 1)
            .description("Distance from the left edge, as a screen percentage");
        addNumber("yPercent", "Vertical Position", yPercent, 0, 100, 1)
            .description("Distance from the top edge, as a screen percentage");
        addNumber("xFine", "Fine X", -1, -1, 10000, 1);
        addNumber("yFine", "Fine Y", -1, -1, 10000, 1);
        addNumber("scalePercent", "Scale (%)", 100, 50, 200, 10)
            .description("HUD element scale percentage (50% to 200%)");
        addBool("inheritStyle", "Inherit Global Style", true)
            .description("Use Aether's global HUD color and background defaults");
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
        tntWorld = null;
        tntIds = null;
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
            if (reach instanceof HudTextModule && reach.isEnabled()) {
                double distance = mc.objectMouseOver.hitVec.distanceTo(
                    mc.getRenderViewEntity().getPositionEyes(1.0F));
                ((HudTextModule) reach).lastReach = distance;
            }
        }
        AbstractModule module = AbstractModule.getModule("hud_combo");
        if (!(module instanceof HudTextModule) || !module.isEnabled()
            || !(target instanceof EntityLivingBase)) return;
        EntityLivingBase living = (EntityLivingBase) target;
        CombatSessionTracker.recordAttackAttempt(living.getEntityId());
        if (living.hurtTime >= 0) {
            CombatSessionTracker.recordConfirmedHit(living.getEntityId(), module.intValue("resetMillis", 2000));
        }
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
            case MEMORY: {
                long now = System.currentTimeMillis();
                if (now - lastMemMs >= 500L || cachedMem.isEmpty()) {
                    Runtime runtime = Runtime.getRuntime();
                    long used = (runtime.totalMemory() - runtime.freeMemory()) / (1024L * 1024L);
                    cachedMem = "Memory  " + used + " / " + runtime.maxMemory() / (1024L * 1024L) + " MB";
                    lastMemMs = now;
                }
                return cachedMem;
            }
            case CLOCK: {
                long now = System.currentTimeMillis();
                if (now - lastClockMs >= 250L || cachedClock.isEmpty()) {
                    cachedClock = "Time  " + LocalTime.now().format(CLOCK_FORMAT);
                    lastClockMs = now;
                }
                return cachedClock;
            }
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
            case POTION_COUNT: {
                int potions = 0;
                for (ItemStack stack : mc.thePlayer.inventory.mainInventory) {
                    if (stack != null && stack.getItem() instanceof ItemPotion) {
                        potions += stack.stackSize;
                    }
                }
                return "Potions  " + potions;
            }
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
                    int tick = mc.thePlayer.ticksExisted;
                    int size = mc.theWorld.loadedEntityList.size();
                    if (tntWorld == null || tntWorld.get() != mc.theWorld || tntTick != tick || entityCount != size) {
                        if (tntWorld == null || tntWorld.get() != mc.theWorld) {
                            tntWorld = new java.lang.ref.WeakReference<net.minecraft.world.World>(mc.theWorld);
                        }
                        tntTick = tick;
                        entityCount = size;
                        tntCount = 0;
                        if (tntIds == null) tntIds = new int[8];
                        for (Entity candidate : mc.theWorld.loadedEntityList) {
                            if (!(candidate instanceof EntityTNTPrimed)) continue;
                            if (tntCount == tntIds.length) tntIds = java.util.Arrays.copyOf(tntIds, tntCount * 2);
                            tntIds[tntCount++] = candidate.getEntityId();
                        }
                    }
                    for (int i = 0; i < tntCount; i++) {
                        Entity entity = mc.theWorld.getEntityByID(tntIds[i]);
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
                return "Combo  " + CombatSessionTracker.comboCount(intValue("resetMillis", 2000));
            default:
                return "";
        }
    }

    private static String key(String label, boolean pressed) {
        return pressed ? "[" + label + "]" : label;
    }

    /** Deterministic sample readout for the HUD Editor when gameplay data is absent. */
    public String sampleText() {
        switch (kind) {
            case FPS: return "FPS  144";
            case COORDINATES: return "XYZ  128 / 64 / -256";
            case SPEED: return "Speed  5.6 b/s";
            case MEMORY: return "Memory  512 / 2048 MB";
            case CLOCK: return "Time  12:00:00";
            case DIRECTION: return "Facing  North";
            case PING: return "Ping  24 ms";
            case SERVER: return "Server  play.aether.gg";
            case CPS: return "CPS  12 L  /  8 R";
            case POTIONS: return "Effects  Speed II 1:45";
            case ARMOR: return "Armor  Diamond Chestplate 528";
            case DAY: return "Day: 14";
            case BLOCK: return "Block  Stone";
            case TARGET: return "Target  Steve";
            case MOUSE: return "Mouse  LMB  RMB";
            case SATURATION: return "Saturation  20.0  Food  20";
            case POTION_COUNT: return "Potions  4";
            case ITEMS: return "Arrows  64  Pearls  16";
            case STOPWATCH: return "Timer  01:24";
            case TNT: return "TNT  3.2s  (6m)";
            case REACH: return "2.95 Blocks";
            case COMBO: return "Combo  4";
            default: return "";
        }
    }

}

