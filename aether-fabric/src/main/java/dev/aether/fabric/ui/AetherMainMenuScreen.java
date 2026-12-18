package dev.aether.fabric.ui;

import dev.aether.fabric.account.AetherAccounts;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.awt.font.TextAttribute;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import javax.imageio.ImageIO;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiMultiplayer;
import net.minecraft.client.gui.GuiOptions;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiScreenResourcePacks;
import net.minecraft.client.gui.GuiSelectWorld;
import net.minecraft.client.renderer.texture.TextureUtil;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

/**
 * Aether's title screen: the supplied mountain artwork, with the menu chrome rendered
 * as vector art and desktop-font text rather than Minecraft glyph quads.
 * <p>
 * Panels are pre-rendered with Java2D so they carry a real rounded corner, a soft drop shadow,
 * a vertical fill gradient and a hairline highlight — the same layering the reference client
 * gets from its NanoVG layer. Chrome sits on boxes measured from the reference (860 × 484) and
 * scales with the window, so proportions hold at any GUI scale.
 */
public final class AetherMainMenuScreen extends GuiScreen {

    private static final int DESIGN_W = 860;
    private static final int DESIGN_H = 484;
    /** Art is authored at twice the design size, then filtered down for clean edges. */
    private static final int SS = 2;
    /** Text is rasterized above screen resolution, then downsampled by the GPU. */
    private static final int TEXT_SS = 4;
    /** Transparent margin around the rounded panel artwork. */
    private static final int PAD = 4;

    private static final int WHITE = 0xFFF2F4F2;

    private final List<Button> buttons = new ArrayList<Button>();
    private final Map<Integer, float[]> texSizes = new HashMap<Integer, float[]>();

    private int backdropTex = -1;
    private int crestTex = -1;
    private int wordTex = -1;
    private int labelSingleTex = -1;
    private int labelMultiTex = -1;
    private int footerLeftTex = -1;
    private int footerRightTex = -1;
    private int iconModsTex = -1;
    private int iconPacksTex = -1;
    private int iconGearTex = -1;
    private int iconPersonTex = -1;
    private int iconCloseTex = -1;
    private int accountLabelTex = -1;
    private int accountPanelTex = -1;
    private int accountInputTex = -1;
    private int accountRowTex = -1;
    private int accountRowHoverTex = -1;
    private String accountLabelName;
    private String offlineName = "";
    private boolean editingOffline;
    private boolean accountOpen;
    private String accountMessage = "";
    private int accountX;
    private int accountY;
    private List<String> recentAccounts = new ArrayList<String>();
    private final Map<String, Integer> accountTextCache = new HashMap<String, Integer>();

    /* Panel art: normal and hover variants for the three control sizes. */
    private int barTex;
    private int barHoverTex;
    private int iconTex;
    private int iconHoverTex;
    private int cornerTex;
    private int cornerHoverTex;

    /** One uniform scale for all art; ox/oy centre the 860x484 design box in the window. */
    private float k = 1.0F;
    private float ox = 0.0F;
    private float oy = 0.0F;

    /* ── lifecycle ──────────────────────────────────────────────────────── */

    @Override
    public void initGui() {
        ensureArt();
        layout();
        AetherAccounts.captureLauncherSession(mc);
        offlineName = AetherAccounts.currentName(mc);
        recentAccounts = AetherAccounts.recent(mc);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        k = Math.min(width / (float) DESIGN_W, height / (float) DESIGN_H);
        ox = (width - DESIGN_W * k) / 2.0F;
        oy = (height - DESIGN_H * k) / 2.0F;
        layout();
        refreshAccountLabel();

        drawBackdrop();
        drawTex(crestTex, 372, 116);
        drawTexCentered(wordTex, 430, 206);
        drawButtons(mouseX, mouseY);
        drawIconRow(mouseX, mouseY);
        drawCornerButtons(mouseX, mouseY);
        if (accountOpen) drawAccountMenu(mouseX, mouseY);
        drawFooter();
    }

    @Override
    public void onGuiClosed() {
        for (Integer id : texSizes.keySet()) {
            TextureUtil.deleteTexture(id);
        }
        texSizes.clear();
        buttons.clear();
        backdropTex = -1;
        crestTex = -1;
        wordTex = -1;
        labelSingleTex = -1;
        labelMultiTex = -1;
        footerLeftTex = -1;
        footerRightTex = -1;
        iconModsTex = -1;
        iconPacksTex = -1;
        iconGearTex = -1;
        iconPersonTex = -1;
        iconCloseTex = -1;
        accountLabelTex = -1;
        accountPanelTex = -1;
        accountInputTex = -1;
        accountRowTex = -1;
        accountRowHoverTex = -1;
        accountLabelName = null;
        accountTextCache.clear();
        barTex = 0;
        barHoverTex = 0;
        iconTex = 0;
        iconHoverTex = 0;
        cornerTex = 0;
        cornerHoverTex = 0;
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    /* ── layout ─────────────────────────────────────────────────────────── */

    private void layout() {
        buttons.clear();
        add(305, 243, 251, 21, Kind.BAR, barTex, barHoverTex, labelSingleTex, new Runnable() {
            public void run() {
                mc.displayGuiScreen(new GuiSelectWorld(AetherMainMenuScreen.this));
            }
        });
        add(305, 271, 251, 21, Kind.BAR, barTex, barHoverTex, labelMultiTex, new Runnable() {
            public void run() {
                mc.displayGuiScreen(new GuiMultiplayer(AetherMainMenuScreen.this));
            }
        });
        add(390, 446, 21, 21, Kind.MODS, iconTex, iconHoverTex, iconModsTex, new Runnable() {
            public void run() {
                mc.displayGuiScreen(new AetherModsScreen(AetherMainMenuScreen.this));
            }
        });
        add(415, 446, 21, 21, Kind.PACKS, iconTex, iconHoverTex, iconPacksTex, new Runnable() {
            public void run() {
                mc.displayGuiScreen(new GuiScreenResourcePacks(AetherMainMenuScreen.this));
            }
        });
        add(441, 446, 21, 21, Kind.GEAR, iconTex, iconHoverTex, iconGearTex, new Runnable() {
            public void run() {
                mc.displayGuiScreen(new GuiOptions(AetherMainMenuScreen.this, mc.gameSettings));
            }
        });
        addScreen(Math.round(11 * k), Math.round(13 * k), S(23), S(23), Kind.PERSON,
            cornerTex, cornerHoverTex, iconPersonTex, new Runnable() {
                public void run() {
                    mc.displayGuiScreen(new GuiAetherCosmetics(AetherMainMenuScreen.this));
                }
            });
        addScreen(width - Math.round(34 * k), Math.round(13 * k), S(23), S(23), Kind.CLOSE,
            cornerTex, cornerHoverTex, iconCloseTex, new Runnable() {
                public void run() {
                    mc.shutdown();
                }
            });
        int accountButtonX = width - Math.round(151 * k);
        addScreen(accountButtonX, Math.round(13 * k), S(110), S(23), Kind.ACCOUNT,
            barTex, barHoverTex, accountLabelTex, new Runnable() {
                public void run() {
                    accountOpen = !accountOpen;
                    accountMessage = "";
                }
            });
        accountX = accountButtonX + S(110) - S(200);
        accountY = Math.round(43 * k);
    }

    private void add(int designX, int designY, int designW, int designH, Kind kind,
                     int panel, int panelHover, int glyph, Runnable action) {
        addScreen(X(designX), Y(designY), W(designW), H(designH), kind,
            panel, panelHover, glyph, action);
    }

    private void addScreen(int x, int y, int w, int h, Kind kind,
                           int panel, int panelHover, int glyph, Runnable action) {
        buttons.add(new Button(kind, panel, panelHover, glyph, x, y, w, h, action));
    }

    /* ── art ────────────────────────────────────────────────────────────── */

    private void ensureArt() {
        if (backdropTex != -1) {
            return;
        }
        backdropTex = upload(resourceImage("/assets/aether/menu/mountain-night.png", this::sceneImage));
        crestTex = upload(resourceImage("/assets/aether/menu/aether-emblem.png", this::crestImage));
        texSizes.put(crestTex, new float[] {116.0F, 78.0F});
        wordTex = uploadText(textImage("AETHER", 10.0F, 1.6F, 0xFFF2F4F2, Font.BOLD, 0));
        labelSingleTex = uploadText(textImage("Singleplayer", 8.0F, 0.3F, 0xFFEAF3FF, Font.PLAIN, 0));
        labelMultiTex = uploadText(textImage("Multiplayer", 8.0F, 0.3F, 0xFFEAF3FF, Font.PLAIN, 0));
        footerLeftTex = uploadText(textImage("Aether Client (0.1.0/master)", 6.0F, 0.2F, 0xFFB6BDB6, Font.PLAIN, 0));
        footerRightTex = uploadText(textImage("Copyright Mojang AB. Do not distribute!", 6.0F, 0.2F, 0xFFB6BDB6, Font.PLAIN, 0));
        iconModsTex = upload(iconImage(Kind.MODS));
        iconPacksTex = upload(iconImage(Kind.PACKS));
        iconGearTex = upload(iconImage(Kind.GEAR));
        iconPersonTex = upload(iconImage(Kind.PERSON));
        iconCloseTex = upload(iconImage(Kind.CLOSE));

        barTex = upload(panelImage(251, 21, 10.0F, false));
        barHoverTex = upload(panelImage(251, 21, 10.0F, true));
        iconTex = upload(panelImage(21, 21, 7.0F, false));
        iconHoverTex = upload(panelImage(21, 21, 7.0F, true));
        cornerTex = upload(panelImage(23, 23, 8.0F, false));
        cornerHoverTex = upload(panelImage(23, 23, 8.0F, true));
        accountPanelTex = upload(panelImage(200, 216, 10.0F, false));
        accountInputTex = upload(panelImage(180, 22, 6.0F, false));
        accountRowTex = upload(panelImage(184, 21, 7.0F, false));
        accountRowHoverTex = upload(panelImage(184, 21, 7.0F, true));
        refreshAccountLabel();
    }

    private void refreshAccountLabel() {
        String current = AetherAccounts.currentName(mc);
        if (current.equals(accountLabelName)) return;
        if (accountLabelTex > 0) {
            TextureUtil.deleteTexture(accountLabelTex);
            texSizes.remove(accountLabelTex);
        }
        accountLabelName = current;
        accountLabelTex = uploadText(textImage(current + "  v", 7.0F, 0.1F,
            0xFFEAF3FF, Font.PLAIN, 0));
    }

    private static BufferedImage resourceImage(String path, Supplier<BufferedImage> fallback) {
        try (InputStream stream = AetherMainMenuScreen.class.getResourceAsStream(path)) {
            if (stream != null) {
                BufferedImage image = ImageIO.read(stream);
                if (image != null) return image;
            }
        } catch (IOException ignored) {
            // Keep the title screen usable if an asset is missing from a development build.
        }
        return fallback.get();
    }

    /**
     * A Minecraft dusk scene: blocky terraced hills, a lake, pine silhouettes and a warm sky,
     * all built from shapes so no raster is copied. A light blur and a vignette finish it.
     */
    private BufferedImage sceneImage() {
        BufferedImage image = new BufferedImage(DESIGN_W * SS, DESIGN_H * SS, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.scale(SS, SS);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        // Sky: hazy dusk over a lake valley.
        g.setPaint(new GradientPaint(0, 0, new Color(0x7FA3B5), 0, 330, new Color(0xF4D2AC)));
        g.fillRect(0, 0, DESIGN_W, 340);
        g.setColor(new Color(255, 240, 210, 90));
        g.fill(new Ellipse2D.Float(600, 150, 90, 60));

        // Pixel clouds: flat slabs.
        slab(g, 80, 46, 160, new Color(255, 255, 255, 34));
        slab(g, 330, 24, 120, new Color(255, 255, 255, 30));
        slab(g, 620, 62, 190, new Color(255, 255, 255, 32));
        slab(g, 520, 100, 80, new Color(255, 255, 255, 22));

        // Two mountain ranges, each a solid fill down to the grass line.
        range(g, new int[] {0, 70, 150, 230, 310, 390, 470, 560, 650, 740, 800, 860},
            new int[] {214, 186, 202, 172, 190, 160, 178, 168, 188, 170, 196, 184},
            0x6E8A93, 340);
        range(g, new int[] {0, 110, 220, 330, 440, 550, 660, 770, 860},
            new int[] {268, 238, 258, 226, 250, 230, 252, 236, 256},
            0x4E6E77, 348);

        // Haze where the ranges meet the valley.
        g.setPaint(new GradientPaint(0, 268, new Color(255, 236, 214, 0), 0, 352, new Color(255, 236, 214, 70)));
        g.fillRect(0, 268, DESIGN_W, 84);

        // Valley grass, with a lighter band near the water.
        g.setColor(new Color(0x4E7C46));
        g.fillRect(0, 330, DESIGN_W, 154);
        g.setColor(new Color(0x5D8B4E));
        g.fillRect(0, 330, DESIGN_W, 34);
        g.setColor(new Color(0x33552F));
        g.fillRect(0, 452, DESIGN_W, 32);

        // Lake with a sand shore.
        Path2D lake = new Path2D.Float();
        lake.moveTo(300, 404);
        lake.curveTo(400, 372, 620, 372, 720, 400);
        lake.curveTo(800, 424, 830, 452, 846, 484);
        lake.lineTo(232, 484);
        lake.curveTo(250, 448, 272, 420, 300, 404);
        lake.closePath();
        g.setStroke(new BasicStroke(10.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(0xC8B78C));
        g.draw(lake);
        g.setPaint(new GradientPaint(0, 380, new Color(0x48748E), 0, 484, new Color(0x23405A)));
        g.fill(lake);
        g.setColor(new Color(0xBBD3DA | (55 << 24), true));
        g.fillRect(430, 424, 190, 5);
        g.fillRect(520, 452, 110, 4);

        // Blocky pines that frame the column.
        pine(g, 66, 438, 0x24472A);
        pine(g, 146, 476, 0x1E3B24);
        pine(g, 790, 430, 0x23452A);
        pine(g, 842, 470, 0x1B3521);

        // Light vignette.
        for (int i = 0; i < 48; i++) {
            g.setColor(new Color(0, 0, 0, (int) (28 * (i / 48.0F))));
            g.draw(new RoundRectangle2D.Float(-i, -i, DESIGN_W + i * 2, DESIGN_H + i * 2, i * 6, i * 6));
        }
        g.dispose();
        return image;
    }

    private void slab(Graphics2D g, int x, int y, int w, Color color) {
        g.setColor(color);
        g.fillRect(x, y, w, 10);
        g.fillRect(x + 16, y - 8, w - 48, 8);
    }

    private void range(Graphics2D g, int[] xs, int[] ys, int rgb, int baseY) {
        Path2D path = new Path2D.Float();
        path.moveTo(xs[0], baseY);
        for (int i = 0; i < xs.length; i++) {
            path.lineTo(xs[i], ys[i]);
        }
        path.lineTo(xs[xs.length - 1], baseY);
        path.closePath();
        g.setColor(new Color(rgb));
        g.fill(path);
    }

    private void pine(Graphics2D g, int cx, int baseY, int rgb) {
        g.setColor(new Color(rgb));
        g.fillRect(cx - 4, baseY - 30, 8, 30);
        int w = 18;
        for (int row = 0; row < 4; row++) {
            g.fillRect(cx - w / 2, baseY - 108 + row * 21, w, 23);
            w += 12;
        }
    }

    /** A rounded glass panel with a vertical gradient and a hairline top highlight. */
    private BufferedImage panelImage(int w, int h, float radius, boolean hover) {
        BufferedImage image = new BufferedImage((w + PAD * 2) * SS, (h + PAD * 2) * SS,
            BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.scale(SS, SS);
        g.translate(PAD, PAD);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

        // Body gradient.
        Color top = hover ? new Color(19, 91, 153, 230) : new Color(8, 39, 76, 220);
        Color bottom = hover ? new Color(7, 51, 105, 230) : new Color(3, 24, 52, 216);
        g.setPaint(new GradientPaint(0, 1, top, 0, h - 1, bottom));
        g.fill(new RoundRectangle2D.Float(0, 0, w, h, radius, radius));

        // Edge and a lit top rim.
        g.setStroke(new BasicStroke(1.0F));
        g.setColor(new Color(99, 177, 245, hover ? 200 : 120));
        g.draw(new RoundRectangle2D.Float(0.5F, 0.5F, w - 1.0F, h - 1.0F, radius, radius));
        g.setColor(new Color(195, 226, 255, hover ? 155 : 80));
        g.draw(new java.awt.geom.Line2D.Float(radius, 1.2F, w - radius, 1.2F));
        g.dispose();
        return image;
    }

    /** A peaked shield with a crescent moon, stars and waves, stroked and filled with AA. */
    private BufferedImage crestImage() {
        BufferedImage image = new BufferedImage(81 * SS, 73 * SS, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.scale(SS, SS);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setColor(new Color(WHITE, true));

        Path2D shield = new Path2D.Float();
        shield.moveTo(7.5, 17.0);
        shield.lineTo(40.5, 3.0);
        shield.lineTo(73.5, 17.0);
        shield.lineTo(73.5, 58.0);
        shield.lineTo(7.5, 58.0);
        shield.closePath();
        g.setStroke(new BasicStroke(2.2F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(shield);

        Area moon = new Area(new Ellipse2D.Float(25.0F, 21.0F, 31.0F, 31.0F));
        moon.subtract(new Area(new Ellipse2D.Float(32.5F, 16.0F, 27.0F, 27.0F)));
        g.fill(moon);

        g.setStroke(new BasicStroke(1.2F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        star(g, 56.0F, 22.0F);
        star(g, 64.0F, 37.0F);
        star(g, 51.0F, 46.0F);
        star(g, 61.0F, 13.0F);
        star(g, 47.0F, 20.0F);

        g.setStroke(new BasicStroke(1.1F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int row = 0; row < 3; row++) {
            float y = 64.5F + row * 3.0F;
            for (int seg = 0; seg < 6; seg++) {
                float x = 10.0F + seg * 11.0F;
                g.draw(new java.awt.geom.Line2D.Float(x, y, x + 6.0F, y));
            }
        }
        g.dispose();
        return image;
    }

    private void star(Graphics2D g, float cx, float cy) {
        g.draw(new java.awt.geom.Line2D.Float(cx, cy - 3.0F, cx, cy + 3.0F));
        g.draw(new java.awt.geom.Line2D.Float(cx - 3.0F, cy, cx + 3.0F, cy));
    }

    /** A letter-spaced text run in a desktop UI font, with an optional soft drop shadow. */
    private BufferedImage textImage(String text, float capHeight, float tracking,
                                    int argb, int style, int shadowArgb) {
        int pixelSize = Math.round(capHeight / 0.70F * TEXT_SS);
        Font font = uiFont(style, pixelSize);
        java.util.Map<TextAttribute, Object> attributes = new java.util.HashMap<TextAttribute, Object>();
        attributes.put(TextAttribute.TRACKING, tracking * TEXT_SS / pixelSize);
        font = font.deriveFont(attributes);
        BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D probeG = probe.createGraphics();
        probeG.setFont(font);
        FontMetrics metrics = probeG.getFontMetrics();
        int runWidth = Math.max(1, metrics.stringWidth(text));
        int height = metrics.getHeight();
        probeG.dispose();

        BufferedImage image = new BufferedImage(runWidth + 6, height + 6, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setFont(font);
        if (shadowArgb != 0) {
            g.setColor(new Color(shadowArgb, true));
            g.drawString(text, 4, 5 + metrics.getAscent());
        }
        g.setColor(new Color(argb, true));
        g.drawString(text, 3, 3 + metrics.getAscent());
        g.dispose();
        return cropToInk(image);
    }

    private static BufferedImage cropToInk(BufferedImage image) {
        int left = image.getWidth(), top = image.getHeight(), right = -1, bottom = -1;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if ((image.getRGB(x, y) >>> 24) < 16) continue;
                left = Math.min(left, x);
                top = Math.min(top, y);
                right = Math.max(right, x);
                bottom = Math.max(bottom, y);
            }
        }
        if (right < left) return image;
        int x = Math.max(0, left - 2), y = Math.max(0, top - 2);
        return image.getSubimage(x, y,
            Math.min(image.getWidth() - x, right - x + 3),
            Math.min(image.getHeight() - y, bottom - y + 3));
    }

    private BufferedImage iconImage(Kind kind) {
        BufferedImage image = new BufferedImage(22 * SS, 22 * SS, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.scale(SS, SS);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setColor(new Color(0xFFE8ECE8, true));
        float c = 11.0F;
        g.setStroke(new BasicStroke(1.7F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

        if (kind == Kind.PERSON) {
            g.fill(new Ellipse2D.Float(c - 2.4F, 5.0F, 4.8F, 4.8F));
            Path2D shoulders = new Path2D.Float();
            shoulders.moveTo(4.5F, 16.5F);
            shoulders.quadTo(c, 10.5F, 17.5F, 16.5F);
            g.draw(shoulders);
        } else if (kind == Kind.CLOSE) {
            g.setStroke(new BasicStroke(1.4F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new java.awt.geom.Line2D.Float(7.5F, 7.5F, 14.5F, 14.5F));
            g.draw(new java.awt.geom.Line2D.Float(14.5F, 7.5F, 7.5F, 14.5F));
        } else if (kind == Kind.MODS) {
            float s = 4.6F;
            g.fill(new RoundRectangle2D.Float(4.0F, 4.0F, s, s, 1.4F, 1.4F));
            g.fill(new RoundRectangle2D.Float(17.0F - s, 4.0F, s, s, 1.4F, 1.4F));
            g.fill(new RoundRectangle2D.Float(4.0F, 17.0F - s, s, s, 1.4F, 1.4F));
            g.fill(new RoundRectangle2D.Float(17.0F - s, 17.0F - s, s, s, 1.4F, 1.4F));
        } else if (kind == Kind.PACKS) {
            g.draw(new RoundRectangle2D.Float(4.0F, 5.5F, 14.0F, 11.5F, 2.4F, 2.4F));
            g.draw(new java.awt.geom.Line2D.Float(4.0F, 8.5F, 18.0F, 8.5F));
            g.draw(new java.awt.geom.Line2D.Float(11.0F, 8.5F, 11.0F, 17.0F));
        } else if (kind == Kind.GEAR) {
            g.draw(new Ellipse2D.Float(c - 5.0F, c - 5.0F, 10.0F, 10.0F));
            g.fill(new Ellipse2D.Float(c - 1.6F, c - 1.6F, 3.2F, 3.2F));
        }
        g.dispose();
        return image;
    }

    private static Font uiFont(int style, int size) {
        Font font = new Font("Segoe UI", style, size);
        if (font.getFamily().startsWith("Segoe UI")) return font;
        return new Font("SansSerif", style, size);
    }

    /* ── draw ───────────────────────────────────────────────────────────── */

    private void drawBackdrop() {
        beginTextured();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, backdropTex);
        // Cover the window at the scene's own aspect, cropping what does not fit.
        int drawW = width;
        float artAspect = texDesignWidth(backdropTex) / texDesignHeight(backdropTex);
        int drawH = Math.round(width / artAspect);
        if (drawH < height) {
            drawH = height;
            drawW = Math.round(height * artAspect);
        }
        int drawX = (width - drawW) / 2;
        int drawY = (height - drawH) / 2;
        Gui.drawModalRectWithCustomSizedTexture(drawX, drawY, 0.0F, 0.0F, drawW, drawH,
            (float) drawW, (float) drawH);
    }

    private void drawButtons(int mouseX, int mouseY) {
        for (Button button : buttons) {
            if (button.kind != Kind.BAR) {
                continue;
            }
            boolean hover = button.contains(mouseX, mouseY);
            drawPanel(button, hover);
            drawTexCenteredIn(button.glyph, button.x, button.y, button.w, button.h);
        }
    }

    private void drawIconRow(int mouseX, int mouseY) {
        for (Button button : buttons) {
            if (button.kind != Kind.MODS && button.kind != Kind.PACKS && button.kind != Kind.GEAR) {
                continue;
            }
            boolean hover = button.contains(mouseX, mouseY);
            drawPanel(button, hover);
            drawTexCenteredIn(button.glyph, button.x, button.y, button.w, button.h);
        }
    }

    private void drawCornerButtons(int mouseX, int mouseY) {
        for (Button button : buttons) {
            if (button.kind != Kind.PERSON && button.kind != Kind.CLOSE
                && button.kind != Kind.ACCOUNT) {
                continue;
            }
            boolean hover = button.contains(mouseX, mouseY);
            drawPanel(button, hover);
            drawTexCenteredIn(button.glyph, button.x, button.y, button.w, button.h);
        }
    }

    private void drawFooter() {
        int y = height - Math.round(23 * k);
        int left = Math.round(8 * k);
        int rightW = Math.round(texDesignWidth(footerRightTex) * k);
        int rightH = Math.round(texDesignHeight(footerRightTex) * k);
        drawTexRect(footerLeftTex, left, y,
            Math.round(texDesignWidth(footerLeftTex) * k),
            Math.round(texDesignHeight(footerLeftTex) * k));
        drawTexRect(footerRightTex, width - left - rightW, y, rightW, rightH);
    }

    private void drawAccountMenu(int mouseX, int mouseY) {
        int x = accountX;
        int y = accountY;
        drawTexRect(accountPanelTex, x - S(PAD), y - S(PAD), S(208), S(224));
        drawAccountText("CURRENT  " + AetherAccounts.currentName(mc),
            x + S(11), y + S(12), 0xFFEAF3FF);
        drawAccountText("Offline username", x + S(11), y + S(31), 0xFF92B9D9);
        drawTexRect(accountInputTex, x + S(7), y + S(38), S(188), S(30));
        drawAccountText(offlineName + (editingOffline ? "|" : ""),
            x + S(13), y + S(46), 0xFFEAF3FF);
        accountRow(x, y + S(69), "Use offline account", mouseX, mouseY, true);
        accountRow(x, y + S(96), "Microsoft sign in", mouseX, mouseY, false);
        accountRow(x, y + S(123), "Launcher: " + AetherAccounts.launcherName(mc),
            mouseX, mouseY, !AetherAccounts.isLauncherSession(mc));
        drawAccountText("RECENT OFFLINE", x + S(11), y + S(151), 0xFF92B9D9);
        if (!accountMessage.isEmpty()) {
            drawAccountText(accountMessage, x + S(11), y + S(177), 0xFF8AD4FF);
        } else if (recentAccounts.isEmpty()) {
            drawAccountText("No recent accounts", x + S(11), y + S(177), 0xFF92B9D9);
        } else {
            for (int i = 0; i < Math.min(2, recentAccounts.size()); i++) {
                accountRow(x, y + S(166 + i * 22), recentAccounts.get(i), mouseX, mouseY, true);
            }
        }
    }

    private void accountRow(int x, int y, String label, int mouseX, int mouseY, boolean active) {
        int left = x + S(8);
        int right = x + S(192);
        int bottom = y + S(21);
        boolean hover = mouseX >= left && mouseX < right && mouseY >= y && mouseY < bottom;
        drawTexRect(active && hover ? accountRowHoverTex : accountRowTex,
            left - S(PAD), y - S(PAD), S(192), S(29));
        drawAccountText(label, left + S(8), y + S(6),
            active ? 0xFFEAF3FF : 0xFF92B9D9);
    }

    private void drawAccountText(String label, int x, int y, int color) {
        String key = color + ":" + label;
        Integer tex = accountTextCache.get(key);
        if (tex == null) {
            if (accountTextCache.size() > 32) {
                for (Integer old : accountTextCache.values()) {
                    TextureUtil.deleteTexture(old);
                    texSizes.remove(old);
                }
                accountTextCache.clear();
            }
            tex = uploadText(textImage(label, 7.0F, 0.1F, color, Font.PLAIN, 0));
            accountTextCache.put(key, tex);
        }
        drawTexRect(tex, x, y, Math.round(texDesignWidth(tex) * k),
            Math.round(texDesignHeight(tex) * k));
    }

    private void switchOffline(String name) {
        if (AetherAccounts.switchOffline(mc, name)) {
            offlineName = name;
            editingOffline = false;
            accountOpen = false;
            accountMessage = "";
            recentAccounts = AetherAccounts.recent(mc);
            refreshAccountLabel();
        } else {
            accountMessage = "3-16 letters/numbers/_";
        }
    }

    private void restoreLauncherSession() {
        if (!AetherAccounts.restoreLauncherSession(mc)) return;
        offlineName = AetherAccounts.currentName(mc);
        editingOffline = false;
        accountOpen = false;
        accountMessage = "";
        refreshAccountLabel();
    }

    private void drawPanel(Button button, boolean hover) {
        int tex = hover ? button.panelHover : button.panel;
        if (tex <= 0) {
            return;
        }
        int pad = Math.round(PAD * k);
        drawTexRect(tex, button.x - pad, button.y - pad,
            button.w + pad * 2, button.h + pad * 2);
    }

    private void drawTexCenteredIn(int tex, int bx, int by, int bw, int bh) {
        if (tex == -1) {
            return;
        }
        int dw = Math.round(texDesignWidth(tex) * k);
        int dh = Math.round(texDesignHeight(tex) * k);
        drawTexRect(tex, bx + (bw - dw) / 2, by + (bh - dh) / 2, dw, dh);
    }

    private void drawTexCentered(int tex, int designCx, int designY) {
        float dw = texDesignWidth(tex);
        drawTex(tex, designCx - dw / 2.0F, designY);
    }

    /** Draws a texture at its design size, offset by the centred design box. */
    private void drawTex(int tex, float designX, float designY) {
        if (tex <= 0) {
            return;
        }
        drawTexRect(tex, X(Math.round(designX)), Y(Math.round(designY)),
            Math.round(texDesignWidth(tex) * k), Math.round(texDesignHeight(tex) * k));
    }

    /** Draws a texture into an exact screen rectangle. */
    private void drawTexRect(int tex, int drawX, int drawY, int drawW, int drawH) {
        if (tex <= 0 || drawW <= 0 || drawH <= 0) {
            return;
        }
        beginTextured();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, tex);
        Gui.drawModalRectWithCustomSizedTexture(drawX, drawY, 0.0F, 0.0F, drawW, drawH,
            (float) drawW, (float) drawH);
    }

    /** Raw blend + texture state; GlStateManager's cache is stale after other UI layers run. */
    private void beginTextured() {
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** Uploads a 2x-supersampled image and records its size in design pixels. */
    private int upload(BufferedImage image) {
        int id = GL11.glGenTextures();
        TextureUtil.uploadTextureImage(id, image);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        texSizes.put(id, new float[] {image.getWidth() / (float) SS,
            image.getHeight() / (float) SS});
        return id;
    }

    private int uploadText(BufferedImage image) {
        int id = upload(image);
        texSizes.put(id, new float[] {image.getWidth() / (float) TEXT_SS,
            image.getHeight() / (float) TEXT_SS});
        return id;
    }

    private float texDesignWidth(int tex) {
        float[] size = texSizes.get(tex);
        return size == null ? 0.0F : size[0];
    }

    private float texDesignHeight(int tex) {
        float[] size = texSizes.get(tex);
        return size == null ? 0.0F : size[1];
    }

    private int X(int designX) {
        return Math.round(ox + designX * k);
    }

    private int Y(int designY) {
        return Math.round(oy + designY * k);
    }

    /** Converts a design length to screen pixels. */
    private int S(int designLength) {
        return Math.round(designLength * k);
    }

    private int W(int designW) {
        return Math.max(1, Math.round(designW * k));
    }

    private int H(int designH) {
        return Math.max(1, Math.round(designH * k));
    }

    /* ── input ──────────────────────────────────────────────────────────── */

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        if (mouseButton != 0) {
            return;
        }
        if (accountOpen) {
            editingOffline = mouseX >= accountX + S(8) && mouseX < accountX + S(192)
                && mouseY >= accountY + S(38) && mouseY < accountY + S(68);
            if (mouseX >= accountX && mouseX < accountX + S(200)
                && mouseY >= accountY && mouseY < accountY + S(216)) {
                int relativeY = mouseY - accountY;
                if (relativeY >= S(69) && relativeY < S(90)) {
                    switchOffline(offlineName);
                } else if (relativeY >= S(96) && relativeY < S(117)) {
                    accountMessage = "Microsoft app ID required";
                } else if (relativeY >= S(123) && relativeY < S(144)) {
                    restoreLauncherSession();
                } else if (relativeY >= S(166) && relativeY < S(210) && accountMessage.isEmpty()) {
                    int index = relativeY < S(188) ? 0 : 1;
                    if (index < recentAccounts.size()) switchOffline(recentAccounts.get(index));
                }
                return;
            }
            accountOpen = false;
        }
        for (Button button : buttons) {
            if (button.contains(mouseX, mouseY)) {
                button.action.run();
                return;
            }
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (accountOpen) {
            if (keyCode == Keyboard.KEY_ESCAPE) accountOpen = false;
            else if (editingOffline && (keyCode == Keyboard.KEY_RETURN
                || keyCode == Keyboard.KEY_NUMPADENTER))
                switchOffline(offlineName);
            else if (editingOffline && isCtrlKeyDown() && keyCode == Keyboard.KEY_A)
                offlineName = "";
            else if (editingOffline && isCtrlKeyDown() && keyCode == Keyboard.KEY_V)
                appendOfflineName(getClipboardString());
            else if (editingOffline && keyCode == Keyboard.KEY_BACK && !offlineName.isEmpty())
                offlineName = offlineName.substring(0, offlineName.length() - 1);
            else if (editingOffline && !isCtrlKeyDown())
                appendOfflineName(String.valueOf(typedChar));
            return;
        }
        if (keyCode == Keyboard.KEY_ESCAPE) {
            return;
        }
        if (typedChar == 'm' || typedChar == 'M') {
            mc.displayGuiScreen(new AetherModsScreen(AetherMainMenuScreen.this));
        }
    }

    private void appendOfflineName(String input) {
        if (input == null) return;
        for (int i = 0; i < input.length() && offlineName.length() < 16; i++) {
            char ch = input.charAt(i);
            if (ch <= 127 && (Character.isLetterOrDigit(ch) || ch == '_')) offlineName += ch;
        }
    }

    /* ── data ───────────────────────────────────────────────────────────── */

    private enum Kind { BAR, MODS, PACKS, GEAR, PERSON, CLOSE, ACCOUNT }

    private static final class Button {
        final Kind kind;
        final int panel;
        final int panelHover;
        final int glyph;
        final int x;
        final int y;
        final int w;
        final int h;
        final Runnable action;

        Button(Kind kind, int panel, int panelHover, int glyph,
               int x, int y, int w, int h, Runnable action) {
            this.kind = kind;
            this.panel = panel;
            this.panelHover = panelHover;
            this.glyph = glyph;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.action = action;
        }

        boolean contains(int mx, int my) {
            return mx >= x && mx <= x + w && my >= y && my <= y + h;
        }
    }
}
