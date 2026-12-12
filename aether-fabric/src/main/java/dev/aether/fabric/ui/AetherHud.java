package dev.aether.fabric.ui;

import dev.aether.module.AbstractModule;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;

/**
 * The in-game overlay: Aether's watermark plus the list of enabled modules and their keybinds.
 * <p>
 * Everything is drawn through the game's own font renderer and {@link Gui#drawRect}, so the HUD
 * works both on OpenGL and through a Vulkan renderer that translates Minecraft's draw calls.
 */
public final class AetherHud {

    public static final int ACCENT = 0xFF7C5CFF;
    private static final int PANEL = 0xB0000000;
    private static final int TEXT = 0xFFFFFFFF;
    private static final int KEY_TEXT = 0xFFB9ACFF;

    private AetherHud() {
    }

    public static void render(Minecraft mc) {
        if (mc.thePlayer == null || mc.fontRendererObj == null || mc.currentScreen != null) {
            return;
        }
        ScaledResolution resolution = new ScaledResolution(mc);
        FontRenderer font = mc.fontRendererObj;

        font.drawStringWithShadow("Aether", 4, resolution.getScaledHeight() - 12, ACCENT);

        int right = resolution.getScaledWidth() - 4;
        int y = 4;
        List<AbstractModule> modules = AbstractModule.modules();
        for (AbstractModule module : modules) {
            if (!module.isEnabled()) {
                continue;
            }
            String name = module.metadata().name();
            String key = module.keybindName();
            int nameWidth = font.getStringWidth(name);
            int keyWidth = key.isEmpty() ? 0 : font.getStringWidth(key) + 6;
            int left = right - nameWidth - keyWidth - 10;

            Gui.drawRect(left, y - 2, right, y + 10, PANEL);
            Gui.drawRect(left, y - 2, left + 1, y + 10, ACCENT);
            font.drawStringWithShadow(name, left + 5, y, TEXT);
            if (!key.isEmpty()) {
                font.drawString(key, right - keyWidth + 4, y, KEY_TEXT);
            }
            y += 12;
        }
    }
}
