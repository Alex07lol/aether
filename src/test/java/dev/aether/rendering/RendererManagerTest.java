package dev.aether.rendering;

import dev.aether.TestSupport;
import dev.aether.config.ConfigDocument;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Guards the renderer decision: OpenGL is always available, a Vulkan preference never counts as
 * support, a failed Vulkan start is recorded and not retried automatically, and the diagnostics say
 * what happened. This is the behaviour that keeps a broken backend from becoming a client that
 * cannot start.
 */
public final class RendererManagerTest {

    public static void main(String[] args) throws Exception {
        unavailableVulkan();
        availableVulkan();
        failureLatch();
        diagnostics();
        System.out.println("RendererManagerTest passed");
    }

    private static RendererManager unavailableManager() {
        return new RendererManager(RendererCapabilities.openGl("4.6", "Test GPU"),
            RendererCapabilities.unavailable(RendererMode.VULKAN,
                RendererCapabilities.Reason.NATIVE_RENDERER_NOT_BUNDLED,
                "this build ships no Vulkan renderer"));
    }

    private static void unavailableVulkan() {
        RendererManager manager = unavailableManager();
        TestSupport.assertEquals(RendererMode.OPENGL, manager.requestedMode(), "OpenGL is the default");
        TestSupport.assertEquals(RendererMode.OPENGL, manager.effectiveMode(), "and is effective");
        TestSupport.assertTrue(!manager.fallbackActive(), "with no fallback to report");
        TestSupport.assertTrue(!manager.shouldAttemptVulkan(), "Vulkan is not attempted");
        TestSupport.assertTrue(manager.capabilities(RendererMode.OPENGL).isAvailable(),
            "OpenGL is always available");
        TestSupport.assertTrue(!manager.vulkanCapabilities().isAvailable(),
            "the probe's answer is respected");
        TestSupport.assertTrue(manager.vulkanCapabilities().summary().contains("Unavailable"),
            "and the row says so");

        boolean restart = manager.select(RendererMode.VULKAN);
        TestSupport.assertTrue(restart, "selecting Vulkan asks for a restart");
        TestSupport.assertEquals(RendererMode.VULKAN, manager.requestedMode(),
            "the choice is remembered as the player's");
        TestSupport.assertEquals(RendererMode.OPENGL, manager.effectiveMode(),
            "but a preference is not support: the launch still uses OpenGL");
        TestSupport.assertTrue(manager.fallbackActive(), "and the fallback is reported");
        TestSupport.assertTrue(manager.fallbackReason().contains("unavailable"),
            "with a reason: " + manager.fallbackReason());

        ConfigDocument.Builder builder = ConfigDocument.builder();
        manager.writeConfig(builder);
        ConfigDocument saved = builder.build();
        TestSupport.assertEquals("VULKAN", saved.get(RendererManager.KEY_MODE, ""),
            "the choice is persisted");

        RendererManager restored = unavailableManager();
        restored.applyConfig(saved);
        TestSupport.assertEquals(RendererMode.VULKAN, restored.requestedMode(),
            "and comes back after a restart");
        TestSupport.assertEquals(RendererMode.OPENGL, restored.effectiveMode(),
            "still falling back");

        restored.select(RendererMode.OPENGL);
        TestSupport.assertTrue(!restored.fallbackActive(), "switching back clears the fallback");
    }

    private static void availableVulkan() {
        RendererManager manager = new RendererManager(RendererCapabilities.openGl("4.6", "Test GPU"),
            RendererCapabilities.available(RendererMode.VULKAN, "1.3", "Test GPU", "verified"));
        manager.select(RendererMode.VULKAN);
        TestSupport.assertTrue(manager.shouldAttemptVulkan(), "an available backend is attempted");
        TestSupport.assertEquals(RendererMode.VULKAN, manager.effectiveMode(), "and is effective");
        TestSupport.assertEquals(RendererMode.OPENGL, manager.activeMode(),
            "but nothing is active until initialisation is reported");
        manager.recordInitialised(RendererMode.VULKAN);
        TestSupport.assertEquals(RendererMode.VULKAN, manager.activeMode(),
            "after which Vulkan is the active backend");
        TestSupport.assertTrue(manager.vulkanInitialised(), "and the state says so");
    }

    private static void failureLatch() {
        RendererManager manager = new RendererManager(RendererCapabilities.openGl("4.6", "Test GPU"),
            RendererCapabilities.available(RendererMode.VULKAN, "1.3", "Test GPU", "verified"));
        manager.select(RendererMode.VULKAN);
        manager.recordFailure("RENDERER_VULKAN_INIT", "vkCreateDevice returned VK_ERROR_INITIALIZATION_FAILED");

        TestSupport.assertEquals(Integer.valueOf(1), Integer.valueOf(manager.vulkanFailures()),
            "the failure is counted");
        TestSupport.assertTrue(manager.isVulkanDisabledAfterFailure(), "and latched off");
        TestSupport.assertTrue(!manager.shouldAttemptVulkan(),
            "so the next launch does not retry on its own - no restart loop");
        TestSupport.assertEquals(RendererMode.OPENGL, manager.effectiveMode(),
            "and OpenGL is the backend");
        TestSupport.assertEquals(RendererMode.OPENGL, manager.activeMode(),
            "which is active immediately");

        ConfigDocument.Builder builder = ConfigDocument.builder();
        manager.writeConfig(builder);
        ConfigDocument saved = builder.build();
        TestSupport.assertTrue(saved.getBoolean(RendererManager.KEY_VULKAN_DISABLED, false),
            "the latch is persisted");
        TestSupport.assertEquals("1", saved.get(RendererManager.KEY_VULKAN_FAILURES, ""),
            "with the count");

        RendererManager next = new RendererManager(RendererCapabilities.openGl("4.6", "Test GPU"),
            RendererCapabilities.available(RendererMode.VULKAN, "1.3", "Test GPU", "verified"));
        next.applyConfig(saved);
        TestSupport.assertTrue(!next.shouldAttemptVulkan(),
            "a fresh launch with that config stays on OpenGL");

        next.clearFailure();
        TestSupport.assertTrue(next.shouldAttemptVulkan(),
            "and only an explicit retry brings Vulkan back");
    }

    private static void diagnostics() throws Exception {
        RendererManager manager = unavailableManager();
        manager.select(RendererMode.VULKAN);
        manager.recordFailure("RENDERER_VULKAN_INIT", "device creation failed");

        TestSupport.assertTrue(manager.diagnostics().hasErrors(),
            "a failure is recorded as an error");
        TestSupport.assertTrue(manager.diagnostics().firstError().contains("falling back"),
            "with the fallback in the message");
        String report = manager.diagnostics().report();
        TestSupport.assertTrue(report.contains("Aether graphics diagnostics"), "the report has a heading");
        TestSupport.assertTrue(report.contains("RENDERER_VULKAN_INIT"), "and the failing stage");

        Path folder = Files.createTempDirectory("aether-diag");
        Path file = folder.resolve("aether-graphics.log");
        TestSupport.assertTrue(manager.writeDiagnostics(file), "the report can be written");
        TestSupport.assertTrue(Files.isRegularFile(file), "and exists on disk");
        String written = new String(Files.readAllBytes(file), "UTF-8");
        TestSupport.assertTrue(written.contains("RENDERER_VULKAN_INIT"), "with the same content");

        TestSupport.assertTrue(!manager.startupSummary().isEmpty(), "the settings page has a summary");
        TestSupport.assertTrue(manager.launchDescription().contains("fallback"),
            "and the launch line explains a fallback: " + manager.launchDescription());

        Files.deleteIfExists(file);
        Files.deleteIfExists(folder);
    }
}
