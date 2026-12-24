# Fabric 1.8.9 performance audit

The packaged Aether jar from 21:57 lacked Fast Clouds, Fast Weather and Leaf Culling from the 22:39 build. The distribution script preferred a separate sibling checkout. It now runs remapJar in the workspace's aether-fabric project before staging.

## World checks

The isolated hook probe used copies of aether-autoworld at eight chunks with fancy clouds, Enclosed leaves, 32-block entity distance and 16-block tick distance. Those are diagnostic settings. Each marker records only the first occurrence and cannot establish time saved. The local logs are in bench/hooks-vulkan-104317 and bench/hooks-opengl-104336.

| Path | Observed behavior |
| --- | --- |
| Entity rendering | Both renderers skipped at least one entity. Astatine's terrain WorldRendererMixin checks section visibility and dispatcher visibility upstream. FPS Optimizer and Entity Culling call the same Aether predicate. The dedicated module's settings win when both are enabled. Players are excluded. |
| Entity ticking | Both skipped updates on distant living non-player entities. The normal threshold is 48 blocks. |
| Item model cache | Both produced hits. Lookup overhead and vanilla's existing model table limit what a hit proves. |
| Weather and clouds | Both entered the fancy cloud replacement and weather hook. Fast Clouds only affects fancy clouds. Dry weather provides little work for Fast Weather to save. |
| Particles and animated textures | Both reached particle insertion and atlas filtering. The probe did not count discarded particles or uploads. Particle Details and Texture Animations allow every family by default. Disable individual families for filtering. Particle Cull separately checks collision and draw distances. |
| Leaf geometry | Enclosed mode skips entire blocks via BlockModelRenderer on OpenGL and SectionBuild snapshot overrides on Vulkan. The block state remains available for lighting. |
| Model Memory | Deduplicates baked data on resource reload. It does not reduce draw calls directly. |
| Effects | Both renderers support Motion Blur and UI Blur. Edge Smoothing and atlas anisotropy run on both renderers. |

## Post-processing verification

Saved Fabric settings take precedence over Astatine defaults. The performance mode setting defaults the UI blur intermediate to half width and height. The final pass always covers the full viewport. Blur textures use a single mip level and native texture allocation caps the chain at the legal size for the image.

The test mode requires AETHER_PROBE=hooks and a .isolated-hook-test marker in a disposable game directory containing the copied save. Normal play does not log these events. No timing or bottleneck conclusion follows from these checks.

Set AETHER_EFFECTS_TEST=1 alongside the isolated hooks probe to open the inventory. AETHER_BLUR_TEST=1 runs the motion blur decay test with Motion Blur enabled. This test intentionally draws white and black frames. At strength 50 the center pixel fell from 100% to 47.5%, 22.4%, 10.6% on Vulkan and 47.5%, 22.7%, 10.6% on OpenGL. UI blur execution was checked at 480x270 and 960x540 on Vulkan, and at 960x540 on OpenGL. The UI checks record draw submission only. Logs are in bench/effects-160747, bench/effects-160814 and bench/effects-160840.

## Atlas filtering and shared meshes

The isolated Vulkan check in bench/edge-161820 used mipmap level 4 and requested 8x filtering. Native sampler creation confirmed 8x. The edge pass linked through Astatine's shader translation and submitted before motion blur. The OpenGL check in bench/edge-161846 used the same Fabric jar. Both checks exercised cached label widths and both blur passes. These checks verify execution only.

The fixed-function Vulkan path combines identical adjacent geometry with sequential draw records into a single instanced draw. State changes still flush the batch. A differential check expanded 5,000 randomized batches and matched the original geometry and record order. Repeated label widths are cached per font renderer and invalidated on reload, Unicode or bidi changes.

The Argentum checkout at 6fea5eb declares Pylon versions below 0.3.3 incompatible. This build uses 0.2.6. The implementation uses Astatine's existing renderer and contains no Argentum code or Celeritas dependency. It does not implement the full Argentum rendering stack.

## Vulkan model and terrain follow-up

During entity and block-entity capture, compatible opaque meshes are grouped by pipeline, dynamic state, buffers, shading mode and geometry. CPU staging keeps transforms and texture IDs together as each record is assigned to a reserved ring slot. Transparent draws retain submission order. The grouping path requires bindless textures and skips external shader passes. The renderer still uses CPU visibility and draw selection.

Uploads now copy the source into the render command queue. The game thread can query the layout immediately. Allocation, staging, draws and release execute in order on the render thread. Translucent section sorts retain the last uploaded index order and skip redundant transfers. Non-sequential orders cost four bytes per quad plus container overhead.

The item cache uses two primitive keys per model before allocating a variant map and evicts cold models at capacity. Glint still uses vanilla passes. Text cache limits now count colour and shadow variants.

The mixed draw check in bench/instances-162712/packet-check.cpp tested 5,000 sequences for record association, coverage and transparent order. The isolated run in bench/mesh-test-162910 added AETHER_MESH_TEST=1 and AETHER_EFFECTS_TEST=1 to the hooks probe. It populated the disposable client with 18 named armor stands and enchanted swords, opened the inventory and shut down normally. This verifies execution, without measuring frame rates or comparing screenshots.
