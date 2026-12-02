package dev.aether.config;

import dev.aether.AetherClient;
import dev.aether.TestSupport;
import dev.aether.config.property.Property;
import dev.aether.module.ClientModule;
import dev.aether.module.setting.Setting;

import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Guards the central configuration model against the one failure that would make it worthless: a
 * second, drifting definition of a setting. Every registered setting must appear as a property, every
 * write must reach the setting the module actually reads, and a reset must restore what the module
 * declares - not what the index guessed.
 */
public final class ModuleConfigIndexTest {

    public static void main(String[] args) {
        AetherClient client = new AetherClient(Paths.get("build", "test-config", "index.json"));
        ModuleConfigIndex index = client.config();

        coverage(client, index);
        writesReachTheSetting(index);
        resetRestoresDeclaredDefaults(index);
        searchFindsModulesAndOptions(index);
        copyAndPasteRoundTrip(index);
        clientSchemaIsLive(client);
        System.out.println("ModuleConfigIndexTest passed (" + index.moduleCount() + " modules, "
            + index.propertyCount() + " properties)");
    }

    private static void coverage(AetherClient client, ModuleConfigIndex index) {
        int settings = 0;
        for (ClientModule module : client.modules().all()) {
            ConfigSchema schema = index.findSchema(module.metadata().id());
            TestSupport.assertTrue(schema != null,
                "every registered module has a configuration schema: " + module.metadata().id());
            TestSupport.assertEquals(module.metadata().name(), schema.name(),
                "the schema takes the module's own name");
            TestSupport.assertTrue(schema.find("enabled") != null,
                "every schema carries the module's real enabled state");
            TestSupport.assertEquals(schema.size() - 1, index.optionCount(module.metadata().id()),
                "a card counts the module's options without its enable switch");

            for (Setting<?> setting : module.settings()) {
                settings++;
                Property property = schema.find(setting.id());
                TestSupport.assertTrue(property != null,
                    module.metadata().id() + "." + setting.id() + " is missing from the typed model");
                TestSupport.assertEquals(setting.label(), property.label(),
                    "the property keeps the setting's own label");
                if (setting.hasRange()) {
                    TestSupport.assertTrue(property.isBounded(),
                        setting.id() + " lost its slider bounds in the wrap");
                    TestSupport.assertEquals(Double.valueOf(setting.range().min()),
                        Double.valueOf(property.min()), "the minimum is the setting's own");
                    TestSupport.assertEquals(Double.valueOf(setting.range().max()),
                        Double.valueOf(property.max()), "so is the maximum");
                    TestSupport.assertEquals(Double.valueOf(setting.range().step()),
                        Double.valueOf(property.step()), "and the step");
                }
                if (setting.hasChoices()) {
                    TestSupport.assertEquals(setting.choices().size(), property.options().size(),
                        setting.id() + " lost options in the wrap");
                }
            }
        }
        TestSupport.assertTrue(settings > 100, "expected the full built-in setting set, saw " + settings);
        TestSupport.assertTrue(index.propertyCount() >= settings,
            "the index holds at least one property per setting");
        TestSupport.assertEquals(0, index.optionCount("no.such.module"),
            "an unknown module has no options to count");
    }

    private static void writesReachTheSetting(ModuleConfigIndex index) {
        Property brightness = index.property("graphics.fullbright", "brightness");
        TestSupport.assertTrue(brightness != null, "fullbright exposes its brightness");

        index.set("graphics.fullbright", "brightness", Integer.valueOf(40));
        TestSupport.assertEquals(Integer.valueOf(40),
            Integer.valueOf(((Number) brightness.value()).intValue()), "the property follows the write");
        TestSupport.assertEquals(Integer.valueOf(40), Integer.valueOf(settingValue(index, "graphics.fullbright", "brightness")),
            "the write reached the module's own setting");

        // The documented clamping of the setting model must still apply through the index.
        index.set("graphics.fullbright", "brightness", Integer.valueOf(500));
        TestSupport.assertEquals(Integer.valueOf(100),
            Integer.valueOf(settingValue(index, "graphics.fullbright", "brightness")),
            "the index normalises through the setting, not around it");

        boolean turnedOn = index.set("graphics.fullbright", "enabled", Boolean.TRUE);
        TestSupport.assertTrue(turnedOn, "enabling a module through the index reports a change");
        TestSupport.assertEquals(Boolean.TRUE,
            Boolean.valueOf(index.property("graphics.fullbright", "enabled").asBoolean()),
            "and the schema reflects it");
        TestSupport.assertEquals(Boolean.FALSE,
            Boolean.valueOf(index.set("graphics.fullbright", "enabled", Boolean.TRUE)),
            "setting the same state twice reports no change");
    }

    private static void resetRestoresDeclaredDefaults(ModuleConfigIndex index) {
        index.set("graphics.fullbright", "brightness", Integer.valueOf(10));
        index.reset("graphics.fullbright", "brightness");
        Property brightness = index.property("graphics.fullbright", "brightness");
        TestSupport.assertTrue(brightness.isDefault(),
            "reset puts the property back on its declared default");
        TestSupport.assertEquals(Integer.valueOf(((Number) brightness.defaultValue()).intValue()),
            Integer.valueOf(settingValue(index, "graphics.fullbright", "brightness")),
            "and the setting holds that same default again");

        index.set("graphics.fullbright", "brightness", Integer.valueOf(20));
        int changed = index.resetModule("graphics.fullbright");
        TestSupport.assertTrue(changed >= 1, "resetModule reports how many options it moved");
        TestSupport.assertTrue(index.property("graphics.fullbright", "brightness").isDefault(),
            "and every option is back on its default");
        index.set("graphics.fullbright", "enabled", Boolean.FALSE);
    }

    private static void searchFindsModulesAndOptions(ModuleConfigIndex index) {
        List<ModuleConfigIndex.Hit> byName = index.search("fullbright");
        TestSupport.assertTrue(!byName.isEmpty(), "a module can be found by name");
        TestSupport.assertEquals("graphics.fullbright", byName.get(0).schemaId(),
            "the module itself outranks its options");

        List<ModuleConfigIndex.Hit> byOption = index.search("brightness");
        boolean foundSetting = false;
        for (ModuleConfigIndex.Hit hit : byOption) {
            if ("brightness".equals(hit.propertyId())) {
                foundSetting = true;
            }
        }
        TestSupport.assertTrue(foundSetting, "an option can be found by its label");

        TestSupport.assertTrue(index.search("zzzzzzz").isEmpty(),
            "a query that matches nothing returns nothing");
        TestSupport.assertTrue(index.search("").isEmpty(),
            "an empty query returns nothing");
    }

    private static void copyAndPasteRoundTrip(ModuleConfigIndex index) {
        index.set("graphics.fullbright", "brightness", Integer.valueOf(70));
        Map<String, String> copied = index.copyModule("graphics.fullbright");
        TestSupport.assertTrue(copied.containsKey("brightness"), "a copy carries the module's options");

        index.set("graphics.fullbright", "brightness", Integer.valueOf(30));
        int applied = index.pasteModule("graphics.fullbright", copied);
        TestSupport.assertTrue(applied >= 1, "a paste applies at least one value");
        TestSupport.assertEquals(Integer.valueOf(70),
            Integer.valueOf(settingValue(index, "graphics.fullbright", "brightness")),
            "and the pasted value reaches the setting");

        Map<String, String> hostile = new LinkedHashMap<String, String>();
        hostile.put("brightness", "999999");
        hostile.put("does_not_exist", "1");
        index.pasteModule("graphics.fullbright", hostile);
        TestSupport.assertEquals(Integer.valueOf(100),
            Integer.valueOf(settingValue(index, "graphics.fullbright", "brightness")),
            "a pasted value outside the range is clamped, not stored raw");
        index.set("graphics.fullbright", "brightness", Integer.valueOf(30));
    }

    private static void clientSchemaIsLive(AetherClient client) {
        client.setClientProperty("invert_scroll", Boolean.TRUE);
        TestSupport.assertTrue(client.preferences().invertScroll(),
            "a client option written through the schema reaches the preference");
        TestSupport.assertTrue(client.clientSchema().find("invert_scroll").asBoolean(),
            "and the schema keeps the value");
        client.setClientProperty("invert_scroll", Boolean.FALSE);
        TestSupport.assertTrue(!client.preferences().invertScroll(), "and can be switched back");

        client.setClientProperty("renderer", "VULKAN");
        TestSupport.assertEquals("VULKAN", client.renderer().requestedMode().name(),
            "the renderer choice is a real client property");
        client.setClientProperty("renderer", "OPENGL");
        TestSupport.assertEquals("OPENGL", client.renderer().requestedMode().name(),
            "and can be set back to the stable backend");
    }

    private static int settingValue(ModuleConfigIndex index, String moduleId, String settingId) {
        ConfigSchema schema = index.schema(moduleId);
        Property property = schema.get(settingId);
        return ((Number) property.value()).intValue();
    }
}
