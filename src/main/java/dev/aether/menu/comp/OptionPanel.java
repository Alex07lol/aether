package dev.aether.menu.comp;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import dev.aether.config.ConfigSchema;
import dev.aether.config.property.Property;
import dev.aether.forge189.font.AetherFontManager.Face;
import dev.aether.gui.AetherFont;
import dev.aether.gui.UiText;
import dev.aether.ui.Rect;
import dev.aether.ui.UiCanvas;
import dev.aether.ui.UiIcon;
import dev.aether.ui.UiTheme;

/**
 * A schema's options as the menu's rows: section headers, a labelled row with its description, a
 * per-option reset marker and the editor for the property's type.
 * <p>
 * This is the one implementation of that grammar. The module page, the client Settings page and the
 * HUD inspector all hand it a {@link ConfigSchema} and a {@link Binding}, so a new property type gets
 * a control on every screen at once and no screen keeps a private table of settings.
 * <p>
 * {@link #layout} runs once per frame and produces the row boxes, the reset markers and the editor
 * boxes; {@link #draw} and {@link #click} iterate that result, so drawing and input cannot disagree
 * about where a control is.
 */
public final class OptionPanel {

    /** One option row, or one section header when {@code section} is set. */
    public static final class Row {
        public final Property property;
        public final String section;
        public final Rect row;
        public final Rect marker;
        public final Rect control;

        Row(Property property, String section, Rect row, Rect marker, Rect control) {
            this.property = property;
            this.section = section;
            this.row = row;
            this.marker = marker;
            this.control = control;
        }
    }

    /** A schema's whole options page, laid out once. */
    public static final class Layout {
        public final List<Row> rows;
        public final float height;
        public final float left;
        public final float width;

        Layout(List<Row> rows, float height, float left, float width) {
            this.rows = rows;
            this.height = height;
            this.left = left;
            this.width = width;
        }
    }

    /** Where the values go: a module schema, the client schema or a HUD element. */
    public interface Binding {
        /** @throws IllegalArgumentException when the owner rejects the value. */
        void write(Property property, Object value);

        /** Restores one option to the value its owner declares as default. */
        void reset(Property property);

        /** Persists whatever the previous write changed. */
        void save();

        /** Shows a short confirmation or rejection in the header. */
        void notice(String message);

        /** A keybind editor asked for the next key. */
        void beginKeyCapture();

        void endKeyCapture();
    }

    /** The two heights a page lays out with. */
    public static final float ROW_H = 34.0F;
    public static final float SECTION_H = 21.0F;

    private static final float FIELD_H = 16.0F;
    private static final float TEXT_W = 110.0F;
    private static final float NUMBER_W = 80.0F;
    /** Range slider track, and the gap the reset marker sits in. */
    private static final float SLIDER_W = 122.0F;
    private static final float SLIDER_GAP = 18.0F;

    /** Rows are inset this far from the page edges and rounded by this much. */
    public static final float ROW_INSET = 10.0F;
    public static final float ROW_RADIUS = 6.0F;
    private static final int ROW_HOVER_ALPHA = 200;
    /** The label column: inset, baseline offsets, and how much room the editor keeps at the right. */
    private static final float LABEL_X = 5.0F;
    private static final float LABEL_TOP = 5.0F;
    private static final float DESC_TOP = 18.0F;
    private static final float LABEL_SIZE = 9.0F;
    private static final float DESC_SIZE = 6.8F;
    /** The label column stops short of its editor by this much, and never collapses entirely. */
    private static final float LABEL_GAP = 8.0F;
    private static final float LABEL_MIN = 24.0F;
    /** The changed dot left of a row, and the reset marker before its editor. */
    private static final float DOT_RADIUS = 2.0F;
    private static final float DOT_TOP = 11.0F;
    private static final float MARKER_SIZE = 15.0F;
    private static final float MARKER_GAP = 20.0F;
    private static final float MARKER_TOP = 7.0F;
    private static final float MARKER_GLYPH = 9.0F;
    private static final float MARKER_GLYPH_X = 3.0F;
    private static final float MARKER_GLYPH_Y = 1.0F;
    /** Editor boxes inside a row: offsets from the row top, and the widths of the fixed ones. */
    private static final float CONTROL_TOP = 8.0F;
    private static final float TOGGLE_TOP = 9.0F;
    private static final float TOGGLE_W = 34.0F;
    private static final float TOGGLE_SCALE = 0.8F;
    private static final float COLOUR_W = 18.0F;
    private static final float SLIDER_TOP = 20.0F;
    private static final float SLIDER_H = 4.0F;
    /** A property with no editor still gets a note-shaped box to the right. */
    private static final float NOTE_W = 60.0F;
    private static final float NOTE_TOP = 11.0F;
    private static final float NOTE_H = 10.0F;
    /** Section header: side inset, label and rule offsets, rule tone. */
    private static final float SECTION_PAD = 14.0F;
    private static final float SECTION_LABEL_TOP = 4.0F;
    private static final float SECTION_RULE_TOP = 15.0F;
    private static final int SECTION_RULE_ALPHA = 140;
    /** The empty page's line, and an unset colour's value. */
    private static final float EMPTY_TOP = 24.0F;
    /** Room under the last row so the page can scroll clear of its own clip edge. */
    private static final float PAGE_TAIL = 8.0F;
    private static final int OPAQUE_WHITE = 0xFFFFFFFF;
    private static final int PICKER_BACKDROP = 0x101116;
    private static final int PICKER_BACKDROP_ALPHA = 250;

    private final Binding binding;
    private final String emptyText;

    private final UiToggle toggleControl = new UiToggle();
    private final Map<String, UiSlider> sliders = new HashMap<String, UiSlider>();
    private final Map<String, UiCombo> combos = new HashMap<String, UiCombo>();
    private final Map<String, UiTextBox> textFields = new HashMap<String, UiTextBox>();
    private final Map<String, UiKeybindBox> keybinds = new HashMap<String, UiKeybindBox>();
    private final Picker picker = new Picker();

    private String captureKey;
    private String pickerKey;

    private UiSlider draggingSlider;
    private float draggingX;
    private float draggingW;

    public OptionPanel(Binding binding, String emptyText) {
        this.binding = binding;
        this.emptyText = emptyText;
    }

    /* ── layout ─────────────────────────────────────────────────────────── */

    /**
     * Lays the schema's visible options out from {@code top}, scrolled by {@code scroll}.
     *
     * @param px   left edge of the page, before the row inset
     * @param top  top edge of the first row (already scrolled)
     * @param pw   width of the page, before the row inset
     */
    public Layout layout(ConfigSchema schema, float px, float top, float pw) {
        float right = px + pw - SECTION_PAD;
        List<Row> rows = new ArrayList<Row>();
        // Group by section first: the order hint is intra-section, so sorting globally by it
        // would interleave sections and repeat their headers.
        Map<String, List<Property>> groups = new LinkedHashMap<String, List<Property>>();
        for (Property property : schema.ordered()) {
            List<Property> group = groups.get(property.section());
            if (group == null) {
                group = new ArrayList<Property>();
                groups.put(property.section(), group);
            }
            group.add(property);
        }
        float y = top;
        for (Map.Entry<String, List<Property>> group : groups.entrySet()) {
            if (!group.getKey().isEmpty()) {
                rows.add(new Row(group.getValue().get(0), group.getKey(),
                    new Rect(px + ROW_INSET, y, pw - ROW_INSET * 2.0F, SECTION_H), null, null));
                y += SECTION_H;
            }
            for (Property property : group.getValue()) {
                Rect control = controlRect(property, right, y, px + ROW_INSET);
                Rect marker = property.isDefault() ? null
                    : new Rect(control.x - MARKER_GAP, y + MARKER_TOP, MARKER_SIZE, MARKER_SIZE);
                rows.add(new Row(property, null,
                    new Rect(px + ROW_INSET, y, pw - ROW_INSET * 2.0F, ROW_H - 2.0F), marker, control));
                y += ROW_H;
            }
        }
        return new Layout(rows, y - top + PAGE_TAIL, px, pw);
    }

    /** The editor box for one property, right-anchored at {@code right}. */
    private static Rect controlRect(Property property, float right, float ry, float rowLeft) {
        switch (property.type()) {
            case BOOLEAN:
                return new Rect(right - TOGGLE_W, ry + TOGGLE_TOP, TOGGLE_W, FIELD_H);
            case TEXT:
                return new Rect(right - TEXT_W, ry + CONTROL_TOP, TEXT_W, FIELD_H);
            case CHOICE:
                return new Rect(right - UiCombo.WIDTH, ry + CONTROL_TOP, UiCombo.WIDTH, FIELD_H);
            case KEYBIND:
                return new Rect(right - UiKeybindBox.WIDTH, ry + CONTROL_TOP, UiKeybindBox.WIDTH, FIELD_H);
            case COLOR:
                return new Rect(right - COLOUR_W, ry + TOGGLE_TOP, COLOUR_W, FIELD_H);
            case INTEGER:
            case RANGE:
            case NUMBER_FIELD:
                if (!property.isBounded()) {
                    return new Rect(right - NUMBER_W, ry + CONTROL_TOP, NUMBER_W, FIELD_H);
                }
                // A narrow page gives the slider a shorter track so the label keeps its room.
                float track = Math.min(SLIDER_W, Math.max(70.0F, (right - rowLeft) * 0.40F));
                return new Rect(right - track - SLIDER_GAP, ry + SLIDER_TOP, track, SLIDER_H);
            default:
                // No editor: the row names the kind of control the property wants instead.
                return new Rect(right - NOTE_W, ry + NOTE_TOP, NOTE_W, NOTE_H);
        }
    }

    /* ── drawing ────────────────────────────────────────────────────────── */

    /**
     * A section header: the small caps label above its rule. Shared with pages that add their own
     * sections after the schema's rows.
     */
    public static void section(float px, float y, float pw, String title) {
        AetherFont.draw(7.0F, Face.MEDIUM, title.toUpperCase(Locale.ENGLISH),
            px + SECTION_PAD, y + SECTION_LABEL_TOP, UiTheme.textFaint());
        UiCanvas.roundRect(px + SECTION_PAD, y + SECTION_RULE_TOP, pw - SECTION_PAD * 2.0F, 1.0F,
            0.0F, UiTheme.withAlpha(UiTheme.edge(), SECTION_RULE_ALPHA));
    }

    /**
     * Draws the laid-out rows inside the caller's clip.
     *
     * @param viewTop    top of the visible body, for culling
     * @param viewHeight height of the visible body
     */
    public void draw(ConfigSchema schema, Layout layout, float viewTop, float viewHeight,
                     double mx, double my) {
        for (Row row : layout.rows) {
            if (row.section != null) {
                if (row.row.y > viewTop - SECTION_H && row.row.y < viewTop + viewHeight) {
                    section(layout.left, row.row.y, layout.width, row.section);
                }
                continue;
            }
            if (row.row.y + ROW_H > viewTop && row.row.y < viewTop + viewHeight) {
                drawRow(schema, row, mx, my);
            }
        }
        if (layout.rows.isEmpty()) {
            AetherFont.drawCentered(LABEL_SIZE, this.emptyText, layout.left, viewTop + EMPTY_TOP,
                layout.width, UiTheme.textFaint());
        }
    }

    private void drawRow(ConfigSchema schema, Row row, double mx, double my) {
        Property property = row.property;
        if (row.row.contains(mx, my)) {
            UiCanvas.roundRect(row.row.x, row.row.y, row.row.w, row.row.h, ROW_RADIUS,
                UiTheme.withAlpha(UiTheme.card(), ROW_HOVER_ALPHA));
        }
        if (row.marker != null) {
            UiCanvas.circle(row.row.x - DOT_RADIUS, row.row.y + DOT_TOP, DOT_RADIUS, UiTheme.accent());
        }
        float labelW = Math.max(LABEL_MIN, row.control.x - (row.row.x + LABEL_X) - LABEL_GAP);
        AetherFont.draw(LABEL_SIZE, Face.MEDIUM,
            UiText.trim(LABEL_SIZE, Face.MEDIUM, property.label(), labelW),
            row.row.x + LABEL_X, row.row.y + LABEL_TOP, UiTheme.text());
        if (!property.description().isEmpty()) {
            AetherFont.draw(DESC_SIZE, UiText.trim(DESC_SIZE, property.description(), labelW),
                row.row.x + LABEL_X, row.row.y + DESC_TOP, UiTheme.textFaint());
        }
        if (row.marker != null) {
            AetherFont.drawIcon(UiIcon.REFRESH, MARKER_GLYPH, row.marker.x + MARKER_GLYPH_X,
                row.marker.y + MARKER_GLYPH_Y,
                row.marker.contains(mx, my) ? UiTheme.text() : UiTheme.textFaint());
        }
        drawControl(schema, property, row.control, mx, my);
    }

    private void drawControl(ConfigSchema schema, Property property, Rect control, double mx, double my) {
        String key = keyOf(schema, property);
        switch (property.type()) {
            case BOOLEAN: {
                boolean on = Boolean.TRUE.equals(property.value());
                toggleControl.update(on);
                toggleControl.draw(control.x, control.y, TOGGLE_SCALE, on, control.contains(mx, my));
                break;
            }
            case INTEGER:
            case RANGE:
            case NUMBER_FIELD: {
                if (property.isBounded()) {
                    UiSlider slider = sliderFor(key, property);
                    slider.draw(control.x, control.y, control.w, mx, my);
                    if (slider.dragging()) {
                        draggingSlider = slider;
                        draggingX = control.x;
                        draggingW = control.w;
                    }
                } else {
                    numberFor(key, property).draw(control.x, control.y, mx, my);
                }
                break;
            }
            case TEXT:
                textFor(key, property).draw(control.x, control.y, mx, my);
                break;
            case CHOICE:
                comboFor(key, property).draw(control.x, control.y, mx, my);
                break;
            case KEYBIND:
                keybindFor(key, property).draw(control.x, control.y, key.equals(captureKey), mx, my);
                break;
            case COLOR: {
                int color = intValue(property.value(), OPAQUE_WHITE);
                boolean open = key.equals(pickerKey);
                boolean hot = control.contains(mx, my);
                UiCanvas.roundRect(control.x, control.y, control.w, control.h, 4.0F, color);
                UiCanvas.outline(control.x, control.y, control.w, control.h, 4.0F,
                    open ? UiTheme.withAlpha(UiTheme.accent(), 220)
                        : hot ? UiTheme.textSoft() : UiTheme.edge(), 1.0F);
                if (open) {
                    drawPicker(control, property, mx, my);
                }
                break;
            }
            default:
                AetherFont.drawRight(7.5F, Face.MEDIUM, property.type().control(),
                    control.x + control.w, control.y, UiTheme.textFaint());
                break;
        }
    }

    /* ── input ──────────────────────────────────────────────────────────── */

    /**
     * Hit-tests the options page: reset markers first, then each editor.
     *
     * @return true when the click was consumed by an option
     */
    public boolean click(ConfigSchema schema, Layout layout, float viewTop, float viewHeight,
                         double mx, double my, int button) {
        // An open colour popover covers the rows.
        if (pickerKey != null) {
            for (Row row : layout.rows) {
                if (row.section != null || !keyOf(schema, row.property).equals(pickerKey)) {
                    continue;
                }
                if (picker.click(pickerBox(row.control), mx, my)) {
                    this.binding.save();
                    return true;
                }
                if (button == 0) {
                    pickerKey = null;
                    this.binding.save();
                    return true;
                }
            }
        }

        for (Row row : layout.rows) {
            if (row.section != null || row.row.y + ROW_H < viewTop || row.row.y > viewTop + viewHeight) {
                continue;
            }
            Property property = row.property;
            String key = keyOf(schema, property);
            if (button == 0 && row.marker != null && row.marker.contains(mx, my)) {
                this.binding.reset(property);
                this.binding.save();
                return true;
            }
            switch (property.type()) {
                case BOOLEAN:
                    if (button == 0 && row.control.contains(mx, my)) {
                        write(property, Boolean.valueOf(!Boolean.TRUE.equals(property.value())));
                        return true;
                    }
                    break;
                case INTEGER:
                case RANGE:
                case NUMBER_FIELD:
                    if (property.isBounded()) {
                        UiSlider slider = sliderFor(key, property);
                        if (slider.click(row.control.x, row.control.y, row.control.w, mx, my, button)) {
                            draggingSlider = slider;
                            draggingX = row.control.x;
                            draggingW = row.control.w;
                            return true;
                        }
                    } else if (numberFor(key, property)
                        .click(row.control.x, row.control.y, mx, my, button)) {
                        return true;
                    }
                    break;
                case TEXT:
                    if (textFor(key, property).click(row.control.x, row.control.y, mx, my, button)) {
                        return true;
                    }
                    break;
                case CHOICE:
                    if (comboFor(key, property).click(row.control.x, row.control.y, mx, my, button)) {
                        this.binding.save();
                        return true;
                    }
                    break;
                case KEYBIND:
                    if (keybindFor(key, property).click(row.control.x, row.control.y, mx, my, button)) {
                        return true;
                    }
                    break;
                case COLOR:
                    if (button == 0 && row.control.contains(mx, my)) {
                        pickerKey = key.equals(pickerKey) ? null : key;
                        return true;
                    }
                    break;
                default:
                    break;
            }
        }
        for (UiTextBox box : textFields.values()) {
            box.clickOutside();
        }
        return false;
    }

    /** @return true while a text field or the keybind capture owns the keyboard. */
    public boolean capturesKeyboard() {
        if (captureKey != null) {
            return true;
        }
        for (UiTextBox box : textFields.values()) {
            if (box.focused()) {
                return true;
            }
        }
        return false;
    }

    /** Routes a key press to the capture or the focused field. @return true when consumed. */
    public boolean key(ConfigSchema schema, char typedChar, int keyCode) {
        if (captureKey != null) {
            Property property = schema.find(propertyIdOf(captureKey));
            if (property != null && keyCode != 1) {
                write(property, Integer.valueOf(keyCode));
            }
            endCapture();
            return true;
        }
        for (UiTextBox box : textFields.values()) {
            if (box.key(typedChar, keyCode)) {
                return true;
            }
        }
        return false;
    }

    /** A mouse release: ends a slider drag and keeps a colour pick. */
    public void release(double mx) {
        if (draggingSlider != null) {
            draggingSlider.drag(draggingX, draggingW, mx, false);
            draggingSlider = null;
            this.binding.save();
        }
        if (pickerKey != null) {
            this.binding.save();
        }
    }

    /** Advances a slider drag; called once per frame while the button is held. */
    public void update(double mx, boolean buttonDown) {
        if (draggingSlider != null) {
            draggingSlider.drag(draggingX, draggingW, mx, buttonDown);
        }
    }

    /** Esc inside the options page: ends a capture or closes the popover. */
    public boolean stepBack() {
        if (captureKey != null) {
            endCapture();
            return true;
        }
        if (pickerKey != null) {
            pickerKey = null;
            this.binding.save();
            return true;
        }
        return false;
    }

    /** Forgets the controls of a schema; called when the page closes or switches. */
    public void dispose() {
        endCapture();
        pickerKey = null;
        draggingSlider = null;
        sliders.clear();
        combos.clear();
        textFields.clear();
        keybinds.clear();
    }

    /* ── widgets, one live instance per option ──────────────────────────── */

    private String keyOf(ConfigSchema schema, Property property) {
        return schema.id() + "|" + property.id();
    }

    private static String propertyIdOf(String key) {
        int bar = key.indexOf('|');
        return bar < 0 ? key : key.substring(bar + 1);
    }

    private UiSlider sliderFor(String key, final Property property) {
        UiSlider slider = sliders.get(key);
        if (slider == null) {
            slider = new UiSlider(property.min(), property.max(), property.step(), "",
                new UiSlider.Read() {
                    public double read() {
                        return numberValue(property.value());
                    }
                },
                new UiSlider.Write() {
                    public void write(double value) {
                        OptionPanel.this.write(property, numeric(property, value));
                    }
                });
            sliders.put(key, slider);
        }
        return slider;
    }

    private UiCombo comboFor(String key, final Property property) {
        UiCombo combo = combos.get(key);
        if (combo == null) {
            final List<String> choices = new ArrayList<String>(property.options());
            combo = new UiCombo(choices, new UiCombo.IntReader() {
                public int read() {
                    return choices.indexOf(String.valueOf(property.value()));
                }
            }, new UiCombo.IntWriter() {
                public void write(int index) {
                    if (index >= 0 && index < choices.size()) {
                        OptionPanel.this.write(property, choices.get(index));
                    }
                }
            });
            combos.put(key, combo);
        }
        return combo;
    }

    private UiTextBox textFor(String key, final Property property) {
        final UiTextBox[] holder = new UiTextBox[1];
        UiTextBox box = textFields.get(key);
        if (box == null) {
            box = new UiTextBox(TEXT_W, FIELD_H, "", new Runnable() {
                public void run() {
                    write(property, holder[0].text());
                }
            });
            holder[0] = box;
            box.setText(String.valueOf(property.value()));
            textFields.put(key, box);
        }
        return box;
    }

    private UiTextBox numberFor(String key, final Property property) {
        final UiTextBox[] holder = new UiTextBox[1];
        UiTextBox box = textFields.get(key);
        if (box == null) {
            box = new UiTextBox(NUMBER_W, FIELD_H, "", new Runnable() {
                public void run() {
                    try {
                        double value = Double.parseDouble(holder[0].text().trim());
                        OptionPanel.this.write(property, numeric(property, value));
                    } catch (NumberFormatException ignored) {
                        holder[0].setText(String.valueOf(property.value()));
                    }
                }
            });
            holder[0] = box;
            box.setText(String.valueOf(property.value()));
            textFields.put(key, box);
        }
        return box;
    }

    private UiKeybindBox keybindFor(String key, final Property property) {
        UiKeybindBox box = keybinds.get(key);
        if (box == null) {
            final String boundKey = key;
            box = new UiKeybindBox(new UiKeybindBox.KeyReader() {
                public int keyCode() {
                    return intValue(property.value(), 0);
                }
            }, new Runnable() {
                public void run() {
                    captureKey = boundKey;
                    binding.beginKeyCapture();
                }
            });
            keybinds.put(key, box);
        }
        return box;
    }

    private void write(Property property, Object value) {
        write(property, value, true);
    }

    private void write(Property property, Object value, boolean save) {
        try {
            binding.write(property, value);
            if (save) {
                binding.save();
            }
        } catch (IllegalArgumentException rejected) {
            binding.notice(rejected.getMessage());
        }
    }

    private void endCapture() {
        if (captureKey != null) {
            captureKey = null;
            binding.endKeyCapture();
        }
    }

    /* ── the colour picker ──────────────────────────────────────────────── */

    /** The colour popover box, anchored under its swatch. */
    private static Rect pickerBox(Rect swatch) {
        return new Rect(swatch.x - 46.0F, swatch.y + 24.0F, 100.0F, 100.0F);
    }

    private void drawPicker(Rect swatch, Property property, double mx, double my) {
        Rect box = pickerBox(swatch);
        Rect strip = Picker.hueStrip(box);
        int color = intValue(property.value(), OPAQUE_WHITE);
        float hue = hueOf(color);
        int hueColor = Color.HSBtoRGB(hue, 1.0F, 1.0F) | 0xFF000000;

        UiCanvas.roundRect(box.x - 8.0F, box.y - 8.0F, box.w + 28.0F, box.h + 16.0F, 8.0F,
            UiTheme.withAlpha(PICKER_BACKDROP, PICKER_BACKDROP_ALPHA));
        UiCanvas.scissor(box.x, box.y, box.w, box.h);
        UiCanvas.gradientRoundRect(box.x, box.y, box.w, box.h, 0.0F, hueColor, 0xFFFFFFFF);
        UiCanvas.gradientRoundRect(box.x, box.y, box.w, box.h, 0.0F, 0x00000000, 0xFF000000);
        UiCanvas.clearScissor();

        int[] stops = {0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF, 0xFF0000FF, 0xFFFF00FF, 0xFFFF0000};
        float bandH = box.h / 6.0F;
        for (int i = 0; i < 6; i++) {
            UiCanvas.gradientRoundRect(strip.x, box.y + i * bandH, strip.w, bandH + 0.5F, 0.0F,
                stops[i], stops[i + 1]);
        }
        float[] hsv = new float[3];
        Color.RGBtoHSB((color >> 16) & 0xFF, (color >> 8) & 0xFF, color & 0xFF, hsv);
        float markerX = box.x + hsv[1] * box.w;
        float markerY = box.y + (1.0F - hsv[2]) * box.h;
        UiCanvas.circle(markerX, markerY, 3.0F, 0xFFFFFFFF);
        UiCanvas.circle(markerX, markerY, 2.0F, color);
        UiCanvas.roundRect(strip.x - 2.0F, box.y + hue * box.h - 1.5F, strip.w + 4.0F, 3.0F, 1.5F,
            0xFFFFFFFF);

        picker.update(box, property, hue, mx, my, new Picker.ValueSink() {
            public void set(int argb) {
                write(property, Integer.valueOf(argb), false);
            }
        });
    }

    private static final class Picker {
        interface ValueSink {
            void set(int argb);
        }

        private boolean pickingSv;
        private boolean pickingHue;

        /** The hue strip to the right of the saturation/value square. */
        static Rect hueStrip(Rect box) {
            return new Rect(box.x + box.w + 6.0F, box.y, 12.0F, box.h);
        }

        /**
         * Follows a held mouse: the square sets saturation and value, the strip sets the hue.
         *
         * @param hue the hue the swatch currently has, so a saturation pick keeps it
         */
        void update(Rect box, Property property, float hue, double mx, double my, ValueSink sink) {
            if (!org.lwjgl.input.Mouse.isButtonDown(0)) {
                pickingSv = false;
                pickingHue = false;
                return;
            }
            if (pickingSv && box.contains(mx, my)) {
                float s = (float) ((mx - box.x) / box.w);
                float v = (float) (1.0D - (my - box.y) / box.h);
                int picked = Color.HSBtoRGB(hue, Math.max(0.02F, s), Math.max(0.02F, v));
                sink.set(picked | 0xFF000000);
            } else if (pickingHue && hueStrip(box).contains(mx, my)) {
                float pickedHue = (float) ((my - box.y) / box.h);
                int current = intValue(property.value(), OPAQUE_WHITE);
                float[] hsv = new float[3];
                Color.RGBtoHSB((current >> 16) & 0xFF, (current >> 8) & 0xFF, current & 0xFF, hsv);
                int picked = Color.HSBtoRGB(pickedHue, Math.max(0.15F, hsv[1]),
                    Math.max(0.15F, hsv[2]));
                sink.set(picked | 0xFF000000);
            }
        }

        boolean click(Rect box, double mx, double my) {
            if (box.contains(mx, my)) {
                pickingSv = true;
                return true;
            }
            if (hueStrip(box).contains(mx, my)) {
                pickingHue = true;
                return true;
            }
            return false;
        }
    }

    /* ── value helpers ─────────────────────────────────────────────────── */

    private static int intValue(Object value, int fallback) {
        return value instanceof Number ? ((Number) value).intValue() : fallback;
    }

    private static double numberValue(Object value) {
        return value instanceof Number ? ((Number) value).doubleValue() : 0.0D;
    }

    /** Writes a number in the property's own storage type, so a float setting stays a float. */
    private static Object numeric(Property property, double value) {
        switch (property.type()) {
            case INTEGER:
            case LONG:
                return Integer.valueOf((int) Math.round(value));
            default:
                return Double.valueOf(value);
        }
    }

    private static float hueOf(int argb) {
        float[] hsv = new float[3];
        Color.RGBtoHSB((argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF, hsv);
        return hsv[0];
    }
}
