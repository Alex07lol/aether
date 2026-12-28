# Aether native frame-budget and recording pass

## Scope

The Rust 1.8.9 renderer now supports three persisted presentation profiles in Video Settings and the mod menu Performance panel. With VSync off, Performance aims for the display refresh rate; Balanced (default) aims for twice that rate; Competitive preserves the previous aggressive low-latency present behavior. VSync and user FPS limits remain independent constraints. The throughput benchmark retains Competitive presentation; the normal gameplay path uses the selected profile. A lower FPS counter in an efficient profile may be expected: it deliberately avoids redundant hidden frames.

- Performance: no intentional limiter busy-spin, lower-resolution HUD blur backdrop.
- Balanced: short adaptive final polling window, half-resolution HUD blur backdrop.
- Competitive: keeps the old aggressive presentation strategy and full-resolution HUD blur backdrop.
- Actual latency, delivered FPS and power consumption depend on platform, GPU, swapchain and workload.

The release packaging now requires the LTO-enabled release binary, and validates its hash against the launcher build when supplied. Keep the `dev` feature for now: Aether exposes theme configuration/studio functionality only with this feature. Removing it without moving those user-facing features out of the gate would be a regression. The no-dev build is a separate compatibility check.

Chunk work uses a shared soft deadline (including collection and upload); stale worker responses are epoch-checked. Networking uses a bounded FIFO poll with an event-count ceiling and a wall-clock soft deadline. Neither interrupts an individual expensive event or upload. Joining receives a larger budget. Entity membership and render metadata are revision-tracked; projectile motion sync is restricted to tracked objects and shadow ground queries use column revision invalidation. UI backdrop blur runs in a padded union of visible HUD bounds, with downsampled results for efficient profiles. Full-menu blur retains its original resolution and appearance. No cross-frame cached blur is used: world animation and camera movement would make a stale backdrop incorrect. Fabric recording uses a fence-owned ring and skips readback when no GPU slot is free; unsupported fence hardware retains the compatibility synchronous path.

## Verification before merging

Run from `aether-rust`:

```sh
cargo test --locked -p mako-world -p mako-render -p mako-client-base -p mako-client --features mako-client/dev --lib
cargo check --locked -p mako-client --no-default-features
cargo build --locked --release -p mako-client --features dev
```

From `aether-fabric`, on Java 25:

```sh
./gradlew selfTests --console=plain
```

### On real machines (Windows and Linux)

Compare the previous v2.2.7 build and the new release at identical resolution, render distance, resource pack, shader state, FPS cap, VSync and modules. Use 720p/1080p on the older laptop and 1080p/1440p on the desktop iGPU, and repeat on a discrete GPU if available. Record three equal-duration runs after warm-up in each scenario, using the application's existing frame profiling/benchmark tools plus OS-level CPU/GPU usage.

| Scenario | Verify |
| --- | --- |
| Idle/spawn, rapid PvP camera turns | Frame time P50/P95/P99, presented frames, CPU/GPU usage and input-to-present latency; Performance should save work while Competitive retains responsiveness |
| Teleport, sprint into fresh terrain, reconnect | Chunk progress and no stale mesh, missing chunks or packet backlog; compare join duration and worst stalls |
| Crowded lobby, mobs, arrows, dropped items | Spawn/despawn/ID reuse, fire/leash/charge effects, map frames, shadows after block edits |
| Glass HUD, moving camera, GUI scale, clipping and resize | No black borders, stale scene, missing HUD or menu appearance changes |
| Video recording 1080p/1440p/2160p, FPS below target, resize and encoder saturation | No busy-PBO reuse, stalls due to mapping unsignaled slots, buffer growth or corrupt frames; check emitted/dropped counters and recording duration |
| Modules disabled, profiler off, recorder idle | No recurring recording readbacks or plugin frame packing; compare CPU/GPU usage with modules enabled |
| Release packaging | Inspect ZIP executable hash; ensure only target/release/mako-client.exe is selected |

The CI job runs automated tests, not GPU benchmarks. No performance improvement in FPS or milliseconds is claimed without real hardware measurement.
