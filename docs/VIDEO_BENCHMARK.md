# Fabric video-settings benchmark — 2026-12-18

The packaged Minecraft 1.8.9 Fabric client was tested with `scripts/bench-video.ps1` in isolated game directories. Each run copied the same saved `aether-autoworld`, mod jars, remap cache, and settings. The in-game harness fixed the camera and world time, waited at least 300 ticks plus 60 stable chunk ticks, then sampled Minecraft's debug FPS for 10 seconds. Every accepted result reported 1920×1080 and 605 loaded chunks. The sequence was baseline, optimized, optimized, baseline to reduce startup drift. VSync was off and the configured FPS limit was 260. Only OpenGL was measured.

| Scene | Baseline runs | Optimized runs | Paired means | Change |
| --- | --- | --- | --- | --- |
| Static world | 165.2, 165.8 FPS | 165.1, 165.6 FPS | 165.5 → 165.35 FPS | −0.15 FPS (−0.09%) |
| Synthetic smoke load | 162.1, 162.9 FPS | 164.6, 166.4 FPS | 162.5 → 165.5 FPS | +3.0 FPS (+1.85%) |

The static optimized profile enabled Aether's FPS Optimizer, entity culling, entity tick culling, particle collision culling, item model cache, particle-family controls, and texture-animation controls. Its particle and animation families were switched off. The benchmark checked and logged the effective module states after OneConfig initialization and again before reporting. The static result does **not** show an FPS gain.

The particle scene spawned 50 smoke particles per client tick throughout warmup and measurement, with the same positions and creation calls in both profiles. All other tested performance modules were disabled in both runs; only the particle-family module changed state. The +1.85% result measures that heavy synthetic smoke workload, not typical gameplay. Logs and per-run game directories are in `bench/video-20261218-173305` and `bench/video-particles-20261218-173654`.

Minecraft's debug FPS is coarse and these are short runs on one world and machine. They do not establish a gain for Vulkan, other worlds, or texture animation suppression. A wider performance claim needs frame-time percentiles, repeated runs on particle-heavy and entity-heavy worlds, and a separate Vulkan comparison.

## Additional feature smoke tests

The optional OpenGL Edge Smoothing shader linked and rendered at 1920×1080. Its five-second world run averaged 146.7 FPS. This is a quality feature with a visible performance cost in this test, not an FPS optimization.

The optional Model Memory pass scanned 38,840 baked quads, shared 19,527 identical vertex arrays and estimated 2,499,456 bytes of array storage saved on the default pack. The world then completed its five-second run at 165.5 FPS. This tests startup and rendering, not memory use after garbage collection or third-party resource-pack compatibility.

An isolated Vulkan diagnostic build that disabled PolyCompose and OneConfig OpenGL frame hooks loaded the same world and averaged 184.4 FPS for five seconds. That single run is not a Vulkan-versus-OpenGL performance comparison. Logs are under `bench/video-20261218-173305/baseline-a` (`edge-smoke.log`, `memory-smoke.log`, `vulkan-patch3.log`). Later on 2026-12-18, the Fabric UI was replaced with `AetherModsScreen` and the packaged OneConfig/PolyCompose jars were removed. An isolated Astatine Vulkan menu probe then completed without the workaround. A controlled FPS comparison after that migration has not been run.
