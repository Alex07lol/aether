package dev.aether.config;

import dev.aether.ui.GuiSection;

/**
 * Client-wide preferences: the handful of options that belong to Aether itself rather than to one
 * module, and therefore cannot live on a {@code Setting}.
 * <p>
 * They are stored in the same config document as everything else (under {@code preference.*}) so the
 * client keeps exactly one configuration file and one save path. Anything that can be expressed as a
 * module setting stays a module setting - this class deliberately stays small.
 */
public final class ClientPreferences {
    public static final String KEY_SAVE_ON_CLOSE = "preference.save_on_close";
    public static final String KEY_SHOW_TOOLTIPS = "preference.show_tooltips";
    public static final String KEY_OPEN_SECTION = "preference.open_section";
    public static final String KEY_INVERT_SCROLL = "preference.invert_scroll";
    public static final String KEY_UI_ANIMATIONS = "preference.ui_animations";
    public static final String KEY_UI_BLUR = "preference.ui_blur";
    public static final String KEY_CUSTOM_ACCENT = "preference.custom_accent";
    /** One key per starred module: {@code preference.favorite.<module id> = true}. */
    public static final String KEY_FAVORITE_PREFIX = "preference.favorite.";
    /** Tracks recently modified module timestamps: {@code preference.recent.<module id> = <epochMs>}. */
    public static final String KEY_RECENT_PREFIX = "preference.recent.";

    /**
     * The GUI sections, in the order they are shown in the navigation bar. The list itself
     * lives in core next to the navigation model; this is the config-facing spelling of it.
     */
    public static final String[] SECTIONS = GuiSection.labels();

    private boolean saveOnClose = true;
    private boolean showTooltips = true;
    private boolean invertScroll = false;
    private boolean uiAnimations = true;
    private boolean uiBlur = false;
    private int customAccent = 0;
    private String openSection = "Modules";
    private final java.util.Set<String> favorites = new java.util.LinkedHashSet<String>();
    private final java.util.Map<String, Long> recentlyModified = new java.util.LinkedHashMap<String, Long>();

    public boolean saveOnClose() {
        return this.saveOnClose;
    }

    public void setSaveOnClose(boolean value) {
        this.saveOnClose = value;
    }

    public boolean showTooltips() {
        return this.showTooltips;
    }

    public void setShowTooltips(boolean value) {
        this.showTooltips = value;
    }

    /**
     * Whether the mouse wheel runs inverted in every Aether screen. {@code false} scrolls like
     * vanilla Minecraft (wheel up = towards the top of the list); {@code true} flips it, for
     * natural-scroll mice and trackpads.
     */
    public boolean invertScroll() {
        return this.invertScroll;
    }

    public void setInvertScroll(boolean value) {
        this.invertScroll = value;
    }

    public boolean uiAnimations() {
        return this.uiAnimations;
    }

    public void setUiAnimations(boolean value) {
        this.uiAnimations = value;
    }

    public boolean uiBlur() {
        return this.uiBlur;
    }

    public void setUiBlur(boolean value) {
        this.uiBlur = value;
    }

    /** Custom accent RGB/ARGB override (0 = use active theme's accent). */
    public int customAccent() {
        return this.customAccent;
    }

    public void setCustomAccent(int argb) {
        this.customAccent = (argb & 0x00FFFFFF) == 0 ? 0 : (0xFF000000 | (argb & 0xFFFFFF));
    }

    public void markModified(String moduleId) {
        if (moduleId != null && !moduleId.isEmpty()) {
            this.recentlyModified.put(moduleId, Long.valueOf(System.currentTimeMillis()));
        }
    }

    public long lastModified(String moduleId) {
        Long value = moduleId == null ? null : this.recentlyModified.get(moduleId);
        return value == null ? 0L : value.longValue();
    }

    /** The section the Control Center opens on; always one of {@link #SECTIONS}. */
    public String openSection() {
        return this.openSection;
    }

    public void setOpenSection(String value) {
        this.openSection = normalizeSection(value);
    }

    /** @return true when the module is starred in the module browser. */
    public boolean isFavorite(String moduleId) {
        return moduleId != null && this.favorites.contains(moduleId);
    }

    /** Stars or un-stars one module and returns the new state. */
    public boolean toggleFavorite(String moduleId) {
        if (moduleId == null) {
            return false;
        }
        if (this.favorites.remove(moduleId)) {
            return false;
        }
        this.favorites.add(moduleId);
        return true;
    }

    /** @return the starred module ids, in the order they were starred. */
    public java.util.Set<String> favorites() {
        return java.util.Collections.unmodifiableSet(this.favorites);
    }

    public void applyConfig(ConfigDocument document) {
        this.saveOnClose = document.getBoolean(KEY_SAVE_ON_CLOSE, this.saveOnClose);
        this.showTooltips = document.getBoolean(KEY_SHOW_TOOLTIPS, this.showTooltips);
        this.favorites.clear();
        this.recentlyModified.clear();
        for (java.util.Map.Entry<String, String> entry : document.values().entrySet()) {
            String key = entry.getKey();
            if (key != null && key.startsWith(KEY_FAVORITE_PREFIX)
                && Boolean.parseBoolean(entry.getValue())) {
                String moduleId = key.substring(KEY_FAVORITE_PREFIX.length());
                if (!moduleId.isEmpty()) {
                    this.favorites.add(moduleId);
                }
            } else if (key != null && key.startsWith(KEY_RECENT_PREFIX)) {
                String moduleId = key.substring(KEY_RECENT_PREFIX.length());
                if (!moduleId.isEmpty()) {
                    try {
                        this.recentlyModified.put(moduleId, Long.valueOf(Long.parseLong(entry.getValue())));
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        }
        // Configs written by builds that shipped a "Themes" destination (and older four-section
        // layouts) must still load: the remembered section folds onto the closest existing one.
        this.openSection = normalizeSection(document.get(KEY_OPEN_SECTION, this.openSection));
        this.invertScroll = document.getBoolean(KEY_INVERT_SCROLL, this.invertScroll);
        this.uiAnimations = document.getBoolean(KEY_UI_ANIMATIONS, this.uiAnimations);
        this.uiBlur = document.getBoolean(KEY_UI_BLUR, this.uiBlur);
        String accentRaw = document.get(KEY_CUSTOM_ACCENT, null);
        if (accentRaw != null && !accentRaw.trim().isEmpty()) {
            try {
                setCustomAccent(Integer.parseInt(accentRaw.trim()));
            } catch (NumberFormatException ignored) {
                this.customAccent = 0;
            }
        }
    }

    public void writeConfig(ConfigDocument.Builder builder) {
        builder.putBoolean(KEY_SAVE_ON_CLOSE, this.saveOnClose);
        builder.putBoolean(KEY_SHOW_TOOLTIPS, this.showTooltips);
        builder.put(KEY_OPEN_SECTION, this.openSection);
        builder.putBoolean(KEY_INVERT_SCROLL, this.invertScroll);
        builder.putBoolean(KEY_UI_ANIMATIONS, this.uiAnimations);
        builder.putBoolean(KEY_UI_BLUR, this.uiBlur);
        if (this.customAccent != 0) {
            builder.put(KEY_CUSTOM_ACCENT, String.valueOf(this.customAccent));
        }
        for (String moduleId : this.favorites) {
            builder.putBoolean(KEY_FAVORITE_PREFIX + moduleId, true);
        }
        for (java.util.Map.Entry<String, Long> entry : this.recentlyModified.entrySet()) {
            builder.put(KEY_RECENT_PREFIX + entry.getKey(), String.valueOf(entry.getValue()));
        }
    }

    /**
     * @return the closest known section name; an unknown value falls back to Modules. A value
     *     from an older architecture folds onto its successor first: the retired "Themes"
     *     destination is Appearance now.
     */
    public static String normalizeSection(String value) {
        return GuiSection.fromLabel(migrateSection(value), GuiSection.MODULES).label();
    }

    private static String migrateSection(String value) {
        if (value != null && value.trim().equalsIgnoreCase("Themes")) {
            return "Appearance";
        }
        return value;
    }

    /** @return the index of {@code section} in {@link #SECTIONS}, or 0 when it is unknown. */
    public static int sectionIndex(String section) {
        return GuiSection.fromLabel(section, GuiSection.MODULES).ordinal();
    }
}
