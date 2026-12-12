# Third-party notices

This file records what Aether took from where, and under which terms. It must be updated before any
code is copied in from another project.

## OneConfig (Polyfrost)

* Upstream: https://github.com/Polyfrost/OneConfig — LGPLv3 **and** the Additional Terms Applicable to
  OneConfig (v1.1 or later).
* What Aether uses: **the design and feature set only.** The typed-property model, dependency-gated
  settings, profile semantics, keybind manager, HUD anchoring/grouping/presets/history and the Ctrl+K
  command palette were re-implemented as Aether-native Java 8 code (see `docs/ONECONFIG_PORT.md`).
  No OneConfig source file, asset or binary is copied, linked or bundled.
* Consequence: the Additional Terms' attribution requirement applies to "views produced using the
  library". Aether's UI is not produced by the OneConfig library, so that string is not a
  requirement for it. This is an independent implementation, **not** an official OneConfig
  integration, and it must never be described as one.
* If upstream OneConfig code is ever copied into this repository, this section has to be replaced
  with the applicable LGPLv3 + Additional Terms notices and the attribution line, and the LGPL
  relinking obligations have to be satisfied for the derived files.

## PolyCompose (Polyfrost)

* Upstream: https://github.com/Polyfrost/PolyCompose. Not used, not bundled, no code copied: it is a
  Compose Multiplatform host, and Aether's UI is drawn with its own LWJGL 2 canvas. It was inspected
  only as part of the compatibility audit.

## Astatine / Luka Vulkan

* Upstream: https://github.com/yeahhren/astatine and https://github.com/lulalul/luka-vulkan (the
  renderer Aether's Vulkan investigation referenced).
* Licence: **AGPL-3.0-only**. Copyright in Astatine belongs to its authors; Luka Vulkan is a
  derivative with its own modifications. Third-party components inside that tree keep their own
  terms: Iris (LGPLv3), ANTLR runtime (BSD), JCPP (Apache 2.0), JOML (MIT), glslang and the Vulkan
  headers/loader components.
* What Aether uses: **nothing at runtime.** No source, shader, native library or asset from either
  project is included. The Vulkan work in this repository is limited to renderer selection,
  capability detection, native-library verification and diagnostics, written from scratch (see
  `docs/VULKAN_AUDIT.md`). The booking of AGPL code against Aether's distribution model is analysed
  in that document; the integration was not performed.

## Other projects consulted (no code taken)

* Luka Client (https://github.com/lukalul/luka-client) — **GPL-3.0** for its mods and launcher; only
  its renderer fork (`luka-vulkan`) is AGPL-3.0. Read only to understand how the renderer is
  selected and packaged, and again for the feature inventory in
  [docs/PLAYABLE_PLAN.md](docs/PLAYABLE_PLAN.md). No code, shader, asset or binary is taken. Its
  launcher, mods menu, cosmetics UI, SubFrame, replay/recording and FFmpeg systems remain out of
  scope for Aether. Copying any of its source would put Aether under GPL-3.0 (AGPL-3.0 for the
  renderer), so the port in that plan is behaviour and layout only, written against Aether's own
  module, HUD and setting systems.
* Minecraft 1.8.9 / Forge / MCP — not redistributed; the build fetches them through ForgeGradle as
  any Forge mod does.

## Aether itself

No `LICENSE` file exists at the repository root at the time of writing. Aether's own licensing is a
decision for the project owner; this file only records third-party obligations.
