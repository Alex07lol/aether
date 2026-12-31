# Vulkan frame pacing during flight

Tested on Windows with Ryzen 5 9600X and integrated Radeon Graphics. The native swapchain now waits for the preceding GPU submission **after** submitting the current frame and **before** immediate presentation. While presentation runs, the game thread can start the next input cycle. No new queue slots, frame cap, render scale or shader changes. Automatic pacing is limited to Windows AMD integrated GPUs using the immediate present mode. Set `ASTATINE_PRESENT_PACING=0` before launch to disable it. VSync, DXGI and offscreen paths keep their existing behavior.

## Unprofiled flights with only the renderer change

Each run used 400 game ticks, 1920 × 1080, 12 chunks, uncapped FPS, 100% scale, the same world copy and camera route. The four runs ended at (-175.3, 115.0, 650.2). Maximum FPS was tested original first and Fancy in reverse order. The original JAR was the one installed before testing. One pair per preset gives a local comparison, not a general performance guarantee.

| Preset | Build | FPS | 1% low | P99 ms | Frames above 10 ms | Above 16.67 ms | Log folder under bench |
|---|---|---:|---:|---:|---:|---:|---|
| Maximum FPS | Original | 253.72 | 76.28 | 11.39 | 164 | 2 | renderers-20261229-151000 |
| Maximum FPS | Paced | 256.83 | 115.85 | 7.95 | 1 | 1 | renderers-20261229-151047 |
| Fancy | Original | 173.77 | 53.65 | 16.34 | 506 | 29 | renderers-20261229-151227 |
| Fancy | Paced | 174.35 | 89.62 | 9.96 | 33 | 1 | renderers-20261229-151136 |

The 1% low is 1,000 divided by the mean duration of the slowest 1% of frames in milliseconds. A single spike can remain even when most slow frames improve.

## Profiled experiments

Separate runs with native profiling on, Maximum FPS at native scale. These diagnostic samples carry measurement overhead. The software interval is from the previous game loop's return from native presentation to the current presentation call returning on the render thread. It includes time spent preparing a frame. It cannot measure input device polling or display scanout. The interval and wait figures use complete two-second windows after warmup.

| Run | Change | FPS | 1% low | Loop to present ms |
|---|---|---:|---:|---:|
| 150740 | Control | 261.72 | 78.29 | 7.54 |
| 150652 | Retire previous submission before presentation | 261.37 | 110.34 | 7.58 |
| 150404 | Block the game until present returns | 250.58 | 98.97 | 3.95 |
| 150605 | Release the game at GPU submission | 259.58 | 106.26 | 7.35 |
| 150854 | Release after the previous fence, before present | 259.64 | 111.86 | 4.43 |

In the control, render-thread intervals above 8 ms averaged 9.86 ms, including 7.18 ms in presentation and 2.28 ms in fence waits. With pacing, average present time across all frames fell from 2.87 ms to 0.61 ms. Some waiting moved to GPU fences, but long frames became less frequent. GPU work averaged 3.14 and 3.16 ms respectively. Earlier tests with fewer swapchain images, two frame slots or waiting for the current submission performed worse than the selected approach.

## Reproduction

Run `./scripts/bench-fabric-presets.ps1 -Renderer Vulkan -Preset MAX -NativeScale -Seconds 20` and repeat with `-Preset Baseline` for Fancy. Each run writes frame times and results under `bench/renderers-*`. Use `ASTATINE_PROFILE=1` only for diagnostic runs. Compare the same preset and renderer with the pacing override disabled and then unset.

## Audio and follow-up checks

The remaining hitch around 8.3 seconds also appeared with the original renderer. The render thread was waiting for game commands. Java Flight Recorder found the game thread contending with the sound worker for the global sound lock in CommandQueue. Switching to a synchronized FIFO for producers kept device work serialized but revealed a second 19 ms wait in SoundManager's playing check. Checking the vanilla cleanup deadline before querying the sound device avoids the early check. This affects both Fabric renderers. No sounds, quality settings or updates are intentionally skipped.

| Test | Preset | FPS | 1% low | P99 ms | Worst ms | Log |
|---|---|---:|---:|---:|---:|---|
| Queue only | Maximum FPS | 253.58 | 115.16 | 7.94 | 30.17 | 151635 |
| Queue only | Fancy | 175.59 | 100.42 | 9.49 | 11.60 | 151727 |
| Both changes | Maximum FPS | 244.68 | 96.15 | 8.71 | 17.66 | 151946 |
| Both changes | Fancy | 173.90 | 94.15 | 10.11 | 12.46 | 152038 |
| Both changes, repeat | Maximum FPS | 256.54 | 117.87 | 7.92 | 12.19 | 152136 |

The final Maximum FPS runs averaged 250.61 FPS and a 107.01 FPS 1% low. Against the original local run that is a 1.2% decrease in average FPS and a 40.3% increase in 1% low. Fancy improved from 53.65 to 94.15 FPS at the 1% low with average FPS nearly unchanged. The worst frame varied across runs. These short tests do not establish long-term stability.

In the final diagnostic flight (152246), the loop-to-present interval averaged 4.45 ms and the 1% low was 122.90 FPS with profiling enabled. The Java recording showed no command enqueue or playback check monitor waits over the 3 ms threshold. Diagnostic runs are separate from the unprofiled comparison.

## Visual checks and limitations

Five 1920 × 1080 RGB captures from the original and final fixed-camera runs matched pixel for pixel (151316 and 152224). Checks covered outline, filled overlay, module grid, favorites and settings. The moving flight is not a deterministic pixel test. No shader, resolution, world detail, swapchain image count or frame resource count was changed. This test did not measure physical input-to-photon latency, audio output latency, or multiplayer behavior.
