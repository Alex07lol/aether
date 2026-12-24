# Client references for Aether Fabric 1.8.9

Reviewed 2026-12-18. These projects are references for behavior and visual ideas. Aether's code and module pictograms are implemented independently; no source files or images from these repositories are packaged in the Fabric client.

| Reference | What is useful for Aether | Decision |
| --- | --- | --- |
| Cloud Client | Compact module pictograms, category/search navigation, long-tooltip scrolling | Use as visual and behavior reference. Aether's SVG pictograms are original; the Cloud repository's top-level license and README differ, so its artwork was not copied. |
| Soar Client v4 | Wide inventory of 1.8.9 quality-of-life modules, HUD tools and display controls | Compare each module against Aether's existing registry. Do not add Health Display: the user explicitly removed that feature. Source is GPL-3.0. |
| Mako Client | Automated vanilla-parity checks for movement and combat, module profile structure, safe-mode recovery | Adapt the testing approach. Its Rust engine cannot be dropped into Minecraft Fabric; source is GPL-3.0. |
| GandyClient 2.0 | Simple behavior for common 1.8.9 PvP/HUD features | Most overlap with Aether. No repository license file was found in the local checkout, so use for comparison only. |
| Argentum | Rewritten terrain meshing, text/entity batching, particle occlusion, 1.8.9 video menu | It is all rights reserved. No renderer code is ported. Treat the features as independent engineering projects, with OpenGL/Vulkan compatibility testing. |

## Work selected

1. Keep the compact card navigation, module names, categories, search and original Aether pictograms. The current Fabric menu is drawn by `AetherModsScreen` without a Polyfrost runtime. The earlier SVG resources remain original Aether art; the screen draws its own vector symbols directly.
2. Keep all current module settings connected to `AbstractModule` and `FabricModuleConfig`; module enable and setting changes persist without a second store. Isolated in-game click probes verified a boolean switch, a choice dropdown and a numeric slider, including their saved values.
3. Port the Forge combo HUD to Fabric independently: consecutive attacks on living targets now update a configurable counter, and the value clears after the selected delay. The module appears in the same Aether settings bridge as the other HUD modules. The isolated client launch confirmed registration; live combat behavior still needs an in-world check.
4. Prototype long-tooltip scrolling and evaluate borderless fullscreen separately. Do not import source from the references.
5. Evaluate renderer-level optimizations separately against Aether's measured baseline. A Celeritas/Sodium-class terrain replacement is not represented by a settings toggle.

## UI dependency boundary

The Fabric UI now compiles and runs without OneConfig, PolyCompose or the Polyfrost mod API. `AetherModsScreen` reads the Aether module registry and settings store directly. The standalone OpenGL and Astatine Vulkan UI probes both completed without Polyfrost jars; the Vulkan probe registered 64 modules because the OpenGL-only blur module is omitted. The unused `oneconfig/` source checkout remains in the workspace as a historical local fork and retains its upstream license. It is not compiled or packaged. The native menu still needs wider manual input, accessibility and profile checks before a release claim.
