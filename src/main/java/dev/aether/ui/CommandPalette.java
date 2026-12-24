package dev.aether.ui;

import dev.aether.config.ConfigSchema;
import dev.aether.config.ModuleConfigIndex;
import dev.aether.config.property.Property;
import dev.aether.keybind.KeybindRegistry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Ctrl+K: one query over every place the client can take you.
 * <p>
 * The palette is a pure search model: it is filled once from the live models (the configuration
 * index, the keybind registry and the navigation sections), and {@link #query(String)} ranks them.
 * The screen that draws it only has to map a {@link Kind} and its ids onto an action, so a new
 * searchable surface is one {@link #add} call away and no screen holds a hardcoded list of results.
 * <p>
 * Ranking is shared with the module list through {@link ModuleSearch#score}, so the palette and the
 * Modules page never disagree about what matches a query.
 */
public final class CommandPalette {

    /** What a result points at, which decides where selecting it goes. */
    public enum Kind {
        /** A top-level destination. */
        PAGE,
        /** A module (the settings scene for it). */
        MODULE,
        /** One option of one module. */
        SETTING,
        /** A bindable action. */
        KEYBIND
    }

    /** One searchable destination. */
    public static final class Entry {
        private final Kind kind;
        private final String moduleId;
        private final String propertyId;
        private final String label;
        private final String subtitle;
        private final GuiSection page;
        private final int score;

        Entry(Kind kind, String moduleId, String propertyId, String label, String subtitle,
              GuiSection page, int score) {
            this.kind = kind;
            this.moduleId = moduleId;
            this.propertyId = propertyId;
            this.label = label;
            this.subtitle = subtitle;
            this.page = page;
            this.score = score;
        }

        public Kind kind() {
            return kind;
        }

        /** The module id for MODULE and SETTING results, otherwise null. */
        public String moduleId() {
            return moduleId;
        }

        /** The property id for SETTING results, the keybind id for KEYBIND results. */
        public String propertyId() {
            return propertyId;
        }

        public String label() {
            return label;
        }

        public String subtitle() {
            return subtitle;
        }

        /** The section a PAGE result navigates to. */
        public GuiSection page() {
            return page;
        }

        public int score() {
            return score;
        }

        /** A stable id for tests and debug output. */
        public String key() {
            switch (kind) {
                case PAGE:
                    return "page:" + (page == null ? "" : page.name());
                case MODULE:
                    return "module:" + moduleId;
                case SETTING:
                    return "setting:" + moduleId + "." + propertyId;
                case KEYBIND:
                default:
                    return "keybind:" + propertyId;
            }
        }

        @Override
        public String toString() {
            return label + " - " + subtitle;
        }
    }

    /** How many results the palette will show; beyond this a player types another letter. */
    public static final int MAX_RESULTS = 40;

    private final List<Entry> source = new ArrayList<Entry>();
    private final List<Entry> results = new ArrayList<Entry>();
    private String query = "";
    private int selected;

    /** Adds the navigation sections, in their declared order. */
    public CommandPalette addPages() {
        for (GuiSection section : GuiSection.ordered()) {
            source.add(new Entry(Kind.PAGE, null, null, section.label(), "Page", section, 0));
        }
        return this;
    }

    /** Adds every module and every option of every module. */
    public CommandPalette addConfig(ModuleConfigIndex index) {
        if (index == null) {
            return this;
        }
        for (ConfigSchema schema : index.schemas()) {
            source.add(new Entry(Kind.MODULE, schema.id(), null, schema.name(),
                schema.description().isEmpty() ? "Module" : schema.description(), null, 0));
            for (Property property : schema.all()) {
                source.add(new Entry(Kind.SETTING, schema.id(), property.id(), property.label(),
                    schema.name() + " · " + (property.section().isEmpty() ? "Settings" : property.section()),
                    null, 0));
            }
        }
        return this;
    }

    /** Adds every bindable action. */
    public CommandPalette addKeybinds(KeybindRegistry registry) {
        if (registry == null) {
            return this;
        }
        for (KeybindRegistry.Entry entry : registry.all()) {
            source.add(new Entry(Kind.KEYBIND, null, entry.id(), entry.label(),
                entry.category() + " · " + entry.binding(), null, 0));
        }
        return this;
    }

    /**
     * Sets the query and re-ranks.
     * <p>
     * An empty query lists the pages first and then the modules, which is the useful landing state:
     * the palette opens as a menu, and becomes a search once something is typed.
     */
    public void query(String value) {
        this.query = value == null ? "" : value;
        this.selected = 0;
        rebuild();
    }

    public String query() {
        return query;
    }

    public List<Entry> results() {
        return Collections.unmodifiableList(results);
    }

    public int size() {
        return results.size();
    }

    public boolean isEmpty() {
        return results.isEmpty();
    }

    public int selectedIndex() {
        return selected;
    }

    /** @return the highlighted result, or null when there is none. */
    public Entry selection() {
        return results.isEmpty() ? null : results.get(Math.max(0, Math.min(results.size() - 1, selected)));
    }

    /** Moves the highlight, wrapping at both ends so a held arrow key never gets stuck. */
    public Entry move(int delta) {
        if (results.isEmpty()) {
            return null;
        }
        int size = results.size();
        int next = (selected + delta) % size;
        if (next < 0) {
            next += size;
        }
        selected = next;
        return results.get(selected);
    }

    public void select(int index) {
        if (!results.isEmpty()) {
            selected = Math.max(0, Math.min(results.size() - 1, index));
        }
    }

    public void reset() {
        this.query = "";
        this.selected = 0;
        rebuild();
    }

    private void rebuild() {
        results.clear();
        String needle = query.trim().toLowerCase(Locale.ENGLISH);
        if (needle.isEmpty()) {
            for (Entry entry : source) {
                if (entry.kind() == Kind.PAGE) {
                    results.add(entry);
                }
            }
            for (Entry entry : source) {
                if (entry.kind() == Kind.MODULE && results.size() < MAX_RESULTS) {
                    results.add(entry);
                }
            }
            return;
        }
        List<Entry> scored = new ArrayList<Entry>();
        for (Entry entry : source) {
            int name = ModuleSearch.score(entry.label().toLowerCase(Locale.ENGLISH), needle);
            int subtitle = ModuleSearch.score(entry.subtitle().toLowerCase(Locale.ENGLISH), needle) - 8;
            int best = Math.max(name, subtitle);
            if (best < 0) {
                continue;
            }
            // The kind weights keep a section above a module of the same name and a module above
            // its own settings, which is what a player means when they type a name.
            int bonus;
            switch (entry.kind()) {
                case PAGE:
                    bonus = 18;
                    break;
                case MODULE:
                    bonus = 12;
                    break;
                case KEYBIND:
                    bonus = 4;
                    break;
                case SETTING:
                default:
                    bonus = 0;
                    break;
            }
            scored.add(new Entry(entry.kind(), entry.moduleId(), entry.propertyId(), entry.label(),
                entry.subtitle(), entry.page(), best + bonus));
        }
        Collections.sort(scored, new java.util.Comparator<Entry>() {
            public int compare(Entry left, Entry right) {
                if (left.score() != right.score()) {
                    return right.score() - left.score();
                }
                return left.label().compareToIgnoreCase(right.label());
            }
        });
        for (Entry entry : scored) {
            if (results.size() >= MAX_RESULTS) {
                break;
            }
            results.add(entry);
        }
    }
}
