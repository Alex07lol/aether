package dev.aether.config;

import dev.aether.TestSupport;
import dev.aether.config.property.Property;
import dev.aether.config.property.PropertyType;
import java.util.Arrays;
import java.util.Map;

/** Guards ConfigSchema round-trips: every property type survives snapshot → apply unchanged. */
public final class ConfigRoundTripTest {

    public static void main(String[] args) {
        testTypedValues();
        testSerialisationRoundTrip();
        testValidationAndDependencies();
        testClientSchemaRoundTrip();
        testProfileRoundTrip();
        System.out.println("ConfigRoundTripTest passed");
    }

    /** Best-effort clone: rebuild a property with the same id/label/type/defaults. */
    private static Property cloneProperty(Property p) {
        switch (p.type()) {
            case BOOLEAN:
                return Property.bool(p.id(), p.label(), p.asBoolean());
            case INTEGER:
                return p.isBounded()
                    ? Property.integer(p.id(), p.label(), p.asInt(), (int) p.min(), (int) p.max(), (int) p.step())
                    : Property.integer(p.id(), p.label(), p.asInt());
            case LONG:
                return Property.longNumber(p.id(), p.label(), p.asLong());
            case FLOAT:
            case DOUBLE:
                return Property.decimal(p.id(), p.label(), p.asDouble());
            case RANGE:
                return Property.range(p.id(), p.label(), p.asDouble(), p.min(), p.max(), p.step());
            case NUMBER_FIELD:
                return Property.numberField(p.id(), p.label(), p.asDouble(), p.min(), p.max(), p.step());
            case TEXT:
                return Property.text(p.id(), p.label(), p.asString());
            case CHOICE:
                return Property.choice(p.id(), p.label(), p.asString(), p.options().toArray(new String[0]));
            case MULTI_CHOICE:
                return Property.multiChoice(p.id(), p.label(), p.asStrings(), p.options().toArray(new String[0]));
            case COLOR:
                return Property.color(p.id(), p.label(), p.asColor());
            case KEYBIND:
                return Property.keybind(p.id(), p.label(), p.asKeybind());
            case TEXT_LIST:
                return Property.textList(p.id(), p.label(), p.asStrings());
            case NUMBER_LIST:
                return Property.numberList(p.id(), p.label(), p.asNumbers());
            case FILE:
                return Property.file(p.id(), p.label(), p.asString());
            default:
                return Property.text(p.id(), p.label(), p.asString());
        }
    }

    /** Round-trip a single typed property through snapshot/apply. */
    private static void roundTrip(String id, Property prop, Object changed) {
        Property original = cloneProperty(prop);
        original.set(changed);

        ConfigSchema schema = ConfigSchema.builder("test", "Test").add(original).build();
        Map<String, String> snap = schema.snapshot("");

        // Fresh property at default, then apply the snapshot.
        Property fresh = cloneProperty(prop);
        ConfigSchema schema2 = ConfigSchema.builder("test2", "Test2").add(fresh).build();
        schema2.applySnapshot(snap, "");

        TestSupport.assertEquals(original.value(), schema2.find(id).value(),
            "Round-trip failed for '" + id + "'");
    }

    private static void testTypedValues() {
        // Boolean
        roundTrip("b", Property.bool("b", "Boolean", true), Boolean.FALSE);
        // Integer (bounded)
        roundTrip("i", Property.integer("i", "Integer", 42, 0, 100, 5), Integer.valueOf(99));
        // Text
        roundTrip("t", Property.text("t", "Text", "hello world"), "changed");
        // Colour
        roundTrip("c", Property.color("c", "Colour", 0xFF3366CC), Integer.valueOf(0xFF00FF00));
        // Keybind
        roundTrip("k", Property.keybind("k", "Keybind", 30), Integer.valueOf(44));
        // Choice
        roundTrip("ch", Property.choice("ch", "Choice", "A", "A", "B", "C"), "C");
        // Multi-choice
        roundTrip("mc", Property.multiChoice("mc", "Multi", Arrays.asList("A"), "A", "B", "C"),
            Arrays.asList("B", "C"));
        // Text list
        roundTrip("tl", Property.textList("tl", "Lines", Arrays.asList("FPS", "CPS")), Arrays.asList("Line one", "Line two"));
        // Number list
        roundTrip("nl", Property.numberList("nl", "Weights", Arrays.asList(1.0D)), Arrays.asList(0.5D, 2.0D));
        // Long number
        roundTrip("ln", Property.longNumber("ln", "Long", 12345L), Long.valueOf(99999L));
        // Number field (double, bounded)
        roundTrip("nf", Property.numberField("nf", "NumberField", 0.5D, 0.0D, 1.0D, 0.1D), Double.valueOf(0.7D));
        // File
        roundTrip("f", Property.file("f", "File", "path/to/file"), "new/path");
    }

    /** Values snap → document → apply cycle matches the original values. */
    private static void testSerialisationRoundTrip() {
        ConfigSchema schema = ConfigSchema.builder("test", "Test")
            .add(Property.bool("b", "Boolean", true))
            .add(Property.integer("i", "Integer", 42))
            .add(Property.text("t", "Text", "sample"))
            .add(Property.color("c", "Colour", 0xFF3366CC))
            .add(Property.keybind("k", "Keybind", 30))
            .add(Property.choice("ch", "Choice", "A", "A", "B", "C"))
            .build();

        schema.find("b").set(Boolean.FALSE);
        schema.find("i").set(Integer.valueOf(99));
        schema.find("t").set("changed");
        schema.find("ch").set("C");

        Map<String, String> snap = schema.snapshot("");

        ConfigSchema schema2 = ConfigSchema.builder("test2", "Test2")
            .add(Property.bool("b", "Boolean", true))
            .add(Property.integer("i", "Integer", 42))
            .add(Property.text("t", "Text", "sample"))
            .add(Property.color("c", "Colour", 0xFF3366CC))
            .add(Property.keybind("k", "Keybind", 30))
            .add(Property.choice("ch", "Choice", "A", "A", "B", "C"))
            .build();

        schema2.applySnapshot(snap, "");

        for (Property p : schema.all()) {
            TestSupport.assertEquals(p.value(), schema2.find(p.id()).value(),
                "Snapshot round-trip failed for '" + p.id() + "'");
        }

        // Also verify via apply(document, prefix)
        ConfigDocument.Builder builder = ConfigDocument.builder();
        schema.write(builder, "prefix");
        ConfigDocument document = builder.build();

        ConfigSchema schema3 = ConfigSchema.builder("test3", "Test3")
            .add(Property.bool("b", "Boolean", true))
            .add(Property.integer("i", "Integer", 42))
            .add(Property.text("t", "Text", "sample"))
            .add(Property.color("c", "Colour", 0xFF3366CC))
            .add(Property.keybind("k", "Keybind", 30))
            .add(Property.choice("ch", "Choice", "A", "A", "B", "C"))
            .build();

        schema3.apply(document, "prefix");

        for (Property p : schema.all()) {
            TestSupport.assertEquals(p.value(), schema3.find(p.id()).value(),
                "Document apply round-trip failed for '" + p.id() + "'");
        }
    }

    /** Validation and dependency gating survive a round trip. */
    private static void testValidationAndDependencies() {
        ConfigSchema schema = ConfigSchema.builder("test", "Test")
            .add(Property.bool("custom_color", "Custom Colour", false))
            .add(Property.color("text_color", "Text Colour", 0xFFFFFFFF)
                .dependsOn("custom_color", "true"))
            .build();

        Map<String, String> snap = schema.snapshot("");

        ConfigSchema schema2 = ConfigSchema.builder("test2", "Test2")
            .add(Property.bool("custom_color", "Custom Colour", false))
            .add(Property.color("text_color", "Text Colour", 0xFFFFFFFF)
                .dependsOn("custom_color", "true"))
            .build();

        schema2.applySnapshot(snap, "");

        TestSupport.assertTrue(!schema2.visible().contains(schema2.find("text_color")),
            "text_color hidden when custom_color is off after round-trip");

        schema2.find("custom_color").set(Boolean.TRUE);
        TestSupport.assertTrue(schema2.visible().contains(schema2.find("text_color")),
            "text_color appears when custom_color is on after round-trip");

        TestSupport.assertTrue(schema2.find("text_color").validate("not a colour") != null,
            "validation rejects bad values after round-trip");
    }

    /** Client schema round-trips like a real profile snapshot. */
    private static void testClientSchemaRoundTrip() {
        ConfigSchema clientSchema = ConfigSchema.builder("aether", "Aether Client")
            .add(Property.choice("renderer", "Renderer", "OpenGL", "OpenGL", "Vulkan"))
            .add(Property.choice("theme", "Theme", "Default", "Default", "Frost"))
            .add(Property.bool("save_on_close", "Save on close", true))
            .add(Property.bool("show_tooltips", "Show tooltips", true))
            .add(Property.bool("invert_scroll", "Invert scroll", false))
            .build();

        clientSchema.find("theme").set("Frost");
        clientSchema.find("show_tooltips").set(Boolean.FALSE);

        Map<String, String> snap = clientSchema.snapshot("");

        ConfigSchema schema2 = ConfigSchema.builder("aether2", "Aether Client2")
            .add(Property.choice("renderer", "Renderer", "OpenGL", "OpenGL", "Vulkan"))
            .add(Property.choice("theme", "Theme", "Default", "Default", "Frost"))
            .add(Property.bool("save_on_close", "Save on close", true))
            .add(Property.bool("show_tooltips", "Show tooltips", true))
            .add(Property.bool("invert_scroll", "Invert scroll", false))
            .build();

        schema2.applySnapshot(snap, "");

        for (Property p : clientSchema.all()) {
            TestSupport.assertEquals(p.value(), schema2.find(p.id()).value(),
                "Client schema round-trip failed for '" + p.id() + "'");
        }
    }

    /** Profile snapshot → apply round-trip mirrors the config file path. */
    private static void testProfileRoundTrip() {
        ConfigSchema clientSchema = ConfigSchema.builder("aether", "Aether Client")
            .add(Property.bool("show_tooltips", "Show tooltips", true))
            .add(Property.bool("invert_scroll", "Invert scroll", false))
            .build();

        clientSchema.find("show_tooltips").set(Boolean.FALSE);
        clientSchema.find("invert_scroll").set(Boolean.TRUE);

        Map<String, String> snap = clientSchema.snapshot("");

        ConfigSchema schema2 = ConfigSchema.builder("aether2", "Aether Client2")
            .add(Property.bool("show_tooltips", "Show tooltips", true))
            .add(Property.bool("invert_scroll", "Invert scroll", false))
            .build();

        schema2.applySnapshot(snap, "");

        for (Property p : clientSchema.all()) {
            TestSupport.assertEquals(p.value(), schema2.find(p.id()).value(),
                "Profile-style round-trip failed for '" + p.id() + "'");
        }
    }
}
