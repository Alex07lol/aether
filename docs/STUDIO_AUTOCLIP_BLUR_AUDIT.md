# Aether Studio — AutoClip & Tekno's Blur Audit and Feature Parity Matrix

## 1. Upstream Reference Details
- **Project**: Tekno's Blur (`https://github.com/f0e/blur`)
- **Pinned Revision**: `6fd0ecc` (tag `v2.45`)
- **License**: GNU General Public License v3.0 (GPL-3.0)
- **Integration Architecture**: External managed CLI process (`blur-cli.exe` / `blur-cli`) with user-installed or user-configured Blur runtime; no GPL source code copied or bundled inside Aether's JAR. Native `.blur-config.cfg` parser/serializer implemented cleanly in Java for Aether Studio.

## 2. Aether Reuse & Extension Map

| System | Existing Aether File(s) | Action |
|---|---|---|
| Studio UI & Navigation | `dev.aether.fabric.ui.GuiAetherStudio`, `StudioArt` | Extended with `AUTOCLIP` and `BLUR` views preserving Library, Editor, Queue |
| Video/Audio Capture & Buffer | `dev.aether.fabric.studio.ReplaySession`, `PboFramePool`, `RecordingAudio` | Reused as rolling `.ts` segment producer with non-destructive segment retention |
| Export & FFmpeg Discovery | `dev.aether.fabric.studio.StudioExporter`, `EncoderRegistry`, `RenderQueueManager` | Reused for FFmpeg path resolution, clip trimming, and job tracking |
| Combat & Session Tracking | `dev.aether.fabric.service.CombatSessionTracker`, `PlayerControllerMPMixin` | Extended via event-driven `CombatTracker`, `NetHandlerPlayClientMixin`, block-break hook |
| Notifications & Rendering | `dev.aether.fabric.service.NotificationService`, `AetherToastRenderer` | Extended with non-intrusive interactive highlight confirmation toast |
| Keybinds & Tick Loop | `dev.aether.fabric.AetherFabricClient`, `KeyState`, `AetherModuleEffects` | Reused for confirmation/manual keybinds and background buffer lifecycle |
| Server Detection & Policy | `NetHandlerPlayClient`, `ServerData`, `GuiNewChatMixin` | Reused via server adapter (`HypixelAdapter`, `GenericServerAdapter`) |
| Async I/O Execution | `dev.aether.fabric.util.AetherExecutors` | Reused for Blur runtime probing, thumbnail/clip saving, and queue workers |

## 3. Tekno's Blur Upstream (`v2.45`, commit `6fd0ecc`) Feature Parity Matrix

| Upstream Feature | Config Key | Upstream Source Location | Aether Implementation Location | Status |
|---|---|---|---|---|
| Motion blur toggle | `blur` | `src/common/config_blur.h`, `options.cpp` | `BlurConfig`, `StudioBlurPanel` | Implemented |
| Blur amount (0.0–2.0+) | `blur amount` | `src/gui/components/configs/options.cpp` | `BlurConfig`, `StudioBlurPanel` | Implemented |
| Output FPS (1–120+) | `blur output fps` | `src/gui/components/configs/options.cpp` | `BlurConfig`, `StudioBlurPanel` | Implemented |
| Blur weighting curves (8 modes) | `blur weighting` | `src/common/weighting.cpp`, `options.cpp` | `BlurConfig`, `BlurWeightingMath` | Implemented |
| Blur gamma (1.0–10.0) | `blur gamma` | `src/gui/components/configs/options.cpp` | `BlurConfig`, `StudioBlurPanel` | Implemented |
| Weighting preview graph | UI graph | `src/gui/components/configs/preview.cpp` | `StudioBlurPanel` (live curve plot) | Implemented |
| Interpolation toggle | `interpolate` | `src/common/config_blur.h`, `options.cpp` | `BlurConfig`, `StudioBlurPanel` | Implemented |
| Interpolated FPS & scale (`Nx`) | `interpolated fps` | `src/gui/components/configs/options.cpp` | `BlurConfig`, `StudioBlurPanel` | Implemented |
| Interpolation method (`svp`/`rife`) | `interpolation method` | `src/gui/components/configs/options.cpp` | `BlurConfig`, `StudioBlurPanel` | Implemented |
| Pre-interpolation & FPS/scale | `pre-interpolate`, `pre-interpolated fps` | `src/gui/components/configs/options.cpp` | `BlurConfig`, `StudioBlurPanel` | Implemented |
| Deduplication toggle & method | `deduplicate`, `deduplicate method` | `src/gui/components/configs/options.cpp` | `BlurConfig`, `StudioBlurPanel` | Implemented |
| Encode preset (`h264`, etc.) | `encode preset` | `src/common/config_presets.cpp`, `options.cpp` | `BlurConfig`, `StudioBlurPanel` | Implemented |
| Quality (CRF / CQ) | `quality` | `src/common/config_presets.cpp`, `options.cpp` | `BlurConfig`, `StudioBlurPanel` | Implemented |
| Render preview / detailed names / dates | `preview`, `detailed filenames`, `copy dates` | `src/common/config_blur.cpp` | `BlurConfig`, `StudioBlurPanel` | Implemented |
| GPU decoding / interp / encoding | `gpu decoding`, `gpu interpolation`, `gpu encoding` | `src/common/config_blur.cpp`, `options.cpp` | `BlurConfig`, `StudioBlurPanel` | Implemented |
| Timescale + audio pitch shift | `timescale`, `input timescale`, `output timescale`, `adjust timescaled audio pitch` | `src/common/config_blur.cpp`, `options.cpp` | `BlurConfig`, `StudioBlurPanel` | Implemented |
| Colour filters | `filters`, `brightness`, `saturation`, `contrast` | `src/common/config_blur.cpp`, `options.cpp` | `BlurConfig`, `StudioBlurPanel` | Implemented |
| Advanced toggle & forced flag | `advanced` | `src/gui/components/configs/options.cpp` | `BlurConfig`, `StudioBlurPanel` | Implemented |
| Advanced dedup range & threshold | `deduplicate range`, `deduplicate threshold` | `src/gui/components/configs/options.cpp` | `BlurConfig`, `StudioBlurPanel` | Implemented |
| Advanced container / ffmpeg override / debug | `video container`, `custom ffmpeg filters`, `debug` | `src/gui/components/configs/options.cpp` | `BlurConfig`, `StudioBlurPanel` | Implemented |
| Advanced Gaussian params | `blur weighting gaussian std dev/mean/bound` | `src/gui/components/configs/options.cpp` | `BlurConfig`, `StudioBlurPanel` | Implemented |
| Advanced SVP / RIFE parameters | `svp interpolation preset/algorithm`, `interpolation block size`, `interpolation mask area`, `rife model` | `src/gui/components/configs/options.cpp` | `BlurConfig`, `StudioBlurPanel` | Implemented |
| Manual SVP string overrides | `manual svp`, `super string`, `vectors string`, `smooth string` | `src/common/config_blur.cpp` | `BlurConfig`, `StudioBlurPanel` (raw + fields) | Implemented |
| Global app settings (`blur.cfg`) | `gpu type`, `rife gpu index`, `output prefix`, `blur amount tied to fps` | `src/common/config_app.h` | `BlurConfig.AppSettings`, `BlurRuntimeManager` | Implemented |
| Config import / export / concise export / validation | `.blur-config.cfg` | `src/common/config_blur.cpp`, `preview.cpp` | `BlurConfig`, `BlurConfigStore` | Implemented |
| Unknown key & comment preservation | raw lines | `src/common/config_blur.cpp` | `BlurConfig` unknown line retention | Implemented |
| External `blur-cli` execution, queue, progress, cancel | `-i`, `-o`, `-c`, `-v` | `src/cli/main.cpp`, `src/gui/components/main.cpp` | `BlurRuntimeManager`, `StudioBlurPanel` | Implemented |
| Option contextual explanation text | hover tooltips | `src/gui/components/configs/option_information.cpp` | `StudioBlurPanel` right info panel | Implemented |

## 4. Verification & Test Evidence
- **Gradle Build & Self-Tests (`aether-fabric`)**: Ran `.\gradlew.bat test build --offline` (`BUILD SUCCESSFUL`, 35 test classes passed including `AutoClipCombatTest`, `AutoClipVerifierTest`, `AutoClipBufferTest`, and `BlurConfigParityTest`).
- **Tekno's Blur CLI Probe**: Verified `C:\Program Files (x86)\blur\blur-cli.exe --help` exits `0` with `-i`, `-o`, `-c`, `-p`, `-v` matching `BlurRuntimeManager`.
- **Known Limitations / Notes**:
  - Upstream Tekno's Blur `v2.45` (`6fd0ecc`) is licensed under GPL-3.0; therefore Aether delegates rendering to the external user/system `blur-cli` executable rather than embedding GPL native libraries inside the mod JAR.
  - Automated unit tests cover combat rules, multi-signal verification, segment ref-counting/cleanup, config round-trip, validation, weighting curves, and CLI progress parsing; live in-game client visual inspection inside Minecraft was not executed in this step.
