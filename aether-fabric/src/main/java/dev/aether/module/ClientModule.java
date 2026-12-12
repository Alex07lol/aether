package dev.aether.module;

/**
 * Contract implemented by every module in the Aether mod.
 * <p>
 * Ported from the Forge 1.8.9 module system. Only the pieces the Fabric port
 * currently needs are declared here; settings are exposed through
 * {@link AbstractModule#settings()}.
 */
public interface ClientModule {

    ModuleMetadata metadata();

    ModuleState state();

    void enable();

    void disable();

    /** Module grouping used by the module list UI. */
    enum ModuleCategory {
        GRAPHICS,
        RENDER,
        PERFORMANCE,
        INTERFACE,
        AUDIO,
        HUD,
        PVP,
        COSMETICS,
        ACCESSIBILITY,
        THEMES,
        COMBAT,
        MOVEMENT,
        PLAYER,
        MISC
    }

    /** Enabled/disabled state of a module. */
    enum ModuleState {
        ENABLED,
        DISABLED
    }

    /** Immutable module descriptor. */
    final class ModuleMetadata {
        private final String id;
        private final String name;
        private final ModuleCategory category;
        private final String description;

        private ModuleMetadata(String id, String name, ModuleCategory category, String description) {
            if (id == null || id.trim().isEmpty()) {
                throw new IllegalArgumentException("Module id cannot be blank.");
            }
            this.id = id;
            this.name = name;
            this.category = category;
            this.description = description;
        }

        public String id() {
            return id;
        }

        public String name() {
            return name;
        }

        public ModuleCategory category() {
            return category;
        }

        public String description() {
            return description;
        }

        public static Builder builder(String id, String name) {
            return new Builder(id, name);
        }

        public static final class Builder {
            private final String id;
            private final String name;
            private ModuleCategory category = ModuleCategory.MISC;
            private String description = "";

            private Builder(String id, String name) {
                this.id = id;
                this.name = name;
            }

            public Builder category(ModuleCategory category) {
                this.category = category;
                return this;
            }

            public Builder description(String description) {
                this.description = description;
                return this;
            }

            public ModuleMetadata build() {
                return new ModuleMetadata(id, name, category, description);
            }
        }
    }
}
