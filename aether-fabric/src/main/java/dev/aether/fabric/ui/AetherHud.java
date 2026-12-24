package dev.aether.fabric.ui;

import dev.aether.fabric.effect.CpsCounter;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.CustomCrosshairModule;
import dev.aether.module.impl.hud.HudTextModule;
import dev.aether.module.impl.movement.ToggleSneakModule;
import dev.aether.module.impl.movement.ToggleSprintModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import org.lwjgl.input.Mouse;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The in-game overlay for enabled client-side visual HUD elements.
 * <p>
 * Everything is drawn through the game's own font renderer and {@link Gui#drawRect}, so the HUD
 * works both on OpenGL and through a Vulkan renderer that translates Minecraft's draw calls.
 */
public final class AetherHud {

    /** Enabled HUD readouts, rebuilt only when a module is enabled or disabled. */
    private static int hudListVersion = -1;
    private static List<HudTextModule> enabledHudModules = Collections.emptyList();

    private AetherHud() {
    }

    public static void render(Minecraft mc) {
        if (mc.thePlayer == null || mc.fontRendererObj == null || mc.currentScreen != null) {
            return;
        }
        ScaledResolution resolution = new ScaledResolution(mc);
        FontRenderer font = mc.fontRendererObj;

        drawCrosshair(mc, resolution);

        drawToggleStatus(mc, resolution, font);
        drawInfo(mc, resolution, font);
    }

    private static List<HudTextModule> enabledHudModules() {
        int version = AbstractModule.registryVersion();
        if (version != hudListVersion) {
            List<HudTextModule> found = new ArrayList<HudTextModule>();
            for (AbstractModule module : AbstractModule.modules()) {
                if (module instanceof HudTextModule && module.isEnabled()) {
                    found.add((HudTextModule) module);
                }
            }
            enabledHudModules = found;
            hudListVersion = version;
        }
        return enabledHudModules;
    }

    private static void drawInfo(Minecraft mc, ScaledResolution resolution, FontRenderer font) {
        for (HudTextModule hud : enabledHudModules()) {
            if (hud.kind() == HudTextModule.Kind.KEYSTROKES) {
                drawKeystrokes(mc, hud, resolution, font);
                continue;
            }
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

    private static void drawKeystrokes(Minecraft mc, HudTextModule hud, ScaledResolution resolution,
                                      FontRenderer font) {
        // Keep a 2 px margin on the right and bottom edges when the grid is clamped there.
        int boxX = Math.min(resolution.getScaledWidth() - 78,
            resolution.getScaledWidth() * hud.intValue("xPercent", 100) / 100);
        int boxY = Math.min(resolution.getScaledHeight() - 94,
            resolution.getScaledHeight() * hud.intValue("yPercent", 100) / 100);
        boxX = Math.max(2, boxX);
        boxY = Math.max(2, boxY);
        int color = hud.intValue("color", 0xFFFFFFFF);
        int idle = hud.boolValue("background", false) ? 0xAA061D35 : 0x66061D35;
        int active = 0xCC3A7BD5;
        drawKey(font, "W", boxX + 25, boxY, 24, 24, mc.gameSettings.keyBindForward.isKeyDown(), idle, active, color);
        drawKey(font, "A", boxX, boxY + 25, 24, 24, mc.gameSettings.keyBindLeft.isKeyDown(), idle, active, color);
        drawKey(font, "S", boxX + 25, boxY + 25, 24, 24, mc.gameSettings.keyBindBack.isKeyDown(), idle, active, color);
        drawKey(font, "D", boxX + 50, boxY + 25, 24, 24, mc.gameSettings.keyBindRight.isKeyDown(), idle, active, color);
        drawKey(font, "SPACE", boxX, boxY + 50, 74, 20, mc.gameSettings.keyBindJump.isKeyDown(), idle, active, color);
        if (hud.boolValue("mouseButtons", true)) {
            boolean showCps = hud.boolValue("showCps", true);
            String left = "LMB" + (showCps ? " " + CpsCounter.left() : "");
            String right = "RMB" + (showCps ? " " + CpsCounter.right() : "");
            drawKey(font, left, boxX, boxY + 72, 36, 20, Mouse.isButtonDown(0), idle, active, color);
            drawKey(font, right, boxX + 38, boxY + 72, 36, 20, Mouse.isButtonDown(1), idle, active, color);
        }
    }

    private static void drawKey(FontRenderer font, String label, int x, int y, int width, int height,
                                boolean pressed, int idle, int active, int textColor) {
        Gui.drawRect(x, y, x + width, y + height, pressed ? active : idle);
        font.drawStringWithShadow(label, x + (width - font.getStringWidth(label)) / 2,
            y + (height - 8) / 2, textColor);
    }

    private static void drawToggleStatus(Minecraft mc, ScaledResolution resolution, FontRenderer font) {
        int x = 4;
        int y = resolution.getScaledHeight() - 24;
        y = drawToggleLine(mc, font, ToggleSprintModule.ID, mc.thePlayer.isSprinting(),
            "Sprinting (Toggled)", x, y);
        drawToggleLine(mc, font, ToggleSneakModule.ID, mc.thePlayer.isSneaking(),
            "Sneaking (Toggled)", x, y);
    }

    private static int drawToggleLine(Minecraft mc, FontRenderer font, String moduleId,
                                      boolean active, String text, int x, int y) {
        AbstractModule module = AbstractModule.getModule(moduleId);
        if (module == null || !module.isEnabled() || !active || !module.boolValue("showStatus", true)) {
            return y;
        }
        int width = font.getStringWidth(text);
        if (module.boolValue("showBackground", true)) {
            Gui.drawRect(x - 2, y - 2, x + width + 3, y + 10,
                module.intValue("backgroundColor", 0x6F000000));
        }
        font.drawStringWithShadow(text, x, y, module.intValue("textColor", 0xFFFFFFFF));
        return y - 12;
    }

    private static void drawCrosshair(Minecraft mc, ScaledResolution resolution) {
        AbstractModule crosshair = AbstractModule.getModule(CustomCrosshairModule.ID);
        if (crosshair == null || !crosshair.isEnabled()) return;
        if (crosshair.boolValue("hideThirdPerson", true) && mc.gameSettings.thirdPersonView != 0) return;
        int cx = resolution.getScaledWidth() / 2;
        int cy = resolution.getScaledHeight() / 2;
        int size = crosshair.intValue("size", 8);
        int gap = crosshair.intValue("gap", 4);
        int thickness = crosshair.intValue("thickness", 1);
        int color = crosshair.intValue("color", 0xFFFFFFFF);
        boolean outline = crosshair.boolValue("outline", false);
        int outlineColor = crosshair.intValue("outlineColor", 0xFF000000);
        String shape = crosshair.stringValue("shape", "Cross");
        int half = thickness / 2;
        int remainder = thickness % 2;
        if ("Dot".equalsIgnoreCase(shape)) {
            drawCrosshairDot(cx, cy, thickness, color, outline, outlineColor);
            return;
        }
        if ("Circle".equalsIgnoreCase(shape)) {
            drawCrosshairRect(cx - size, cy - size, cx + size + 1, cy - size + thickness, color, outline, outlineColor);
            drawCrosshairRect(cx - size, cy + size - thickness + 1, cx + size + 1, cy + size + 1, color, outline, outlineColor);
            drawCrosshairRect(cx - size, cy - size, cx - size + thickness, cy + size + 1, color, outline, outlineColor);
            drawCrosshairRect(cx + size - thickness + 1, cy - size, cx + size + 1, cy + size + 1, color, outline, outlineColor);
        } else {
            drawCrosshairRect(cx - size - gap, cy - half, cx - gap, cy + half + remainder, color, outline, outlineColor);
            drawCrosshairRect(cx + gap, cy - half, cx + size + gap, cy + half + remainder, color, outline, outlineColor);
            drawCrosshairRect(cx - half, cy - size - gap, cx + half + remainder, cy - gap, color, outline, outlineColor);
            drawCrosshairRect(cx - half, cy + gap, cx + half + remainder, cy + size + gap, color, outline, outlineColor);
        }
        if (crosshair.boolValue("showDot", false)) {
            drawCrosshairDot(cx, cy, thickness, color, outline, outlineColor);
        }
    }

    private static void drawCrosshairDot(int cx, int cy, int thickness, int color,
                                         boolean outline, int outlineColor) {
        int half = thickness / 2;
        int remainder = thickness % 2;
        drawCrosshairRect(cx - half, cy - half, cx + half + remainder, cy + half + remainder,
            color, outline, outlineColor);
    }

    private static void drawCrosshairRect(int x1, int y1, int x2, int y2, int color,
                                          boolean outline, int outlineColor) {
        if (outline) {
            Gui.drawRect(x1 - 1, y1 - 1, x2 + 1, y2 + 1, outlineColor);
        }
        Gui.drawRect(x1, y1, x2, y2, color);
    }
}
