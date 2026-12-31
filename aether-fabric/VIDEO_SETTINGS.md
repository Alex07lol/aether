# Aether Fabric video settings

Open Options → Video Settings, or Right Shift → Modules → Video Settings. The first startup after this update asks which graphics preset to use. Keep current leaves graphics alone. Skip setup leaves all preferences intact. Reopen the wizard from Presets at any time.

## Presets

| Preset | World scale | Trees | Clouds | Weather | Entity distance | Extra effects |
|---|---:|---|---|---|---:|---|
| Maximum FPS | 75% | Fast | Off | Off | 65% | Minimal particles, fast translucent blocks |
| Competitive | 100% | Smart | Off | Fast | 100% | Reduced particles, full transparency sorting |
| Balanced | 100% | Smart | Fast | Fast | 100% | Entity shadows, 3×3 biome blending |
| Quality | 100% | Fancy | Fancy | Fancy | 150% | FXAA on supported hardware, Better Grass, Dynamic Lights |

The wizard previews Block Overlay, Custom Crosshair, Keystrokes, CPS, FPS, Ping, Coordinates and Armor Status. The HUD numbers are examples. WASD and clicks in the combat preview respond to live input. Finish applies the staged choices. Render distance, VSync and the frame cap remain user-controlled.

## Details

* Resolution tests a monitor-supported display size for 15 seconds. Use Keep to persist it or Escape to revert. Window → Launcher size clears the saved override for next startup.
* World Resolution changes the 3D pass from 25% to 100%. The HUD stays native. Adaptive scaling can lower it further. External shaders, anaglyph mode or unsupported framebuffer paths can require native rendering.
* Default follows the existing graphics or custom sky setting. Explicit tree, weather, fog and vignette choices override it. Clouds require at least four chunks of view distance and a dimension or shader that permits clouds.
* Fast trees use opaque leaves. Smart removes internal leaf faces. Fancy retains transparent layers. Fast water takes one biome tint. Fast dropped items draw a single stack copy. Fast translucent blocks skip re-sorting while moving, so overlapping transparent surfaces can appear out of order.
* Minimum smooth lighting reduces corner shading. Biome blending ranges from a single sample to 7×7. The entity distance multiplier cannot extend server tracking.
* Dynamic Lights uses local lighting during mesh construction. Fast samples held light every six ticks. Fancy updates every three ticks and includes nearby dropped lights and burning entities, up to eight sources. Lighting changes can cause extra section builds. Better Grass extends the top texture down all sides in Fast and connects slopes in Fancy.
* Use the paired Astatine build from the sibling luka-vulkan repository for the Vulkan terrain hooks. The native executable library must match that renderer. The Rust edition is independent.

## Checks

From the workspace root, use PowerShell with JDK 25 and a populated dist/AetherClient test distribution. The script copies the benchmark world into a temporary profile under bench. The original world and configuration are left alone.

```powershell
./scripts/bench-fabric-presets.ps1 -Preset Setup
./scripts/bench-fabric-presets.ps1 -Preset Torch -Seconds 6
./scripts/bench-fabric-presets.ps1 -Preset Baseline
./scripts/bench-fabric-presets.ps1 -Preset MAX -NativeScale
./scripts/bench-fabric-presets.ps1 -Preset MAX
```

Baseline uses Fancy graphics and clouds with maximum ambient occlusion. It uses the current build unless the optional FabricJar and VulkanJar paths point at archived builds. All flight runs start from the same optimization harness, which enables its fixed set of performance modules and disables selected animation and particle effects. Presets then override the relevant controls. Compare the flight lines in each log for frame-count FPS and frame-time percentiles. The result lines instead average Minecraft’s periodically updated debug FPS.
