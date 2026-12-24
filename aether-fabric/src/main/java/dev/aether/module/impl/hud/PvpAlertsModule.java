package dev.aether.module.impl.hud;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;
import net.minecraft.client.Minecraft;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

/**
 * Legitimate client-side PvP alerts (low health, low armor/item durability, low arrows/food)
 * with per-alert cooldowns and zero gameplay automation.
 */
public final class PvpAlertsModule extends AbstractModule {

    public static final String ID = "hud_pvp_alerts";

    private long lastAlertMs;
    private String activeAlert = "";

    public PvpAlertsModule() {
        super(ModuleMetadata.builder(ID, "PvP Alerts")
            .category(ModuleCategory.PVP)
            .description("Warn on low health, armor durability, held item, food, or arrows")
            .build());
        addNumber("xPercent", "Horizontal Position", 50, 0, 100, 1);
        addNumber("yPercent", "Vertical Position", 18, 0, 100, 1);
        addNumber("healthThreshold", "Low Health (Half-Hearts)", 8, 2, 16, 1);
        addNumber("durabilityPercent", "Low Durability (%)", 15, 5, 50, 5);
        addNumber("arrowThreshold", "Low Arrow Count", 8, 0, 32, 2);
        addNumber("cooldownSeconds", "Alert Cooldown (s)", 4, 1, 15, 1);
        addColor("color", "Alert Color", 0xFFEF6464);
    }

    public String evaluate(Minecraft mc, boolean editorPreview) {
        if (editorPreview && (mc == null || mc.thePlayer == null)) {
            return "! Low Armor Durability (12%)";
        }
        if (mc == null || mc.thePlayer == null) return "";
        long now = System.currentTimeMillis();
        long cooldownMs = intValue("cooldownSeconds", 4) * 1000L;

        String found = detectWarning(mc);
        if (!found.isEmpty()) {
            if (!found.equals(activeAlert) || now - lastAlertMs >= cooldownMs) {
                activeAlert = found;
                lastAlertMs = now;
            }
            return activeAlert;
        }
        if (now - lastAlertMs < 1500L) {
            return activeAlert;
        }
        activeAlert = "";
        return editorPreview ? "! Low Armor Durability (12%)" : "";
    }

    private String detectWarning(Minecraft mc) {
        int hpThreshold = intValue("healthThreshold", 8);
        if (mc.thePlayer.getHealth() <= hpThreshold) {
            return String.format("! Low Health (%.1f HP)", mc.thePlayer.getHealth() / 2.0F);
        }
        int durPct = intValue("durabilityPercent", 15);
        for (int slot = 0; slot < 4; slot++) {
            ItemStack armor = mc.thePlayer.inventory.armorInventory[slot];
            if (armor != null && armor.isItemStackDamageable() && armor.getMaxDamage() > 0) {
                int remPct = (armor.getMaxDamage() - armor.getItemDamage()) * 100 / armor.getMaxDamage();
                if (remPct <= durPct) {
                    return "! Low Armor (" + Math.max(0, remPct) + "%)";
                }
            }
        }
        ItemStack held = mc.thePlayer.getHeldItem();
        if (held != null && held.isItemStackDamageable() && held.getMaxDamage() > 0) {
            int remPct = (held.getMaxDamage() - held.getItemDamage()) * 100 / held.getMaxDamage();
            if (remPct <= durPct) {
                return "! Low Item Durability (" + Math.max(0, remPct) + "%)";
            }
        }
        int arrowMin = intValue("arrowThreshold", 8);
        if (arrowMin > 0 && hasBow(mc)) {
            int arrows = countArrows(mc);
            if (arrows <= arrowMin) {
                return "! Low Arrows (" + arrows + ")";
            }
        }
        return "";
    }

    private static boolean hasBow(Minecraft mc) {
        for (ItemStack stack : mc.thePlayer.inventory.mainInventory) {
            if (stack != null && stack.getItem() == Items.bow) return true;
        }
        return false;
    }

    private static int countArrows(Minecraft mc) {
        int total = 0;
        for (ItemStack stack : mc.thePlayer.inventory.mainInventory) {
            if (stack != null && stack.getItem() == Items.arrow) total += stack.stackSize;
        }
        return total;
    }
}
