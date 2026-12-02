# Vulkan renderer: audit, findings and what shipping requires

Status: **not integrated.** This document records the audit, the compatibility work that was
actually done (renderer selection, capability reporting, native packaging/verification, fallback and
diagnostics), and precisely why a real Vulkan backend is not in this tree. Read it as a
compatibility report, not as a feature announcement.

## 1. What the upstream renders with

Luka Vulkan is a fork of Astatine ("Vulkan rendering mod for 1.8.9", AGPL-3.0, Kotlin + Java mod
layer with a C++ renderer). The `mc1.8.9` tree is the part that matters: instance/device setup,
swapchain, frame synchronisation, pipelines, texture and buffer memory, terrain meshing and
occlusion, entity/block-entity rendering, a JNI bridge, a shader path (glslang/SPIR-V) and an OpenGL
compatibility surface for code that still issues GL calls.

Its documented runtime, as published by the project, is Java 25, Fabric Loader 0.19.5+, Fabric
Language Kotlin, Pylon 0.2.2+ (SDL3 window handling) and a Vulkan 1.2 driver; building needs the
Vulkan SDK, CMake and a C++ toolchain.

## 2. Why this is not a drop-in Forge 1.8.9 mod

| Integration point | Luka / Astatine | Aether (Forge 1.8.9) | Consequence |
| --- | --- | --- | --- |
| Loader | Fabric (`fabric.mod.json`, entrypoints, `ClientModInitializer`) | Forge (`@Mod`, FML lifecycle, `preInit`/`init`/`postInit`) | every entrypoint and lifecycle hook needs a Forge bridge |
| Mappings | Ornithe/intermediary names | MCP `stable_22` | every Minecraft symbol the mod touches needs re-mapping |
| Java | 25 (FFM / newer language features in the bridge) | 8 (ForgeGradle 2.1, Mixin 0.7.11) | the whole client would have to move to a Java 25 runtime, which Forge 1.8.9 + LaunchWrapper + this mod set do not do unmodified |
| Windowing | SDL3 through Pylon, owns the window and the swapchain | LWJGL 2 `Display` owning the GL context | the window hand-off (and input, resize, fullscreen, focus) must be re-engineered |
| Present path | Vulkan swapchain `vkQueuePresentKHR` | GLX/WGL swap via LWJGL 2 | a `Framebuffer`-level or driver-level hand-off is required; Minecraft 1.8.9 assumes `glBindFramebuffer`/`glViewport` semantics |
| GL compatibility | its own GL-emulation layer tuned to what its render paths still call | vanilla + Forge + Aether + third-party mods each issue arbitrary GL 1.1/2.1 fixed-function calls | a much wider emulation surface (matrix stack, `glBegin`-era state, display lists, `glReadPixels`, stencil ops, texture matrix) |
| Native deps | `vulkan-1.dll`/`libvulkan.so.1`, C++ runtime, compiled shaders, JNI library | none today | distribution, ABI/arch selection and a native load/verify path are prerequisites |

None of these is a "small adapter". The row that decides it is the GL compatibility surface: 1.8.9
Forge clients are built out of fixed-function GL, and every mod a user installs adds more of it.

## 3. What this repository does contain

A truthful, testable renderer-selection layer, so that a real backend can be dropped in later
without touching gameplay code:

* `rendering/RendererMode` — requested backend (`OPENGL`, `VULKAN`, `AUTO`).
* `rendering/RendererCapabilities` — what the current machine can actually do, with reasons.
* `rendering/VulkanProbe` — probes for a Vulkan loader (`vulkan-1.dll`, `libvulkan.so.1`) and reports
  `NATIVE_RENDERER_NOT_BUNDLED` when one is present but no backend exists, `VULKAN_LOADER_MISSING`
  when there is none. It never claims Vulkan is usable.
* `rendering/RendererManager` — requested vs effective vs active mode, fallback to OpenGL, a failure
  latch (`preference.renderer.vulkan_disabled`, `preference.renderer.vulkan_failures`) so a broken
  driver cannot cause a restart loop, and `flushDiagnostics(configDir)` which writes
  `renderer-diagnostics.txt` next to the config.
* `rendering/NativeLibrarySpec` + `NativeLoader` — platform/arch selection, safe file names, SHA-256
  verification, atomic extraction into a private directory, refusal of untrusted paths, and explicit
  status results (`MISSING`, `HASH_MISMATCH`, `UNSUPPORTED_PLATFORM`, `LOAD_FAILED`, `READY`).
* `rendering/GraphicsDiagnostics` — the machine-readable record of the above.
* Forge launch hook: `AetherForgeMod.preInit` logs `client.rendererSummary()` and writes the
  diagnostics file. Nothing there can stop the game from starting.

There is **no** `VulkanBackend` class. That is deliberate: an empty class that forwards to OpenGL
would be a lie in the abstraction, and the brief explicitly forbids it.

## 4. What a real integration would take (in order)

1. **Prove the platform can host it.** Decide the Java runtime question first: either port the whole
   client to a Java 25-capable Forge-1.8.9 launch (LaunchWrapper + Mixin 0.7.11 under 25 is not a
   supported configuration today), or rewrite the renderer bridge to Java 8-compatible JNI. Nothing
   else should start before this is settled, because it changes the launcher, native-access flags,
   crash handling and mod compatibility.
2. **Reproduce a bootable prototype off-tree.** Forge 1.8.9 + SDL3 window + Vulkan instance/device +
   swapchain that presents a cleared frame, then a textured quad, on the real client.
3. **Port the emulation surface incrementally**, measuring GL call coverage from a real session with
   Aether and two or three legacy mods, and refusing to redirect calls that cannot be emulated.
4. **Wire terrain first, then entities, then GUI/HUD**, keeping OpenGL runnable at every step.
5. **Benchmark honestly** — average FPS, 1% low, P95/P99 frame time, CPU/GPU load, input latency,
   identical scenes, both backends.
6. **Package natives** for Windows x64 and Linux x64 with versioned names, SHA-256 manifests,
   dependency checks and pre-launch diagnostics (loader missing, driver missing, Vulkan < 1.2,
   unsupported device, native load failure, SDL init failure).

## 5. Licensing consequence (read before any code is copied)

Astatine and Luka Vulkan are **AGPL-3.0-only**. Aether is distributed as a Forge mod jar. Linking
AGPL code into that jar makes the combined work subject to AGPL: the complete corresponding source of
the client, including the renderer and the code it links against, must be offered to every user,
under AGPL terms, and the notices must ship. Aether's existing distribution model has not been
reviewed against that, so **no AGPL code has been copied into this repository** and the AGPL
integration is not performed here.

If it is pursued, the options are: (a) ship the whole client under AGPL-3.0-only with source and
notices, (b) get explicit additional permission from the copyright holders, or (c) write an
independent Vulkan backend from the Vulkan specification without deriving from Astatine/Luka sources.
Any of these is a decision for the project owner, not a build step.

Third-party pieces inside the upstream tree carry their own terms and would need to ship with their
notices: Iris (LGPLv3), ANTLR runtime (BSD), JCPP (Apache 2.0), JOML (MIT), glslang and the Vulkan
headers/loader components.

## 6. Environment limits of this pass

No Vulkan SDK, no C++ toolchain, no Fabric/Ornithe toolchain and no Java 25 Forge-1.8.9 launch
configuration exist on this machine, and the game cannot be booted into a Vulkan world here. So:

* nothing in this repository claims Vulkan rendering works;
* there are **no** Vulkan FPS or frame-time numbers, because none could be measured;
* `RendererManagerTest` covers selection, fallback and the failure latch against a fake probe, which
  is the only part that can be verified without a driver.
