package dev.aether.fabric.ui;

import dev.aether.fabric.config.FabricModuleConfig;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.hud.HudGlobalStyle;
import dev.aether.module.setting.Setting;

/**
 * Shared UI color themes for Aether's Mod Menu, Studio, HUD Editor, and Toasts.
 */
public enum AetherTheme {
    GRAPHITE(
        "Graphite",
        0xF5101216, 0xFF15171C, 0xFF1C1F26, 0xFF252932, 0xFF2C3039,
        0xFFF0F2F5, 0xFFB0BAC8, 0xFF929CAC, 0xFF56D5FF, 0xFF6495ED,
        0xFF383D46, 0xFFEF6464, 0xFF4ADE80
    ),
    MONOCHROME(
        "Monochrome",
        0xF50B0B0D, 0xFF111114, 0xFF18181D, 0xFF222228, 0xFF303038,
        0xFFF5F5F7, 0xFFB4B4BE, 0xFF84848E, 0xFFEAECEF, 0xFFD4D7DD,
        0xFF34343C, 0xFFE06C75, 0xFFD1D5DB
    ),
    MIDNIGHT(
        "Midnight",
        0xF50A0E17, 0xFF0F1522, 0xFF151E30, 0xFF1D2840, 0xFF273552,
        0xFFF0F4FA, 0xFFAAB8D0, 0xFF7D8FAD, 0xFF60A5FA, 0xFF60A5FA,
        0xFF2B3A55, 0xFFEF6464, 0xFF4ADE80
    ),
    CRIMSON(
        "Crimson",
        0xF5120D0F, 0xFF181114, 0xFF22181C, 0xFF2D2025, 0xFF3D2A31,
        0xFFF6F0F2, 0xFFC8B2B8, 0xFF9C848C, 0xFFF43F5E, 0xFFF43F5E,
        0xFF422C34, 0xFFFB7185, 0xFF4ADE80
    ),
    EMERALD(
        "Emerald",
        0xF50B120F, 0xFF101A15, 0xFF16231D, 0xFF1E2F27, 0xFF294035,
        0xFFF0F7F4, 0xFFB0C8BE, 0xFF849E94, 0xFF34D399, 0xFF34D399,
        0xFF2B4036, 0xFFEF6464, 0xFF34D399
    ),
    AMETHYST(
        "Amethyst",
        0xF5110D17, 0xFF171220, 0xFF20192C, 0xFF2B223B, 0xFF3B2E52,
        0xFFF4F0FA, 0xFFBEB0D0, 0xFF9284A8, 0xFFA78BFA, 0xFFA78BFA,
        0xFF3D3054, 0xFFEF6464, 0xFF4ADE80
    ),
    NORDIC(
        "Nordic",
        0xF5242933, 0xFF2B303B, 0xFF2E3440, 0xFF3B4252, 0xFF4C566A,
        0xFFECEFF4, 0xFFD8DEE9, 0xFF9AA5B8, 0xFF88C0D0, 0xFF81A1C1,
        0xFF434C5E, 0xFFBF616A, 0xFFA3BE8C
    ),
    FOREST("Forest", 0xF50B201D, 0xFF11332B, 0xFF164036, 0xFF215547, 0xFF316252,
        0xFFF0FFF9, 0xFFB9DBCF, 0xFF94BAAD, 0xFF59E4AD, 0xFF59E4AD, 0xFF436359, 0xFFFF8787, 0xFF59E4AD),
    MOCHA("Mocha", 0xF51C1616, 0xFF2D2321, 0xFF3A2C29, 0xFF4C3B36, 0xFF614B40,
        0xFFFFF5EC, 0xFFE2C9B8, 0xFFBB9F8F, 0xFFF4BB80, 0xFFF4BB80, 0xFF67534C, 0xFFFF8686, 0xFF84E9B2),
    FROST("Frost", 0xF5364961, 0xFF435975, 0xFF506785, 0xFF627999, 0xFF7C95B0,
        0xFFFFFFFF, 0xFFE7F0FF, 0xFFCCDDF0, 0xFF91D5FF, 0xFF91D5FF, 0xFF263D5D, 0xFFFF9898, 0xFF84E9B2),
    ROSE("Rose", 0xF51E131B, 0xFF321E29, 0xFF432738, 0xFF553247, 0xFF714154,
        0xFFFFF0F5, 0xFFE6BACD, 0xFFCA94AD, 0xFFFF86AE, 0xFFFF86AE, 0xFF704457, 0xFFFF8985, 0xFF7BE7AC);

    int background(Appearance a) {
        int rgb = a.surface.isEmpty() ? base : Integer.parseInt(a.surface,16);
        return (rgb & 0xffffff) | ((a.opacity * 255 / 100) << 24);
    }

    int highlight(Appearance a) {
        return a.accent.isEmpty() ? primary : 0xff000000 | Integer.parseInt(a.accent,16);
    }

    int defaultAccent() { return primary; }
    int defaultSecondary() { return secondary; }

    private final int base, primary, secondary;
    static void override(Appearance a) {
        for (AetherTheme t : THEMES) {
            t.bg = t.background(a);
            t.modsAccent = t.highlight(a);
            t.accent = a.accent.isEmpty() ? t.secondary : t.modsAccent;
        }
    }
    public final String label;
    public int bg;
    public final int sidebar;
    public final int card;
    public final int cardHover;
    public final int border;
    public final int text;
    public final int textSec;
    public final int textMuted;
    public int modsAccent;
    public int accent;
    public final int toggleOff;
    public final int error;
    public final int success;

    AetherTheme(String label, int bg, int sidebar, int card, int cardHover, int border,
                int text, int textSec, int textMuted, int modsAccent, int accent,
                int toggleOff, int error, int success) {
        base = bg; primary = modsAccent; secondary = accent;
        this.label = label;
        this.bg = bg;
        this.sidebar = sidebar;
        this.card = card;
        this.cardHover = cardHover;
        this.border = border;
        this.text = text;
        this.textSec = textSec;
        this.textMuted = textMuted;
        this.modsAccent = modsAccent;
        this.accent = accent;
        this.toggleOff = toggleOff;
        this.error = error;
        this.success = success;
    }

    private static final AetherTheme[] THEMES = values();

    public static AetherTheme fromLabel(String name) {
        if (name != null) {
            for (AetherTheme t : THEMES) {
                if (t.label.equalsIgnoreCase(name) || t.name().equalsIgnoreCase(name)) {
                    return t;
                }
            }
        }
        return GRAPHITE;
    }

    public static AetherTheme current() {
        AbstractModule m = AbstractModule.getModule(HudGlobalStyle.ID);
        return m instanceof HudGlobalStyle ? fromLabel(m.stringValue("clientTheme", GRAPHITE.label)) : GRAPHITE;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void set(AetherTheme theme) {
        if (theme == null) theme = GRAPHITE;
        AbstractModule m = AbstractModule.getModule(HudGlobalStyle.ID);
        if (m instanceof HudGlobalStyle) {
            for (Setting s : m.settings()) {
                if ("clientTheme".equals(s.id())) {
                    s.setValue(theme.label);
                    FabricModuleConfig.changed();
                    return;
                }
            }
        }
    }

    public static AetherTheme cycle(int delta) {
        AetherTheme[] vals = values();
        int idx = (current().ordinal() + delta % vals.length + vals.length) % vals.length;
        AetherTheme next = vals[idx];
        set(next);
        return next;
    }
}
