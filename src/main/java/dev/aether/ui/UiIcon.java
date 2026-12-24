package dev.aether.ui;

import dev.aether.module.ClientModule.ModuleCategory;

/**
 * The chrome and module glyph set: single codepoints from Microsoft's Fluent System Icons (MIT),
 * drawn as text through the bundled icon face - keeping every icon vector-crisp at any size with
 * zero per-frame texture management.
 * <p>
 * Draw with {@code AetherFont.drawIcon(glyph, sizePx, x, y, argb)}; every glyph used here must be
 * listed in {@link #CHARSET} so {@code AetherFontManager} rasterises it into the icon atlas once.
 */
public final class UiIcon {

    /** Navigation & workspace chrome. */
    public static final char HOME = '\uF481';
    public static final char MODULES = '\uF134'; // APPS
    public static final char COSMETICS = '\uF710'; // STAR
    public static final char APPEARANCE = '\uF593'; // PAINT_BRUSH
    public static final char PROFILES = '\uF5BE'; // PERSON
    public static final char SETTINGS = '\uF6AA';
    public static final char EDIT_HUD = '\uF532'; // MATCH_APP_LAYOUT
    public static final char STAR = '\uF710';

    /** Header, actions & controls. */
    public static final char SEARCH = '\uF690';
    public static final char FOLDER = '\uF419';
    public static final char OPEN_FOLDER = '\uF584';
    public static final char REFRESH = '\uF13E'; // ARROW_CLOCKWISE
    public static final char GEAR = '\uF6AA';
    public static final char CHEVRON_LEFT = '\uF2AB';
    public static final char CHEVRON_RIGHT = '\uF2B1';
    public static final char CHECK = '\uE2F5';
    public static final char ADD = '\uF10A';
    public static final char TRASH = '\uF713';
    public static final char INFO = '\uF4A4';
    public static final char WARNING = '\uF86A';
    public static final char DISMISS = '\uF36A';
    public static final char GAMES = '\uF451';
    public static final char FILTER = '\uE60A';

    /** Meaningful outline icons for modules (verified against FluentSystemIcons-Regular.ttf). */
    public static final char SUN = '\uEE4C';
    public static final char CROSSHAIR = '\uEC90';
    public static final char BLUR = '\uF8FA';
    public static final char FLAME = '\uEF69';
    public static final char PALETTE = '\uE3BC';
    public static final char CUBE = '\uE1BB';
    public static final char SPEAKER = '\uE4A4';
    public static final char GAUGE = '\uF4C7';
    public static final char GRID = '\uE6C3';
    public static final char EYE = '\uE5F2';
    public static final char CLOCK = '\uE000';
    public static final char WEATHER = '\uEE3E';
    public static final char COMPASS = '\uF310';
    public static final char SPRINT = '\uEA40';
    public static final char SPEED = '\uED9B';
    public static final char CAMERA = '\uE299';
    public static final char CHAT = '\uE2E4';
    public static final char SPARKLES = '\uEB90';
    public static final char WAND = '\uEE37';
    public static final char ZOOM = '\uEE8E';
    public static final char POTION = '\uF1D6';
    public static final char MEMORY = '\uE9F3';
    public static final char SERVER = '\uF1DC';
    public static final char CHART = '\uE2DD';
    public static final char FLASH = '\uE618';
    public static final char WRENCH = '\uEE86';
    public static final char PIN = '\uE870';
    public static final char WINDOW = '\uEE5D';
    public static final char SHIELD = '\uE6BB';
    public static final char TAG = '\uE56A';
    public static final char CLOUD = '\uE382';

    /** Type glyphs for cosmetic categories without thumbnails. */
    public static final char CAPE_GLYPH = '\uF710';
    public static final char WINGS_GLYPH = '\uF2C7';
    public static final char HAT_GLYPH = '\uF710';

    /** Every glyph this set uses, for rasterising the icon atlas once. */
    public static final char[] CHARSET = {
        HOME, MODULES, COSMETICS, APPEARANCE, PROFILES, SETTINGS, EDIT_HUD,
        SEARCH, FOLDER, OPEN_FOLDER, REFRESH, GEAR, CHEVRON_LEFT, CHEVRON_RIGHT,
        CHECK, ADD, TRASH, INFO, WARNING, DISMISS, GAMES, STAR, FILTER,
        SUN, CROSSHAIR, BLUR, FLAME, PALETTE, CUBE, SPEAKER, GAUGE, GRID,
        EYE, CLOCK, WEATHER, COMPASS, SPRINT, SPEED, CAMERA, CHAT, SPARKLES,
        WAND, ZOOM, POTION, MEMORY, SERVER, CHART, FLASH, WRENCH, PIN, WINDOW,
        SHIELD, TAG, CLOUD,
        CAPE_GLYPH, WINGS_GLYPH, HAT_GLYPH,
    };

    private UiIcon() {
    }

    /** Returns a meaningful outline glyph for a module id and category. */
    public static char forModule(String moduleId, ModuleCategory category) {
        if (moduleId != null) {
            if (moduleId.contains("fullbright")) return SUN;
            if (moduleId.contains("crosshair")) return CROSSHAIR;
            if (moduleId.contains("motion_blur") || moduleId.contains("ui_blur")) return BLUR;
            if (moduleId.contains("hit_color") || moduleId.contains("glint")) return PALETTE;
            if (moduleId.contains("sky")) return CLOUD;
            if (moduleId.contains("time")) return CLOCK;
            if (moduleId.contains("weather")) return WEATHER;
            if (moduleId.contains("hurt_cam") || moduleId.contains("nametag")) return TAG;
            if (moduleId.contains("particles")) return SPARKLES;
            if (moduleId.contains("animation")) return WAND;
            if (moduleId.contains("zoom")) return ZOOM;
            if (moduleId.contains("freelook") || moduleId.contains("snaplook")) return EYE;
            if (moduleId.contains("sprint") || moduleId.contains("sneak")) return SPRINT;
            if (moduleId.contains("block_overlay") || moduleId.contains("block_info")) return CUBE;
            if (moduleId.contains("fps_graph")) return CHART;
            if (moduleId.contains("fps") || moduleId.contains("ping")) return GAUGE;
            if (moduleId.contains("culling") || moduleId.contains("optimizer")) return FLASH;
            if (moduleId.contains("screenshot")) return CAMERA;
            if (moduleId.contains("developer")) return WRENCH;
            if (moduleId.contains("chat")) return CHAT;
            if (moduleId.contains("scoreboard") || moduleId.contains("bossbar")) return WINDOW;
            if (moduleId.contains("nick_hider")) return SHIELD;
            if (moduleId.contains("notification")) return INFO;
            if (moduleId.contains("clock") || moduleId.contains("day_counter")) return CLOCK;
            if (moduleId.contains("coordinates") || moduleId.contains("direction")) return COMPASS;
            if (moduleId.contains("potion")) return POTION;
            if (moduleId.contains("memory")) return MEMORY;
            if (moduleId.contains("server")) return SERVER;
            if (moduleId.contains("speed") || moduleId.contains("reach") || moduleId.contains("combo") || moduleId.contains("cps")) return SPEED;
            if (moduleId.contains("armor")) return SHIELD;
            if (moduleId.contains("keystrokes") || moduleId.contains("mouse")) return GRID;
            if (moduleId.contains("target")) return CROSSHAIR;
            if (moduleId.contains("sound")) return SPEAKER;
            if (moduleId.contains("fire")) return FLAME;
        }
        if (category != null) {
            switch (category) {
                case GRAPHICS: return PALETTE;
                case PERFORMANCE: return GAUGE;
                case INTERFACE: return WINDOW;
                case HUD: return EDIT_HUD;
                case PVP: return CROSSHAIR;
                case COSMETICS: return COSMETICS;
                default: break;
            }
        }
        return MODULES;
    }

    /** Returns a meaningful outline glyph for a module category in the sidebar. */
    public static char forCategory(ModuleCategory category) {
        if (category == null) {
            return MODULES;
        }
        switch (category) {
            case GRAPHICS: return PALETTE;
            case PERFORMANCE: return GAUGE;
            case INTERFACE: return WINDOW;
            case HUD: return EDIT_HUD;
            case PVP: return CROSSHAIR;
            case COSMETICS: return COSMETICS;
            default: return MODULES;
        }
    }
}
