package dev.aether.menu.comp;

import dev.aether.config.ConfigSchema;
import dev.aether.config.property.Property;
import dev.aether.forge189.font.AetherFontManager.Face;
import dev.aether.gui.AetherFont;
import dev.aether.module.ClientModule;
import dev.aether.ui.UiCanvas;
import dev.aether.ui.UiTheme;

/**
 * Renders lightweight, isolated live previews inside the Module Settings Panel
 * for modules whose settings have a direct visual representation.
 * Returns false from {@link #supports(ClientModule)} for modules without a
 * meaningful visual preview so no fake previews are ever shown.
 */
public final class ModulePreviewRenderer {

    public static final float PREVIEW_H = 54.0F;

    private ModulePreviewRenderer() {
    }

    public static boolean supports(ClientModule module) {
        if (module == null) {
            return false;
        }
        String id = module.metadata().id();
        return "graphics.custom_crosshair".equals(id)
            || "graphics.hit_color".equals(id)
            || "pvp.block_overlay".equals(id)
            || "graphics.ui_blur".equals(id)
            || id.startsWith("hud.");
    }

    public static void draw(ClientModule module, ConfigSchema schema,
                            float x, float y, float w, float h) {
        if (module == null) {
            return;
        }
        UiCanvas.roundRect(x, y, w, h, 6.0F, UiTheme.sidebar());
        UiCanvas.outline(x, y, w, h, 6.0F, UiTheme.border(), 1.0F);
        AetherFont.draw(7.0F, Face.SEMIBOLD, "PREVIEW", x + 8.0F, y + 5.0F, UiTheme.textFaint());

        String id = module.metadata().id();
        float cx = x + w / 2.0F;
        float cy = y + h / 2.0F + 3.0F;

        if ("graphics.custom_crosshair".equals(id)) {
            drawCrosshairPreview(schema, cx, cy);
        } else if ("graphics.hit_color".equals(id)) {
            drawHitColorPreview(schema, cx, cy);
        } else if ("pvp.block_overlay".equals(id)) {
            drawBlockOverlayPreview(schema, cx, cy);
        } else if ("graphics.ui_blur".equals(id)) {
            drawBlurPreview(schema, x, y, w, h);
        } else if (id.startsWith("hud.")) {
            drawHudPreview(module, schema, cx, cy);
        }
    }

    private static void drawCrosshairPreview(ConfigSchema schema, float cx, float cy) {
        String shape = stringProp(schema, "shape", "Cross");
        int color = colorProp(schema, "color", 0xFFFFFFFF);
        float size = Math.min(14.0F, Math.max(2.0F, floatProp(schema, "size", 8.0F) * 0.85F));
        float gap = Math.min(8.0F, Math.max(0.0F, floatProp(schema, "gap", 4.0F) * 0.75F));
        float thick = Math.min(4.0F, Math.max(1.0F, floatProp(schema, "thickness", 1.0F) * 0.85F));
        boolean dot = boolProp(schema, "show_dot", false);

        if ("Dot".equalsIgnoreCase(shape)) {
            UiCanvas.circle(cx, cy, Math.max(2.0F, thick * 1.4F), color);
            return;
        }
        if ("Circle".equalsIgnoreCase(shape)) {
            float r = Math.max(4.0F, size * 0.85F);
            UiCanvas.outline(cx - r, cy - r, r * 2.0F, r * 2.0F, r, color, thick);
            if (dot) {
                UiCanvas.circle(cx, cy, Math.max(1.2F, thick * 0.8F), color);
            }
            return;
        }
        // Cross
        UiCanvas.roundRect(cx - gap - size, cy - thick / 2.0F, size, thick, 0.0F, color);
        UiCanvas.roundRect(cx + gap, cy - thick / 2.0F, size, thick, 0.0F, color);
        UiCanvas.roundRect(cx - thick / 2.0F, cy - gap - size, thick, size, 0.0F, color);
        UiCanvas.roundRect(cx - thick / 2.0F, cy + gap, thick, size, 0.0F, color);
        if (dot) {
            UiCanvas.circle(cx, cy, Math.max(1.2F, thick * 0.7F), color);
        }
    }

    private static void drawHitColorPreview(ConfigSchema schema, float cx, float cy) {
        int color = colorProp(schema, "color", 0xFFFF5555);
        UiCanvas.roundRect(cx - 26.0F, cy - 12.0F, 52.0F, 24.0F, 5.0F, UiTheme.card());
        UiCanvas.roundRect(cx - 26.0F, cy - 12.0F, 52.0F, 24.0F, 5.0F,
            UiTheme.withAlpha(color, 135));
        UiCanvas.outline(cx - 26.0F, cy - 12.0F, 52.0F, 24.0F, 5.0F, color, 1.0F);
        AetherFont.drawCentered(8.5F, Face.MEDIUM, "HIT", cx - 26.0F,
            cy - AetherFont.height(8.5F) / 2.0F, 52.0F, UiTheme.readableOn(color));
    }

    private static void drawBlockOverlayPreview(ConfigSchema schema, float cx, float cy) {
        int color = colorProp(schema, "color", UiTheme.accent());
        float lineW = Math.min(2.5F, Math.max(0.8F, floatProp(schema, "line_width", 1.5F)));
        UiCanvas.roundRect(cx - 15.0F, cy - 13.0F, 30.0F, 26.0F, 2.0F,
            UiTheme.withAlpha(color, 45));
        UiCanvas.outline(cx - 15.0F, cy - 13.0F, 30.0F, 26.0F, 2.0F, color, lineW);
    }

    private static void drawBlurPreview(ConfigSchema schema, float x, float y, float w, float h) {
        float amount = floatProp(schema, "amount", 52.0F) / 100.0F;
        int alpha = Math.round(35 + amount * 140);
        UiCanvas.roundRect(x + 60.0F, y + 10.0F, w - 72.0F, h - 20.0F, 5.0F,
            UiTheme.withAlpha(UiTheme.accent(), Math.round(25 + amount * 40)));
        UiCanvas.roundRect(x + 70.0F, y + 14.0F, w - 92.0F, h - 28.0F, 4.0F,
            UiTheme.withAlpha(UiTheme.sheet(), alpha));
        AetherFont.drawCentered(8.0F, Face.MEDIUM, Math.round(amount * 100) + "%",
            x + 70.0F, y + (h - AetherFont.height(8.0F)) / 2.0F, w - 92.0F, UiTheme.text());
    }

    private static void drawHudPreview(ClientModule module, ConfigSchema schema, float cx, float cy) {
        String id = module.metadata().id();
        String sample = hudSampleText(id);
        boolean bg = boolProp(schema, "background", true);
        int textColor = colorProp(schema, "text_color", UiTheme.text());
        float tw = Math.max(54.0F, AetherFont.width(9.0F, Face.MEDIUM, sample) + 18.0F);
        float th = 20.0F;
        if (bg) {
            UiCanvas.roundRect(cx - tw / 2.0F, cy - th / 2.0F, tw, th, 4.0F,
                UiTheme.withAlpha(0x000000, 140));
            UiCanvas.outline(cx - tw / 2.0F, cy - th / 2.0F, tw, th, 4.0F, UiTheme.border(), 1.0F);
        }
        AetherFont.drawCentered(9.0F, Face.MEDIUM, sample, cx - tw / 2.0F,
            cy - AetherFont.height(9.0F) / 2.0F, tw, textColor);
    }

    private static String hudSampleText(String id) {
        if (id.contains("fps_graph")) return "FPS 144 [|||]";
        if (id.contains("fps")) return "144 FPS";
        if (id.contains("ping")) return "24 ms";
        if (id.contains("cps")) return "12 | 8 CPS";
        if (id.contains("coordinates")) return "X: 124  Y: 64  Z: -88";
        if (id.contains("clock")) return "12:34 PM";
        if (id.contains("memory")) return "MEM 42%";
        if (id.contains("direction")) return "Facing: North";
        if (id.contains("combo")) return "3 Hit Combo";
        if (id.contains("reach")) return "2.84 blocks";
        if (id.contains("speed")) return "5.61 m/s";
        if (id.contains("day")) return "Day 14";
        if (id.contains("server")) return "play.aether.gg";
        if (id.contains("keystrokes")) return "[W] [A][S][D]";
        if (id.contains("armor")) return "Armor 100%";
        if (id.contains("potion")) return "Speed II  1:45";
        if (id.contains("target")) return "Target  20.0 HP";
        return "HUD Element";
    }

    private static String stringProp(ConfigSchema schema, String id, String fallback) {
        Property p = schema == null ? null : schema.find(id);
        return p == null || p.value() == null ? fallback : String.valueOf(p.value());
    }

    private static boolean boolProp(ConfigSchema schema, String id, boolean fallback) {
        Property p = schema == null ? null : schema.find(id);
        if (p == null || p.value() == null) return fallback;
        return Boolean.parseBoolean(String.valueOf(p.value()));
    }

    private static float floatProp(ConfigSchema schema, String id, float fallback) {
        Property p = schema == null ? null : schema.find(id);
        if (p != null && p.value() instanceof Number) {
            return ((Number) p.value()).floatValue();
        }
        return fallback;
    }

    private static int colorProp(ConfigSchema schema, String id, int fallback) {
        Property p = schema == null ? null : schema.find(id);
        if (p != null && p.value() instanceof Number) {
            return ((Number) p.value()).intValue();
        }
        return fallback;
    }
}
