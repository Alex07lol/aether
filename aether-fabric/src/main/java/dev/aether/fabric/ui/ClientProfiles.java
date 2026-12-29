package dev.aether.fabric.ui;

import dev.aether.fabric.config.FabricModuleConfig;
import dev.aether.module.AbstractModule;

import java.util.HashMap;
import java.util.Map;

/**
 * Quick preset profiles accessible from the Mod Menu top bar.
 * Preserves the user's Custom module states when switching to a preset and back.
 */
public enum ClientProfiles {
    CUSTOM("Custom"),
    PVP("PvP"),
    PERFORMANCE("Performance"),
    RECORDING("Recording");

    public final String label;
    private static ClientProfiles active = CUSTOM;
    private static final Map<String, Boolean> customSnapshot = new HashMap<String, Boolean>();

    ClientProfiles(String label) {
        this.label = label;
    }

    public static ClientProfiles current() {
        return active;
    }

    public static ClientProfiles cycle(int delta) {
        if (active == CUSTOM) {
            customSnapshot.clear();
            for (AbstractModule m : AbstractModule.modules()) {
                customSnapshot.put(m.metadata().id(), m.isEnabled());
            }
        }
        ClientProfiles[] vals = values();
        ClientProfiles next = vals[(active.ordinal() + delta % vals.length + vals.length) % vals.length];
        apply(next);
        return next;
    }

    public static void apply(ClientProfiles profile) {
        active = profile;
        if (profile == CUSTOM) {
            if (!customSnapshot.isEmpty()) {
                for (AbstractModule m : AbstractModule.modules()) {
                    Boolean was = customSnapshot.get(m.metadata().id());
                    if (was != null) {
                        if (was) m.enable();
                        else m.disable();
                    }
                }
            }
        } else if (profile == PVP) {
            setEnabled("toggle_sprint", true);
            setEnabled("keystrokes", true);
            setEnabled("armor_status", true);
            setEnabled("potion_status", true);
            setEnabled("particle_modifier", true);
            setEnabled("old_animations", true);
            setEnabled("fps", true);
            setEnabled("ping", true);
            setEnabled("fps_optimizer", true);
            setEnabled("entity_culling", true);
            setEnabled("render_regions", true);
            setEnabled("smart_animations", true);
        } else if (profile == PERFORMANCE) {
            String[] perfIds = {
                "fps_optimizer", "entity_culling", "item_model_cache", "entity_tick_cull",
                "particle_cull", "model_memory", "fast_clouds", "fast_weather", "leaf_culling",
                "chunk_budget", "perf_fast_math", "fast_render", "smooth_fps", "render_regions",
                "lazy_chunk_loading", "smart_animations"
            };
            for (String id : perfIds) setEnabled(id, true);
            setEnabled("motion_blur", false);
            setEnabled("world_shader", false);
            setEnabled("ui_blur", false);
        } else if (profile == RECORDING) {
            setEnabled("sky_customization", true);
            setEnabled("time_changer", true);
            setEnabled("motion_blur", true);
            setEnabled("fast_render", true);
            setEnabled("render_regions", true);
            setEnabled("smart_animations", true);
        }
        FabricModuleConfig.changed();
    }

    private static void setEnabled(String id, boolean on) {
        AbstractModule m = AbstractModule.getModule(id);
        if (m == null) return;
        if (on) m.enable();
        else m.disable();
    }
}
