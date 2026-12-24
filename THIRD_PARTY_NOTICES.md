# Third-party notices

This file records what Aether took from where, and under which terms. It must be updated before any
code is copied in from another project.

## OneConfig (Polyfrost)

* Upstream: https://github.com/Polyfrost/OneConfig — LGPLv3 **and** the Additional Terms Applicable to
  OneConfig (v1.1 or later).
* Current Fabric distribution: no OneConfig jar or support module is packaged. Aether's native
  `AetherModsScreen` provides the module UI and reads Aether's own persisted settings. The unused
  historical fork remains in `oneconfig/` with its upstream license; any separate distribution of
  that modified fork would still need to comply with LGPLv3 and the OneConfig Additional Terms.
* The earlier independent Java 8 implementation described in `docs/ONECONFIG_PORT.md` remains in
  the Forge tree. No OneConfig source is copied into the Fabric menu.

## PolyCompose (Polyfrost)

* Upstream: https://github.com/Polyfrost/PolyCompose. The Fabric distribution no longer packages
  PolyCompose. Earlier isolated Vulkan diagnostics used a modified jar; no such jar is packaged.
  See `docs/VIDEO_OPTIMIZATION_RESEARCH.md` for the historical experiment.

## Astatine / Luka Vulkan

* Upstream: https://github.com/yeahhren/astatine and https://github.com/lulalul/luka-vulkan (the
  renderer Aether's Vulkan investigation referenced).
* Licence: **AGPL-3.0-only**. Copyright in Astatine belongs to its authors; Luka Vulkan is a
  derivative with its own modifications. Third-party components inside that tree keep their own
  terms: Iris (LGPLv3), ANTLR runtime (BSD), JCPP (Apache 2.0), JOML (MIT), glslang and the Vulkan
  headers/loader components.
* Current Fabric distribution: an Astatine jar is parked in `mods-disabled` and selected by the
  launcher for Vulkan. Its license and corresponding source obligations apply to that distributed
  binary. After removing OneConfig and PolyCompose from the Fabric runtime, an isolated Astatine
  Vulkan menu probe completed. Renderer performance and broader gameplay remain separate checks.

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
