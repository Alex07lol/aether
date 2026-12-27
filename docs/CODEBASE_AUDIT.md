# Aether Codebase Audit

Generated during Phase 1 baseline overhaul.

## Source Inventory (Own Source Excluding `research/` & `build/`)
| Module | Source Files | Total Lines | Build / Self-Test Baseline |
|---|---:|---:|---|
| Forge 1.8.9 (`src/main/java`) | 239 | 30,302 | `coreSelfTests`: 48 test classes passed |
| Fabric 1.8.9 (`aether-fabric/src/main/java`) | 213 | 21,209 | `selfTests`: 6 test classes passed |
| Java Launcher (`launcher/src`) | 6 | 3,222 | Compiled via launcher build |
| Tauri Launcher (`launcher-tauri/src-tauri/src`) | 1 | 1,957 | Rust backend + webview frontend |

## Key Findings
1. **Duplicate / Overlapping Systems Identified**:
   - `StudioArt.java` vs `AetherModsScreen.java` font loading (`loadFont("/assets/aether/fonts/Inter-*.ttf")`) and rounded-rect helpers.
   - `StudioExporter.java` vs `ReplaySession.java` FFmpeg command-line construction and `FramePacer` usage.
   - `ReplayPlayer.java` held both full `videoFrames` (`CopyOnWriteArrayList`) and `BoundedPreviewCache` simultaneously.
2. **Disconnected / Partial Integration Paths**:
   - `TimelineProject` edits (`splitAt`, `rippleDelete`, `inMs`/`outMs`) were not passed to `StudioExporter.exportClipAsync` (which exported the raw source `.mp4`/`.aethervid`).
   - `AccountVault` only supported Windows `Advapi32` Credential Manager; Linux would hit `UnsatisfiedLinkError`.
   - `CinematicContainer` / `DeterministicReplayEngine` had serialization & cursor seeking, but were not yet connected to live Minecraft packet/world recording hooks.
   - `AudioTrackManager` discovered devices and computed waveform peaks, without live audio capture/muxing into exports.
   - `GuiAetherStudio` re-rendered the full `2080x1200` Java2D canvas whenever the playhead moved during playback.
