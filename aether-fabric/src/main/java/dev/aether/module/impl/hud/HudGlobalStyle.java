package dev.aether.module.impl.hud;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/**
 * Global HUD styling defaults inspired by Luka Client's GlobalStyle and Mako's UiStyle.
 * When enabled, HUD modules with {@code inheritStyle = true} inherit these colors and
 * background options without overwriting manual per-module overrides.
 */
public final class HudGlobalStyle extends AbstractModule {

    public static final String ID = "hud_global_style";

    public HudGlobalStyle() {
        super(ModuleMetadata.builder(ID, "Global HUD Style")
            .category(ModuleCategory.HUD)
            .description("Shared color, shadow, and background defaults for HUD elements")
            .build());
        addChoice("clientTheme", "Client Theme", "Graphite",
            "Graphite", "Monochrome", "Midnight", "Crimson", "Emerald", "Amethyst", "Nordic", "Forest", "Mocha", "Frost", "Rose");
        addColor("textColor", "Global Text Color", 0xFFF0F2F5);
        addBool("textShadow", "Text Shadow", true);
        addBool("background", "Global Background", true);
        addColor("backgroundColor", "Background Color", 0xAA101216);
        addBool("border", "Global Border", false);
        addColor("borderColor", "Border Color", 0xFF6495ED);
        addChoice("fontFamily", "Global Font", "Minecraft",
            "Minecraft", "Plus Jakarta Sans", "Poppins", "Tektur", "JetBrains Mono", "Inter", "SansSerif", "Monospaced");
        addNumber("fontSize", "Font Size", 18, 12, 28, 1);
    }

    public static HudGlobalStyle active() {
        AbstractModule m = AbstractModule.getModule(ID);
        return (m instanceof HudGlobalStyle && m.isEnabled()) ? (HudGlobalStyle) m : null;
    }
}
