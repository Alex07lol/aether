package dev.aether.fabric.ui;

import dev.aether.fabric.effect.CpsCounter;
import dev.aether.fabric.effect.DamageOverlayState;
import dev.aether.fabric.font.AetherFontManager;
import dev.aether.fabric.service.FrametimeRingBuffer;
import dev.aether.fabric.service.NotificationService;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.CustomCrosshairModule;
import dev.aether.module.impl.graphics.DamageOverlayModule;
import dev.aether.module.impl.hud.HudGlobalStyle;
import dev.aether.module.impl.hud.HudTextModule;
import dev.aether.module.impl.hud.InventoryHudModule;
import dev.aether.module.impl.hud.MouseMovementModule;
import dev.aether.module.impl.hud.PaperDollModule;
import dev.aether.module.impl.hud.PvpAlertsModule;
import dev.aether.module.impl.hud.TeamHudModule;
import dev.aether.module.impl.hud.TelemetryHudModule;
import dev.aether.module.impl.movement.ToggleSneakModule;
import dev.aether.module.impl.movement.ToggleSprintModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.lwjgl.opengl.GL11;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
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
    private static AbstractModule cachedCrosshair, cachedDamageOverlay, cachedMouseMove, cachedPvpAlerts;
    private static AbstractModule cachedTeamHud, cachedInventoryHud, cachedPaperDoll;
    private static final List<TelemetryHudModule> telemetry = new ArrayList<TelemetryHudModule>();
    private static boolean drawingPaperDoll;

    private static ScaledResolution cachedRes;
    private static int cachedResW = -1, cachedResH = -1, cachedGuiScale = -1;

    private AetherHud() {
    }

    private static ScaledResolution resolution(Minecraft mc) {
        int w = mc.displayWidth, h = mc.displayHeight;
        int gs = mc.gameSettings != null ? mc.gameSettings.guiScale : 0;
        if (cachedRes == null || w != cachedResW || h != cachedResH || gs != cachedGuiScale) {
            cachedRes = new ScaledResolution(mc);
            cachedResW = w;
            cachedResH = h;
            cachedGuiScale = gs;
        }
        return cachedRes;
    }

    public static void render(Minecraft mc) {
        if (mc.thePlayer == null || mc.fontRendererObj == null || mc.currentScreen != null) {
            return;
        }
        List<HudTextModule> enabled = enabledHudModules();
        ScaledResolution resolution = resolution(mc);
        FontRenderer font = mc.fontRendererObj;

        drawCrosshair(mc, resolution);
        drawDamageOverlay(resolution);

        drawToggleStatus(mc, resolution, font);
        for (HudTextModule hud : enabled) {
            measureAndDraw(mc, hud, resolution, font, false, true);
        }
        drawMouseMovement(mc, resolution, font);
        drawPvpAlerts(mc, resolution, font);
        drawTeamHud(mc, resolution, font);
        drawTelemetryHuds(mc, resolution, font);
        drawInventoryHud(mc, resolution, font);
        drawPaperDoll(mc, resolution);
        drawNotifications(resolution, font);
        String input = dev.aether.fabric.studio.ReplaySession.instance().audioStatus();
        if (!input.isEmpty()) font.drawStringWithShadow("REC" + input,
                resolution.getScaledWidth() - font.getStringWidth(input) - 31, 5, 0xFFFF6464);
        String budget = dev.aether.module.impl.performance.AdaptiveModule.status();
        if (!budget.isEmpty()) font.drawStringWithShadow(budget, 4, resolution.getScaledHeight() - 34, 0xFFFFFFFF);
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
            cachedCrosshair = AbstractModule.getModule(CustomCrosshairModule.ID);
            cachedDamageOverlay = AbstractModule.getModule(DamageOverlayModule.ID);
            cachedMouseMove = AbstractModule.getModule(MouseMovementModule.ID);
            cachedPvpAlerts = AbstractModule.getModule(PvpAlertsModule.ID);
            cachedTeamHud = AbstractModule.getModule(TeamHudModule.ID);
            cachedInventoryHud = AbstractModule.getModule(InventoryHudModule.ID);
            cachedPaperDoll = AbstractModule.getModule(PaperDollModule.ID);
            telemetry.clear();
            for (TelemetryHudModule.Mode m : TelemetryHudModule.Mode.values()) {
                AbstractModule raw = AbstractModule.getModule(m.id);
                if (raw instanceof TelemetryHudModule && raw.isEnabled()) telemetry.add((TelemetryHudModule) raw);
            }
            hudListVersion = version;
        }
        return enabledHudModules;
    }

    /** Bounding box of a rendered HUD element in scaled screen coordinates. */
    public static final class HudBounds {
        public final int x;
        public final int y;
        public final int width;
        public final int height;

        public HudBounds(int x, int y, int width, int height) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
        }

        public boolean contains(int px, int py) {
            return px >= x && px <= x + width && py >= y && py <= y + height;
        }
    }

    /** Measures and optionally draws one HUD element, returning its scaled screen bounds or null if hidden. */
    public static HudBounds measureAndDraw(Minecraft mc, HudTextModule hud, ScaledResolution resolution,
                                           FontRenderer font, boolean editorPreview, boolean draw) {
        int scalePct = HudLayoutEngine.clampScalePercent(hud.intValue("scalePercent", 100));
        float scale = scalePct / 100.0F;
        HudGlobalStyle global = hud.boolValue("inheritStyle", true) ? HudGlobalStyle.active() : null;
        int textColor = global != null ? global.intValue("textColor", 0xFFF0F2F5) : hud.intValue("color", 0xFFFFFFFF);
        boolean showBg = global != null ? global.boolValue("background", true) : hud.boolValue("background", false);
        int bgColor = global != null ? global.intValue("backgroundColor", 0xAA101216) : 0xAA061D35;
        boolean showBorder = global != null && global.boolValue("border", false);
        int borderColor = global != null ? global.intValue("borderColor", 0xFF6495ED) : 0xFF6495ED;
        boolean shadow = global == null || global.boolValue("textShadow", true);
        String fontFamily = global != null ? global.stringValue("fontFamily", "Minecraft") : "Minecraft";
        int fontSize = global != null ? global.intValue("fontSize", 18) : 18;

        int xFine = hud.intValue("xFine", -1);
        int yFine = hud.intValue("yFine", -1);
        float xNorm = xFine >= 0 ? (xFine / 10000.0F) : (hud.intValue("xPercent", 100) / 100.0F);
        float yNorm = yFine >= 0 ? (yFine / 10000.0F) : (hud.intValue("yPercent", 100) / 100.0F);

        if (hud.kind() == HudTextModule.Kind.KEYSTROKES) {
            int baseW = 74;
            int baseH = hud.boolValue("mouseButtons", true) ? 92 : 70;
            int scaledW = Math.round(baseW * scale);
            int scaledH = Math.round(baseH * scale);
            int boxX = Math.max(2, Math.min(resolution.getScaledWidth() - scaledW - 2,
                Math.round(resolution.getScaledWidth() * xNorm)));
            int boxY = Math.max(2, Math.min(resolution.getScaledHeight() - scaledH - 2,
                Math.round(resolution.getScaledHeight() * yNorm)));
            if (draw) {
                GlStateManager.pushMatrix();
                GlStateManager.translate(boxX, boxY, 0.0F);
                GlStateManager.scale(scale, scale, 1.0F);
                drawKeystrokesAt(mc, hud, font, 0, 0, textColor);
                GlStateManager.popMatrix();
            }
            return new HudBounds(boxX, boxY, scaledW, scaledH);
        }

        if (hud.kind() == HudTextModule.Kind.ARMOR) {
            return drawArmorHud(mc, hud, resolution, font, editorPreview, draw, scale, textColor, showBg, bgColor);
        }
        if (hud.kind() == HudTextModule.Kind.TARGET) {
            return drawTargetHud(mc, hud, resolution, font, editorPreview, draw, scale, textColor, bgColor);
        }

        String value = (mc != null && mc.thePlayer != null) ? hud.text(mc) : "";
        if (editorPreview && (value.isEmpty() || value.endsWith("none") || value.endsWith("--"))) {
            value = hud.sampleText();
        }
        if (value.isEmpty()) {
            if (!editorPreview) return null;
            value = "[" + hud.metadata().name() + "]";
        }
        int tw = AetherFontManager.stringWidth(mc, fontFamily, fontSize, value);
        int baseW = tw + 5;
        int baseH = 12;
        int scaledW = Math.round(baseW * scale);
        int scaledH = Math.round(baseH * scale);
        float txNorm = xFine >= 0 ? (xFine / 10000.0F) : (hud.intValue("xPercent", 1) / 100.0F);
        float tyNorm = yFine >= 0 ? (yFine / 10000.0F) : (hud.intValue("yPercent", 2) / 100.0F);
        int x = Math.max(2, Math.min(resolution.getScaledWidth() - scaledW - 2,
            Math.round(resolution.getScaledWidth() * txNorm)));
        int y = Math.max(2, Math.min(resolution.getScaledHeight() - scaledH - 2,
            Math.round(resolution.getScaledHeight() * tyNorm)));
        if (draw) {
            GlStateManager.pushMatrix();
            GlStateManager.translate(x, y, 0.0F);
            GlStateManager.scale(scale, scale, 1.0F);
            if (showBg) {
                Gui.drawRect(0, 0, baseW, baseH, bgColor);
            }
            if (showBorder) {
                Gui.drawRect(0, 0, baseW, 1, borderColor);
                Gui.drawRect(0, baseH - 1, baseW, baseH, borderColor);
                Gui.drawRect(0, 0, 1, baseH, borderColor);
                Gui.drawRect(baseW - 1, 0, baseW, baseH, borderColor);
            }
            AetherFontManager.drawString(mc, fontFamily, fontSize, value, 2, 2, textColor, shadow);
            GlStateManager.popMatrix();
        }
        return new HudBounds(x, y, scaledW, scaledH);
    }

    private static HudBounds drawArmorHud(Minecraft mc, HudTextModule hud, ScaledResolution resolution,
                                          FontRenderer font, boolean editorPreview, boolean draw,
                                          float scale, int textColor, boolean showBg, int bgColor) {
        ItemStack[] slots = new ItemStack[4];
        int count = 0;
        if (mc != null && mc.thePlayer != null) {
            for (int i = 3; i >= 0; i--) {
                ItemStack s = mc.thePlayer.inventory.armorInventory[i];
                if (s != null) {
                    slots[count++] = s;
                }
            }
        }
        if (count == 0 && !editorPreview) {
            return null;
        }
        int rows = Math.max(1, count);
        int baseW = 62;
        int baseH = rows * 18 + 2;
        int scaledW = Math.round(baseW * scale);
        int scaledH = Math.round(baseH * scale);
        int xFine = hud.intValue("xFine", -1);
        int yFine = hud.intValue("yFine", -1);
        float xNorm = xFine >= 0 ? (xFine / 10000.0F) : (hud.intValue("xPercent", 1) / 100.0F);
        float yNorm = yFine >= 0 ? (yFine / 10000.0F) : (hud.intValue("yPercent", 35) / 100.0F);
        int x = Math.max(2, Math.min(resolution.getScaledWidth() - scaledW - 2, Math.round(resolution.getScaledWidth() * xNorm)));
        int y = Math.max(2, Math.min(resolution.getScaledHeight() - scaledH - 2, Math.round(resolution.getScaledHeight() * yNorm)));
        if (draw) {
            GlStateManager.pushMatrix();
            GlStateManager.translate(x, y, 0.0F);
            GlStateManager.scale(scale, scale, 1.0F);
            if (showBg) Gui.drawRect(0, 0, baseW, baseH, bgColor);
            if (count == 0) {
                font.drawStringWithShadow("Armor", 4, 5, textColor);
            } else {
                RenderHelper.enableGUIStandardItemLighting();
                for (int i = 0; i < count; i++) {
                    ItemStack s = slots[i];
                    int ry = i * 18 + 1;
                    mc.getRenderItem().renderItemAndEffectIntoGUI(s, 2, ry);
                    if (s.isItemStackDamageable() && s.getMaxDamage() > 0) {
                        int rem = Math.max(0, s.getMaxDamage() - s.getItemDamage());
                        int pct = rem * 100 / s.getMaxDamage();
                        int col = pct <= 15 ? 0xFFEF6464 : pct <= 40 ? 0xFFE5C07B : textColor;
                        font.drawStringWithShadow(rem + " (" + pct + "%)", 20, ry + 4, col);
                    }
                }
                RenderHelper.disableStandardItemLighting();
            }
            GlStateManager.popMatrix();
        }
        return new HudBounds(x, y, scaledW, scaledH);
    }

    private static HudBounds drawTargetHud(Minecraft mc, HudTextModule hud, ScaledResolution resolution,
                                           FontRenderer font, boolean editorPreview, boolean draw,
                                           float scale, int textColor, int bgColor) {
        EntityLivingBase target = null;
        if (mc != null && mc.objectMouseOver != null && mc.objectMouseOver.entityHit instanceof EntityLivingBase) {
            target = (EntityLivingBase) mc.objectMouseOver.entityHit;
        }
        if (target == null && !editorPreview) return null;
        String name = target != null ? target.getName() : "Steve";
        float hp = target != null ? target.getHealth() : 16.0F;
        float maxHp = target != null ? Math.max(1.0F, target.getMaxHealth()) : 20.0F;
        float ratio = Math.max(0.0F, Math.min(1.0F, hp / maxHp));
        String distText = (target != null && mc.thePlayer != null)
            ? String.format("%.1fm", target.getDistanceToEntity(mc.thePlayer)) : "3.2m";

        int baseW = Math.max(112, font.getStringWidth(name) + 16);
        int baseH = 30;
        int scaledW = Math.round(baseW * scale);
        int scaledH = Math.round(baseH * scale);
        int xFine = hud.intValue("xFine", -1);
        int yFine = hud.intValue("yFine", -1);
        float xNorm = xFine >= 0 ? (xFine / 10000.0F) : (hud.intValue("xPercent", 1) / 100.0F);
        float yNorm = yFine >= 0 ? (yFine / 10000.0F) : (hud.intValue("yPercent", 44) / 100.0F);
        int x = Math.max(2, Math.min(resolution.getScaledWidth() - scaledW - 2, Math.round(resolution.getScaledWidth() * xNorm)));
        int y = Math.max(2, Math.min(resolution.getScaledHeight() - scaledH - 2, Math.round(resolution.getScaledHeight() * yNorm)));
        if (draw) {
            GlStateManager.pushMatrix();
            GlStateManager.translate(x, y, 0.0F);
            GlStateManager.scale(scale, scale, 1.0F);
            Gui.drawRect(0, 0, baseW, baseH, bgColor);
            Gui.drawRect(0, 0, baseW, 1, 0xFF6495ED);
            font.drawStringWithShadow(name, 5, 4, textColor);
            font.drawStringWithShadow(String.format("%.1f HP · %s", hp, distText), 5, 14, 0xFFB0BAC8);
            Gui.drawRect(5, 24, baseW - 5, 27, 0xFF2C3039);
            int barCol = ratio > 0.5F ? 0xFF76DC91 : ratio > 0.25F ? 0xFFE5C07B : 0xFFEF6464;
            Gui.drawRect(5, 24, 5 + Math.round((baseW - 10) * ratio), 27, barCol);
            GlStateManager.popMatrix();
        }
        return new HudBounds(x, y, scaledW, scaledH);
    }

    private static void drawKeystrokesAt(Minecraft mc, HudTextModule hud, FontRenderer font,
                                         int boxX, int boxY, int color) {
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

    private static void drawMouseMovement(Minecraft mc, ScaledResolution resolution, FontRenderer font) {
        AbstractModule raw = AbstractModule.getModule(MouseMovementModule.ID);
        if (!(raw instanceof MouseMovementModule) || !raw.isEnabled()) return;
        MouseMovementModule mod = (MouseMovementModule) raw;
        mod.recordDelta(Mouse.getDX(), Mouse.getDY());
        int size = 44;
        int x = Math.max(2, Math.min(resolution.getScaledWidth() - size - 2,
            resolution.getScaledWidth() * mod.intValue("xPercent", 82) / 100));
        int y = Math.max(2, Math.min(resolution.getScaledHeight() - size - 2,
            resolution.getScaledHeight() * mod.intValue("yPercent", 72) / 100));
        if (mod.boolValue("background", true)) {
            Gui.drawRect(x, y, x + size, y + size, 0xAA101216);
        }
        int cx = x + size / 2;
        int cy = y + size / 2;
        Gui.drawRect(cx - 1, y + 2, cx + 1, y + size - 2, 0x332C3039);
        Gui.drawRect(x + 2, cy - 1, x + size - 2, cy + 1, 0x332C3039);
        int accent = mod.intValue("color", 0xFF6495ED);
        if (mod.boolValue("showTrail", true)) {
            for (int i = mod.trailCount() - 1; i >= 1; i--) {
                int tx = cx + Math.round(mod.trailXAt(i));
                int ty = cy + Math.round(mod.trailYAt(i));
                Gui.drawRect(tx - 1, ty - 1, tx + 1, ty + 1, (0x55 << 24) | (accent & 0x00FFFFFF));
            }
        }
        int dx = cx + Math.round(mod.smoothDx());
        int dy = cy + Math.round(mod.smoothDy());
        Gui.drawRect(dx - 2, dy - 2, dx + 2, dy + 2, accent);
        if (mod.boolValue("showClicks", true)) {
            Gui.drawRect(x + 2, y + size - 4, x + 12, y + size - 2, Mouse.isButtonDown(0) ? accent : 0xFF383D46);
            Gui.drawRect(x + size - 12, y + size - 4, x + size - 2, y + size - 2, Mouse.isButtonDown(1) ? accent : 0xFF383D46);
        }
    }

    private static void drawPvpAlerts(Minecraft mc, ScaledResolution resolution, FontRenderer font) {
        AbstractModule raw = AbstractModule.getModule(PvpAlertsModule.ID);
        if (!(raw instanceof PvpAlertsModule) || !raw.isEnabled()) return;
        PvpAlertsModule mod = (PvpAlertsModule) raw;
        String alert = mod.evaluate(mc, false);
        if (alert.isEmpty()) return;
        int tw = font.getStringWidth(alert);
        int x = Math.max(2, Math.min(resolution.getScaledWidth() - tw - 6,
            resolution.getScaledWidth() * mod.intValue("xPercent", 50) / 100 - tw / 2));
        int y = Math.max(2, Math.min(resolution.getScaledHeight() - 14,
            resolution.getScaledHeight() * mod.intValue("yPercent", 18) / 100));
        Gui.drawRect(x - 3, y - 2, x + tw + 3, y + 10, 0xBB101216);
        font.drawStringWithShadow(alert, x, y, mod.intValue("color", 0xFFEF6464));
    }

    private static void drawTeamHud(Minecraft mc, ScaledResolution resolution, FontRenderer font) {
        AbstractModule raw = AbstractModule.getModule(TeamHudModule.ID);
        if (!(raw instanceof TeamHudModule) || !raw.isEnabled()) return;
        TeamHudModule mod = (TeamHudModule) raw;
        List<String> lines = mod.lines(mc, false);
        if (lines.isEmpty()) return;
        int x = Math.max(2, resolution.getScaledWidth() * mod.intValue("xPercent", 1) / 100);
        int y = Math.max(2, resolution.getScaledHeight() * mod.intValue("yPercent", 30) / 100);
        int maxW = 0;
        for (String line : lines) maxW = Math.max(maxW, font.getStringWidth(line));
        x = Math.min(x, Math.max(2, resolution.getScaledWidth() - maxW - 6));
        y = Math.min(y, Math.max(2, resolution.getScaledHeight() - lines.size() * 11 - 4));
        if (mod.boolValue("background", true)) {
            Gui.drawRect(x - 2, y - 2, x + maxW + 3, y + lines.size() * 11 + 1, 0xAA101216);
        }
        int color = mod.intValue("color", 0xFFF0F2F5);
        for (int i = 0; i < lines.size(); i++) {
            font.drawStringWithShadow(lines.get(i), x, y + i * 11, color);
        }
    }

    private static void drawTelemetryHuds(Minecraft mc, ScaledResolution resolution, FontRenderer font) {
        for (int i = 0; i < telemetry.size(); i++) {
            TelemetryHudModule mod = telemetry.get(i);
            TelemetryHudModule.Mode mode = mod.mode();
            String text = mod.summaryLine();
            int tw = font.getStringWidth(text);
            boolean hasGraph = mode == TelemetryHudModule.Mode.FPS_GRAPH
                || mode == TelemetryHudModule.Mode.FRAMETIME_GRAPH
                || mode == TelemetryHudModule.Mode.PING_GRAPH;
            int w = Math.max(hasGraph ? 124 : 40, tw + 8);
            int h = hasGraph ? 32 : 14;
            int x = Math.max(2, Math.min(resolution.getScaledWidth() - w - 2,
                resolution.getScaledWidth() * mod.intValue("xPercent", mode.defaultX) / 100));
            int y = Math.max(2, Math.min(resolution.getScaledHeight() - h - 2,
                resolution.getScaledHeight() * mod.intValue("yPercent", mode.defaultY) / 100));
            if (mod.boolValue("background", true)) {
                Gui.drawRect(x, y, x + w, y + h, 0xAA101216);
            }
            font.drawStringWithShadow(text, x + 4, y + 3, 0xFFF0F2F5);
            if (hasGraph) {
                FrametimeRingBuffer ring = mode == TelemetryHudModule.Mode.PING_GRAPH
                    ? TelemetryHudModule.pingRing() : TelemetryHudModule.frametimeRing();
                int bars = Math.min(w - 8, ring.count());
                int accent = mod.intValue("color", 0xFF6495ED);
                double maxVal = mode == TelemetryHudModule.Mode.PING_GRAPH ? 150.0D : 33.3D;
                if (bars == 0) continue;
                Tessellator tess = Tessellator.getInstance();
                WorldRenderer vertices = tess.getWorldRenderer();
                GlStateManager.enableBlend();
                GlStateManager.disableTexture2D();
                GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
                GlStateManager.color(((accent >> 16) & 255) / 255F, ((accent >> 8) & 255) / 255F,
                        (accent & 255) / 255F, (accent >>> 24) / 255F);
                vertices.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION);
                for (int b = 0; b < bars; b++) {
                    double v = ring.sampleAtAge(bars - 1 - b);
                    int bh = Math.max(1, Math.min(16, (int) Math.round((v / maxVal) * 16.0D)));
                    int bx = x + 4 + b;
                    int bottom = y + h - 3;
                    vertices.pos(bx + 1, bottom - bh, 0).endVertex();
                    vertices.pos(bx, bottom - bh, 0).endVertex();
                    vertices.pos(bx, bottom, 0).endVertex();
                    vertices.pos(bx + 1, bottom, 0).endVertex();
                }
                tess.draw();
                GlStateManager.enableTexture2D();
                GlStateManager.disableBlend();
            }
        }
    }

    private static void drawInventoryHud(Minecraft mc, ScaledResolution resolution, FontRenderer font) {
        AbstractModule mod = cachedInventoryHud;
        if (mod == null || !mod.isEnabled() || mc.thePlayer == null || mc.thePlayer.inventory == null) return;
        float scale = Math.max(50, Math.min(150, mod.intValue("scalePercent", 90))) / 100.0F;
        int baseW = 9 * 18 + 4;
        int baseH = 3 * 18 + 4;
        int scaledW = Math.round(baseW * scale);
        int scaledH = Math.round(baseH * scale);
        int x = Math.max(2, Math.min(resolution.getScaledWidth() - scaledW - 2,
            Math.round(resolution.getScaledWidth() * (mod.intValue("xPercent", 1) / 100.0F))));
        int y = Math.max(2, Math.min(resolution.getScaledHeight() - scaledH - 2,
            Math.round(resolution.getScaledHeight() * (mod.intValue("yPercent", 72) / 100.0F))));

        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, 0.0F);
        GlStateManager.scale(scale, scale, 1.0F);
        if (mod.boolValue("background", true)) {
            Gui.drawRect(0, 0, baseW, baseH, mod.intValue("backgroundColor", 0x99101216));
        }
        RenderHelper.enableGUIStandardItemLighting();
        ItemStack[] main = mc.thePlayer.inventory.mainInventory;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                int idx = 9 + row * 9 + col;
                if (idx >= main.length) continue;
                ItemStack stack = main[idx];
                if (stack != null) {
                    int sx = 2 + col * 18;
                    int sy = 2 + row * 18;
                    mc.getRenderItem().renderItemAndEffectIntoGUI(stack, sx, sy);
                    mc.getRenderItem().renderItemOverlayIntoGUI(font, stack, sx, sy, null);
                }
            }
        }
        RenderHelper.disableStandardItemLighting();
        GlStateManager.popMatrix();
    }

    private static void drawPaperDoll(Minecraft mc, ScaledResolution resolution) {
        if (drawingPaperDoll) return;
        AbstractModule mod = cachedPaperDoll;
        if (mod == null || !mod.isEnabled() || mc.thePlayer == null) return;
        int scale = Math.max(12, Math.min(60, mod.intValue("scale", 28)));
        int x = Math.max(scale, Math.min(resolution.getScaledWidth() - scale,
            Math.round(resolution.getScaledWidth() * (mod.intValue("xPercent", 92) / 100.0F))));
        int y = Math.max(scale * 2, Math.min(resolution.getScaledHeight() - 4,
            Math.round(resolution.getScaledHeight() * (mod.intValue("yPercent", 22) / 100.0F))));
        float yaw = mod.boolValue("followPlayer", true) ? -mc.thePlayer.rotationYaw : 15.0F;
        float pitch = mod.boolValue("followPlayer", true) ? -mc.thePlayer.rotationPitch : 0.0F;

        drawingPaperDoll = true;
        try {
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            GuiInventory.drawEntityOnScreen(x, y, scale, yaw, pitch, mc.thePlayer);
        } finally {
            drawingPaperDoll = false;
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        }
    }

    private static void drawDamageOverlay(ScaledResolution resolution) {
        AbstractModule mod = cachedDamageOverlay;
        if (mod == null || !mod.isEnabled()) return;
        float fade = DamageOverlayState.fadeFactor(mod.intValue("durationMs", 350));
        if (fade <= 0.005F) return;
        int maxPct = mod.intValue("opacity", 35);
        int baseColor = mod.intValue("color", 0xFFEF4444);
        int alpha = Math.max(0, Math.min(255, Math.round((maxPct / 100.0F) * fade * 255.0F)));
        if (alpha <= 0) return;
        int rgb = baseColor & 0x00FFFFFF;
        int w = resolution.getScaledWidth();
        int h = resolution.getScaledHeight();
        int border = Math.max(12, Math.min(w, h) / 10);
        int edgeColor = (alpha << 24) | rgb;
        int innerColor = ((alpha / 3) << 24) | rgb;
        // Top, bottom, left, right edge vignette strips without extra FBO passes
        Gui.drawRect(0, 0, w, border / 2, edgeColor);
        Gui.drawRect(0, h - border / 2, w, h, edgeColor);
        Gui.drawRect(0, border / 2, border / 2, h - border / 2, edgeColor);
        Gui.drawRect(w - border / 2, border / 2, w, h - border / 2, edgeColor);
        Gui.drawRect(border / 2, border / 2, w - border / 2, border, innerColor);
        Gui.drawRect(border / 2, h - border, w - border / 2, h - border / 2, innerColor);
    }

    private static void drawNotifications(ScaledResolution resolution, FontRenderer font) {
        List<NotificationService.Entry> list = NotificationService.active();
        if (list.isEmpty()) return;
        int y = resolution.getScaledHeight() - 32;
        for (int i = list.size() - 1; i >= 0; i--) {
            NotificationService.Entry e = list.get(i);
            String text = e.title + ": " + e.message;
            int w = font.getStringWidth(text) + 12;
            int x = resolution.getScaledWidth() - w - 8;
            int accent = e.level == NotificationService.Level.ERROR ? 0xFFEF6464
                : e.level == NotificationService.Level.WARNING ? 0xFFE5C07B
                : e.level == NotificationService.Level.SUCCESS ? 0xFF76DC91 : 0xFF6495ED;
            Gui.drawRect(x, y, x + w, y + 16, 0xCC15171C);
            Gui.drawRect(x, y, x + 2, y + 16, accent);
            font.drawStringWithShadow(text, x + 6, y + 4, 0xFFF0F2F5);
            y -= 20;
        }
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
        AbstractModule crosshair = cachedCrosshair;
        if (crosshair == null || !crosshair.isEnabled()) return;
        if (crosshair.boolValue("hideThirdPerson", true) && mc.gameSettings.thirdPersonView != 0) return;
        int cx = resolution.getScaledWidth() / 2;
        int cy = resolution.getScaledHeight() / 2;
        cx += crosshair.intValue("offsetX", 0);
        cy += crosshair.intValue("offsetY", 0);
        int size = crosshair.intValue("size", 8);
        int gap = crosshair.intValue("gap", 4);
        int thickness = crosshair.intValue("thickness", 1);
        int color = crosshair.intValue("color", 0xFFFFFFFF);
        boolean outline = crosshair.boolValue("outline", false);
        int outlineColor = crosshair.intValue("outlineColor", 0xFF000000);
        int dot = crosshair.intValue("dotSize", 0);
        if (dot <= 0) dot = thickness;
        String shape = crosshair.stringValue("shape", "Cross");
        int half = thickness / 2;
        int remainder = thickness % 2;
        if ("Dot".equalsIgnoreCase(shape)) {
            drawCrosshairDot(cx, cy, dot, color, outline, outlineColor);
            return;
        }
        if ("Circle".equalsIgnoreCase(shape)) {
            int radius = Math.max(1, Math.min(24, size));
            if (outline) drawRing(cx, cy, radius + 1, thickness + 2, outlineColor);
            drawRing(cx, cy, radius, thickness, color);
        } else if ("Square".equalsIgnoreCase(shape)) {
            drawCrosshairRect(cx - size, cy - size, cx + size + 1, cy - size + thickness, color, outline, outlineColor);
            drawCrosshairRect(cx - size, cy + size - thickness + 1, cx + size + 1, cy + size + 1, color, outline, outlineColor);
            drawCrosshairRect(cx - size, cy - size, cx - size + thickness, cy + size + 1, color, outline, outlineColor);
            drawCrosshairRect(cx + size - thickness + 1, cy - size, cx + size + 1, cy + size + 1, color, outline, outlineColor);
        } else {
            drawCrosshairRect(cx - size - gap, cy - half, cx - gap, cy + half + remainder, color, outline, outlineColor);
            drawCrosshairRect(cx + gap, cy - half, cx + size + gap, cy + half + remainder, color, outline, outlineColor);
            if (!"T".equalsIgnoreCase(shape)) drawCrosshairRect(cx - half, cy - size - gap, cx + half + remainder, cy - gap, color, outline, outlineColor);
            drawCrosshairRect(cx - half, cy + gap, cx + half + remainder, cy + size + gap, color, outline, outlineColor);
        }
        if (crosshair.boolValue("showDot", false)) {
            drawCrosshairDot(cx, cy, dot, color, outline, outlineColor);
        }
    }

    private static void drawRing(int cx, int cy, int radius, int thickness, int color) {
        int inner = Math.max(0, radius - thickness + 1);
        Tessellator tess = Tessellator.getInstance();
        WorldRenderer v = tess.getWorldRenderer();
        GlStateManager.enableBlend();
        GlStateManager.disableTexture2D();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.color(((color >>> 16) & 255) / 255F, ((color >>> 8) & 255) / 255F,
                (color & 255) / 255F, (color >>> 24) / 255F);
        v.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION);
        for (int y = -radius; y <= radius; y++) {
            int x = (int) Math.sqrt(radius * radius - y * y);
            int hole = Math.abs(y) < inner ? (int) Math.sqrt(inner * inner - y * y) : 0;
            if (hole == 0) span(v, cx - x, cx + x + 1, cy + y);
            else {
                span(v, cx - x, cx - hole + 1, cy + y);
                span(v, cx + hole, cx + x + 1, cy + y);
            }
        }
        tess.draw();
        GlStateManager.enableTexture2D();
        GlStateManager.disableBlend();
        GlStateManager.color(1, 1, 1, 1);
    }

    private static void span(WorldRenderer v, int left, int right, int y) {
        v.pos(right, y, 0).endVertex();
        v.pos(left, y, 0).endVertex();
        v.pos(left, y + 1, 0).endVertex();
        v.pos(right, y + 1, 0).endVertex();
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
