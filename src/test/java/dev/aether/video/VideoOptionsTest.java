package dev.aether.video;

import dev.aether.AetherClient;
import dev.aether.TestSupport;
import dev.aether.config.ConfigSchema;
import dev.aether.config.property.Property;
import dev.aether.module.ClientModule.ModuleState;
import dev.aether.module.ModuleRegistry;

import java.nio.file.Paths;

/**
 * Guards the video page's model: the rows exist, a row writes the setting it names, sync reads the
 * live value back, the model clamps what the game cannot show, and an Aether performance row toggles
 * the same module the Modules page does.
 */
public final class VideoOptionsTest {

    public static void main(String[] args) {
        AetherClient client = new AetherClient(Paths.get("build", "test-config", "video.json"));
        ModuleRegistry modules = client.modules();
        MemoryVideoSettings settings = new MemoryVideoSettings();
        ConfigSchema schema = VideoOptions.schema(modules);

        TestSupport.assertEquals(9, VideoOptions.ids(schema).size(),
            "the page shows every row it promises");

        VideoOptions.apply(settings, modules, "render_distance", Integer.valueOf(12));
        TestSupport.assertEquals(12, settings.renderDistance(), "a slider writes the option");
        VideoOptions.apply(settings, modules, "max_framerate", Double.valueOf(165.0D));
        TestSupport.assertEquals(165, settings.maxFramerate(), "a decimal slider writes an int");
        VideoOptions.apply(settings, modules, "particles", "Minimal");
        TestSupport.assertEquals(2, settings.particles(), "a choice pill writes its index");
        VideoOptions.apply(settings, modules, "clouds", Integer.valueOf(1));
        TestSupport.assertEquals(1, settings.clouds(), "a numeric choice is accepted too");
        VideoOptions.apply(settings, modules, "smooth_lighting", Boolean.TRUE);
        TestSupport.assertTrue(settings.smoothLighting(), "and a switch writes a boolean");

        VideoOptions.sync(schema, settings, modules);
        Property distance = schema.find("render_distance");
        TestSupport.assertEquals(12, distance.asInt(), "sync reads the live value back into the row");
        TestSupport.assertTrue(schema.find("particles").asString().equals("Minimal"),
            "including the choice it resolves to");

        settings.setRenderDistance(99);
        TestSupport.assertEquals(VideoOptions.MAX_RENDER_DISTANCE, settings.renderDistance(),
            "the model clamps a value the game could not show");
        settings.setBrightness(-1.0D);
        TestSupport.assertEquals(0.0D, settings.brightness(), "in both directions");

        VideoOptions.apply(settings, modules, "module." + VideoOptions.FPS_LIMITER, Boolean.TRUE);
        TestSupport.assertEquals(ModuleState.ENABLED, modules.get(VideoOptions.FPS_LIMITER).state(),
            "an Aether row toggles its module");
        VideoOptions.sync(schema, settings, modules);
        TestSupport.assertTrue(schema.find("module." + VideoOptions.FPS_LIMITER).asBoolean(),
            "and sync shows the module's state");

        VideoOptions.apply(settings, modules, "no_such_row", Boolean.TRUE);
        VideoOptions.apply(settings, modules, null, Boolean.TRUE);
        TestSupport.assertTrue(true, "an unknown row is ignored rather than thrown");

        settings.save();
        TestSupport.assertEquals(1, settings.savedCount(), "save reaches the game options");

        System.out.println("VideoOptionsTest passed");
    }
}
