package dev.aether.video;

import dev.aether.config.ConfigSchema;
import dev.aether.config.property.Property;
import dev.aether.module.ModuleRegistry;

import java.util.List;

/**
 * The rows of the video page, and the translation between them and the live settings.
 * <p>
 * The rows are a {@link ConfigSchema}, so the page is drawn and clicked by the same {@code
 * OptionPanel} as the module and client settings pages: a range gets a slider with its own bounds, a
 * choice gets pills, a boolean gets a switch. Nothing here keeps a second table of labels or limits.
 * <p>
 * Two rows are Aether's own performance switches rather than game options - the frame-rate limiter
 * and the optimiser - expressed as {@code module.<id>} properties so they sit beside the vanilla
 * options they interact with, while still being the same modules the Modules page shows.
 */
public final class VideoOptions {

    public static final int MIN_RENDER_DISTANCE = 2;
    public static final int MAX_RENDER_DISTANCE = 16;
    public static final int MIN_FRAMERATE = 30;
    public static final int MAX_FRAMERATE = 260;

    public static final String[] PARTICLE_CHOICES = {"All", "Decreased", "Minimal"};
    public static final String[] CLOUD_CHOICES = {"Off", "Fast", "Fancy"};

    /** The prefix that marks a row as a module switch rather than a game option. */
    public static final String MODULE_PREFIX = "module.";

    public static final String FPS_LIMITER = "performance.fps_limiter";
    public static final String FPS_OPTIMIZER = "performance.fps_optimizer";

    private VideoOptions() {
    }

    /** Builds the page's schema; the defaults are the values the page's Reset restores. */
    public static ConfigSchema schema(ModuleRegistry modules) {
        return ConfigSchema.builder("video", "Video")
            .description("The game's own graphics options, plus Aether's performance switches.")
            .add(Property.integer("render_distance", "Render distance",
                    VideoOptions.MAX_RENDER_DISTANCE / 2 + 4, MIN_RENDER_DISTANCE,
                    MAX_RENDER_DISTANCE, 1)
                .section("Display").order(0))
            .add(Property.range("max_framerate", "Max framerate", 120.0D,
                    MIN_FRAMERATE, MAX_FRAMERATE, 10.0D)
                .section("Display").order(1))
            .add(Property.range("brightness", "Brightness", 0.5D, 0.0D, 1.0D, 0.05D)
                .section("Display").order(2))
            .add(Property.choice("particles", "Particles", PARTICLE_CHOICES[0], PARTICLE_CHOICES)
                .section("Quality").order(3))
            .add(Property.choice("clouds", "Clouds", CLOUD_CHOICES[2], CLOUD_CHOICES)
                .section("Quality").order(4))
            .add(Property.bool("smooth_lighting", "Smooth lighting", true)
                .section("Quality").order(5))
            .add(Property.bool("entity_shadows", "Entity shadows", true)
                .section("Quality").order(6))
            .add(Property.bool(MODULE_PREFIX + FPS_LIMITER, "Aether frame limiter",
                    enabled(modules, FPS_LIMITER))
                .description("Cap the frame rate to the configured maximum.")
                .section("Aether performance").order(7))
            .add(Property.bool(MODULE_PREFIX + FPS_OPTIMIZER, "Aether optimiser",
                    enabled(modules, FPS_OPTIMIZER))
                .description("The render-side optimisations, as on the Modules page.")
                .section("Aether performance").order(8))
            .build();
    }

    /** Pulls the live values into the schema, so the rows always show what the game is using. */
    public static void sync(ConfigSchema schema, VideoSettings settings, ModuleRegistry modules) {
        if (schema == null || settings == null) {
            return;
        }
        set(schema, "render_distance", Integer.valueOf(settings.renderDistance()));
        set(schema, "max_framerate", Double.valueOf(settings.maxFramerate()));
        set(schema, "brightness", Double.valueOf(settings.brightness()));
        set(schema, "particles", choiceAt(PARTICLE_CHOICES, settings.particles()));
        set(schema, "clouds", choiceAt(CLOUD_CHOICES, settings.clouds()));
        set(schema, "smooth_lighting", Boolean.valueOf(settings.smoothLighting()));
        set(schema, "entity_shadows", Boolean.valueOf(settings.entityShadows()));
        set(schema, MODULE_PREFIX + FPS_LIMITER, Boolean.valueOf(enabled(modules, FPS_LIMITER)));
        set(schema, MODULE_PREFIX + FPS_OPTIMIZER, Boolean.valueOf(enabled(modules, FPS_OPTIMIZER)));
    }

    /**
     * Writes one row's value into the live settings or the module registry.
     * <p>
     * Unknown ids are ignored rather than thrown on: the panel, the config and a saved profile all
     * reach this method, and a row that no longer exists should not take the screen down with it.
     */
    public static void apply(VideoSettings settings, ModuleRegistry modules, String id, Object value) {
        if (id == null) {
            return;
        }
        if (id.startsWith(MODULE_PREFIX)) {
            if (modules != null) {
                modules.setEnabled(id.substring(MODULE_PREFIX.length()), Boolean.TRUE.equals(value));
            }
            return;
        }
        if (settings == null) {
            return;
        }
        if ("render_distance".equals(id)) {
            settings.setRenderDistance(asInt(value, settings.renderDistance()));
        } else if ("max_framerate".equals(id)) {
            settings.setMaxFramerate(asInt(value, settings.maxFramerate()));
        } else if ("brightness".equals(id)) {
            settings.setBrightness(asDouble(value, settings.brightness()));
        } else if ("particles".equals(id)) {
            settings.setParticles(indexOf(PARTICLE_CHOICES, value, settings.particles()));
        } else if ("clouds".equals(id)) {
            settings.setClouds(indexOf(CLOUD_CHOICES, value, settings.clouds()));
        } else if ("smooth_lighting".equals(id)) {
            settings.setSmoothLighting(Boolean.TRUE.equals(value));
        } else if ("entity_shadows".equals(id)) {
            settings.setEntityShadows(Boolean.TRUE.equals(value));
        }
    }

    /** @return the module's current state, or the given fallback when the id is not registered. */
    private static boolean enabled(ModuleRegistry modules, String id) {
        return modules != null && modules.get(id) != null
            && modules.get(id).state() == dev.aether.module.ClientModule.ModuleState.ENABLED;
    }

    private static String choiceAt(String[] choices, int index) {
        if (index < 0 || index >= choices.length) {
            return choices[0];
        }
        return choices[index];
    }

    private static int indexOf(String[] choices, Object value, int fallback) {
        if (value != null && !(value instanceof Number)) {
            for (int i = 0; i < choices.length; i++) {
                if (choices[i].equalsIgnoreCase(String.valueOf(value).trim())) {
                    return i;
                }
            }
        } else if (value instanceof Number) {
            return Math.max(0, Math.min(choices.length - 1, ((Number) value).intValue()));
        }
        return fallback;
    }

    private static int asInt(Object value, int fallback) {
        return value instanceof Number ? ((Number) value).intValue() : fallback;
    }

    private static double asDouble(Object value, double fallback) {
        return value instanceof Number ? ((Number) value).doubleValue() : fallback;
    }

    private static void set(ConfigSchema schema, String id, Object value) {
        Property property = schema.find(id);
        if (property != null) {
            property.set(value);
        }
    }

    /** @return the ids the page shows, in schema order - handy for a test or a debug dump. */
    public static List<String> ids(ConfigSchema schema) {
        java.util.List<String> ids = new java.util.ArrayList<String>();
        for (Property property : schema.all()) {
            ids.add(property.id());
        }
        return ids;
    }
}
