# Aether Fabric 1.8.9 preview

Use an existing, working Aether Fabric 1.8.9 instance. This archive contains the mod, test notes and an optional sample shader pack. It does not include a launcher, Minecraft, the Java runtime or Astatine.

1. Close the game and back up the current Aether JAR and `config/aether-fabric.properties`. Keep the backup outside `mods`.
2. Extract the archive. On Linux, check the file with `sha256sum -c SHA256SUMS` from the extracted directory. On Windows, compare `Get-FileHash .\aether-fabric-0.1.0.jar` against SHA256SUMS.
3. Put only the new mod JAR in `mods` in place of the old Aether JAR. Launch with your existing Fabric profile. Open the module screen with Right Ctrl. If the client fails to start, restore the backup and keep the game log.

## Compare performance

Use the same save, display resolution, camera path, render distance, FPS limit and VSync setting for each run. Let chunks finish loading. Start with the optional effects off.

Press **Left Ctrl+Shift+B** in the world. After a three-second countdown the client measures 30 seconds of frames and saves a CSV in `aether-bench` under the instance directory. Opening a menu, changing resolution, losing focus or pressing the shortcut again cancels the run. Repeat three times per configuration. Compare median results across runs, especially 1% low FPS, p99 frame time and frames over 50 ms. Lower p99 is better.

Change only one setting between runs. Record which renderer and GPU you used. A successful build alone gives no FPS estimate.

## Rendering checks

- **Aether Adaptive** adjusts visual work under sustained pressure. Set the FPS target at or below your effective cap. At 80% world scale a 2560×1440 window uses 2048×1152 for the world. Check HUD sharpness, fullscreen transitions and recovery when load drops.
- **Chunk Budget** can defer eligible section rebuilds to existing OpenGL workers. Test nearby placement, mining and fast travel. **Terrain Mesher** handles plain opaque cubes and delegates complex models. Its optional flat lighting changes shading.
- **Entity Culling → GPU Occlusion** is experimental. Verify that distant items and XP reappear after a quick turn. Players should remain visible.
- **World Shader** supports a single local OpenGL color pass and optional screen-space contact shadows. Check daylight, rain and hand rendering. For the included example, copy the Aether Sample folder from examples/shaderpacks into your instance’s shaderpacks folder and follow LOCAL_SHADERS.md. On compatible Astatine versions, Vulkan scale and shader pack selection use the external renderer. Its pack selection can update the renderer configuration. OpenGL shadow and occlusion controls do not provide Vulkan equivalents.
- Reload textures with F3+T after changing a pack. Check glass edges on both sides of a chunk boundary and compare sky transitions at dawn and dusk.

## Studio checks

Open Studio → Editor → Audio. Select inputs for the next manual recording only. Output requires a loopback or monitor for desktop capture. On Linux, Game only (Pulse) requires native PulseAudio, pactl, parec and a unique stream for this Java process. Microphone selection is independent. Right-click to clear a selection. Replay buffering and auto-recording remain silent.

Make a short recording before attempting a long session. Check the live input indicators and confirm the intended sound is present. Wait for saving to finish before exiting. Studio needs space for temporary PCM and a second copy of the video during audio assembly. An interrupted shutdown can leave temporary audio files beside recordings.

Use S to split, I/O to trim, V to change speed, M to add a marker, and brackets to jump between markers. Ctrl+Z and Ctrl+Y undo and redo clip edits. Ctrl+S saves an edit file next to the recording. Reopen it, select the desired MP4 tracks and export. Only the first audio track is selected by default. Frame Blend mixes adjacent frames within each cut. Confirm the exported duration, track order and sync.

## Input and profiles

Test Raw Input with focus changes and device reconnection. With Server Profiles enabled, change a HUD setting on one server, disconnect and confirm the global value returns. Check another server before reconnecting to the first. In the HUD editor, G toggles snapping and Alt temporarily bypasses it.
