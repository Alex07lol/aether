# Minecraft 1.8.9 video optimization plan

Research date: 2026-12-18. Target: Aether Fabric 1.8.9. This document precedes implementation and separates settings that can use the 1.8.9 renderer from newer renderer replacements.

## Sources

- [OptiFine 1.8.9 downloads](https://www.optifine.net/downloads) and [official configuration FAQ](https://www.optifine.net/faq.php): OptiFine exposes video submenus for quality, details, performance, animations, and other settings. Render regions, smooth FPS/world, fast render, and resource-pack features are distinct behaviors; an identically named toggle must not imply an unimplemented optimization.
- [OptiFine option labels and tooltips](https://github.com/sp614x/optifine/blob/master/OptiFineDoc/assets/minecraft/optifine/lang/en_us.lang): inventory of effects such as mipmap filtering, antialiasing, connected textures, custom sky, and animation controls. This upstream file spans versions, so each feature still needs a 1.8.9 compatibility check.
- [Sodium](https://github.com/CaffeineMC/sodium) and its [render-section manager](https://github.com/CaffeineMC/sodium/blob/dev/common/src/main/java/net/caffeinemc/mods/sodium/client/render/chunk/RenderSectionManager.java): a replacement chunk renderer with visibility, task scheduling, upload budgets and batching. These internals cannot be enabled by a simple vanilla switch.
- [Lithium](https://modrinth.com/mod/lithium): improves simulation (physics, AI, block ticks) while aiming to preserve vanilla mechanics. A client video option is inappropriate for server simulation changes.
- [FerriteCore technical summary](https://github.com/malte0811/FerriteCore/blob/26.1/summary.md): model and block-state deduplication reduces memory, but the referenced implementations target different versions and data layouts.
- [ImmediatelyFast](https://github.com/RaphiMC/ImmediatelyFast): batches immediate rendering for entities, text, GUI and particles. Its architecture is larger than a video-setting hook.

## 1.8.9 implementation map

| Feature family | 1.8.9 action | User control |
| --- | --- | --- |
| Existing vanilla graphics, render distance, smooth lighting, VBO, mipmaps, FPS cap | Keep vanilla behavior and controls; do not duplicate state | Existing Video Settings |
| Existing Aether entity/particle culling, item cache and chunk settings | Expose links or direct controls from Video Settings; use existing module states | Aether Performance screen |
| OptiFine details (fog, sky, clouds, weather, sun/moon/stars) | Add only controls whose renderer paths are hooked and verified | Aether Details screen |
| OptiFine animation switches | Per-family particle suppression is wired at `EffectRenderer.addEffect`; animated texture suppression needs a separate texture-atlas hook | Aether Particles screen for the implemented particle families |
| OptiFine quality (connected textures, emissive/custom models, antialiasing, anisotropic filtering) | Block-atlas anisotropy and independent edge-aware screen-space antialiasing are implemented on OpenGL; pack-driven models and connected textures need resource-pack parsing and render hooks | Aether Textures screen for implemented controls |
| Sodium chunk region batching, mesh format, occlusion graph, async builds | Requires a 1.8.9 chunk-renderer replacement, compatibility tests for OpenGL/Vulkan, and frame-time benchmarks | Later renderer project |
| Lithium simulation and FerriteCore model memory changes | A narrow baked-quad vertex-array deduplication pass is implemented; broader model and block-state deduplication still requires profiling and compatibility tests | Optional Model Memory switch for the narrow pass |
| ImmediatelyFast immediate batching | Build an independent 1.8.9 buffer path and benchmark it before exposing a toggle | Later renderer project |

## UI and verification rules

Use `GuiVideoSettings`' vanilla `GuiButton`, font renderer and widget textures. Add an **Aether Settings...** button leading to vanilla-styled Details and Performance screens. Every visible option must read/write a real module or `GameSettings` field, display the effective value, and persist across restart. A setting requiring a chunk rebuild must trigger one. Never present a Sodium/OptiFine feature name for a weaker unrelated implementation. Test toggles in a world and compare frame times at the same camera position before claiming an FPS gain.

## Initial implementation

1. Add the Video Settings entry point and vanilla-styled Aether subpages.
2. Wire existing performance module toggles and selected sky controls; preserve their saved state.
3. Add individually validated 1.8.9 optimization patches, then benchmark OpenGL and Vulkan separately.

## Implemented particle controls

`ParticleDetailsModule` has persisted switches for smoke, flame, portal, redstone, explosions, fireworks, rain splashes, and critical-hit particles. `EffectRendererMixin` rejects a disabled family in `addEffect` before it enters the active particle lists. The module must be enabled for its family switches to take effect. The Details page also exposes the existing Clear Water and Clear Glass modules, whose chunk rebuild behavior is already implemented.

`TextureAnimationsModule` uses `TextureMap.updateAnimations` to skip frame uploads for the vanilla water, lava, fire, and portal atlas sprites. An Other Sprites switch covers remaining animated resource-pack atlas sprites while leaving the clock and compass functional. Disabling a sprite leaves its currently uploaded frame visible until animation resumes or resources reload.

The Details page has a precipitation switch at `EntityRenderer.renderRainSnow`; it hides the visual rain and snow pass while leaving weather gameplay unchanged. Its fog switch disables fog after `EntityRenderer.setupFog`, including underwater and lava fog. Texture Quality can set 1x, 2x, 4x, 8x or 16x anisotropic filtering on the block atlas when the OpenGL extension is available. It restores the previous texture binding and skips Vulkan. Edge Smoothing copies the world framebuffer and runs an independent edge-aware antialiasing shader before the HUD and before motion blur; it is also OpenGL-only. Both are visual-quality settings and may lower FPS. The Edge Smoothing world test completed without a crash, but averaged 146.7 FPS in one five-second run versus about 165 FPS without it. It should remain an optional quality setting.

Model Memory is an optional, default-off pass after model reload. It examines only exact `SimpleBakedModel` instances and shares byte-identical baked-quad vertex arrays. A default-pack world test reported 38,840 quads scanned, 19,527 arrays shared and approximately 2.5 MB of saved array storage, then completed world rendering at 165.5 FPS. Because quad arrays are mutable in this version, a resource pack or another mod that changes them after bake could have shared effects. The feature is not equivalent to FerriteCore's full model and block-state deduplication.

The larger items in the map remain unimplemented: OptiFine-style pack-driven connected textures and custom entity models, a Sodium-style chunk renderer, full FerriteCore-style model deduplication, and ImmediatelyFast-style batching. Their names should not appear as working switches until the corresponding rendering paths exist.

## Vulkan compatibility finding

The original packaged Astatine Vulkan renderer could not start with PolyCompose 3.1.2 and OneConfig 1.10.4 OpenGL frame hooks. A PolyCompose 3.2.1 test had the same failure. In an isolated copy, `scripts/PolyComposeVulkanPatch.java` removed PolyCompose's automatic GL frame hooks and OneConfig's HUD hooks; that variant loaded the benchmark world and completed five seconds at 184.4 FPS. That was a diagnostic workaround. Later on 2026-12-18, Aether replaced the Fabric menu with its own `AetherModsScreen`, removed those runtime jars, and completed an isolated Vulkan menu probe. The launcher guard for the old incompatible pair was removed. Vulkan world performance still needs a controlled measurement against OpenGL.

## Benchmark method and limits

`scripts/bench-video.ps1` copies the packaged mods, remap cache, configuration, and saved benchmark world into a new directory for each run. It compares baseline and optimized profiles in ABBA order, warms the world, fixes the camera, rejects a result at the wrong resolution, and retains each log. The optimized profile enables Aether's existing culling/cache modules and disables selectable particles and atlas animations. This is a combined profile comparison, not an isolated measurement of each switch. Static scenes may contain no particles or animated textures in view. Minecraft's debug FPS is a coarse metric; small differences should be treated as noise.

Measured results and limits: [VIDEO_BENCHMARK.md](VIDEO_BENCHMARK.md).
