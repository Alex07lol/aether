package dev.aether.config;

import dev.aether.TestSupport;
import dev.aether.config.property.Property;
import dev.aether.config.property.PropertyCodec;
import dev.aether.config.property.PropertyType;
import dev.aether.keybind.KeybindBinding;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Guards the typed property model: every kind stores a canonical value, serialises it and reads it
 * back, clamps numbers into their declared bounds, refuses values of the wrong shape, and hides
 * itself only while its dependency says so - without losing the value it holds.
 */
public final class PropertyTest {

    public static void main(String[] args) {
        typedValues();
        serialisation();
        validation();
        dependencies();
        listsAndKeybinds();
        System.out.println("PropertyTest passed");
    }

    private static void typedValues() {
        Property enabled = Property.bool("enabled", "Enabled", true);
        TestSupport.assertTrue(enabled.asBoolean(), "a boolean property starts at its default");
        enabled.set(Boolean.FALSE);
        TestSupport.assertTrue(!enabled.asBoolean(), "and can be switched");
        TestSupport.assertTrue(!enabled.isDefault(), "which is now a modification");
        enabled.reset();
        TestSupport.assertTrue(enabled.isDefault(), "reset restores the default");

        Property scale = Property.range("scale", "Scale", 1.0D, 0.5D, 2.0D, 0.1D);
        TestSupport.assertEquals(Double.valueOf(1.0D), Double.valueOf(scale.asDouble()),
            "a range keeps its default");
        scale.set(Double.valueOf(1.25D));
        TestSupport.assertEquals(Double.valueOf(1.3D), Double.valueOf(scale.asDouble()),
            "a range snaps onto its step");
        scale.set(Double.valueOf(99.0D));
        TestSupport.assertEquals(Double.valueOf(2.0D), Double.valueOf(scale.asDouble()),
            "and clamps into its bounds");

        Property count = Property.integer("count", "Count", 5, 0, 10, 2);
        count.set(Integer.valueOf(7));
        TestSupport.assertEquals(Integer.valueOf(8), Integer.valueOf(count.asInt()),
            "an integer slider snaps to its step");
        count.set(Integer.valueOf(4));
        TestSupport.assertEquals(Integer.valueOf(4), Integer.valueOf(count.asInt()),
            "an exact step is kept");

        Property offset = Property.integer("offset", "Offset", 3, 1, 11, 2);
        offset.set(Integer.valueOf(4));
        TestSupport.assertEquals(Integer.valueOf(5), Integer.valueOf(offset.asInt()),
            "snapping is anchored at the minimum, like the setting model's own Range.snap");

        Property mode = Property.choice("mode", "Mode", "Nope", "Detail", "Simple");
        TestSupport.assertEquals("Detail", mode.asString(),
            "an unknown default falls back to the first option");
        mode.set("Nonsense");
        TestSupport.assertEquals("Detail", mode.asString(),
            "an unknown option falls back rather than storing junk");
        mode.set("Simple");
        TestSupport.assertEquals("Simple", mode.asString(), "a listed option sticks");
    }

    private static void serialisation() {
        Property colour = Property.color("text_color", "Text Colour", 0xFF3366CC);
        TestSupport.assertEquals("#FF3366CC", colour.serialised(), "colours use #AARRGGBB");
        colour.restore("#3366CC");
        TestSupport.assertEquals(Integer.valueOf(0xFF3366CC), Integer.valueOf(colour.asColor()),
            "a six-digit colour is read as opaque");
        colour.restore("0xCC112233");
        TestSupport.assertEquals(Integer.valueOf(0xCC112233), Integer.valueOf(colour.asColor()),
            "a hex integer is accepted");

        Property decimal = Property.numberField("opacity", "Opacity", 1.0D, 0.0D, 1.0D, 0.05D);
        decimal.restore("0.35");
        TestSupport.assertEquals(Double.valueOf(0.35D), Double.valueOf(decimal.asDouble()),
            "a decimal round-trips through its serialised form");
        TestSupport.assertEquals("0.35", decimal.serialised(), "and serialises the same way");

        Property text = Property.text("prefix", "Prefix", "gg");
        text.restore("");
        TestSupport.assertEquals("", text.asString(), "an empty string is a value, not a missing one");

        TestSupport.assertEquals(Integer.valueOf(0x80112233), Integer.valueOf((Integer) PropertyCodec.decode(
            PropertyType.COLOR, "#80112233")), "the codec reads an alpha colour");
    }

    private static void validation() {
        Property bounded = Property.range("amount", "Amount", 1.0D, 0.0D, 10.0D, 1.0D);
        TestSupport.assertEquals(null, bounded.validate(Double.valueOf(5.0D)),
            "an in-range value validates");
        TestSupport.assertEquals(null, bounded.validate(Double.valueOf(50.0D)),
            "an out-of-range number validates, because it is clamped rather than rejected");
        bounded.set(Double.valueOf(50.0D));
        TestSupport.assertEquals(Double.valueOf(10.0D), Double.valueOf(bounded.asDouble()),
            "and the clamp happens on the way in");
        TestSupport.assertTrue(bounded.validate("not a number") != null,
            "a non-numeric value is refused with a message");
        TestSupport.assertTrue(bounded.validate(null) != null, "a missing value is refused");

        Property mode = Property.choice("mode", "Mode", "A", "A", "B");
        TestSupport.assertEquals(null, mode.validate("B"), "a listed option validates");
        TestSupport.assertTrue(mode.validate("C") != null, "an unlisted option is refused");
    }

    private static void dependencies() {
        Property custom = Property.bool("custom_color", "Custom Colour", false);
        Property colour = Property.color("text_color", "Text Colour", 0xFFFFFFFF)
            .dependsOn("custom_color", "true");

        ConfigSchema schema = ConfigSchema.builder("test", "Test")
            .add(custom)
            .add(colour)
            .build();

        TestSupport.assertTrue(!schema.visible().contains(colour),
            "a dependent control is hidden while its parent is off");
        colour.set(Integer.valueOf(0xFF00FF00));
        custom.set(Boolean.TRUE);
        TestSupport.assertTrue(schema.visible().contains(colour),
            "and appears when the parent is switched on");
        TestSupport.assertEquals(Integer.valueOf(0xFF00FF00), Integer.valueOf(colour.asColor()),
            "hiding a control never loses its value");

        Property advanced = Property.choice("detail", "Detail", "Normal", "Normal", "Advanced")
            .dependsOn("detail_level", "Advanced");
        TestSupport.assertTrue(!advanced.isHidden(null),
            "a dependency on a missing parent leaves the control visible rather than hiding a typo");

        Property offGrid = Property.integer("steps", "Steps", 3, 0, 10, 2);
        TestSupport.assertEquals(Integer.valueOf(4), Integer.valueOf(((Number) offGrid.defaultValue()).intValue()),
            "a default is snapped onto the slider's grid when the bounds are attached");
        TestSupport.assertTrue(offGrid.isDefault(), "so a fresh property is not already modified");
    }

    private static void listsAndKeybinds() {
        List<String> defaults = new ArrayList<String>(Arrays.asList("FPS", "CPS"));
        Property list = Property.textList("lines", "Lines", defaults);
        TestSupport.assertEquals(2, list.asStrings().size(), "a text list starts with its defaults");
        list.set(Arrays.asList("Line one", "Line, with a comma", "Back\\slash"));
        TestSupport.assertEquals(3, list.asStrings().size(), "a comma inside a value does not split it");
        TestSupport.assertEquals("Line, with a comma", list.asStrings().get(1), "the comma survives");
        TestSupport.assertEquals("Back\\slash", list.asStrings().get(2), "so does a backslash");

        Property numbers = Property.numberList("weights", "Weights", Arrays.asList(Double.valueOf(1.0D)));
        numbers.set(Arrays.asList("0.5", "2"));
        TestSupport.assertEquals(2, numbers.asNumbers().size(), "a number list holds numbers");
        TestSupport.assertEquals(Double.valueOf(2.0D), numbers.asNumbers().get(1), "parsed from text");

        Property multi = Property.multiChoice("show", "Show", Arrays.asList("Name"), "Name", "Health", "Skin");
        multi.set(Arrays.asList("Skin", "Nonsense", "Name"));
        TestSupport.assertEquals(2, multi.asStrings().size(), "unknown options are dropped");
        TestSupport.assertTrue(multi.asStrings().contains("Skin"), "known options are kept");

        Property key = Property.keybind("keybind", "Keybind", 30);
        TestSupport.assertEquals(KeybindBinding.Device.KEYBOARD, key.asKeybind().device(),
            "a legacy int default becomes a keyboard binding");
        key.set(KeybindBinding.mouse(2));
        TestSupport.assertEquals(KeybindBinding.Device.MOUSE, key.asKeybind().device(),
            "a mouse binding is representable");
        TestSupport.assertEquals("mouse:2:", key.serialised(), "and serialises with its device");
        key.restore("keyboard:44:ctrl+shift");
        TestSupport.assertTrue(key.asKeybind().ctrl(), "modifiers come back");
        TestSupport.assertTrue(key.asKeybind().shift(), "all of them");
        TestSupport.assertEquals(44, key.asKeybind().code(), "with the key code");
    }
}
