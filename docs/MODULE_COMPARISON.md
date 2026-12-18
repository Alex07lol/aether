# Module comparison and settings audit

Comparison of every Aether Fabric module with the reference clients used by the port plan:
Soar v4.0, Leaf, luka, Mako, Gandy 2.0, and the old Aether Forge tree. The reference code was
read for settings, hook points and behaviour ideas only. No code was copied from the reference
clients.

Written 2026-12-17. Settings below are the state after the settings batch in this commit.

## 1. What changed in this batch

| Module | New settings | Wiring |
| --- | --- | --- |
| Hit Effects (new) | `sparks`, `sparkColor`, `sparkCount`, `blood`, `bloodColor`, `bloodCount`, `killEffect`, `killStyle`, `killCount`, `sound` | `PlayerControllerMPMixin.attackEntity` calls `HitEffects.onAttack`; `AetherModuleEffects.tick` calls `HitEffects.tick` to watch targets and play the kill effect. |
| Custom Crosshair | `shape` (Cross/Dot/Circle), `showDot`, `outline`, `outlineColor`, `hideThirdPerson` | `AetherHud.drawCrosshair` draws the chosen shape, centre dot, outline and third-person rule. |
| Hitbox | `lineWidth`, `eyeHeight`, `lookVector`, `lookColor` | `HitboxRenderer.render` applies the line width, draws an eye-height box and draws a look-vector line; `RenderManagerMixin` passes `partialTicks`. |
| Chunk Borders | `lineWidth`, `vertical`, `feetGrid` | `ChunkBordersRenderer` applies the width and draws only the enabled parts. |
| Glint Color | `strength` (0-300 %) | `GlintTint` scales every tint channel by strength and caches per colour and strength. |
| Sound Tweaks | `players`, `mobs`, `blocks`, `weather`, `music`, `records`, `portals`, `ui`, `notes` | `SoundTweaks.adjust` classifies sound paths into the new groups. |
| Block Overlay | `outline`, `fill`, `fillColor` | `RenderGlobalMixin` draws the fill faces and the outline independently. |
| View Model | `handX`, `handY`, `handZ`, `handScale` | `ItemRendererMixin` translates and scales the held item before `renderItem`. |
| Sky Customization | `sun`, `moon`, `clouds` (Vanilla/Off/Fast/Fancy) | `RenderGlobalMixin` redirects the sun and moon texture binds to a transparent texture; `AetherModuleEffects` sets and restores `gameSettings.clouds`. |
| Fullbright | `brightness` (0-100 %) | `AetherModuleEffects.applyFullbright` maps brightness to gamma 0-16 and restores the original gamma. |
| Name Tag | `scale`, `hideSneaking` | `RenderNameMixin` cancels sneaking player labels and redirects the label scale. |
| Freelook | `sensitivity`, `invertX`, `invertY` (module now registered) | New `FreelookState`; `MouseHelperMixin` captures the frame delta; `EntityMixin` freezes the local player; `EntityRendererMixin.orientCamera` swaps the camera rotation for the frame. |
| Animation | `speed` is now live | New `EntityLivingBaseMixin` changes the arm swing step in `updateArmSwingProgress`. |

## 2. Module by module

### Graphics

| Module | Reference settings or behaviour | Aether settings after this batch | Status |
| --- | --- | --- | --- |
| Animation | Forge `AnimationModule`: `block_animation`, `eat_drink_animation`, `bow_animation`, `rod_animation`; Soar/Leaf 1.7 animation toggles | `speed` 1-5 | Wired to arm swing speed. The Forge 1.7 pose toggles are still in Old Animations and are not duplicated here. |
| Cape | Aether Forge cape preview and cape modules | `selected` | Wired in the cape renderer. |
| Chunk Borders | Soar `ChunkBordersMod`; Mako `chunk_borders` has colour, radius, inner lines, nearby chunks; Forge has no width toggle | `color`, `radius`, `lineWidth`, `vertical`, `feetGrid` | Wired. Mako inner 2-block wall lines and nearby-chunk corner colours are still missing. |
| Clear Glass | luka clear glass / Gandy | `opacity` | Wired in `BlockModelRendererMixin`. |
| Clear Water | luka clear water | `opacity` | Wired in `BlockFluidRendererMixin`. |
| Click Effect | Soar `ClickEffectMod` | `color`, `radius`, `duration` | Wired for world clicks and GUI clicks. |
| Custom Crosshair | Forge `CustomCrosshairModule`: shape, size, gap, thickness, colour, show dot; Soar `CrosshairMod`; Mako crosshair | `shape`, `size`, `gap`, `thickness`, `color`, `showDot`, `outline`, `outlineColor`, `hideThirdPerson` | Wired in `AetherHud`. |
| Fullbright | Forge `FullbrightModule`: `brightness`; luka fullbright | `brightness` 0-100 % | Wired in `AetherModuleEffects`. |
| Glint Color | Mako `glint.rs`: colour, strength, speed, shiny potions; luka `NoGlintModule`: hand/world toggles | `color`, `strength`, `noGlint` | Strength and no-glint are wired. Glint speed and shiny potions are still missing. |
| Hit Color | Aether Forge | `color`, `alpha` | Wired in `HitColorMixin`. |
| Hit Effects (new) | luka `HitSparks`, Soar `BloodParticlesMod`, Leaf `KillEffect`, Mako `hit_particles.rs` | `sparks`, `sparkColor`, `sparkCount`, `blood`, `bloodColor`, `bloodCount`, `killEffect`, `killStyle`, `killCount`, `sound` | Wired on attack and on kill. Mako crit/sharpness multipliers and `always_show` are not in this port. |
| Hitbox | Soar `HitboxMod`: bounding box, eye height, look vector, line width, colours | `color`, `playersOnly`, `lineWidth`, `eyeHeight`, `lookVector`, `lookColor` | Wired in `HitboxRenderer`. |
| Item Physics | Aether Forge / luka dropped item tweaks | `speed` | Wired in `RenderEntityItemMixin`. |
| Low Fire | luka low fire / Gandy | `hideFire` | Wired in `ItemRendererMixin`. |
| Motion Blur | luka motionblur-ornithe; Forge `MotionBlurModule` had decay and strength | `strength` | Wired in `BlurRenderer`. Decay is not exposed. |
| Name Tag | Forge `NameTagModule`: scale, background, colours, armour, hide sneaking | `show`, `scale`, `hideSneaking` | Wired in `RenderNameMixin`. Background, text colour, background colour and armour value are still missing. |
| No Hurt Cam | Forge `NoHurtCamModule`: `shake_amount` | keybind | Wired as a full cancel. Partial shake amount is missing. |
| Old Animations | luka `OldAnimationsModule`: block hitting, health flashing, 1.7 glint/item angles/smooth sneaking; Soar `OldAnimationsMod`: armor damage, block hit, health, rod, bow, sneak | `blockHitting`, `alwaysSwing` | Wired. 1.7 glint, item angles, health flash, smooth sneaking and bow/rod poses are missing. |
| Particles | Forge `ParticlesModule`: particle amount, criticals, sharpness; Mako `hit_particles.rs`: crit/sharpness multipliers, always show, size | `reduced`, `disabled` | Wired through `particleSetting`. Critical/sharpness mode and count controls are missing. |
| Sky Customization | Forge `SkyCustomizationModule`: clouds, hide fog, sky colour, fog colour, custom sky; Mako environment | `stars`, `sun`, `moon`, `clouds` | Wired. Hide fog, sky colour, fog colour and resource-pack sky layers are still missing. |
| Sound Tweaks | Soar `SoundModifierMod`: categories such as note, mobs, portal, records, step, TNT; luka `SoundGroups`: players, mobs, bow, blasts, steps, digging, liquids, fire, weather, portals, containers, redstone, menu, anvils, eating, potions, pickups, broken, XP, fireworks, minecarts, notes, creatures, music, records | `ownSteps`, `otherSteps`, `explosions`, `players`, `mobs`, `blocks`, `weather`, `music`, `records`, `portals`, `ui`, `notes`, `allowLouder` | Wired in `SoundManagerMixin`. Finer groups (bow, fire, liquids, redstone, pickups, XP, fireworks, minecarts) are still missing. |
| Time Changer | Forge `TimeChangerModule`: offset; Mako time/weather | `time` | Wired in `AetherModuleEffects`. |
| UI Blur | Forge `UiBlurModule`: amount 0-100 | `enabled`, `radius` | Not wired. This needs a GUI framebuffer blur pass; the Forge module was also only registered. |
| View Model | Soar `SmallHeldItemsMod`: X/Y/Z; Mako view model size | `hideHand`, `handX`, `handY`, `handZ`, `handScale` | Wired in `ItemRendererMixin`. |
| Cape / cosmetics | Aether Forge cosmetics set | Cape module only | Cosmetics modules from Forge are not in Fabric. |

### Movement / PvP

| Module | Reference settings or behaviour | Aether settings after this batch | Status |
| --- | --- | --- | --- |
| Block Overlay | Forge `BlockOverlayModule`: outline, fill, thickness, outline colour, fill colour; luka `BlockOverlayModule`; Soar `BlockOverlayMod` | `outline`, `color`, `thickness`, `fill`, `fillColor` | Wired in `RenderGlobalMixin`. Depth and hide-with-HUD settings are still missing. |
| Freelook | Forge `FreelookModule`: activation Hold/Toggle, sensitivity, invert X, invert Y; Soar `FreelookMod`: invert/mode; luka view/key style | `sensitivity`, `invertX`, `invertY` | Wired; the module is now registered. Hold/Toggle activation is still missing because the module keybind toggles the module directly. |
| Raw Input | luka raw input | `sensitivity` | Wired in `RawMouseInput`. |
| Snaplook | Aether Forge `SnaplookModule`: activation Hold/Toggle | keybind | Wired as a one-shot turn. Hold/Toggle activation is still missing. |
| Toggle Sneak | Forge `ToggleSneakModule`: behaviour Toggled/Held/Vanilla, mode Modern/Legacy, show status, colours; luka toggle sneak | keybind | Wired as auto-sneak while enabled. Behaviour, mode and status HUD are still missing. |
| Toggle Sprint | Forge `ToggleSprintModule`: behaviour, mode, show status, colours; luka toggle sprint | keybind | Wired as auto-sprint while moving forward. Behaviour, mode and status HUD are still missing. |
| Zoom | Forge `ZoomModule`: scroll-to-zoom, min/max zoom, scroll step; Soar `ZoomMod`: scroll, smooth, zoom speed, factor | `zoomPercent`, `smooth`, `easeMs` | Wired in `EntityRendererMixin`. Scroll-to-zoom is still missing. |

### Performance

| Module | Reference settings or behaviour | Aether settings after this batch | Status |
| --- | --- | --- | --- |
| Entity Culling | luka hcfopt / Aether Forge | `frustumCulling` | Wired in `RenderManagerMixin`. |
| Entity Tick Cull | luka hcfopt | `distance` | Wired in `WorldTickCullMixin`. |
| FPS Optimizer | Aether Forge / luka DynamicFps | `entityCulling` | Wired. Dynamic FPS on lost focus is still missing. |
| Item Model Cache | luka bakeplus / Aether Forge | none | Wired in `ItemModelMesherMixin`. |
| Particle Cull | luka hcfopt | `distance` | Wired in `EntityParticleCullMixin`. |
| Performance | Aether Forge `PerformanceModule`: fast graphics, VBO, fast lighting, memory cleanup | `renderDistance`, `renderDistanceTier` | Render distance is wired. Fast graphics, VBO, fast lighting and memory cleanup are still missing. |

### HUD and interface

| Module | Reference settings or behaviour | Aether settings after this batch | Status |
| --- | --- | --- | --- |
| HUD text kinds (22) | Forge HUD modules have position, colour, background, mode and per-kind settings | `xPercent`, `yPercent`, `color`, `background` | Wired in `AetherHud.drawInfo`. Per-kind modes and extra settings from Forge are still missing. |
| Interface Visibility (scoreboard, boss bar) | Gandy/Soar interface toggles | keybind | Wired in `GuiIngameMixin`. |

### Other Forge modules not yet in Fabric

The old Forge tree also has cosmetics (Cape Preview, Halo, Hat, Particle Trail, Player Preview,
Wings, Ribbon Trail), Weather Changer, Screenshot, Armor Status and several HUD widgets. These
are candidates for later ports, not part of this settings batch.

## 3. Check

- `./gradlew build --console=plain` passed.
- The standalone `dist/AetherClient` client started with the new jar and logged no mixin
  apply errors.
- The new in-game visual behaviour was not checked frame by frame in this pass.

## 4. More features added 2026-12-17

A second pass added more settings from the same references and wired each one:

| Module | New settings | Wiring |
| --- | --- | --- |
| Zoom | `scrollZoom`, `minZoom`, `maxZoom`, `scrollStep` | New `ZoomScroll`; `MinecraftMixin` redirects `Mouse.getEventDWheel()` in `runTick`. The wheel changes `zoomPercent` between the limits while zoomed and is consumed so the hotbar does not change slots. |
| FPS Optimizer | `fastGraphics`, `useVbo`, `fastLighting`, `memoryCleanup` | `AetherModuleEffects.applyFpsOptimizer` changes `fancyGraphics`, `useVbo` and `ambientOcclusion`, restores the original values, and runs a memory cleanup at most once every 45 seconds when the heap is over 70 % used. These match the old Forge FPS Optimizer. |
| Toggle Sprint | `showStatus`, `showBackground`, `textColor`, `backgroundColor` | `AetherHud.drawToggleStatus` draws "Sprinting (Toggled)" on the HUD while sprinting. |
| Toggle Sneak | `showStatus`, `showBackground`, `textColor`, `backgroundColor` | `AetherHud.drawToggleStatus` draws "Sneaking (Toggled)" on the HUD while sneaking. |
| Block Overlay | `throughWalls` | `RenderGlobalMixin` disables the depth test while drawing the overlay and restores it after. |
| Chunk Borders | `innerLines`, `innerColor` | `ChunkBordersRenderer` draws a 2-block vertical grid and 16-block height rings on the four walls of the current chunk, in the inner colour. |
| Sound Tweaks | `bow`, `fire`, `liquids`, `containers`, `anvils`, `pickups`, `xp`, `fireworks`, `minecarts` | `SoundTweaks.adjust` matches the new vanilla sound path prefixes. |

Remaining gaps after this pass: UI Blur still needs a GUI framebuffer blur pass. Name Tag has no
background, text colour, background colour or armour value yet. Old Animations still lacks 1.7
glint, item angles, health flashing and smooth sneaking. Particles has no critical or sharpness
mode. Sky Customization has no hide-fog, sky colour or fog colour. Glint Color has no speed or
shiny potions. Hit Effects has no critical or sharpness multipliers. Toggle Sprint and Toggle
Sneak have no Hold/Toggled/Vanilla behaviour choice. Freelook and Snaplook have no Hold/Toggle
activation choice. No Hurt Cam has no partial shake amount. Motion Blur has no decay slider.

## 5. UI Blur, Name Tag and Old Animations extras (2026-12-17)

Third pass, starting with the next missing settings from section 4:

| Module | New or changed settings | Wiring |
| --- | --- | --- |
| UI Blur | `amount` (0-100 %, default 52), `radius` (1-20, default 5); the old unused `enabled` setting is removed because the module switch is the on/off control | New `fabric/graphics/UiBlurRenderer`. It runs at the before-GUI hook in `EntityRendererMixin` when a screen is open and the module is on. It copies the game framebuffer to a texture, runs a two-pass 5-tap gaussian blur with `GL20` shaders and draws the result back. `amount` scales the blur spread and `radius` sets the spread in pixels. GL state is saved and restored; a shader or framebuffer error disables the pass instead of crashing. |
| Name Tag | `showBackground`, `textColor`, `backgroundColor`, `showArmor` (also existing `show`, `scale`, `hideSneaking`) | New `fabric/effect/NameTagRenderer` draws every label with the module's scale, background box, text colour, background colour and optional armour value. `RenderNameMixin` cancels the vanilla label while the module is on, and `EntityRendererMixin` calls the renderer after entities and before the block damage overlay. |
| Old Animations | `bowAnimation` (1.7 Bow Draw, default on), `rodAnimation` (1.7 Rod Pose, default off), `healthFlashing` (default on) | `ItemRendererMixin` redirects the bow transform call and compensates the partial tick so vanilla's pose follows the 1.7 squared draw curve. It also pushes a closer first-person fishing rod pose around `renderItem`. `GuiIngameMixin` redirects the health read in `renderPlayerStats` so the hearts blink during the damage cooldown. Rules live in `fabric/effect/OldAnimations`. |

The `UiBlurModule` description and the `NameTagModule` and `OldAnimationsModule` help text were
updated to match the new settings.

Remaining gaps after this pass: Name Tag has no team colour support. Old Animations still lacks
the 1.7 enchantment glint, third-person item angles and smooth sneaking. Particles has no critical
or sharpness mode. Sky Customization has no hide-fog, sky colour or fog colour. Glint Color has
no speed or shiny potions. Hit Effects has no critical or sharpness multipliers. Toggle Sprint
and Toggle Sneak have no Hold/Toggled/Vanilla behaviour choice. Freelook and Snaplook have no
Hold/Toggle activation choice. No Hurt Cam has no partial shake amount. Motion Blur has no decay
slider.

## 6. Removed vanilla duplicates (2026-12-17)

Modules and settings that only repeated built-in Minecraft 1.8.9 options were removed:

- **Particles module** (`reduced`, `disabled`): removed. Vanilla has the Particles video setting (All / Decreased / Minimal). The `EffectRendererMixin` particle block and the `particleSetting` override were removed with it.
- **Performance module** (`renderDistance`, `renderDistanceTier`): removed. Vanilla has the Render Distance slider. The `PerformanceModule.apply` call in `AetherFabricClient.syncSettings` was removed.
- **Sky Customization `clouds`**: removed. Vanilla has the Clouds video setting. The `applySkyClouds` override and its saved value were removed; stars, sun and moon stay.
- **FPS Optimizer `fastGraphics`, `useVbo`, `fastLighting`**: removed. These mirrored the vanilla Graphics, Use VBO and Smooth Lighting options. Entity Culling stays; Memory Cleanup was later removed because a full garbage collection pauses the game.
- **Sound Tweaks `players`, `mobs`, `blocks`, `weather`, `music`, `records`**: removed. Vanilla sound options already control player, mob, block, weather, music and jukebox volumes. Finer groups (steps, explosions, containers, portals, menu, notes, bow, fire, liquids, anvils, pickups, experience, fireworks, minecarts) stay.

Fullbright, Hitbox, Chunk Borders, Name Tag and similar modules were kept because they add
controls or visuals that the vanilla options do not give.

## 7. Performance hot-path fixes and benchmark (2026-12-18)

Code changes:

- `AbstractModule` now keeps a `ConcurrentHashMap` of modules by id, a cached sorted module
  list, and a per-module setting map. `getModule`, `modules`, `intValue`, `boolValue` and
  `stringValue` no longer scan lists or sort. A registry version changes when a module is
  registered, enabled or disabled.
- `TextureMapMixin` reads the Texture Animations module and its five flags once at the head of
  `updateAnimations`, not once per atlas sprite. When the module is off, the per-sprite path is
  one boolean check.
- `AetherHud` caches the enabled HUD readout list and rebuilds it only when the registry
  version changes, instead of scanning every module each frame.
- Motion Blur is off on a fresh install. A saved preference can still turn it on.
- FPS Optimizer Memory Cleanup was removed (`System.gc()` and its setting/UI button), and the
  module now only carries the Entity Culling switch. Displaying the module settings UI was
  updated for the two remaining buttons.
- `AETHER_BENCH_CFG=off` disables every module; `AETHER_BENCH_CFG=default` applies the shipped
  default state (only the cosmetic Cape is on). Both profiles are checked before reporting.

Benchmark on the same `aether-autoworld` scene: OpenGL, 1920x1080, 605 chunks, static camera,
20 seconds per run, 400 FPS samples per run, palindrome order. Results:

| Profile | Runs | Mean | Min | Max |
| --- | --- | --- | --- | --- |
| Modules off (`enabled=0`) | 189.7, 188.3 FPS | 189.0 FPS | 184 | 191 |
| Default profile (`enabled=1`, Cape only, motion blur off) | 190.3, 189.6 FPS | 190.0 FPS | 188 | 191 |

The default profile is within noise of modules off (+0.95 FPS, +0.5%). The old saved test
config still had motion blur on; isolated benchmark directories apply the profiles explicitly,
so fresh defaults now match the modules-off baseline. These numbers do not measure the
hot-path fixes under heavy feature load; they show the new defaults do not add a measurable
cost on this scene. Result lines are in `bench/aether-hotpaths-20261218-221032/results.txt`.
