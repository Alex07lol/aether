package dev.aether.hud;

import dev.aether.module.ClientModule;
import dev.aether.module.ModuleRegistry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What the HUD editor knows about each element beyond its geometry: a name, a category, a
 * description and the defaults the Reset action restores.
 * <p>
 * The defaults are captured from the layout once, in the client's constructor (before the config is
 * applied), so they are the positions {@code BuiltInModules} declares - the same coordinates the
 * editor has always shown - without a second table of numbers that could drift from them. The name,
 * description and category come from the module that owns the element, or from the element id when
 * the entry is an internal overlay.
 * <p>
 * Elements that exist in the layout but have no module entry (the developer overlay) still get a
 * descriptor; the editor must be able to draw and move everything the renderer draws.
 */
public final class HudRegistry {

    /** One element's static description plus its captured defaults. */
    public static final class Descriptor {
        private final String id;
        private final String name;
        private final String category;
        private final String description;
        private final int defaultX;
        private final int defaultY;
        private final float defaultScale;
        private final float defaultOpacity;
        private boolean locked;

        Descriptor(String id, String name, String category, String description,
                   int defaultX, int defaultY, float defaultScale, float defaultOpacity) {
            this.id = id;
            this.name = name;
            this.category = category;
            this.description = description;
            this.defaultX = defaultX;
            this.defaultY = defaultY;
            this.defaultScale = defaultScale;
            this.defaultOpacity = defaultOpacity;
        }

        public String id() {
            return id;
        }

        public String name() {
            return name;
        }

        public String category() {
            return category;
        }

        public String description() {
            return description;
        }

        public int defaultX() {
            return defaultX;
        }

        public int defaultY() {
            return defaultY;
        }

        public float defaultScale() {
            return defaultScale;
        }

        public float defaultOpacity() {
            return defaultOpacity;
        }

        /** A locked element is drawn but cannot be dragged until it is unlocked. */
        public boolean locked() {
            return locked;
        }

        public void setLocked(boolean value) {
            this.locked = value;
        }
    }

    private final Map<String, Descriptor> descriptors = new LinkedHashMap<String, Descriptor>();

    /**
     * Describes every element currently in {@code layout}, reading names and descriptions from
     * {@code modules} where an element id matches a registered module.
     */
    public static HudRegistry capture(ModuleRegistry modules, HudLayout layout) {
        HudRegistry registry = new HudRegistry();
        if (layout == null) {
            return registry;
        }
        Map<String, ClientModule> byId = new LinkedHashMap<String, ClientModule>();
        if (modules != null) {
            for (ClientModule module : modules.all()) {
                byId.put(module.metadata().id(), module);
            }
        }
        for (HudElement element : layout.elements()) {
            ClientModule module = byId.get(element.id());
            String name = module == null ? humanise(element.id()) : module.metadata().name();
            String description = module == null ? "" : module.metadata().description();
            String category = module == null ? "Internal" : categoryLabel(module.metadata().category());
            registry.descriptors.put(element.id(), new Descriptor(element.id(), name, category, description,
                element.x(), element.y(), element.scale(), element.opacity()));
        }
        return registry;
    }

    public Descriptor get(String id) {
        Descriptor descriptor = descriptors.get(id);
        if (descriptor == null) {
            throw new IllegalArgumentException("Unknown HUD element: " + id);
        }
        return descriptor;
    }

    public Descriptor find(String id) {
        return id == null ? null : descriptors.get(id);
    }

    public boolean contains(String id) {
        return descriptors.containsKey(id);
    }

    public int size() {
        return descriptors.size();
    }

    public List<Descriptor> all() {
        return Collections.unmodifiableList(new ArrayList<Descriptor>(descriptors.values()));
    }

    /** @return the descriptors of one category, in capture order. */
    public List<Descriptor> byCategory(String category) {
        List<Descriptor> matched = new ArrayList<Descriptor>();
        for (Descriptor descriptor : descriptors.values()) {
            if (descriptor.category().equalsIgnoreCase(category)) {
                matched.add(descriptor);
            }
        }
        return Collections.unmodifiableList(matched);
    }

    /** @return every distinct category, in first-seen order - what the editor's filter lists. */
    public List<String> categories() {
        List<String> categories = new ArrayList<String>();
        for (Descriptor descriptor : descriptors.values()) {
            if (!categories.contains(descriptor.category())) {
                categories.add(descriptor.category());
            }
        }
        return Collections.unmodifiableList(categories);
    }

    /** @return every element whose name or description contains the query. */
    public List<Descriptor> search(String query) {
        String needle = query == null ? "" : query.trim().toLowerCase(java.util.Locale.ENGLISH);
        List<Descriptor> matched = new ArrayList<Descriptor>();
        for (Descriptor descriptor : descriptors.values()) {
            if (needle.isEmpty()
                || descriptor.name().toLowerCase(java.util.Locale.ENGLISH).contains(needle)
                || descriptor.id().toLowerCase(java.util.Locale.ENGLISH).contains(needle)
                || descriptor.description().toLowerCase(java.util.Locale.ENGLISH).contains(needle)) {
                matched.add(descriptor);
            }
        }
        return Collections.unmodifiableList(matched);
    }

    /** Restores one element's captured default geometry (the editor's Reset action). */
    public void reset(HudLayout layout, String id) {
        Descriptor descriptor = get(id);
        HudElement element = layout.get(id);
        element.moveTo(descriptor.defaultX(), descriptor.defaultY());
        element.setScale(descriptor.defaultScale());
        element.setOpacity(descriptor.defaultOpacity());
    }

    /** @return how many elements were brought back to their defaults. */
    public int resetAll(HudLayout layout) {
        int reset = 0;
        for (Descriptor descriptor : descriptors.values()) {
            if (layout.find(descriptor.id()) != null) {
                reset(layout, descriptor.id());
                reset++;
            }
        }
        return reset;
    }

    private static String humanise(String id) {
        String tail = id;
        int dot = tail.lastIndexOf('.');
        if (dot >= 0 && dot + 1 < tail.length()) {
            tail = tail.substring(dot + 1);
        }
        String words = tail.replace('_', ' ').trim();
        if (words.isEmpty()) {
            return id;
        }
        return Character.toUpperCase(words.charAt(0)) + words.substring(1);
    }

    private static String categoryLabel(ClientModule.ModuleCategory category) {
        switch (category) {
            case HUD: return "HUD";
            case PVP: return "PvP";
            case PERFORMANCE: return "Performance";
            case GRAPHICS: return "Graphics";
            case RENDER: return "Render";
            case INTERFACE: return "Interface";
            case COSMETICS: return "Cosmetics";
            case THEMES: return "Themes";
            case ACCESSIBILITY: return "Accessibility";
            case MOVEMENT: return "Movement";
            case AUDIO: return "Audio";
            case GENERAL:
            default:
                return "General";
        }
    }
}
