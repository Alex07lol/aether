package dev.aether.fabric.ui;

import dev.aether.fabric.config.FabricModuleConfig;
import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.setting.Range;
import dev.aether.module.setting.Setting;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.font.FontRenderContext;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.texture.TextureUtil;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

/** Aether's independent module and settings screen. Uses only Minecraft, AWT and LWJGL. */
public final class AetherModsScreen extends GuiScreen {
    private static final int W = 1000, H = 560, SS = 2;
    private static final int WHITE = 0xFFE7EEFF, MUTED = 0xFF91A1B8;
    private static final int BLUE = 0xFF268FDF, LINE = 0xFF364657;
    private static final int CARD_X = 215, CARD_Y = 149, CARD_W = 145, CARD_H = 91;
    private static final int CARD_GAP = 10, COLS = 5, ROW_GAP = 10;
    private static final int SETTINGS_X = 220, SETTINGS_Y = 151, SETTINGS_W = 746, ROW_H = 54;
    private static final Font REGULAR = new Font("SansSerif", Font.PLAIN, 14);
    private static final Font SMALL = new Font("SansSerif", Font.PLAIN, 12);
    private static final Font BOLD = new Font("SansSerif", Font.BOLD, 15);
    private static final Font TITLE = new Font("SansSerif", Font.BOLD, 22);

    private final GuiScreen parent;
    private final List<AbstractModule> available = new ArrayList<AbstractModule>();
    private final List<ModuleCategory> tabs = new ArrayList<ModuleCategory>();
    private ModuleCategory category;
    private AbstractModule selected;
    private Setting<?> editing;
    private Setting<?> dragging;
    private Setting<?> expanded;
    private boolean searchFocused;
    private boolean waitingForKey;
    private String search = "";
    private String editText = "";
    private int scroll;
    private int hoveredCard = -1;
    private int texture = -1;
    private int backdropTexture = -1;
    private int drawnState = Integer.MIN_VALUE;
    private float scale, left, top;

    public AetherModsScreen(GuiScreen parent) {
        this.parent = parent;
    }

    /** Opens directly on a module; also used by the isolated UI probe. */
    public AetherModsScreen(GuiScreen parent, AbstractModule module) {
        this.parent = parent;
        this.selected = module;
    }

    @Override
    public void initGui() {
        if (mc.theWorld == null && backdropTexture < 0) {
            try (InputStream stream = getClass().getResourceAsStream(
                "/assets/aether/menu/mountain-night.png")) {
                if (stream != null) {
                    BufferedImage backdrop = ImageIO.read(stream);
                    if (backdrop != null) backdropTexture = TextureUtil.uploadTextureImage(
                        GL11.glGenTextures(), backdrop);
                }
            } catch (Exception ignored) { /* the menu remains usable without the artwork */ }
        }
        available.clear();
        available.addAll(AbstractModule.modules());
        tabs.clear();
        for (ModuleCategory value : ModuleCategory.values()) {
            for (AbstractModule module : available) {
                if (module.metadata().category() == value) {
                    tabs.add(value);
                    break;
                }
            }
        }
        dirty();
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        scale = Math.min(width * 0.60F / W, height * 0.59F / H);
        left = (width - W * scale) / 2F;
        top = (height - H * scale) / 2F;
        int px = (int) ((mouseX - left) / scale);
        int py = (int) ((mouseY - top) / scale);
        int hovered = selected == null ? cardAt(px, py) : -1;
        if (hovered != hoveredCard) { hoveredCard = hovered; dirty(); }
        int state = stateHash();
        if (texture < 0 || state != drawnState) {
            drawImage(px, py);
            drawnState = state;
        }
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glColor4f(1, 1, 1, 1);
        if (mc.theWorld == null && backdropTexture >= 0) {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, backdropTexture);
            Gui.drawModalRectWithCustomSizedTexture(0, 0, 0, 0, width, height, width, height);
        }
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        Gui.drawModalRectWithCustomSizedTexture(Math.round(left), Math.round(top), 0, 0,
            Math.round(W * scale), Math.round(H * scale), W * scale, H * scale);
    }

    private void drawImage(int mx, int my) {
        BufferedImage image = new BufferedImage(W * SS, H * SS, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.scale(SS, SS);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setPaint(new GradientPaint(0, 0, new Color(26, 36, 48), W, H, new Color(13, 21, 29)));
        g.fill(new RoundRectangle2D.Float(0, 0, W - 1, H - 1, 24, 24));
        g.setColor(new Color(91, 121, 151, 100));
        g.draw(new RoundRectangle2D.Float(0.5F, 0.5F, W - 2, H - 2, 24, 24));
        g.setColor(new Color(24, 36, 50));
        g.fillRoundRect(1, 1, 190, H - 2, 24, 24);
        g.fillRect(178, 1, 14, H - 2);
        g.setColor(new Color(LINE, true));
        g.drawLine(191, 1, 191, H - 2);
        text(g, "AETHER", 36, 47, TITLE, WHITE);
        text(g, "CLIENT SETTINGS", 37, 67, SMALL, MUTED);
        g.setColor(new Color(50, 69, 88));
        g.fillRoundRect(20, 103, 151, 38, 10, 10);
        text(g, "MODULES", 39, 127, BOLD, WHITE);
        text(g, "Search", 25, 178, SMALL, MUTED);
        g.setColor(new Color(31, 45, 60));
        g.fillRoundRect(19, 187, 153, 35, 9, 9);
        g.setColor(new Color(searchFocused ? BLUE : LINE, true));
        g.drawRoundRect(19, 187, 153, 35, 9, 9);
        text(g, search.isEmpty() ? "Filter modules..." : fit(g, search, 134, REGULAR),
            29, 210, REGULAR, search.isEmpty() ? MUTED : WHITE);
        text(g, "CATEGORIES", 22, 245, SMALL, MUTED);
        drawSidebarCategories(g);
        text(g, available.size() + " modules", 22, 543, SMALL, MUTED);

        if (selected == null) drawCards(g, mx, my);
        else drawSettings(g, mx, my);
        g.dispose();
        if (texture >= 0) TextureUtil.deleteTexture(texture);
        texture = GL11.glGenTextures();
        TextureUtil.uploadTextureImage(texture, image);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
    }

    private void drawCards(Graphics2D g, int mx, int my) {
        text(g, "Mods", 215, 43, TITLE, WHITE);
        text(g, "Browse and configure Aether modules", 216, 66, SMALL, MUTED);
        text(g, "×", 963, 39, TITLE, MUTED);
        int x = 215;
        tab(g, "All", category == null, x, 100, 38);
        x += 48;
        for (ModuleCategory tab : tabs) {
            String label = label(tab);
            int w = tabWidth(label);
            if (x + w > 975) break;
            tab(g, label, category == tab, x, 100, w);
            x += w + 7;
        }
        g.setColor(new Color(LINE, true));
        g.drawLine(215, 127, 970, 127);
        List<AbstractModule> modules = visible();
        int rows = Math.max(0, (modules.size() + COLS - 1) / COLS - 4);
        scroll = Math.max(0, Math.min(scroll, rows));
        for (int i = scroll * COLS; i < modules.size(); i++) {
            int slot = i - scroll * COLS;
            int row = slot / COLS;
            if (row >= 4) break;
            int cx = CARD_X + (slot % COLS) * (CARD_W + CARD_GAP);
            int cy = CARD_Y + row * (CARD_H + ROW_GAP);
            boolean hover = i == hoveredCard;
            g.setColor(new Color(hover ? 47 : 37, hover ? 63 : 50, hover ? 78 : 63));
            g.fillRoundRect(cx, cy, CARD_W, CARD_H, 15, 15);
            g.setColor(new Color(hover ? BLUE : LINE, true));
            g.drawRoundRect(cx, cy, CARD_W, CARD_H, 15, 15);
            AbstractModule module = modules.get(i);
            icon(g, module, cx + CARD_W / 2, cy + 26);
            textCentered(g, fit(g, module.metadata().name(), CARD_W - 12, SMALL),
                cx + CARD_W / 2, cy + 60, SMALL, WHITE);
            g.setColor(new Color(module.isEnabled() ? BLUE : 0xFF394452, true));
            g.fillRoundRect(cx + 1, cy + CARD_H - 21, CARD_W - 2, 20, 10, 10);
            g.fillRect(cx + 1, cy + CARD_H - 21, CARD_W - 2, 8);
            textCentered(g, module.isEnabled() ? "Enabled" : "Disabled",
                cx + CARD_W / 2, cy + CARD_H - 7, SMALL, WHITE);
        }
        if (modules.isEmpty()) text(g, "No modules match your search", 235, 205, REGULAR, MUTED);
        if (rows > 0) {
            g.setColor(new Color(62, 82, 100));
            g.fillRoundRect(974, CARD_Y, 5, 392, 5, 5);
            g.setColor(new Color(BLUE, true));
            int thumb = Math.max(36, 392 * 4 / (rows + 4));
            g.fillRoundRect(974, CARD_Y + (392 - thumb) * scroll / rows, 5, thumb, 5, 5);
        }
    }

    private void drawSettings(Graphics2D g, int mx, int my) {
        text(g, "‹", 215, 43, TITLE, MUTED);
        text(g, fit(g, selected.metadata().name(), 530, TITLE), 245, 43, TITLE, WHITE);
        text(g, fit(g, selected.metadata().description(), 680, SMALL), 245, 65, SMALL, MUTED);
        text(g, "×", 963, 39, TITLE, MUTED);
        g.setColor(new Color(selected.isEnabled() ? BLUE : 0xFF364450, true));
        g.fillRoundRect(833, 25, 115, 32, 11, 11);
        textCentered(g, selected.isEnabled() ? "Enabled" : "Disabled", 890, 47, SMALL, WHITE);
        g.setColor(new Color(LINE, true));
        g.drawLine(215, 88, 970, 88);
        List<Setting<?>> settings = selected.settings();
        int max = Math.max(0, settings.size() - 7);
        scroll = Math.max(0, Math.min(scroll, max));
        for (int i = scroll; i < settings.size() && i < scroll + 7; i++) {
            Setting<?> setting = settings.get(i);
            int y = SETTINGS_Y + (i - scroll) * ROW_H;
            g.setColor(new Color(33, 47, 61));
            g.fillRoundRect(SETTINGS_X, y, SETTINGS_W, ROW_H - 6, 10, 10);
            text(g, fit(g, setting.label(), 285, BOLD), SETTINGS_X + 16, y + 21, BOLD, WHITE);
            if (setting.description() != null) {
                text(g, fit(g, setting.description(), 420, SMALL), SETTINGS_X + 16, y + 39, SMALL, MUTED);
            }
            drawControl(g, setting, y);
        }
        if (max > 0) {
            g.setColor(new Color(61, 80, 99));
            g.fillRoundRect(974, SETTINGS_Y, 5, 371, 5, 5);
            g.setColor(new Color(BLUE, true));
            g.fillRoundRect(974, SETTINGS_Y + (371 - 40) * scroll / max, 5, 40, 5, 5);
        }
        if (expanded != null) drawChoices(g);
        text(g, "Changes save automatically", 220, 548, SMALL, MUTED);
    }

    private void drawSidebarCategories(Graphics2D g) {
        int step = sidebarStep();
        int row = 0;
        for (int index = -1; index < tabs.size(); index++) {
            ModuleCategory item = index < 0 ? null : tabs.get(index);
            int y = 254 + row++ * step;
            boolean active = category == item;
            if (active) {
                g.setColor(new Color(35, 80, 119));
                g.fillRoundRect(19, y, 153, step - 2, 7, 7);
            }
            String name = item == null ? "All modules" : label(item);
            text(g, name, 30, y + Math.min(15, step - 4), SMALL, active ? WHITE : MUTED);
            int count = 0;
            for (AbstractModule module : available) {
                if (item == null || module.metadata().category() == item) count++;
            }
            String number = String.valueOf(count);
            g.setFont(SMALL);
            text(g, number, 162 - g.getFontMetrics().stringWidth(number),
                y + Math.min(15, step - 4), SMALL, MUTED);
        }
    }

    private int sidebarStep() {
        return Math.min(23, Math.max(17, 276 / Math.max(1, tabs.size() + 1)));
    }

    private void drawControl(Graphics2D g, Setting<?> setting, int y) {
        int x = 702;
        if (setting.type() == Setting.SettingType.BOOLEAN) {
            boolean on = Boolean.TRUE.equals(setting.value());
            g.setColor(new Color(on ? BLUE : 0xFF44505D, true));
            g.fillRoundRect(903, y + 12, 46, 24, 24, 24);
            g.setColor(Color.WHITE);
            g.fillOval(on ? 926 : 906, y + 15, 18, 18);
        } else if (setting.type() == Setting.SettingType.NUMBER && setting.range() != null) {
            Range range = setting.range();
            int value = ((Number) setting.value()).intValue();
            float t = (value - range.min) / (float) Math.max(1, range.max - range.min);
            g.setColor(new Color(70, 85, 101));
            g.fillRoundRect(x, y + 22, 181, 5, 5, 5);
            g.setColor(new Color(BLUE, true));
            g.fillRoundRect(x, y + 22, Math.max(5, Math.round(181 * t)), 5, 5, 5);
            g.fillOval(x + Math.round(181 * t) - 6, y + 17, 15, 15);
            text(g, String.valueOf(value), 901, y + 29, SMALL, WHITE);
        } else {
            g.setColor(new Color(21, 34, 47));
            g.fillRoundRect(x, y + 8, 247, 33, 9, 9);
            g.setColor(new Color(expanded == setting || editing == setting ? BLUE : LINE, true));
            g.drawRoundRect(x, y + 8, 247, 33, 9, 9);
            String value = editing == setting ? editText : String.valueOf(setting.value());
            if (setting.type() == Setting.SettingType.COLOR && editing != setting) {
                value = String.format(Locale.ROOT, "#%08X", (Integer) setting.value());
                g.setColor(new Color((Integer) setting.value(), true));
                g.fillRoundRect(x + 7, y + 15, 18, 18, 5, 5);
            }
            if (setting.type() == Setting.SettingType.KEYBIND) {
                value = waitingForKey && editing == setting ? "Press a key..."
                    : Keyboard.getKeyName(((Number) setting.value()).intValue());
            }
            text(g, fit(g, value, 207, SMALL), x + 32, y + 29, SMALL, WHITE);
            if (setting.type() == Setting.SettingType.CHOICE) text(g, "⌄", 927, y + 29, REGULAR, MUTED);
        }
    }

    private void drawChoices(Graphics2D g) {
        if (expanded.choices() == null) return;
        int index = selected.settings().indexOf(expanded) - scroll;
        if (index < 0 || index >= 7) return;
        int x = 702, y = SETTINGS_Y + index * ROW_H + 42;
        int h = expanded.choices().size() * 29 + 8;
        if (y + h > 522) y = SETTINGS_Y + index * ROW_H - h + 8;
        g.setColor(new Color(18, 31, 44));
        g.fillRoundRect(x, y, 247, h, 10, 10);
        g.setColor(new Color(BLUE, true));
        g.drawRoundRect(x, y, 247, h, 10, 10);
        for (int i = 0; i < expanded.choices().size(); i++) {
            String choice = expanded.choices().get(i);
            if (choice.equals(expanded.value())) {
                g.setColor(new Color(37, 93, 141));
                g.fillRoundRect(x + 4, y + 4 + i * 29, 239, 27, 6, 6);
            }
            text(g, fit(g, choice, 225, SMALL), x + 12, y + 23 + i * 29, SMALL, WHITE);
        }
    }

    private void tab(Graphics2D g, String label, boolean active, int x, int y, int w) {
        if (active) {
            g.setColor(new Color(BLUE, true));
            g.fillRoundRect(x, y + 23, w, 3, 3, 3);
        }
        text(g, label, x + 5, y + 17, SMALL, active ? WHITE : MUTED);
    }

    private void icon(Graphics2D g, AbstractModule module, int x, int y) {
        String name = module.metadata().name().toLowerCase(Locale.ROOT);
        g.setColor(new Color(210, 230, 255));
        g.setStroke(new BasicStroke(2F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        if (name.contains("fps") || name.contains("speed")) {
            g.drawArc(x - 13, y - 10, 26, 26, 0, 180);
            g.drawLine(x, y + 2, x + 8, y - 7);
        } else if (name.contains("crosshair") || name.contains("hit")) {
            g.drawOval(x - 9, y - 9, 18, 18);
            g.drawLine(x - 15, y, x - 5, y);
            g.drawLine(x + 5, y, x + 15, y);
            g.drawLine(x, y - 15, x, y - 5);
            g.drawLine(x, y + 5, x, y + 15);
        } else if (name.contains("clock") || name.contains("time")) {
            g.drawOval(x - 12, y - 12, 24, 24);
            g.drawLine(x, y, x, y - 8);
            g.drawLine(x, y, x + 6, y + 4);
        } else if (name.contains("cape")) {
            g.drawPolygon(new int[]{x - 10, x + 10, x + 7, x, x - 7},
                new int[]{y - 11, y - 11, y + 12, y + 16, y + 12}, 5);
        } else if (name.contains("glass") || name.contains("water") || name.contains("texture")) {
            for (int offset = -6; offset <= 6; offset += 6) {
                g.drawPolygon(new int[]{x - 12, x, x + 12, x},
                    new int[]{y + offset - 5, y + offset - 11, y + offset - 5, y + offset + 1}, 4);
            }
        } else if (name.contains("block") || name.contains("item") || name.contains("chunk")) {
            g.drawPolygon(new int[]{x, x + 12, x, x - 12},
                new int[]{y - 12, y - 5, y + 2, y - 5}, 4);
            g.drawLine(x - 12, y - 5, x - 12, y + 10);
            g.drawLine(x + 12, y - 5, x + 12, y + 10);
            g.drawLine(x, y + 2, x, y + 17);
            g.drawLine(x - 12, y + 10, x, y + 17);
            g.drawLine(x + 12, y + 10, x, y + 17);
        } else if (name.contains("sky") || name.contains("bright") || name.contains("day")) {
            g.drawOval(x - 7, y - 7, 14, 14);
            for (int a = 0; a < 8; a++) {
                double rad = a * Math.PI / 4.0;
                g.drawLine(x + (int)(10 * Math.cos(rad)), y + (int)(10 * Math.sin(rad)),
                    x + (int)(15 * Math.cos(rad)), y + (int)(15 * Math.sin(rad)));
            }
        } else if (name.contains("glint") || name.contains("effect") || name.contains("particle")) {
            g.drawLine(x, y - 14, x, y + 14);
            g.drawLine(x - 12, y, x + 12, y);
            g.drawLine(x - 5, y - 5, x + 5, y + 5);
            g.drawLine(x + 5, y - 5, x - 5, y + 5);
        } else if (name.contains("fire")) {
            g.drawArc(x - 9, y - 13, 18, 28, 180, 180);
            g.drawArc(x - 3, y - 5, 8, 15, 180, 180);
        } else if (name.contains("blur") || name.contains("animation")) {
            g.drawLine(x - 14, y - 8, x + 4, y - 8);
            g.drawLine(x - 14, y, x + 4, y);
            g.drawLine(x - 14, y + 8, x + 4, y + 8);
            g.drawPolygon(new int[]{x + 3, x + 14, x + 3}, new int[]{y - 12, y, y + 12}, 3);
        } else if (name.contains("tag")) {
            g.drawPolygon(new int[]{x - 14, x + 5, x + 14, x + 5, x - 14},
                new int[]{y - 10, y - 10, y, y + 10, y + 10}, 5);
            g.drawOval(x - 8, y - 2, 4, 4);
        } else if (name.contains("zoom")) {
            g.drawOval(x - 12, y - 12, 19, 19);
            g.drawLine(x + 4, y + 4, x + 14, y + 14);
        } else if (name.contains("sound")) {
            g.drawPolygon(new int[]{x - 13, x - 6, x + 3, x + 3, x - 6, x - 13},
                new int[]{y - 5, y - 5, y - 12, y + 12, y + 5, y + 5}, 6);
            g.drawArc(x - 4, y - 12, 24, 24, -55, 110);
        } else if (name.contains("armor") || name.contains("sprint") || name.contains("sneak")) {
            g.drawPolygon(new int[]{x - 11, x, x + 11, x + 9, x, x - 9},
                new int[]{y - 11, y - 15, y - 11, y + 6, y + 15, y + 6}, 6);
            g.drawLine(x - 4, y, x, y + 4);
            g.drawLine(x, y + 4, x + 6, y - 5);
        } else if (module.metadata().category() == ModuleCategory.PERFORMANCE) {
            g.drawRoundRect(x - 10, y - 10, 20, 20, 3, 3);
            g.drawRect(x - 5, y - 5, 10, 10);
            for (int d = -6; d <= 6; d += 12) {
                g.drawLine(x + d, y - 14, x + d, y - 10);
                g.drawLine(x + d, y + 10, x + d, y + 14);
            }
        } else if (module.metadata().category() == ModuleCategory.HUD
            || module.metadata().category() == ModuleCategory.INTERFACE) {
            g.drawRoundRect(x - 13, y - 11, 26, 22, 3, 3);
            g.drawLine(x - 13, y - 4, x + 13, y - 4);
            g.drawLine(x - 3, y - 4, x - 3, y + 11);
        } else {
            g.drawRoundRect(x - 12, y - 10, 24, 20, 7, 7);
            g.drawLine(x - 6, y - 3, x + 6, y - 3);
            g.drawLine(x - 6, y + 4, x + 6, y + 4);
        }
    }

    private static void text(Graphics2D g, String value, int x, int baseline, Font font, int argb) {
        g.setFont(font);
        g.setColor(new Color(argb, true));
        g.drawString(value == null ? "" : value, x, baseline);
    }

    private static void textCentered(Graphics2D g, String value, int center, int baseline,
                                     Font font, int argb) {
        g.setFont(font);
        text(g, value, center - g.getFontMetrics().stringWidth(value) / 2, baseline, font, argb);
    }

    private static String fit(Graphics2D g, String value, int max, Font font) {
        if (value == null) return "";
        g.setFont(font);
        if (g.getFontMetrics().stringWidth(value) <= max) return value;
        while (!value.isEmpty() && g.getFontMetrics().stringWidth(value + "…") > max) {
            value = value.substring(0, value.length() - 1);
        }
        return value + "…";
    }

    private static String label(ModuleCategory category) {
        String name = category.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    private static int tabWidth(String label) {
        int textWidth = (int) Math.ceil(SMALL.getStringBounds(label,
            new FontRenderContext(null, true, true)).getWidth());
        return Math.min(118, Math.max(57, textWidth + 18));
    }

    private List<AbstractModule> visible() {
        List<AbstractModule> result = new ArrayList<AbstractModule>();
        String query = search.toLowerCase(Locale.ROOT).trim();
        for (AbstractModule module : available) {
            if (category != null && module.metadata().category() != category) continue;
            if (!query.isEmpty() && !module.metadata().name().toLowerCase(Locale.ROOT).contains(query)
                && !module.metadata().description().toLowerCase(Locale.ROOT).contains(query)) continue;
            result.add(module);
        }
        return result;
    }

    private int cardAt(int x, int y) {
        if (selected != null || x < CARD_X || y < CARD_Y) return -1;
        int col = (x - CARD_X) / (CARD_W + CARD_GAP);
        int row = (y - CARD_Y) / (CARD_H + ROW_GAP);
        if (col >= COLS || row >= 4 || x - CARD_X - col * (CARD_W + CARD_GAP) >= CARD_W
            || y - CARD_Y - row * (CARD_H + ROW_GAP) >= CARD_H) return -1;
        int index = (row + scroll) * COLS + col;
        return index < visible().size() ? index : -1;
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) {
        if (button != 0) return;
        int x = (int) ((mouseX - left) / scale), y = (int) ((mouseY - top) / scale);
        if (x < 0 || x >= W || y < 0 || y >= H || x > 955 && y < 69) {
            if (x > 955 && y < 69) mc.displayGuiScreen(parent);
            return;
        }
        searchFocused = x >= 19 && x <= 172 && y >= 187 && y <= 222;
        if (x >= 19 && x <= 172 && y >= 254 && y < 254 + (tabs.size() + 1) * sidebarStep()) {
            int row = (y - 254) / sidebarStep();
            category = row == 0 ? null : tabs.get(row - 1);
            selected = null;
            expanded = null;
            scroll = 0;
            dirty();
            return;
        }
        if (selected == null) {
            if (y >= 96 && y <= 128 && x >= 215) {
                int tx = 215;
                if (x < tx + 38) category = null;
                else {
                    tx += 48;
                    for (ModuleCategory tab : tabs) {
                        int w = tabWidth(label(tab));
                        if (tx + w > 975) break;
                        if (x >= tx && x <= tx + w) { category = tab; break; }
                        tx += w + 7;
                    }
                }
                scroll = 0;
            } else {
                int index = cardAt(x, y);
                if (index >= 0) {
                    AbstractModule module = visible().get(index);
                    int rowY = CARD_Y + ((index - scroll * COLS) / COLS) * (CARD_H + ROW_GAP);
                    if (y >= rowY + CARD_H - 21) module.toggle();
                    else if (module instanceof dev.aether.module.impl.graphics.CapeModule) {
                        mc.displayGuiScreen(new GuiAetherCosmetics(this));
                        return;
                    }
                    else { selected = module; scroll = 0; searchFocused = false; }
                }
            }
        } else {
            if (x < 241 && y < 70) { selected = null; scroll = 0; expanded = null; }
            else if (x >= 833 && x <= 948 && y >= 25 && y <= 57) selected.toggle();
            else if (expanded != null && chooseAt(x, y)) { /* selection handled */ }
            else if (x >= 702 && x <= 949 && y >= SETTINGS_Y) {
                int row = (y - SETTINGS_Y) / ROW_H;
                if (row >= 0 && row < 7) {
                    int index = scroll + row;
                    if (index < selected.settings().size()) {
                        Setting<?> setting = selected.settings().get(index);
                        int rowY = SETTINGS_Y + row * ROW_H;
                        if (y <= rowY + ROW_H - 6) activate(setting, x, y, rowY);
                    }
                }
            } else expanded = null;
        }
        dirty();
    }

    private boolean chooseAt(int x, int y) {
        if (expanded == null || expanded.choices() == null) return false;
        int row = selected.settings().indexOf(expanded) - scroll;
        if (row < 0 || row >= 7) { expanded = null; return false; }
        int sy = SETTINGS_Y + row * ROW_H + 42;
        int h = expanded.choices().size() * 29 + 8;
        if (sy + h > 522) sy = SETTINGS_Y + row * ROW_H - h + 8;
        if (x < 702 || x > 949 || y < sy || y >= sy + h) { expanded = null; return false; }
        int choice = (y - sy - 4) / 29;
        if (choice >= 0 && choice < expanded.choices().size()) set(expanded, expanded.choices().get(choice));
        expanded = null;
        return true;
    }

    private void activate(Setting<?> setting, int x, int y, int rowY) {
        switch (setting.type()) {
            case BOOLEAN: set(setting, !Boolean.TRUE.equals(setting.value())); break;
            case NUMBER:
                dragging = setting;
                slide(setting, x);
                break;
            case CHOICE: expanded = expanded == setting ? null : setting; break;
            case TEXT:
            case COLOR:
                editing = setting;
                editText = setting.type() == Setting.SettingType.COLOR
                    ? String.format(Locale.ROOT, "%08X", (Integer) setting.value())
                    : String.valueOf(setting.value());
                break;
            case KEYBIND: editing = setting; waitingForKey = true; break;
            default: break;
        }
    }

    private void slide(Setting<?> setting, int x) {
        Range range = setting.range();
        if (range == null) return;
        float ratio = Math.max(0F, Math.min(1F, (x - 702) / 181F));
        set(setting, Math.round(range.min + ratio * (range.max - range.min)));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void set(Setting setting, Object value) {
        setting.setValue(value);
        FabricModuleConfig.changed();
    }

    @Override
    protected void mouseClickMove(int mouseX, int mouseY, int button, long elapsedTime) {
        if (button == 0 && dragging != null) {
            slide(dragging, (int) ((mouseX - left) / scale));
            dirty();
        }
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int state) {
        dragging = null;
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            int max = selected == null ? Math.max(0, (visible().size() + COLS - 1) / COLS - 4)
                : Math.max(0, selected.settings().size() - 7);
            scroll = Math.max(0, Math.min(max, scroll + (wheel < 0 ? 1 : -1)));
            expanded = null;
            dirty();
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (waitingForKey && editing != null) {
            set(editing, keyCode == Keyboard.KEY_ESCAPE ? Keyboard.KEY_NONE : keyCode);
            editing = null;
            waitingForKey = false;
            dirty();
            return;
        }
        if (keyCode == Keyboard.KEY_ESCAPE) {
            if (expanded != null) expanded = null;
            else if (editing != null) editing = null;
            else if (selected != null) { selected = null; scroll = 0; }
            else mc.displayGuiScreen(parent);
            dirty();
            return;
        }
        if (keyCode == Keyboard.KEY_F && isCtrlKeyDown()) searchFocused = true;
        if (editing != null) {
            if (keyCode == Keyboard.KEY_RETURN) {
                try {
                    if (editing.type() == Setting.SettingType.COLOR) {
                        set(editing, (int) Long.parseLong(editText.replace("#", ""), 16));
                    } else set(editing, editText);
                } catch (NumberFormatException ignored) { /* keep old color */ }
                editing = null;
            } else if (keyCode == Keyboard.KEY_BACK && !editText.isEmpty()) {
                editText = editText.substring(0, editText.length() - 1);
            } else if (isAllowedCharacter(typedChar) && editText.length() < 80) editText += typedChar;
        } else if (searchFocused) {
            if (keyCode == Keyboard.KEY_BACK && !search.isEmpty()) search = search.substring(0, search.length() - 1);
            else if (isAllowedCharacter(typedChar) && search.length() < 60 && !isCtrlKeyDown()) search += typedChar;
            scroll = 0;
        }
        dirty();
    }

    private static boolean isAllowedCharacter(char c) { return c >= 32 && c != 127; }

    private int stateHash() {
        int hash = 1;
        for (AbstractModule module : available) hash = 31 * hash + (module.isEnabled() ? 1 : 0);
        hash = 31 * hash + search.hashCode();
        hash = 31 * hash + scroll;
        hash = 31 * hash + (category == null ? 0 : category.ordinal());
        hash = 31 * hash + (selected == null ? 0 : selected.hashCode());
        hash = 31 * hash + editText.hashCode();
        hash = 31 * hash + (expanded == null ? 0 : expanded.hashCode());
        if (selected != null) for (Setting<?> setting : selected.settings())
            hash = 31 * hash + (setting.value() == null ? 0 : setting.value().hashCode());
        return hash;
    }

    private void dirty() { drawnState = Integer.MIN_VALUE; }

    /** Lets the isolated UI probe exercise the same mouse hitboxes as a player. */
    public void probeClick(int designX, int designY) {
        if (System.getenv("AETHER_PROBE") == null) return;
        mouseClicked(Math.round(left + designX * scale), Math.round(top + designY * scale), 0);
    }

    @Override
    public void onGuiClosed() {
        if (texture >= 0) TextureUtil.deleteTexture(texture);
        texture = -1;
        if (backdropTexture >= 0) TextureUtil.deleteTexture(backdropTexture);
        backdropTexture = -1;
    }

    @Override
    public boolean doesGuiPauseGame() { return false; }
}
