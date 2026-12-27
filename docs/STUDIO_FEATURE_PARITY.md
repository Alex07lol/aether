# Aether Studio 2.0 — Runtime Connectivity & Feature Parity

Updated after Phase 3–6 overhaul against commit `35a11e4` and current tree.

| Subsystem | Classification | Runtime Path & Evidence | Remaining Limitations |
|---|---|---|---|
| **QuickMenu Studio Shortcut** | Fully implemented and connected | `QuickMenu.java` + `MenuArt.Style.STUDIO` | — |
| **Native Graphite Studio UI** | Fully implemented and connected | `GuiAetherStudio.java` + `StudioArt.java` (1040×600 2× SS, static/dynamic layer separation) | Multi-res screenshot matrix not yet automated |
| **Live Capture (PBO + FramePacer)** | Fully implemented and connected | `ReplaySession.captureVideoFrame` -> `PboFramePool` -> `FramePacer` -> FFmpeg | — |
| **Hardware Encoder Probing** | Fully implemented and connected | `EncoderRegistry.probeAvailable` (1-frame test encode) used by `ReplaySession` & `StudioExporter` | Linux VAAPI/QSV not tested on Linux host here |
| **Timeline-to-Export** | Fully implemented and connected | `GuiAetherStudio` -> `StudioExporter.exportTimelineAsync` (FFmpeg `filter_complex` trim/speed/fade/concat) | Audio track muxing not yet combined in `filter_complex` |
| **Render Queue + ETA + Delete** | Fully implemented and connected | `RenderQueueManager` + `StudioExporter.drainProgress` (`out_time_us`) + Library Delete | Isolated separate-process background worker not yet spawned |
| **Bounded Preview & Thumbs** | Fully implemented and connected | `BoundedPreviewCache` (48-frame LRU) + `StudioThumbs` + 900-frame sliding window in `ReplayPlayer` | — |
| **Cinematic Container & Replay** | Partially implemented | `CinematicContainer` + `DeterministicReplayEngine` + `EntityRendererMixin.orientCamera` hook | Full live Netty packet-tap chunk/entity reconstruction into isolated `WorldClient` remains incomplete |
| **Temporal Motion Blur & Hi-Res FBO** | Implemented (unit-tested) | `TemporalAccumulator` + `OffscreenHiResRenderer` (`AetherStudioTest` passed) | Not yet wired into multi-pass offline render loop |
| **Audio Capture & Mixing** | Partially implemented | `AudioTrackManager` (Java Sound device discovery, opt-in defaults, waveform peaks) | Live WASAPI/PipeWire audio capture + FFmpeg muxing not yet wired |
