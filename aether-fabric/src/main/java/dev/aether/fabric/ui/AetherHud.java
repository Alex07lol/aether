package dev.aether.fabric.ui;

import dev.aether.fabric.effect.ClickEffect;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.CustomCrosshairModule;
import dev.aether.module.impl.hud.HudTextModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;

/**
 * The in-game overlay: Aether's watermark and client-side visual HUD elements.
 * <p>
 * Everything is drawn through the game's own font renderer and {@link Gui#drawRect}, so the HUD
 * works both on OpenGL and through a Vulkan renderer that translates Minecraft's draw calls.
 */
public final class AetherHud {

    public static final int ACCENT = 0xFF7C5CFF;

    private AetherHud() {
    }

    public static void render(Minecraft mc) {
        if (mc.thePlayer == null || mc.fontRendererObj == null || mc.currentScreen != null) {
            return;
        }
        ScaledResolution resolution = new ScaledResolution(mc);
        FontRenderer font = mc.fontRendererObj;

        drawCrosshair(mc, resolution);

        font.drawStringWithShadow("Aether", 4, resolution.getScaledHeight() - 12, ACCENT);
        drawInfo(mc, resolution, font);
        ClickEffect.render(mc, resolution);
    }

    private static void drawInfo(Minecraft mc, ScaledResolution resolution, FontRenderer font) {
        for (AbstractModule module : AbstractModule.modules()) {
            if (!(module instanceof HudTextModule) || !module.isEnabled()) continue;
            HudTextModule hud = (HudTextModule) module;
            String value = hud.text(mc);
            if (value.isEmpty()) continue;
            int x = Math.min(resolution.getScaledWidth() - font.getStringWidth(value) - 2,
                resolution.getScaledWidth() * hud.intValue("xPercent", 1) / 100);
            int y = Math.min(resolution.getScaledHeight() - 11,
                resolution.getScaledHeight() * hud.intValue("yPercent", 2) / 100);
            x = Math.max(2, x);
            y = Math.max(2, y);
            if (hud.boolValue("background", false)) {
                Gui.drawRect(x - 2, y - 2, x + font.getStringWidth(value) + 3, y + 10,
                    0xAA061D35);
            }
            font.drawStringWithShadow(value, x, y, hud.intValue("color", 0xFFFFFFFF));
        }
    }

    private static void drawCrosshair(Minecraft mc, ScaledResolution resolution) {
        AbstractModule crosshair = AbstractModule.getModule(CustomCrosshairModule.ID);
        if (crosshair == null || !crosshair.isEnabled()
            || !crosshair.boolValue("enabled", true) || mc.gameSettings.thirdPersonView != 0) return;
        int cx = resolution.getScaledWidth() / 2;
        int cy = resolution.getScaledHeight() / 2;
        int size = crosshair.intValue("size", 5);
        int gap = crosshair.intValue("gap", 3);
        int thickness = crosshair.intValue("thickness", 1);
        int color = crosshair.intValue("color", 0xFFFFFFFF);
        int half = thickness / 2;
        Gui.drawRect(cx - half, cy - gap - size, cx - half + thickness, cy - gap, color);
        Gui.drawRect(cx - half, cy + gap, cx - half + thickness, cy + gap + size, color);
        Gui.drawRect(cx - gap - size, cy - half, cx - gap, cy - half + thickness, color);
        Gui.drawRect(cx + gap, cy - half, cx + gap + size, cy - half + thickness, color);
    }
}
