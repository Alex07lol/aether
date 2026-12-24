package dev.aether.module.impl.hud;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/** Pushes rate-limited notifications when health or equipped armor durability drops low. */
public final class HealthDurabilityAlertsModule extends AbstractModule {

    public static final String ID = "hud_health_durability_alerts";

    public HealthDurabilityAlertsModule() {
        super(ModuleMetadata.builder(ID, "Health & Durability Alerts")
            .category(ModuleCategory.HUD)
            .description("Alert when health or armor durability drops below threshold")
            .build());
        addNumber("lowHealthHalfHearts", "Low Health (half-hearts)", 6, 2, 16, 1);
        addNumber("lowArmorPercent", "Low Armor (%)", 15, 5, 40, 5);
        addNumber("cooldownSeconds", "Cooldown (s)", 10, 3, 60, 1);
    }
}
