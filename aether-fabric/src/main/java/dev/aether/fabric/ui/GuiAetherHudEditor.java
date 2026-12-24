package dev.aether.fabric.ui;

import dev.aether.fabric.config.FabricModuleConfig;
import dev.aether.fabric.ui.AetherHud.HudBounds;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.hud.HudTextModule;
import dev.aether.module.setting.Setting;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import org.lwjgl.input.Keyboard;

import java.util.ArrayList;
import java.util.List;

/**
 * Interactive HUD layout editor for positioning, toggling, and configuring Aether HUD modules.
 * Uses Minecraft's native {@link Gui#drawRect} and font renderer for OpenGL and Vulkan parity.
 */
public final class GuiAetherHudEditor extends GuiScreen {

    private static final int C_BG_BAR = 0xEB15171C;
    private static final int C_CARD = 0xFF1C1F26;
    private static final int C_CARD_HOVER = 0xFF252932;
    private static final int C_BORDER = 0xFF2C3039;
    private static final int C_ACCENT = 0xFF6495ED;
    private static final int C_TEXT = 0xFFF0F2F5;
    private static final int C_TEXT_SEC = 0xFF9298A5;

    private final GuiScreen parent;
    private final List<HudTextModule> hudModules = new ArrayList<HudTextModule>();
    private HudTextModule selected;
    private HudTextModule dragging;
    private int dragOffsetX;
    private int dragOffsetY;
    private boolean showDisabled;
    private boolean snapCenter = true;
    private boolean snapGuideX;
    private boolean snapGuideY;

    public GuiAetherHudEditor(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        hudModules.clear();
        for (AbstractModule module : AbstractModule.modules()) {
            if (module instanceof HudTextModule) {
                hudModules.add((HudTextModule) module);
            }
        }
        if (selected != null && !hudModules.contains(selected)) {
            selected = null;
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        Gui.drawRect(0, 0, width, height, mc.theWorld != null ? 0x55080A0E : 0xEB101216);

        if (snapGuideX) {
            int cx = width / 2;
            Gui.drawRect(cx, 0, cx + 1, height, 0xAA6495ED);
        }
        if (snapGuideY) {
            int cy = height / 2;
            Gui.drawRect(0, cy, width, cy + 1, 0xAA6495ED);
        }

        ScaledResolution res = new ScaledResolution(mc);
        for (HudTextModule hud : hudModules) {
            if (!hud.isEnabled() && !showDisabled) continue;
            HudBounds b = drawOrFallbackBounds(hud, res);
            if (b == null) continue;
            boolean isSelected = hud == selected;
            boolean isHovered = b.contains(mouseX, mouseY);
            int border = isSelected ? C_ACCENT
                : isHovered ? 0xAA6495ED
                : hud.isEnabled() ? 0x88383D46
                : 0x66EF6464;
            drawBoxOutline(b.x - 1, b.y - 1, b.width + 2, b.height + 2, border);
            if (!hud.isEnabled()) {
                Gui.drawRect(b.x - 1, b.y - 1, b.x + b.width + 1, b.y + b.height + 1, 0x44101216);
            }
        }

        drawTopBar(mouseX, mouseY);
        if (selected != null) {
            drawSelectionBar(mouseX, mouseY);
        }
    }

    private HudBounds drawOrFallbackBounds(HudTextModule hud, ScaledResolution res) {
        if (mc.thePlayer != null) {
            return AetherHud.measureAndDraw(mc, hud, res, fontRendererObj, true, true);
        }
        String label = "[" + hud.metadata().name() + "]";
        int tw = fontRendererObj.getStringWidth(label);
        int x = Math.max(2, Math.min(res.getScaledWidth() - tw - 2,
            res.getScaledWidth() * hud.intValue("xPercent", 1) / 100));
        int y = Math.max(2, Math.min(res.getScaledHeight() - 11,
            res.getScaledHeight() * hud.intValue("yPercent", 2) / 100));
        if (hud.boolValue("background", false)) {
            Gui.drawRect(x - 2, y - 2, x + tw + 3, y + 10, 0xAA061D35);
        }
        fontRendererObj.drawStringWithShadow(label, x, y, hud.intValue("color", 0xFFFFFFFF));
        return new HudBounds(x - 2, y - 2, tw + 5, 12);
    }

    private void drawTopBar(int mouseX, int mouseY) {
        int barW = 420;
        int barH = 26;
        int bx = (width - barW) / 2;
        int by = 8;
        Gui.drawRect(bx, by, bx + barW, by + barH, C_BG_BAR);
        drawBoxOutline(bx, by, barW, barH, C_BORDER);

        fontRendererObj.drawStringWithShadow("HUD Editor", bx + 10, by + 9, C_TEXT);

        drawPill(bx + 84, by + 4, 92, 18, "Hidden: " + (showDisabled ? "Show" : "Hide"),
            showDisabled, mouseX, mouseY);
        drawPill(bx + 182, by + 4, 78, 18, "Snap: " + (snapCenter ? "ON" : "OFF"),
            snapCenter, mouseX, mouseY);
        drawPill(bx + 266, by + 4, 74, 18, "Reset All", false, mouseX, mouseY);
        drawPill(bx + 346, by + 4, 64, 18, "Done", true, mouseX, mouseY);
    }

    private void drawSelectionBar(int mouseX, int mouseY) {
        int barW = 340;
        int barH = 26;
        int bx = (width - barW) / 2;
        int by = height - 34;
        Gui.drawRect(bx, by, bx + barW, by + barH, C_BG_BAR);
        drawBoxOutline(bx, by, barW, barH, C_BORDER);

        String title = fontRendererObj.trimStringToWidth(selected.metadata().name(), 110);
        fontRendererObj.drawStringWithShadow(title, bx + 10, by + 9, C_TEXT);

        drawPill(bx + 128, by + 4, 64, 18, selected.isEnabled() ? "Enabled" : "Disabled",
            selected.isEnabled(), mouseX, mouseY);
        drawPill(bx + 198, by + 4, 64, 18, "Settings", false, mouseX, mouseY);
        drawPill(bx + 268, by + 4, 62, 18, "Reset", false, mouseX, mouseY);
    }

    private void drawPill(int x, int y, int w, int h, String label, boolean accent, int mouseX, int mouseY) {
        boolean hover = mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h;
        Gui.drawRect(x, y, x + w, y + h, hover ? C_CARD_HOVER : C_CARD);
        drawBoxOutline(x, y, w, h, accent ? C_ACCENT : C_BORDER);
        int tw = fontRendererObj.getStringWidth(label);
        fontRendererObj.drawStringWithShadow(label, x + (w - tw) / 2, y + 5,
            accent ? C_ACCENT : C_TEXT_SEC);
    }

    private static void drawBoxOutline(int x, int y, int w, int h, int color) {
        Gui.drawRect(x, y, x + w, y + 1, color);
        Gui.drawRect(x, y + h - 1, x + w, y + h, color);
        Gui.drawRect(x, y, x + 1, y + h, color);
        Gui.drawRect(x + w - 1, y, x + w, y + h, color);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) {
        int topBx = (width - 420) / 2;
        int topBy = 8;
        if (button == 0 && mouseY >= topBy + 4 && mouseY <= topBy + 22) {
            if (mouseX >= topBx + 84 && mouseX <= topBx + 176) {
                showDisabled = !showDisabled;
                return;
            }
            if (mouseX >= topBx + 182 && mouseX <= topBx + 260) {
                snapCenter = !snapCenter;
                return;
            }
            if (mouseX >= topBx + 266 && mouseX <= topBx + 340) {
                for (HudTextModule hud : hudModules) {
                    resetPosition(hud);
                }
                FabricModuleConfig.changed();
                return;
            }
            if (mouseX >= topBx + 346 && mouseX <= topBx + 410) {
                mc.displayGuiScreen(parent);
                return;
            }
        }

        if (selected != null && button == 0) {
            int selBx = (width - 340) / 2;
            int selBy = height - 34;
            if (mouseY >= selBy + 4 && mouseY <= selBy + 22) {
                if (mouseX >= selBx + 128 && mouseX <= selBx + 192) {
                    selected.toggle();
                    FabricModuleConfig.changed();
                    return;
                }
                if (mouseX >= selBx + 198 && mouseX <= selBx + 262) {
                    mc.displayGuiScreen(new AetherModsScreen(this, selected));
                    return;
                }
                if (mouseX >= selBx + 268 && mouseX <= selBx + 330) {
                    resetPosition(selected);
                    FabricModuleConfig.changed();
                    return;
                }
            }
        }

        ScaledResolution res = new ScaledResolution(mc);
        for (int i = hudModules.size() - 1; i >= 0; i--) {
            HudTextModule hud = hudModules.get(i);
            if (!hud.isEnabled() && !showDisabled) continue;
            HudBounds b = drawOrFallbackBounds(hud, res);
            if (b != null && b.contains(mouseX, mouseY)) {
                selected = hud;
                if (button == 1) {
                    hud.toggle();
                    FabricModuleConfig.changed();
                } else if (button == 0) {
                    dragging = hud;
                    dragOffsetX = mouseX - b.x;
                    dragOffsetY = mouseY - b.y;
                }
                return;
            }
        }
        selected = null;
    }

    @Override
    protected void mouseClickMove(int mouseX, int mouseY, int button, long elapsedTime) {
        if (button != 0 || dragging == null) return;
        ScaledResolution res = new ScaledResolution(mc);
        HudBounds b = drawOrFallbackBounds(dragging, res);
        int w = b != null ? b.width : 40;
        int h = b != null ? b.height : 12;

        int targetX = mouseX - dragOffsetX;
        int targetY = mouseY - dragOffsetY;

        snapGuideX = false;
        snapGuideY = false;
        if (snapCenter) {
            int centerX = res.getScaledWidth() / 2 - w / 2;
            int centerY = res.getScaledHeight() / 2 - h / 2;
            if (Math.abs(targetX - centerX) <= 4) {
                targetX = centerX;
                snapGuideX = true;
            }
            if (Math.abs(targetY - centerY) <= 4) {
                targetY = centerY;
                snapGuideY = true;
            }
        }

        int sw = Math.max(1, res.getScaledWidth());
        int sh = Math.max(1, res.getScaledHeight());
        int xPct = Math.max(0, Math.min(100, Math.round(targetX * 100.0F / sw)));
        int yPct = Math.max(0, Math.min(100, Math.round(targetY * 100.0F / sh)));
        setIntSetting(dragging, "xPercent", xPct);
        setIntSetting(dragging, "yPercent", yPct);
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int state) {
        if (dragging != null) {
            FabricModuleConfig.changed();
        }
        dragging = null;
        snapGuideX = false;
        snapGuideY = false;
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (keyCode == Keyboard.KEY_ESCAPE) {
            mc.displayGuiScreen(parent);
        }
    }

    private static void resetPosition(HudTextModule hud) {
        resetSetting(hud, "xPercent");
        resetSetting(hud, "yPercent");
    }

    private static Setting<?> findSetting(HudTextModule hud, String id) {
        for (Setting<?> s : hud.settings()) {
            if (id.equals(s.id())) {
                return s;
            }
        }
        return null;
    }

    private static void resetSetting(HudTextModule hud, String id) {
        Setting<?> s = findSetting(hud, id);
        if (s != null) {
            s.reset();
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void setIntSetting(HudTextModule hud, String id, int value) {
        Setting s = findSetting(hud, id);
        if (s != null) {
            s.setValue(value);
        }
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
