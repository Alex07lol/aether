package dev.aether.forge189;

import dev.aether.AetherClient;
import dev.aether.forge189.font.AetherFontManager;
import dev.aether.forge189.font.GlyphPageFontRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMultiplayer;
import net.minecraft.client.gui.GuiOptions;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiScreenResourcePacks;
import net.minecraft.client.gui.GuiSelectWorld;
import net.minecraft.client.settings.GameSettings;
import org.lwjgl.opengl.GL11;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * The Aether title screen, laid out like a modern client menu.
 * <p>
 * Structure, top to bottom: a full-screen background with a dark scrim, the AETHER
 * wordmark and version line at the top left, a profile chip at the top right, one wide
 * vertical stack of play buttons on the left (Singleplayer, Multiplayer, Mods), a row of
 * small utility buttons at the bottom left, and a thin footer line at the bottom right.
 * The layout is computed from the screen size every frame, so it holds together at any
 * window size or GUI scale.
 */
public final class AetherMainMenuScreen extends GuiScreen implements dev.aether.gui.core.AetherUiScreen {
    private static final int KEY_ESCAPE = 1;
    private static final AetherFontManager fontManager = AetherFontManager.instance();

    private final AetherClient client;
    private final List<AetherButton> buttons = new ArrayList<AetherButton>();

    public AetherMainMenuScreen(AetherClient client) {
        this.client = client;
    }

    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        render(mouseX, mouseY);
    }

    protected void mouseClicked(int mouseX, int mouseY, int clickedButton) throws IOException {
        click(mouseX, mouseY, clickedButton);
    }

    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        if (keyCode == KEY_ESCAPE) {
            return;
        }
        if (typedChar == 'm' || typedChar == 'M') {
            dev.aether.gui.AetherGui.open(client, dev.aether.ui.GuiSection.MODULES);
        }
    }

    public boolean doesGuiPauseGame() {
        return false;
    }

    /* ── layout ─────────────────────────────────────────────────────────── */

    private void render(int mouseX, int mouseY) {
        AetherUi.syncTheme();
        int width = Mc189Compat.screenWidth(this);
        int height = Mc189Compat.screenHeight(this);
        Object font = Mc189Compat.screenFontRenderer(this);
        Object smoothFont = fontManager.uiFont();
        if (smoothFont != null) {
            font = smoothFont;
        }
        buttons.clear();

        drawBackground(width, height);
        drawBrand(font, width, height);
        drawProfileChip(font, width);
        addPlayButtons(width, height);
        addUtilityButtons(width, height);
        drawButtons(font, mouseX, mouseY);
        drawFooter(font, width, height);
    }

    private void drawBackground(int width, int height) {
        // Background art, then a vertical scrim so the left column stays readable.
        Mc189Compat.drawTexture("background.png", 0, 0, width, height);
        int steps = 24;
        for (int i = 0; i < steps; i++) {
            int top = i * height / steps;
            int bottom = (i + 1) * height / steps + 1;
            float t = (float) i / steps;
            int alpha = (int) (0x66 + (0x2E - 0x66) * t);
            int base = AetherUi.lerpColor(0x0A0C12, 0x05070A, t);
            Mc189Compat.drawRect(0, top, width, bottom, (alpha << 24) | (base & 0x00FFFFFF));
        }
        // Left column shade behind the wordmark and play buttons.
        int shadeW = Math.min(width, Math.max(280, width * 2 / 5));
        int shadeSteps = 12;
        for (int i = 0; i < shadeSteps; i++) {
            int left = i * shadeW / shadeSteps;
            int right = (i + 1) * shadeW / shadeSteps + 1;
            int alpha = (int) (0x7A - 0x70 * (i / (float) shadeSteps));
            Mc189Compat.drawRect(left, 0, right, height, (alpha << 24));
        }
        // Accent hairline down the right edge of that column.
        Mc189Compat.drawRect(shadeW - 1, 0, shadeW, height,
            AetherUi.withAlpha(AetherUi.ACCENT, 0x22));
    }

    private void drawBrand(Object font, int width, int height) {
        int left = margin(width);
        int top = margin(height) + 2;

        // Accent bar above the wordmark.
        AetherUi.drawRect(left, top, left + 3, top + 26, AetherUi.ACCENT);

        int wordX = left + 12;
        int wordY = top - 2;
        drawScaled(font, "AETHER", wordX, wordY, 2.0F, AetherUi.TEXT_PRIMARY);

        AetherUi.text(font, "1.8.9  ·  FABRIC", wordX + 1, wordY + 26, AetherUi.TEXT_DISABLED);
    }

    private void drawProfileChip(Object font, int width) {
        String name = playerName();
        int chipW = 150;
        int chipH = 28;
        int x = width - margin(width) - chipW;
        int y = margin(width) - 4;

        AetherUi.drawRoundRect(x, y, x + chipW, y + chipH, 8, AetherUi.withAlpha(AetherUi.CARD, 0xCC));
        AetherUi.outline(x, y, x + chipW, y + chipH, AetherUi.withAlpha(AetherUi.PANEL_EDGE, 0x22));
        AetherUi.drawRect(x, y + 6, x + 2, y + chipH - 6, AetherUi.ACCENT);

        AetherUi.avatar(font, x + 6, y + 2, name);
        int nameX = x + 36;
        int nameY = y + 6;
        AetherUi.text(font, trim(font, name, chipW - 74), nameX, nameY, AetherUi.TEXT_PRIMARY);
        AetherUi.text(font, "Offline profile", nameX, nameY + 11, AetherUi.TEXT_DISABLED);

        // Small gear at the chip's right edge.
        int gearX = x + chipW - 20;
        AetherUi.drawClientIcon(gearX, y + 8, AetherUi.TEXT_SECONDARY);
    }

    private void addPlayButtons(int width, int height) {
        int bw = Math.min(260, Math.max(180, width / 4));
        int bh = 36;
        int gap = 10;
        int left = margin(width) + 4;
        int top = Math.max(120, height / 2 - 70);

        addPlayButton("Singleplayer", left, top, bw, bh, new ScreenAction() {
            public void run() {
                Mc189Compat.displayGuiScreen(new GuiSelectWorld(AetherMainMenuScreen.this));
            }
        });
        addPlayButton("Multiplayer", left, top + bh + gap, bw, bh, new ScreenAction() {
            public void run() {
                Mc189Compat.displayGuiScreen(new GuiMultiplayer(AetherMainMenuScreen.this));
            }
        });
        addPlayButton("Mods", left, top + (bh + gap) * 2, bw, bh, new ScreenAction() {
            public void run() {
                Mc189Compat.displayGuiScreen(dev.aether.gui.AetherGui.modules(client));
            }
        });
    }

    private void addUtilityButtons(int width, int height) {
        int size = 30;
        int gap = 8;
        int left = margin(width) + 4;
        int top = height - margin(height) - size - 22;

        addIconButton("mod_menu", "icon/main_mod_menu.png", left, top, size, new ScreenAction() {
            public void run() {
                Mc189Compat.displayGuiScreen(dev.aether.gui.AetherGui.modules(client));
            }
        });
        addIconButton("resource_packs", "icon/main_resource_pack.png", left + size + gap, top, size, new ScreenAction() {
            public void run() {
                Mc189Compat.displayGuiScreen(new GuiScreenResourcePacks(AetherMainMenuScreen.this));
            }
        });
        addIconButton("settings", "icon/main_settings.png", left + (size + gap) * 2, top, size, new ScreenAction() {
            public void run() {
                openSettings();
            }
        });
        addIconButton("quit", "icon/main_quit.png", left + (size + gap) * 3, top, size, new ScreenAction() {
            public void run() {
                Mc189Compat.shutdown();
            }
        });
    }

    /* ── drawing ────────────────────────────────────────────────────────── */

    private void drawButtons(Object font, int mouseX, int mouseY) {
        for (AetherButton button : buttons) {
            if (button.label().startsWith("__icon__:")) {
                drawIconButton(font, button, mouseX, mouseY);
            } else {
                drawPlayButton(font, button, mouseX, mouseY);
            }
        }
    }

    private void drawPlayButton(Object font, AetherButton button, int mouseX, int mouseY) {
        boolean hover = button.contains(mouseX, mouseY);
        int r = 8;
        int x = button.x();
        int y = button.y();
        int right = x + button.width();
        int bottom = y + button.height();

        // Shadow + body.
        AetherUi.drawRoundRect(x, y + 1, right, bottom + 1, r, AetherUi.withAlpha(AetherUi.SHADOW, 0x3A));
        int fill = hover ? AetherUi.withAlpha(AetherUi.CARD_HOVER, 0xE6) : AetherUi.withAlpha(AetherUi.CARD, 0xCC);
        AetherUi.drawRoundRect(x, y, right, bottom, r, fill);
        // Accent bar on the left edge; grows on hover.
        AetherUi.drawRect(x, y + 4, x + 3, bottom - 4,
            hover ? AetherUi.ACCENT : AetherUi.withAlpha(AetherUi.ACCENT, 0x99));
        AetherUi.outline(x, y, right, bottom,
            hover ? AetherUi.withAlpha(AetherUi.PANEL_EDGE, 0x38) : AetherUi.withAlpha(AetherUi.PANEL_EDGE, 0x18));

        // Glyph per button.
        int gx = x + 14;
        int gy = y + (button.height() - 12) / 2;
        String id = button.label();
        if (id.equals("Singleplayer")) {
            AetherUi.drawHomeIcon(gx, gy, hover ? AetherUi.TEXT_PRIMARY : AetherUi.TEXT_SECONDARY);
        } else if (id.equals("Multiplayer")) {
            AetherUi.drawGameplayIcon(gx, gy, hover ? AetherUi.TEXT_PRIMARY : AetherUi.TEXT_SECONDARY);
        } else {
            AetherUi.drawHudIcon(gx, gy, hover ? AetherUi.TEXT_PRIMARY : AetherUi.TEXT_SECONDARY);
        }

        int textX = x + 36;
        int textY = y + (button.height() - 8) / 2;
        AetherUi.text(font, id, textX, textY, hover ? AetherUi.TEXT_PRIMARY : AetherUi.TEXT_SECONDARY);

        // Chevron on the right edge.
        AetherUi.drawChevron(right - 16, y + button.height() / 2, 1,
            hover ? AetherUi.ACCENT : AetherUi.TEXT_DISABLED);
    }

    private void drawIconButton(Object font, AetherButton button, int mouseX, int mouseY) {
        boolean hover = button.contains(mouseX, mouseY);
        int r = 8;
        int x = button.x();
        int y = button.y();
        int right = x + button.width();
        int bottom = y + button.height();

        AetherUi.drawRoundRect(x, y + 1, right, bottom + 1, r, AetherUi.withAlpha(AetherUi.SHADOW, 0x30));
        AetherUi.drawRoundRect(x, y, right, bottom, r,
            hover ? AetherUi.withAlpha(AetherUi.ACCENT, 0xDD) : AetherUi.withAlpha(AetherUi.CARD, 0xBB));
        AetherUi.outline(x, y, right, bottom,
            hover ? AetherUi.withAlpha(AetherUi.ACCENT, 0xAA) : AetherUi.withAlpha(AetherUi.PANEL_EDGE, 0x18));

        String[] parts = button.label().split(":", 3);
        String path = parts.length == 3 ? parts[2] : "icon/info.png";
        int iconSize = button.width() - 12;
        Mc189Compat.drawTexture(path, x + (button.width() - iconSize) / 2,
            y + (button.height() - iconSize) / 2, iconSize, iconSize);
    }

    private void drawFooter(Object font, int width, int height) {
        String note = "Aether Client 1.8.9  ·  Not affiliated with Mojang Studios";
        int textX = width - Mc189Compat.stringWidth(font, note) - margin(width);
        int textY = height - 22;
        AetherUi.text(font, note, textX, textY, AetherUi.TEXT_DISABLED);
    }

    /** Draws text scaled around its top-left origin, for the wordmark. */
    private void drawScaled(Object font, String text, int x, int y, float scale, int color) {
        GL11.glPushMatrix();
        GL11.glTranslatef(x, y, 0.0F);
        GL11.glScalef(scale, scale, 1.0F);
        AetherUi.text(font, text, 0, 0, color);
        GL11.glPopMatrix();
    }

    /* ── input and helpers ──────────────────────────────────────────────── */

    private void addPlayButton(String label, int x, int y, int width, int height, ScreenAction action) {
        buttons.add(new AetherButton(label, x, y, width, height, action));
    }

    private void addIconButton(String id, String iconPath, int x, int y, int size, ScreenAction action) {
        buttons.add(new AetherButton("__icon__:" + id + ":" + iconPath, x, y, size, size, action));
    }

    private void click(int mouseX, int mouseY, int clickedButton) {
        if (clickedButton != 0) {
            return;
        }
        for (AetherButton button : buttons) {
            if (button.contains(mouseX, mouseY)) {
                button.click();
                return;
            }
        }
    }

    private void openSettings() {
        Mc189Compat.displayGuiScreen(new GuiOptions(this, (GameSettings) Mc189Compat.gameSettings(Mc189Compat.minecraft())));
    }

    private String playerName() {
        try {
            return Minecraft.getMinecraft().getSession().getUsername();
        } catch (RuntimeException ignored) {
            return "Player";
        }
    }

    private static int margin(int size) {
        return Math.max(16, Math.min(28, size / 30));
    }

    private static String trim(Object font, String text, int maxWidth) {
        if (text == null) {
            return "";
        }
        if (Mc189Compat.stringWidth(font, text) <= maxWidth) {
            return text;
        }
        String suffix = "...";
        for (int i = text.length() - 1; i >= 0; i--) {
            String sub = text.substring(0, i);
            if (Mc189Compat.stringWidth(font, sub + suffix) <= maxWidth) {
                return sub + suffix;
            }
        }
        return suffix;
    }
}
