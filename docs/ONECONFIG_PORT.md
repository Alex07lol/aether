# OneConfig framework port

How the OneConfig-style configuration / module / keybind / HUD layer got into Aether, and what is
still missing. Read `THIRD_PARTY_NOTICES.md` alongside this for the licensing side.

## 1. Upstream audit (what OneConfig actually is)

Checked against the upstream repositories and their published artifacts, not the READMEs alone:

| Question | Finding |
| --- | --- |
| Supported 1.8.9 platform | **Ornithe only.** The Modrinth version metadata for the 1.8.9 builds declares `loaders: ["ornithe"]`; 1.21.1–26.3 builds are Fabric. There is no Forge 1.8.9 artifact. |
| Runtime needs | PolyCompose (Compose Multiplatform), Fabric Language Kotlin, and on Ornithe the Ornithe standard library (OSL) + Fabric API equivalents. |
| Build toolchain | JDK 25 (`./gradlew ":minecraft:1.8.9-ornithe:build"`). |
| UI layer | Kotlin + Compose Multiplatform (`modules/ui`, `OneConfigComposeScreen`, page registry, sidebar, cards, dialogs, notifications). |
| Config layer | Typed property model (`modules/config`) with a Kotlin implementation module (`modules/config-impl`): trees, metadata, serialisation, defaults, profiles, migration. |
| HUD layer | `modules/hud`: registration, groups, anchoring, resizing, scaling, presets, per-element settings. |
| Keybinds | `OneConfigKeybind` on top of its own `KeybindManager`: modifiers, mouse buttons, capture, conflicts. |
| Licence | LGPLv3 **and** the Additional Terms Applicable to OneConfig (v1.1), which include the "Powered by OneConfig …" attribution obligation for UI produced with it. |

### Why it cannot be a dependency here

* Aether is Forge 1.8.9 on Java 8 with MCP `stable_22` and LWJGL 2. OneConfig's 1.8.9 artifact is
  compiled against Ornithe mappings for Java 25 and links Compose, Kotlin and OSL. There is nothing
  to "adapt" with a thin host layer: the bytecode would need Compose's runtime, Compose's Skia
  backend and Ornithe-named Minecraft classes inside a Forge mod.
* Forcing it in would mean shipping Kotlin, Compose Multiplatform, Ornithe and a Java 25 runtime into
  a Forge 1.8.9 client, i.e. silently replacing Aether's platform. That is explicitly out of bounds.

**Option A** (direct dependency) and **Option B** (Forge host adapter around upstream binaries) were
therefore rejected on evidence, and **Option C** was taken: re-implement the useful capabilities as
Aether-native Java 8 code with no Minecraft dependency in the core, and attribute the design to
OneConfig.

This is a reimplementation of a feature set, **not** an official OneConfig integration and not a
fork. No OneConfig source file was copied, so the Additional Terms' attribution requirement for
"views produced using the library" does not apply to this code; if upstream source is ever copied in,
those obligations start to apply and `THIRD_PARTY_NOTICES.md` must be revisited first.

## 2. What was implemented

Aether already had a module registry, `Setting`, `JsonConfigStore`, `ProfileStore` and `HudLayout`.
The port **extends** those (`Setting` stays the storage of record) instead of adding a second
configuration manager.

| OneConfig capability | Aether implementation |
| --- | --- |
| Typed properties with metadata | `config/property/Property` + `PropertyType` + `PropertyCodec`. Types: switch, integer, long, decimal, range slider, number field, text, dropdown (`CHOICE`), multi-select, colour, keybind (legacy `int` or `KeybindBinding`), text list, number list, file. Each carries stable id, label, description, section, order, bounds, default and serialisation. |
| Validation + clamping | `Property.validate` clamps bounded values (snapped to the setting's own `Range.snap` anchor), rejects unknown choices, and coerces on decode. |
| Defaults + reset markers | `Property.isDefault`, `Property.reset()`, `ConfigSchema.reset`, `ModuleConfigIndex.resetModule`. |
| Conditional settings | `Property.dependsOn(parentId, values…)`, `Property.isHidden(parent)`, `ConfigSchema.visible()`. |
| Sections / collapsible groups | `Property.section`, `Property.order`, `ConfigSchema.sections()`. |
| Central config tree over existing modules | `config/ModuleConfigIndex`: wraps every registered `ClientModule`'s real `Setting` objects (plus a synthetic `enabled` switch) with write-through `set`/`get`, so a UI edit mutates the live module setting. |
| Search across settings | `ConfigSchema.search`, `ModuleConfigIndex.search` (shared ranking with `ui/ModuleSearch.score`). |
| Copy / paste settings | `ModuleConfigIndex.copy(moduleId)` / `paste(moduleId, snapshot)`. |
| Client-level preferences as properties | `AetherClient.clientSchema()` / `setClientProperty` / `refreshClientSchema`. |
| Command palette (Ctrl+K) | `ui/CommandPalette` (pages, modules, settings, keybinds; 40 results, keyboard selection) + `menu/CommandPaletteView` overlay; selecting a hit opens the real location (`openModuleSettings`, `navigateTo`). |
| Profiles: create / rename / delete / switch / duplicate / favourite / export / import | `ProfileStore` (favourites, rename, duplicate, unique naming, snapshot/apply) and `config/ProfileTransfer` (versioned `aether.profile.v1` JSON, allow-list of `module.` / `hud.` / `theme.` / `preference.` / `keybind.` keys, size caps, atomic write, `.bak`). |
| Safe persistence | `JsonConfigStore` writes atomically and keeps a `.bak`; `loadOrRecover()` restores it instead of starting empty. |
| Keybind manager | `keybind/KeybindBinding` (device + code + modifiers, encode/decode, legacy `int` bridge), `KeybindRegistry` (register, categories, search, apply/reset), `KeybindManager` (capture, unbind, conflict detection, `actionFor`, suppression while capturing). |
| HUD registry / metadata | `hud/HudRegistry` + `HudSize`: stable id, display name, category, default geometry, resize behaviour, captured from the real layout defaults. |
| HUD anchoring | `hud/HudAnchorGraph`: 8 anchor edges per element, cycle refusal, topological apply, `realignChildren` when a parent resizes. |
| HUD groups | `hud/HudGroups`: vertical / horizontal stacking with computed bounds. |
| HUD presets | `hud/HudPresets`, persisted as `hudpreset.<name>.<element>.*`. |
| HUD undo / redo | `hud/HudHistory` snapshots. |
| Renderer selection surfaced as a preference | `rendering/RendererManager` (see `VULKAN_AUDIT.md`), persisted under `preference.renderer*`. |

Public entry points on `AetherClient`: `config()`, `clientSchema()`, `setClientProperty(...)`,
`refreshClientSchema()`, `keybinds()`, `keybindManager()`, `setKeybind(...)`, `resetKeybinds()`,
`hudRegistry()`, `hudAnchors()`, `hudGroups()`, `hudHistory()`, `hudPresets()`, `palette()`,
`renderer()`, `rendererSummary()`, `saveProfile(...)`, `applyProfile(...)`.

## 3. Bugs the new tests caught in this code

Worth recording, because they are the kind of defect that otherwise shows up as "settings silently
do not stick":

1. the synthetic `enabled` property was namespaced (`<module>.enabled`) instead of `enabled`, so it
   never matched the persisted `module.<id>.enabled` key;
2. integer snapping was zero-anchored instead of anchored at the setting's `min`, so a `1..5` slider
   could never hold `1`;
3. `Property.validate` validated the coerced value for choice lists and threw instead of falling
   back to the default;
4. a bounded default was stored un-snapped, so the "modified" marker lit up on a freshly reset
   property.

## 4. Verification

* `sh scripts/verify.sh` — ForgeGradle `build`: `compileJava`, `coreSelfTests`
  (**43 test classes**), `reobfJar`, plus the script's refmap / mixin-config / manifest / jar checks.
  Green.
* `sh scripts/core-check.sh` — the same core and tests with plain `javac --release 8`, no Gradle
  (41 classes; the two extra in `verify.sh` are adapter-level).
* New test classes: `PropertyTest`, `ModuleConfigIndexTest`, `ProfileTransferTest`,
  `KeybindManagerTest`, `HudFrameworkTest`, `CommandPaletteTest`, `NativeLoaderTest`,
  `RendererManagerTest`.
* In-game, in the real Forge 1.8.9 client (Temurin 8, 1920x1080):
  `runClient -PaetherDebugShots=1920x1080` walked the menu and wrote 20 screenshots. The launch hook
  logged `[Aether] Renderer: OpenGL`. The two palette shots are kept in this repository:
  `docs/screenshots/palette.png` (open, page results) and `docs/screenshots/palette-search.png`
  (`fps` typed: module hits plus the `Target FPS — FPS Limiter · Settings` style settings hits), next
  to `docs/screenshots/settings.png`. Those were rendered by the game itself, not a mock.
  The walker's optional final in-game shot could not run (`world load failed: NullPointerException`,
  the existing `launchIntegratedServer` path with no save present); that is unrelated to this port
  and is reported here rather than papered over.

## 5. The module page, rebuilt

The old page was a single column of 40 px rows whose left chip doubled as the enable toggle. It is now
a mod browser driven entirely by metadata:

* **Two chip rows.** The client's real categories (`userVisibleCategories()`) on the first row, and
  `All states / Enabled / Disabled / Starred N`, plus an `A to Z` / `Enabled first` sort switch, on the
  second.
* **Cards.** A two-column card grid (one column on narrow windows): icon tile that fills with the
  accent when the module is on, name, description, category, option count, a star and the enable
  switch. Clicking the card opens the module; the star and switch act in place.
* **Stars are persisted.** `ClientPreferences` stores `preference.favorite.<module id>` in the same
  config document as everything else, so the Starred filter survives a restart
  (`ModuleFavoriteTest` covers the round trip and malformed keys).
* **Options page.** The module's own ConfigSchema supplies the rows: sections from
  `Property.section()`, dependency-gated visibility from `Property.isHidden`, one editor per
  `PropertyType`, a dot and a reset icon on anything that differs from its default, and header
  actions for star / copy / paste / reset-all. Text says what happened ("Copied 12 options from …",
  "Reset 4 options").
* **No per-setting table.** The page has no list of known settings: a module that adds a `Setting`
  gets a row and a control, because the editor is chosen from the property's type.

Screenshots (in game, 1920x1080): `docs/screenshots/modules-modmenu.png`,
`docs/screenshots/modules-search.png`, `docs/screenshots/modules-starred.png`,
`docs/screenshots/module-settings.png`.

## 6. Not done / not claimed

* The module page is the only screen rebuilt so far. Cosmetics, Appearance, Profiles, Settings and the
  HUD editor keep their previous layouts; they are not yet driven by the typed model (except where
  they already read `Setting`s).
* No controller navigation (needs a verified Forge-compatible input source).
* No `file` property editor in the UI yet — the property type and codec exist, the picker does not.
* Profile import/export is wired at the model level (`ProfileTransfer`) and from the Profiles screen;
  ZIP-based profile packs are not implemented (single JSON documents only).
* Multi-select properties are modelled and serialised, but no module currently exposes one, so the
  control is exercised by tests only.
