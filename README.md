# Aether

Aether is a legitimate Minecraft 1.8.9 PvP client foundation focused on performance, customization, cosmetics, and polished UI. It intentionally excludes cheats, exploits, automation, and gameplay advantages.

This repository contains a Java 8 client core plus a Forge 1.8.9 adapter. The core stays free of Minecraft dependencies; Forge code attaches to it through small adapters for lifecycle, keybinds, HUD rendering, and screens.

## What Exists

- Fair-play policy guardrails for prohibited modules and naming.
- Lightweight synchronous event bus.
- Module metadata, lifecycle, persisted settings, favorites, and registry. Settings carry their own UI metadata (`Setting.Range` bounds and `Setting.choices` option lists), so no screen keeps a slider or choice table that can drift from the module.
- HUD layout model with movement, scaling, opacity, layering, and grid snapping.
- Five theme modules (Aether Blue, Midnight, Aurora, Frost, Light) that resolve to one shared palette hub: `AetherUi` derives every surface, text, accent and edge token from the active palette, and every Aether screen plus the HUD paint from it, so a theme switch repaints the whole client in a frame. Enabling one theme disables the others.
- JSON-backed configuration persistence for simple key/value settings.
- Forge 1.8.9 main menu, mod menu, cosmetics screen, keybinds, HUD renderer, and client effect bridge.
- Aether Click Deck: the primary click GUI (view ribbon, inline accordion settings with sliders driven by each setting's own bounds, colour palettes, choice pills and keybind capture, live telemetry spine, keyboard-first navigation).
- Headless Click Deck self-test that drives layout and input against the 1.8.9 stubs.
- CheatBreaker-inspired fair-play module set for HUD, PvP utilities, performance, render, interface, cosmetics, and themes. 58 modules reach the registry, all consumed by the adapter (see the audit), with in-world capes, wings, halos, hats, trails and custom name tags.
- Per-element HUD controls that are actually read: `mode`, `style`, `format`, `fade_time`, `show_damage`, custom coordinate lines, per-element colours and backgrounds.
- Chat timestamps and a fading notification toast stack fed by client events.
- 1.7 first-person item animations (`graphics.animation`): the blocking sword and food/drink take the live arm swing, the bow draw uses the 1.7 easing curve, and a cast rod sits in the 1.7 position. The pose rules are unit tested in core and applied by `ItemRendererMixin`.
- Mixins wired and registered: `src/forge189/resources/mixins.aether.json` (declared through the jar manifest) enables the item renderer, entity renderer and renderer living entity mixins, which cover the 1.7 poses, the scaled hurt-camera shake for `graphics.no_hurt_cam`, and the damage overlay tint for `graphics.hit_color`. Obfuscated builds generate a refmap with `./gradlew forge189Jar -PaetherSrgMappings=/path/to/mcp-srg.srg`; see the audit for the full setup.
- Centralised configuration framework (`dev.aether.config`): typed properties with metadata, defaults, validation and dependency-gated visibility, wrapped over the existing `Setting` objects so there is still one configuration model; a client-level preference schema; profile favourites/rename/duplicate and versioned profile export/import (`aether.profile.v1`); atomic config writes with `.bak` recovery.
- Central keybind registry (`dev.aether.keybind`): keyboard and mouse bindings with modifiers, capture, unbind/reset, conflict detection and suppression while capturing.
- HUD framework additions (`dev.aether.hud`): element registry with sizing metadata, anchoring graph with cycle refusal, stacking groups, undo/redo history and named presets.
- Ctrl+K command palette over pages, modules, settings and keybinds (`dev.aether.ui.CommandPalette`, drawn by `CommandPaletteView`).
- Video settings page (`dev.aether.video.VideoOptions`, opened from Settings): render distance, frame
  cap, brightness, particles, clouds, smooth lighting and entity shadows from the game's own
  `GameSettings`, plus Aether's frame limiter and optimiser, all in the deck's own row grammar and
  with the model unit tested against an in-memory backend.
- Renderer selection and diagnostics (`dev.aether.rendering`): requested/effective/active backend, capability reporting, fallback with a failure latch, and verified native-library loading. There is no Vulkan backend in this tree; see [docs/VULKAN_AUDIT.md](docs/VULKAN_AUDIT.md) for why.
- Smoke tests that compile and run with plain `javac`.

## Fabric account switcher

The Fabric title screen shows the active username beside Quit. Its menu can switch to a validated offline name, recall recent offline names, and restore the exact session supplied by the launcher. Recent offline names are saved in `config/aether-offline-accounts.txt`; authentication tokens are not saved there. Switch accounts from the title screen, before entering a world or server.

Microsoft sign-in is currently unavailable. Aether needs its own Microsoft Entra public-client registration that accepts personal Microsoft accounts, followed by the device-code and Minecraft authentication integration. Supply the **Application (client) ID**, not a client secret, when that registration exists. The menu reports this setup requirement instead of presenting a login flow that cannot complete. See [Microsoft's desktop app registration guide](https://learn.microsoft.com/en-us/entra/identity-platform/scenario-desktop-app-registration).

## Verify

```bash
sh scripts/verify.sh
```

The script compiles `src/main/java`, `src/test/java`, and the Forge 1.8.9 adapter, then runs the smoke tests plus the Click Deck self-test. When the Forge dev jar is missing it falls back to compiling the adapter against `src/forge189Stubs`, so the check still covers the UI layer.

Gradle is pinned to Java 8 through the project-local `./gradlew` shim:

```bash
./gradlew build
```

The shim uses `/usr/lib/jvm/java-8-openjdk` and a Java-8-compatible Gradle 7.6.4 distribution from the local Gradle cache. Set `JAVA8_HOME` or `AETHER_GRADLE_HOME` if your paths differ.

The Forge 1.8.9 adapter compiles against the cached Forge dev jar and produces:

```text
build/libs/aether-0.1.0-forge189.jar
```

Set `AETHER_FORGE_189_JAR` if your Forge 1.8.9 dev/deobf jar is somewhere else.

The Fabric 1.8.9 client in `aether-fabric/` now uses its own compact module menu and
`FabricModuleConfig`; its build and staged runtime do not require OneConfig or PolyCompose.
The historical `oneconfig/` checkout is retained as a separate source tree, not packaged.

## Next Milestones

1. Expand implemented renderers for armor, potion, CPS, ping, crosshair, and cosmetic previews.
2. Replace the Java/Swing launcher with the Rust/Tauri desktop launcher. The Tauri app lives in launcher-tauri/; build Windows installers with scripts/build-launcher.ps1 (or scripts/build-launcher.sh).
3. Add reusable HUD presets to the Profiles page (import/export of profiles is done).
4. Add entity and block-entity culling plus the particle limiter (see
   [docs/PLAYABLE_PLAN.md](docs/PLAYABLE_PLAN.md) for the full gap list).

See [docs/ONECONFIG_PORT.md](docs/ONECONFIG_PORT.md) for the OneConfig-style framework port and its audit, [docs/VULKAN_AUDIT.md](docs/VULKAN_AUDIT.md) for the renderer findings, [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for upstream attribution, [docs/ROADMAP.md](docs/ROADMAP.md) for the incremental plan, [docs/CLOUDCLIENT_COMPARISON.md](docs/CLOUDCLIENT_COMPARISON.md) for how Aether differs from CloudClient, and [docs/MODULE_AUDIT.md](docs/MODULE_AUDIT.md) for the per-module wiring status (what is wired, what is partial, and how the numbers are reproduced), and [docs/PLAYABLE_PLAN.md](docs/PLAYABLE_PLAN.md) for the remaining gap to a complete client, the luka-client feature inventory and what may be taken from it under its licence.
