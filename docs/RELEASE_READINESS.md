# Aether Release Readiness & Test Matrix

## Automated Verification
| Suite | Scope | Result |
|---|---|---|
| Forge `.\gradlew.bat coreSelfTests --offline` | 48 test classes (modules, config, HUD, culling, renderer, theme, search) | **Passed (48/48)** |
| Fabric `.\gradlew.bat test build --offline` | 7 test classes (`AuthSecurityTest`, `NetworkEndpointTest`, `ServerModulePolicyTest`, `PerformanceHooksTest`, `ExpansionServicesTest`, `AetherStudioTest`, `HudLayoutEngineTest`) | **Run in Phase 6** |

## Honest Scope & Remaining Work
- **Authentication**: AppID `b1355fa3-d79e-4560-a3ec-aec0b7e862be` configured in `MicrosoftLogin.java`; `AccountVault` hardened for Windows (`CredWriteW`) and Linux (`secret-tool`, no plaintext fallback). Live Microsoft interactive login + Hypixel/Minemen join requires interactive browser auth by the user.
- **Studio**: Live Capture (1080p/1440p/2160p/Native @ 60/120 FPS), Timeline-to-Export (`filter_complex`), Render Queue with live FFmpeg `out_time_us` progress & ETA, Delete, and Static/Dynamic UI layer separation are wired and tested. Full Netty packet-tap offline `WorldClient` reconstruction, multi-pass `TemporalAccumulator` offline loop, and live WASAPI/PipeWire audio muxing remain partial.
