# Cross-Client Feature Comparison (Aether vs. Cloud, Luka, Mako)

Reference commits:
- **Cloud Client**: `develop` @ `4e2752fdcb45f6f45468aee1eb247c1da41bcd8b` (LGPL-3.0 / GPL-3.0)
- **Luka Client**: `main` @ `25a80f0bd048faaad6ecdabcfeec53f94404f93d` (GPL-3.0)
- **Mako Client**: `main` @ `313a5392524007bb99c7245ddef10945cfdd6e6d` (GPL-3.0)

| Feature | Category | Aether | Cloud | Luka | Mako | Best Reference | Source Files | Dependencies | Compatibility | Performance | License | Action | Status |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| HUD Editor Canvas & Open Mods | UI / HUD | Partial (`GuiAetherHudEditor`) | Full (`HudEditor`) | Full | Full | Cloud | `cloudclient/.../HudEditor.java` | MC GuiScreen | MC 1.8.9 GL/VK | Negligible when closed | LGPL-3.0 | Rewrite in Aether | In Progress |
| Independent X/Y Magnetic Snapping | UI / HUD | Center-only in Fabric; basic in Core | Edge + Center (`SnapPosition`) | Edge + Center + Flush (`LayoutMath`) | Grid/Edge | Luka + Cloud | `cbui/.../LayoutMath.java`, `SnapPosition.java` | Pure Java | All | O(N) on drag only | GPL-3.0 / LGPL-3.0 | Port math | In Progress |
| Mouse-Wheel HUD Scaling (0.5x–2.0x) | UI / HUD | Core only; missing in Fabric | Full (`0.5–2.0`) | Full | Full | Cloud | `HudEditor.java` | Pure Java | MC 1.8.9 | Zero idle cost | LGPL-3.0 | Port to Fabric & unify | In Progress |
| Multi-Select & Undo/Redo History | UI / HUD | Core (`HudHistory`, `HudGroups`); missing in Fabric | Single-select | Multi-select | Single-select | Aether Core | `src/.../hud/HudHistory.java` | Pure Java | All | O(1) per drag | Aether | Port to Fabric | In Progress |
| Sample Editor Previews | UI / HUD | Partial (`[Name]` fallback) | Sample values | `Sample` interface | Sample data | Luka | `cbui/.../Sample.java` | None | MC 1.8.9 | Editor-only | GPL-3.0 | Improve | In Progress |
| HUD Formatting & Text Caching | Rendering / HUD | Uncached `String.format` per frame | Uncached | `HudCache` FBO | `cached_hms` & scratch buffers | Mako + Luka | `mako/.../hud_mods.rs`, `cbui/.../HudCache.java` | Pure Java / GL | GL + VK (text cache) | Reduces per-frame allocs | GPL-3.0 | Implement | Pending |
| Global HUD Styling | UI / HUD | Missing in Fabric | Global Style | `GlobalStyle` | `UiStyle` | Luka + Mako | `cbui/.../GlobalStyle.java` | Setting system | All | Zero frame cost | GPL-3.0 | Implement | Pending |
| Custom Font Management | UI / Typography | Bundled Inter (`AetherModsScreen`) | `FontHelper` TTF | Custom font | `BitmapFont` | Cloud | `cloudclient/.../FontHelper.java` | AWT Font / MC | All | Cached glyph atlas | LGPL-3.0 | Extend | Pending |
| HUD Profiles & Presets | Config / HUD | Core (`HudPresets`); missing in Fabric | Profiles | Layouts | Profiles | Aether Core | `src/.../hud/HudPresets.java` | JSON/Config | All | Disk write on save | Aether | Port to Fabric | Pending |
| Advanced Crosshair Editor | Graphics / PvP | Good (`CustomCrosshairModule` + preview) | Basic | `CrosshairCanvasScreen` | Crosshair | Luka + Aether | `cbui/.../CrosshairCanvasScreen.java` | Gui.drawRect | GL + VK | Negligible | GPL-3.0 | Improve (presets/opacity/arms) | Pending |
| Mouse Movement Visualization | HUD / PvP | Core (`MouseIndicator`); missing in Fabric | Missing | `MouseMovementModule` | Missing | Luka + Aether Core | `cbui/.../MouseMovementModule.java` | Fixed ring buffer | GL + VK | Fixed-size buffer | GPL-3.0 | Implement in Fabric | Pending |
| Keystrokes Customization | HUD / PvP | Basic (`HudTextModule.KEYSTROKES`) | `KeystrokesHud` | `KeystrokesModule` | Keystrokes | Luka + Cloud | `cbui/.../KeystrokesModule.java` | Gui.drawRect | GL + VK | Low | GPL-3.0 | Improve | Pending |
| PvP Alerts (Low HP/Armor/Potions) | PvP / Utility | Missing | Missing | `AlertsModule` | Alerts | Luka | `cbui/.../AlertsModule.java` | Client player state | MC 1.8.9 | Tick-throttled | GPL-3.0 | Implement | Pending |
| Team HUD | HUD / PvP | Missing | Missing | `TeamHudModule` | Team HUD | Luka | `cbui/.../TeamHudModule.java` | Scoreboard/PlayerInfo | MC 1.8.9 | Low (no ESP) | GPL-3.0 | Implement | Pending |
| Scrollable Item Tooltips | UI / Inventory | Missing | `ScrollHelper` | Missing | Missing | Cloud | `cloudclient/.../ScrollHelper.java` | GuiScreen mixin | MC 1.8.9 | Event-driven | LGPL-3.0 | Implement | Pending |
| Visual Mods (Minimal Bobbing, Low Fire, Block Overlay, Zoom, Scoreboard, NickHider) | Visuals | Partial (Zoom, BlockOverlay, Scoreboard, LowFire in Core) | Full | Full | Full | Aether + Luka | `cbui/.../feature/` | Mixins | MC 1.8.9 GL/VK | Negligible | GPL-3.0 | Audit & complete | Pending |
| Entity & Block-Entity Culling | Performance | Partial (`EntityCulling`, `EntityTickCull`) | Basic | `BakePlus` + Culling | Rust renderer | Luka + Aether | `luka-client/bakeplus` | Render mixins | GL + VK | Positive FPS | GPL-3.0 | Audit & improve | Pending |
| FastPacks Resource Pack Opt | Performance | Missing | Missing | `FastPacks` | Rust assets | Luka | `luka-client/fastpacks` | Async metadata | MC 1.8.9 | Faster pack list | GPL-3.0 | Implement | Pending |
| Replay / SubFrame | Advanced | Missing | Missing | `SubFrame` | Missing | Luka | `luka-client/subframe` | FFmpeg / Mixins | Complex | Heavy | GPL-3.0 | Foundation / Defer | Pending |
| Apollo / Server Restrictions | Multiplayer | Missing | Missing | `Envoy` | Restrictions | Luka + Mako | `luka-client/envoy-ornithe` | Plugin channels | MC 1.8.9 | Negligible | GPL-3.0 | Implement policy layer | Pending |
| Differential & Visual Tests | QA / Testing | `PerformanceHooksTest`, `NetworkEndpointTest`, 48 Core tests | None | Minimal | `mako-difftest` | Mako | `makoclient/crates/mako-difftest` | Java selfTests | Headless JVM | Build-time only | GPL-3.0 | Expand selfTests | Pending |
