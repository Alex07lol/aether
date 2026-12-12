# Making Aether completely playable

This document answers two questions: what is still missing before Aether can be called a
complete client rather than a feature-rich framework, and what of luka-client can be taken
into Aether. Every "status" line below was checked against this tree, not against another
project's README.

## 1. What can be ported from luka-client: behaviour, not code

`lukalul/luka-client` is **GPL-3.0** for its mods and launcher; its Vulkan renderer lives in
`lukalul/luka-vulkan` and is **AGPL-3.0**. Aether has no `LICENSE` file, so its distribution
terms are undecided, and either licence is viral for a distributed binary:

| If Aether copies | Consequence |
| --- | --- |
| GPL-3.0 source from `luka-client` | Aether must be released under GPL-3.0, with complete corresponding source for the whole combined work |
| AGPL-3.0 source from `luka-vulkan` | Same, plus the network-use clause |

Copying is therefore an owner-level licensing decision, not an implementation detail. What is
free to take is the **feature set and behaviour** — the same thing `docs/ONECONFIG_PORT.md`
already did for OneConfig: read the other client, decide what it should feel like, then write
Aether-native code against Aether's own module/HUD/setting systems. That is the only porting
mode this plan uses.

Note that `THIRD_PARTY_NOTICES.md` previously recorded all of luka as AGPL-3.0-only. It has
been corrected: the mods and launcher are GPL-3.0, only the renderer is AGPL-3.0.

## 2. luka feature by feature

| luka feature | What it is | Aether today | Decision |
| --- | --- | --- | --- |
| luka mod | Mods menu, HUD editor, HUD modules, chat mod, video settings | Control Center (6 pages), `AetherHudEditorScreen`, 17 HUD modules | **Have.** Aether's UI is deeper; nothing to take |
| HUD editor | Drag HUD elements in place | Editor screen exists, but not direct-manipulation drag/snap/scale | **Finish** (`ROADMAP` Phase 3 item 1) |
| Video settings | Render distance, performance, quality, animation switches in one screen | `Settings → Video settings` (game options plus Aether's switches) | **Have** |
| Vulkan renderer | Fork of Astatine, 1.8.9 + 1.7.10 | None; `docs/VULKAN_AUDIT.md` explains why | **Skip** (AGPL). Aether's own Vulkan work lives in the separate skeleton repo |
| Normal renderer | Argentum downloaded from Modrinth | None | **Decide**: recommend an optional, user-installed dependency rather than bundling a third-party jar |
| SubFrame | Replays with free camera, video export with motion blur | None | **Skip for now.** Recording + FFmpeg is a project of its own; `THIRD_PARTY_NOTICES.md` already puts it out of scope |
| Envoy | Apollo server features | None | **Skip.** Server-specific protocol work with no general payoff |
| Motion Blur | Frame-rate-independent blur | Was deleted as unimplementable in this adapter (`MODULE_AUDIT.md`) | **Port the idea** as a post-processing shader pass, not the module that was deleted |
| BakePlus / HCF Optimizer | FPS around chests, signs, entity groups | `performance.fps_optimizer`, `performance.fps_limiter` | **Port the idea**: block-entity and sign culling belong in the Phase 6 performance work |
| Occlusion culling | Skips entities and dropped items behind walls | `performance.entity_culling` (mobs; players exempt) | **Have.** Item entities still need a hook |
| FastPacks | Fast resource-pack browser | Screenshot manager only; no pack UI | **Port the idea.** A pack browser fits the Control Center's Screenshots-style page pattern |
| Custom Sky | OptiFine-style pack skies | `graphics.sky_customization` (colours, not pack skies) | **Extend** to read pack sky textures |
| Custom Colors | OptiFine-style per-block, per-particle colours | Themes only | **Port the idea** as a colour-map model over the existing theme tokens |
| HD fonts | Pack HD fonts | `forge189/font` renderer exists; pack-font parsing unknown | **Investigate**, then extend the existing font renderer |
| Connected textures | OptiFine-style connected glass/blocks | None | **Defer.** Needs chunk-render surgery; highest risk on this list |
| Fullbright | Full light, normal colours | `graphics.fullbright` | **Have** |
| Launcher | Profiles, Java detection, memory, launch logs, repair, safe mode | None (`ROADMAP` Phase 4, open) | **Port the idea.** This is the real "playable out of the box" gap |
| 1.7.10 support | Second game version | 1.8.9 only | **Skip.** A second adapter is a fork, not a feature |

Also worth noting: luka's README lists no cosmetics, profiles, themes, command palette or
config import/export. Those are Aether's, and they are what keeps Aether from being a luka
clone.

## 3. What "completely playable" still needs

Grouped by what a player hits, in the order they hit it. Status is from the audits.

### Install and launch — the largest gap, and the one that decides "playable"

1. **Bootstrap/installer**: pick a Minecraft 1.8.9 profile, install Forge, drop the jar, verify.
2. **Java detection and memory**: find a usable JVM, recommend and cap `-Xmx`, detect 32-bit.
3. **Launch flow**: launch logs, a repair action that re-downloads assets, safe mode that
   starts with modules and config disabled.
4. **Update check**: compare the jar's version against a manifest; never auto-execute a download.

None of this exists. Without it Aether is a jar a user has to install by hand, which is
exactly the experience the client's own `ROADMAP` Phase 4 calls out.

### In game

5. **Video settings screen** — render distance, entity distance, particles, smooth lighting,
   clouds, animations, plus Aether's own performance switches, in one place.
6. **HUD editor direct manipulation** — drag, snap, scale, opacity, multi-select, undo/redo.
   The model (`dev.aether.hud`) already has anchoring, groups, history and presets; the screen
   is what lags behind.
7. **Chat improvements** — the mod currently does timestamps and toasts; tabs, anti-spam
   folding and per-server filters are the natural extension.
8. **Config import/export** — profile export/import exists in core (`aether.profile.v1`);
   the deck still needs the buttons (`ROADMAP` Phase 3).

### Performance

9. **Entity culling** and **particle limiting** — Phase 6, unstarted.
10. **Block-entity culling** (chest/sign heavy scenes) — the luka BakePlus idea.
11. **Frame instrumentation** — allocation and frame-time counters behind the developer overlay.

### Presentation

12. **Custom colours** — per-block/particle colour maps layered over the palette hub.
13. **Sky packs** — read OptiFine sky textures instead of only drawing gradients.
14. **Resource-pack browser** — thumbnail grid, apply/reload without leaving the screen.
15. **Animated capes and outfit presets** — `ROADMAP` Phase 5 leftovers.

### Explicit non-goals

- Any cheat, automation, information overlay or packet manipulation (`docs/FAIR_PLAY.md`).
- Copying GPL-3.0 or AGPL-3.0 source from luka or Astatine.
- Replay/recording, FFmpeg export, 1.7.10, a bundled third-party renderer jar.

## 4. Suggested order

Sized in writer-days of implementation plus verification; every one of them ends with
`scripts/verify.sh` green and, where a screen is involved, a measured screenshot pass.

| # | Work | Size | Why here |
| --- | --- | --- | --- |
| 1 | HUD editor direct manipulation | 2-3 | **Done.** Drag, snapping, wheel scale/opacity, Shift+click multi-select with group drag, Ctrl+Z/Ctrl+Y undo/redo |
| 2 | Config import/export buttons in the deck | 1 | **Done.** Import card lists `<config>/profiles`, per-card Export writes there atomically |
| 3 | Video settings screen | 2-3 | **Done.** Settings → Video: game options plus Aether's performance switches, one row grammar |
| 4 | Entity + block-entity culling, particle limiter | 3-4 | **Entity culling done** (distance + occlusion probe, mobs). Block-entity culling and the particle limiter have no cancellable hook in this adapter, so they ship when a route exists rather than as dead switches |
| 5 | Launcher/bootstrap, Java detection, safe mode | 4-6 | Turns the jar into a client |
| 6 | Custom colours + pack skies | 3-4 | Visual parity with what 1.8.9 players expect |
| 7 | Resource-pack browser | 2-3 | Fits the existing Screenshots page pattern |
| 8 | Motion blur as a post pass | 1-2 | Cheap, visible, fair-play |
| 9 | Cosmetics leftovers (animated capes, outfit packs) | 2-3 | Finishes an existing feature |

## 5. Reproducing the status claims

```bash
# no launcher, no video settings screen in this tree
find src -iname '*Launcher*' -o -iname '*Video*'

# the HUD editor exists as a screen
find src -iname '*HudEditor*'

# motion blur is gone, not merely unwired
find src/main/java -iname '*Motion*'

# what the adapter registers today
grep -rhoP 'modules\.register\(\K[A-Za-z]+' src/main/java/dev/aether/module/builtin | wc -l
```
