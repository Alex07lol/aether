# Aether Fabric flight results

Each 12-second flight used a copy of the same saved world, the same path, a 1920 x 1080 window, 12 chunks, VSync disabled and the FPS cap set to unlimited. The baseline used the pre-change JARs with Fancy graphics, Fancy clouds and maximum smooth lighting. Each run used the optimized harness described in [Video settings](VIDEO_SETTINGS.md). The comparison measures the combined preset changes. It does not establish a gain at identical visual quality.

FPS is counted directly from rendered frames. P99 is the 99th percentile of frame times in milliseconds. Lower P99 is better. Gains compare with the original Fancy run from the same date. The first three rows cover the last session. OpenGL and Vulkan ran sequentially.

| Local run | Configuration | OpenGL FPS | Change | P99 ms | Vulkan FPS | Change | P99 ms |
|---|---|---:|---:|---:|---:|---:|---:|
| 20261229-095815 | Original Fancy | 132.5 | - | 18.55 | 65.2 | - | 57.74 |
| 20261229-095540 | Maximum FPS, 100% | 156.9 | +18.4% | 14.82 | 231.7 | +255.7% | 19.53 |
| 20261229-095940 | Maximum FPS, 75% | 173.3 | +30.8% | 15.42 | 254.3 | +290.4% | 12.26 |
| 20261228-172634 | Original Fancy | 168.4 | - | 7.53 | 203.6 | - | 14.59 |
| 20261228-173249 | Maximum FPS, 75% | 212.5 | +26.2% | 5.42 | 288.3 | +41.6% | 9.94 |
| 20261228-174731 | Maximum FPS, 75% | 223.1 | +32.4% | 5.00 | 305.1 | +49.8% | 8.63 |
| 20261228-173416 | Maximum FPS, 100% | 216.5 | +28.5% | 5.07 | 250.8 | +23.2% | 11.80 |
| 20261228-173555 | Maximum FPS, 100% | 190.2 | +12.9% | 6.96 | 283.6 | +39.3% | 10.36 |

The December 29 baseline on Vulkan had 31 frames over 50 ms, compared with zero during the earlier baseline. Its change column is especially sensitive to that slowdown. Use the December 28 comparisons as a steadier reference.

The 75% setting draws the world at 1440 x 810 and keeps the interface native. The 100% override keeps the world at 1920 x 1080. Both lower other quality settings, including tree geometry, clouds, particles and entity distance. The December 28 native Vulkan run at 17:34 overlapped a UI test and is included for transparency. The December 29 native run preceded the final menu-only cleanup. The last baseline and 75% runs used the archived original and final staged builds, respectively.

Logs are in bench/renderers-<local run>/ in the workspace. These measurements cover one machine and a singleplayer flight. Busy multiplayer matches, other resource packs and background GPU load can give different results.
