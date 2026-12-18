# Module port plan

A comparison of Aether's module categories with six other clients, and the list of features worth
taking from each one. Every entry names the file to read, the repository it lives in, and the file
in Aether where the port goes.

Written 2026-12-12. All six repositories were read at these commits:

| Repo | Link | Commit | Licence | Shape |
| --- | --- | --- | --- | --- |
| Argentum | <https://github.com/QuicksilverMC/Argentum> | `6fea5eb` | All rights reserved | 1.8.9 (Ornithe) resource-pack engine, "Cera" |
| Soar v4.0 | <https://github.com/kazubon12/Soar-Client-v4.0> | `f0b069b` | GPL-3.0 | 1.8.9 client, about 95 modules |
| Mako | <https://github.com/makoclient/makoclient> | `67c8851` | GPL-3.0 | Own Rust engine for 1.8.9, about 60 mods |
| Gandy 2.0 | <https://github.com/randall-sim/GandyClient-2.0> | `59bed5b` | No licence file | Small 1.8.9 client, 16 mods |
| Leaf | <https://github.com/Lefiy/Leaf-Client> | `ee3ad29` | GPL-3.0 | 1.8.9 and 1.7.10 client, 25 mods |
| luka | <https://github.com/lukalul/luka-client> | `46f0e4b` | GPL-3.0 | 1.8.9 and 1.7.10 client, many 1.8.9 modules |

**Read this first.** Argentum and Gandy have no open licence. Do not copy their code. Read them for
ideas and write the code again in Aether. Soar, Mako, Leaf and luka are GPL-3.0, so code from them
can be ported only if Aether is also GPL-3.0 compatible. See "Licence gate" at the end.

## 1. Where Aether stands

| Tree | Categories | Modules | Wired to game code |
| --- | --- | --- | --- |
| Forge (`src/`, old repo) | 6: cosmetics, graphics, hud, interface, performance, pvp | 57 | Not checked here |
| Fabric (`aether-fabric/`, this repo) | 3 used: graphics, movement, performance | 20 | 2 (`CapeModule`, `EntityCullingModule`) |

The Fabric tree declares 20 modules, but only two have behaviour behind them. The other 18 declare
settings and a keybind and nothing reads those settings. Check: `AnimationModule`,
`SkyCustomizationModule` and `ZoomModule` only call `addBool` / `addNumber`. No renderer, mixin or
tick code refers to them. The six mixins in `aether-fabric/src/main/java/dev/aether/fabric/mixin/`
touch three things: the main menu, the HUD pass, the render manager and the cape.

**So the first port target is not new modules. It is hooks.** A port is not done until a mixin or a
render call reads the module. Add a hook per feature, as `RenderManagerMixin` does for
`EntityCullingModule.shouldCull`.

### Category enum

`aether-fabric/src/main/java/dev/aether/module/ClientModule.java` lists 14 categories:
`GRAPHICS, RENDER, PERFORMANCE, INTERFACE, AUDIO, HUD, PVP, COSMETICS, ACCESSIBILITY, THEMES,
COMBAT, MOVEMENT, PLAYER, MISC`. The Forge tree uses 6. `RENDER` and `GRAPHICS` overlap, `PVP` and
`COMBAT` overlap, and `MOVEMENT` lives inside the Forge `pvp` folder.

Recommendation: cut the list to 8 and keep it. `PVP, HUD, GRAPHICS, INTERFACE, PERFORMANCE,
MOVEMENT, COSMETICS, MISC`. Update `ModuleMetadata` in the same file, then the picker in the module
screen.

### How the other clients group modules

| Repo | Grouping | Lesson for Aether |
| --- | --- | --- |
| Mako | 3: PvP HUD, Performance, Visual | Few groups, each large. Fast to scan. |
| Soar | Features, Cosmetics, Edit HUD, Music, Config, Settings | Separate "edit HUD" mode from the module list. |
| luka (1.21.11) | 8 packages: blur, chat, combat, hud, info, move, online, render | Closest to Aether's 8. |
| Leaf | None, flat list of 25 | Too flat at 50+ modules. |
| Gandy | None, flat list of 16 | Same. |
| Argentum | Not a module client | Features are resource-pack switches (OptiFine style). |
| Aether (Go to 8) | PVP, HUD, GRAPHICS, INTERFACE, PERFORMANCE, MOVEMENT, COSMETICS, MISC | Matches luka and keeps Forge names. |

## 2. Target file layout

New modules go here:

```
aether-fabric/src/main/java/dev/aether/module/impl/<category>/<Name>Module.java
```

Hooks go here and must be listed in `aether-fabric/src/main/resources/aether.mixins.json`:

```
aether-fabric/src/main/java/dev/aether/fabric/mixin/<Name>Mixin.java
```

Extra points of contact: `AetherFabricClient.java` registers modules and events;
`AetherHud.java` draws HUD modules; `docs/FAIR_PLAY.md` governs anything that touches combat
timing.

Every new module needs three things before it counts as done:

1. A class in `impl/<category>/` with an ID constant and settings.
2. A hook that reads `AbstractModule.getModule(ID)`.
3. A row in the checks list in `docs/progress.md`.

## 3. Port list

Effort: **S** = under 1 day, **M** = 2 to 4 days, **L** = 1 to 2 weeks, **XL** = over 2 weeks.

### 3.1 Performance

This is where luka is strongest, and its `hcfopt-ornithe` module is built for 1.8.9 Ornithe like
Aether. Start here.

| # | Port | Source file | What to take | Aether target | Effort |
| --- | --- | --- | --- | --- | --- |
| P1 | Item model cache | [hcfopt ItemModelCache.java](https://github.com/lukalul/luka-client/blob/main/hcfopt-ornithe/src/main/java/dev/hcfopt/ItemModelCache.java), [ItemModelMesherMixin.java](https://github.com/lukalul/luka-client/blob/main/hcfopt-ornithe/src/main/java/dev/hcfopt/mixin/ItemModelMesherMixin.java) | Cache the baked item model per stack so the mesher does not look it up every frame. | `impl/performance/ItemModelCacheModule.java` + `mixin/ItemModelMesherMixin.java` | M |
| P1 | Block check cache | [BlockCheckCache.java](https://github.com/lukalul/luka-client/blob/main/hcfopt-ornithe/src/main/java/dev/hcfopt/BlockCheckCache.java), [BlockChangeChunkMixin.java](https://github.com/lukalul/luka-client/blob/main/hcfopt-ornithe/src/main/java/dev/hcfopt/mixin/BlockChangeChunkMixin.java) | Remember block lookups per frame and drop the cache on block change. | same package | M |
| P1 | Entity tick cull | [TickCull.java](https://github.com/lukalul/luka-client/blob/main/hcfopt-ornithe/src/main/java/dev/hcfopt/TickCull.java), [TickCullWorldMixin.java](https://github.com/lukalul/luka-client/blob/main/hcfopt-ornithe/src/main/java/dev/hcfopt/mixin/TickCullWorldMixin.java), [EntityLivingTickCullMixin.java](https://github.com/lukalul/luka-client/blob/main/hcfopt-ornithe/src/main/java/dev/hcfopt/mixin/EntityLivingTickCullMixin.java) | Skip far entity ticks. Pairs with the existing `EntityCullingModule`. | `impl/performance/EntityTickCullModule.java` | M |
| P1 | Particle collision off-screen | [ParticleCollisions.java](https://github.com/lukalul/luka-client/blob/main/hcfopt-ornithe/src/main/java/dev/hcfopt/ParticleCollisions.java), [ParticleMoveMixin.java](https://github.com/lukalul/luka-client/blob/main/hcfopt-ornithe/src/main/java/dev/hcfopt/mixin/ParticleMoveMixin.java), [EffectRendererMixin.java](https://github.com/lukalul/luka-client/blob/main/hcfopt-ornithe/src/main/java/dev/hcfopt/mixin/EffectRendererMixin.java) | Do not run block collision for particles that cannot be seen. | `impl/performance/ParticleCullModule.java` | M |
| P1 | Cloud mesh cache | [CloudMeshCache.java](https://github.com/lukalul/luka-client/blob/main/hcfopt-ornithe/src/main/java/dev/hcfopt/CloudMeshCache.java), [CloudShape.java](https://github.com/lukalul/luka-client/blob/main/hcfopt-ornithe/src/main/java/dev/hcfopt/CloudShape.java), [RenderGlobalCloudsMixin.java](https://github.com/lukalul/luka-client/blob/main/hcfopt-ornithe/src/main/java/dev/hcfopt/mixin/RenderGlobalCloudsMixin.java) | Build the cloud mesh once and reuse it. | `impl/performance/CloudCacheModule.java` | S |
| P2 | Light update queue | [LightQueue.java](https://github.com/lukalul/luka-client/blob/main/hcfopt-ornithe/src/main/java/dev/hcfopt/LightQueue.java), [WorldLightMixin.java](https://github.com/lukalul/luka-client/blob/main/hcfopt-ornithe/src/main/java/dev/hcfopt/mixin/WorldLightMixin.java) | Spread light updates over ticks. | `impl/performance/LightQueueModule.java` | M |
| P2 | Block entity cache | [bakeplus: BakePlus.java](https://github.com/lukalul/luka-client/blob/main/bakeplus-ornithe/src/main/java/dev/bakeplus/BakePlus.java), [TileEntityBeaconRendererMixin.java](https://github.com/lukalul/luka-client/blob/main/bakeplus-ornithe/src/main/java/dev/bakeplus/mixin/TileEntityBeaconRendererMixin.java) | Bake beacon, spawner, end portal and enchant table models. | `impl/performance/BlockEntityBakeModule.java` | M |
| P2 | Fast resource packs | [PackIndex.java](https://github.com/lukalul/luka-client/blob/main/fastpacks-ornithe/src/main/java/dev/fastpacks/index/PackIndex.java), [GuiPackFolders.java](https://github.com/lukalul/luka-client/blob/main/fastpacks-ornithe/src/main/java/dev/fastpacks/gui/GuiPackFolders.java) | Index packs once instead of rescanning the zip; group packs in folders. | `impl/performance/FastPacksModule.java` + resource pack screen | L |
| P2 | Chunk fade-in | [Soar ChunkAnimatorMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/ChunkAnimatorMod.java) | New chunks grow in instead of popping. Looks smoother, same cost. | `impl/graphics/ChunkAnimatorModule.java` | S |
| P3 | Dynamic FPS | [subframe DynamicFps.java](https://github.com/lukalul/luka-client/blob/main/subframe-ornithe/src/main/java/dev/subframe/DynamicFps.java) | Drop the frame rate while the window is out of focus. | extend `impl/performance/FpsOptimizerModule.java` | S |
| P3 | Server feature switch | [Mako features.rs](https://github.com/makoclient/makoclient/blob/main/crates/mako-mods/src/features.rs) | Let a server turn a module off. Mako does this for every mod. | `module/ModuleGate.java` | M |

Also useful: [hcfopt HcfOptConfig.java](https://github.com/lukalul/luka-client/blob/main/hcfopt-ornithe/src/main/java/dev/hcfopt/HcfOptConfig.java)
shows the whole option set in one file. [ThrottlePolicy.java](https://github.com/lukalul/luka-client/blob/main/hcfopt-ornithe/src/main/java/dev/hcfopt/ThrottlePolicy.java)
shows how it limits per-tick work.

### 3.2 Graphics

Aether's Forge tree has 12 graphics modules. The Fabric tree has 11, but most are stubs. The gaps
below are the ones that players expect from a Lunar-class client.

| # | Port | Source file | What to take | Aether target | Effort |
| --- | --- | --- | --- | --- | --- |
| G1 | Old animations | [luka OldAnimationsModule.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/combat/OldAnimationsModule.java), [Gandy ModOldAnimations.java](https://github.com/randall-sim/GandyClient-2.0/blob/master/src/main/java/GandyClient/core/modules/impl/ModOldAnimations.java), [Leaf Animation.java](https://github.com/Lefiy/Leaf-Client/blob/main/leafclient-1.8.9/src/main/java/com/leafclient/mods/mod/Animation.java) | 1.7 sword swing, no hurt tilt, block-hit pose. Three separate toggles in luka. | `impl/graphics/OldAnimationsModule.java` | M |
| G1 | Glint colour and "no glint" | [luka GlintTexture.java](https://github.com/lukalul/luka-client/blob/main/envoy-ornithe/src/main/java/dev/envoy/module/glint/GlintTexture.java), [luka NoGlintModule.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/combat/NoGlintModule.java), [Soar GlintColorMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/GlintColorMod.java), [Mako glint.rs](https://github.com/makoclient/makoclient/blob/main/crates/mako-mods/src/glint.rs) | Colour picker plus an off switch for the enchantment shine. | `impl/graphics/GlintColorModule.java` | S |
| G1 | Item physics | [Gandy ModItemPhysics.java](https://github.com/randall-sim/GandyClient-2.0/blob/master/src/main/java/GandyClient/core/modules/impl/itemphysics/ModItemPhysics.java), [ClientPhysic.java](https://github.com/randall-sim/GandyClient-2.0/blob/master/src/main/java/GandyClient/core/modules/impl/itemphysics/ClientPhysic.java), [Soar ItemPhysicsMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/ItemPhysicsMod.java) | Dropped items lie flat and spin on the ground. | `impl/graphics/ItemPhysicsModule.java` | M |
| G1 | Hit colour | [Soar HitColorMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/HitColorMod.java), [Leaf HitBox.java](https://github.com/Lefiy/Leaf-Client/blob/main/leafclient-1.8.9/src/main/java/com/leafclient/mods/mod/HitBox.java), [luka DamageTintModule.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/combat/DamageTintModule.java) | Red flash colour on a damaged entity. Forge had it; Fabric lost it. | `impl/graphics/HitColorModule.java` | S |
| G1 | Borderless fullscreen | [luka BorderlessModule.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/render/BorderlessModule.java), [cbui Borderless.java](https://github.com/lukalul/luka-client/blob/main/cbui-ornithe/src/main/java/dev/cbui/config/Borderless.java), [Soar BorderlessFullscreenMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/BorderlessFullscreenMod.java) | F11 gives a frame-less window the size of the monitor. Alt-tab keeps working. The luka file explains why 1.8.9 could do it and what the caveats are. | `impl/graphics/BorderlessModule.java` | M |
| G2 | Hitbox | [luka HitboxesModule.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/combat/HitboxesModule.java), [Soar HitboxMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/HitboxMod.java) | Show the hitbox of players. Visual only, so it is fair. | `impl/graphics/HitboxModule.java` | S |
| G2 | Block overlay | [luka BlockOverlayModule.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/combat/BlockOverlayModule.java), [Gandy ModBlockOverlay.java](https://github.com/randall-sim/GandyClient-2.0/blob/master/src/main/java/GandyClient/core/modules/impl/ModBlockOverlay.java) | Outline and fill the block in view. Aether's Fabric copy is a stub. | `impl/graphics/BlockOverlayModule.java` | S |
| G2 | Clear water and glass | [Soar ClearWaterMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/ClearWaterMod.java), [ClearGlassMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/ClearGlassMod.java) | Lower the alpha of water and stained glass. | `impl/graphics/ClearWaterModule.java` | S |
| G2 | Low fire and view model | [Mako catalog.rs (Low fire, View model, 2D items, Smooth item swap)](https://github.com/makoclient/makoclient/blob/main/crates/mako-mods/src/catalog.rs) | Height and offset sliders for the first-person hand and the fire overlay. | `impl/graphics/ViewModelModule.java` | S |
| G2 | Sound tweaks | [luka SoundTweaks.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/render/SoundTweaks.java), [SoundGroups.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/render/SoundGroups.java) | Per-group volume: own steps, others, explosions. | `impl/graphics/SoundTweaksModule.java` | M |
| G2 | Smooth zoom and FOV | [luka ZoomRamp.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/move/ZoomRamp.java), [FovChangerModule.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/move/FovChangerModule.java), [Soar FovModifierMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/FovModifierMod.java) | Ease the FOV instead of snapping it. Upgrade for the existing `ZoomModule`. | `impl/movement/ZoomModule.java` | S |
| G3 | Motion blur (better) | [luka motionblur-ornithe](https://github.com/lukalul/luka-client/tree/main/motionblur-ornithe/src/main/java/dev/motionblur) | 1.8.9 code: `HandBlur.java`, `SmoothFovMixin.java`, `SmoothSwingMixin.java`, `SmoothHandSwayMixin.java`. Aether's `BlurRenderer` is already close. | `graphics/BlurRenderer.java` | M |
| G3 | Fullbright (1.8.9) | [luka fullbright-ornithe](https://github.com/lukalul/luka-client/blob/main/fullbright-ornithe/src/main/java/dev/fullbright/Fullbright.java) | Reference for the gamma lift on 1.8.9 with the `EntityRendererMixin`. | `impl/graphics/FullbrightModule.java` | S |
| G3 | Custom sky | [Argentum CustomSky.java](https://github.com/QuicksilverMC/Argentum/blob/main/cera/src/main/java/dev/rdh/cera/modules/CustomSky.java), [luka customsky-ornithe](https://github.com/lukalul/luka-client/blob/main/customsky-ornithe/src/main/java/dev/customsky/SkyLayer.java) | Sky layers from a resource pack, with blend modes. Reads ideas only, no copy from Argentum. | `impl/graphics/SkyCustomizationModule.java` | M |
| G3 | Hit sparks, blood, kill effects | [luka HitSparks.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/render/HitSparks.java), [Soar BloodParticlesMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/BloodParticlesMod.java), [Leaf KillEffect.java](https://github.com/Lefiy/Leaf-Client/blob/main/leafclient-1.8.9/src/main/java/com/leafclient/mods/mod/KillEffect.java), [Mako hit_particles.rs](https://github.com/makoclient/makoclient/blob/main/crates/mako-mods/src/hit_particles.rs) | Purely visual effects, all client-side. | `impl/graphics/HitEffectsModule.java` | M |
| G3 | Click effect | [Soar ClickEffectMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/ClickEffectMod.java) | Small ring at the mouse on click. | `impl/graphics/ClickEffectModule.java` | S |
| G3 | Chunk borders | [Soar ChunkBordersMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/ChunkBordersMod.java) | Draw chunk edges; useful for building. | `impl/graphics/ChunkBordersModule.java` | S |
| G3 | Dropped item tweaks | [luka DroppedItemTweaks.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/render/DroppedItemTweaks.java), [Soar SmallHeldItemsMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/SmallHeldItemsMod.java) | Size and spin of dropped items; smaller held item. | `impl/graphics/ItemTweaksModule.java` | S |
| G3 | Environment | [Mako catalog.rs (Environment, Custom sky, Custom crosshair)](https://github.com/makoclient/makoclient/blob/main/crates/mako-mods/src/catalog.rs) | Time, weather, fog toggles in one place. Aether has three separate modules; keep them, but copy the settings wording. | `impl/graphics/TimeChangerModule.java` | S |
| XL | Resource-pack engine: CTM, CIT, CEM, custom colours, dynamic lights, animated textures, shaders | [Argentum cera/src/main/java/dev/rdh/cera/modules](https://github.com/QuicksilverMC/Argentum/tree/main/cera/src/main/java/dev/rdh/cera/modules) | The whole OptiFine-equivalent. This is a port of a project, not of a module. See 3.6. | separate tree | XL |

### 3.3 HUD

Aether's Forge tree has 19 HUD modules. The Fabric tree has **none** yet (the folder does not
exist). `AetherHud.java` draws a fixed set. Every HUD port below needs a `HudWidget` base first.

| # | Port | Source file | What to take | Aether target | Effort |
| --- | --- | --- | --- | --- | --- |
| H0 | HUD widget base | [Soar HudMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/HudMod.java), [luka HudModule.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/HudModule.java), [Mako catalog.rs](https://github.com/makoclient/makoclient/blob/main/crates/mako-mods/src/catalog.rs) | Position, scale, anchor, snap-to-edge, shadow. Do this before any widget. | `aether-fabric/src/main/java/dev/aether/fabric/ui/HudWidget.java` | M |
| H1 | Saturation | [luka SaturationModule.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/info/SaturationModule.java), [Leaf Saturation.java](https://github.com/Lefiy/Leaf-Client/blob/main/leafclient-1.8.9/src/main/java/com/leafclient/mods/mod/Saturation.java), [Mako catalog.rs (Saturation)](https://github.com/makoclient/makoclient/blob/main/crates/mako-mods/src/catalog.rs) | Read the food level and saturation from `thePlayer`. | `impl/hud/SaturationModule.java` | S |
| H1 | Item counter | [luka ItemCounterModule.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/info/ItemCounterModule.java), [cbui ItemCounterModule.java](https://github.com/lukalul/luka-client/blob/main/cbui-ornithe/src/main/java/dev/cbui/hud/module/ItemCounterModule.java) | Count arrows, pearls, pots in the inventory. | `impl/hud/ItemCounterModule.java` | S |
| H1 | Potion counter | [luka PotionCounterModule.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/info/PotionCounterModule.java), [cbui PotionCounterModule.java](https://github.com/lukalul/luka-client/blob/main/cbui-ornithe/src/main/java/dev/cbui/hud/module/PotionCounterModule.java) | Count active potion effects. | `impl/hud/PotionCounterModule.java` | S |
| H1 | Cooldowns | [luka CooldownsModule.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/info/CooldownsModule.java), [PearlCooldownModule.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/info/PearlCooldownModule.java) | Ender pearl and item cooldown bars. | `impl/hud/CooldownsModule.java` | M |
| H1 | TNT countdown | [luka tntcountdown](https://github.com/lukalul/luka-client/blob/main/envoy-ornithe/src/main/java/dev/envoy/module/tntcountdown/TntCountdownModule.java), [Mako catalog.rs (TNT countdown)](https://github.com/makoclient/makoclient/blob/main/crates/mako-mods/src/catalog.rs), [Soar TNTTimerMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/TNTTimerMod.java) | Seconds above primed TNT. | `impl/hud/TntCountdownModule.java` | S |
| H1 | Stopwatch and playtime | [Soar StopwatchMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/StopwatchMod.java), [Mako stopwatch.rs](https://github.com/makoclient/makoclient/blob/main/crates/mako-mods/src/stopwatch.rs), [Soar SessionInfoMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/SessionInfoMod.java) | Timer with start/stop key; session length. | `impl/hud/StopwatchModule.java` | S |
| H1 | Health indicator | [Mako catalog.rs (Health indicator)](https://github.com/makoclient/makoclient/blob/main/crates/mako-mods/src/catalog.rs), [Soar HealthDisplayMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/HealthDisplayMod.java) | Number and bar for the health of the player in view. | `impl/hud/HealthModule.java` | S |
| H1 | Armour and potion status | [Gandy ModPotionEffects.java](https://github.com/randall-sim/GandyClient-2.0/blob/master/src/main/java/GandyClient/core/modules/impl/ModPotionEffects.java), [Leaf ArmorStatus.java](https://github.com/Lefiy/Leaf-Client/blob/main/leafclient-1.8.9/src/main/java/com/leafclient/mods/mod/ArmorStatus.java) | Forge has these. Port the 1.8.9 draw code to the Fabric HUD. | `impl/hud/ArmorStatusModule.java` | S |
| H2 | Keystrokes extras | [cbui MouseMovementModule.java](https://github.com/lukalul/luka-client/blob/main/cbui-ornithe/src/main/java/dev/cbui/hud/module/MouseMovementModule.java), [SprintKey.java](https://github.com/lukalul/luka-client/blob/main/cbui-ornithe/src/main/java/dev/cbui/hud/module/SprintKey.java) | Show mouse direction and the sprint key state. | `impl/hud/KeystrokesModule.java` | S |
| H2 | Inventory HUD and paper doll | [Soar InventoryDisplayMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/InventoryDisplayMod.java), [Mako catalog.rs (Inventory HUD, Paper doll)](https://github.com/makoclient/makoclient/blob/main/crates/mako-mods/src/catalog.rs) | Small inventory grid and a second view of the player. | `impl/hud/InventoryHudModule.java` | M |
| H2 | Target info | [Soar TargetInfoMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/TargetInfoMod.java), [TargetIndicatorMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/TargetIndicatorMod.java), [ReachCirclesMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/ReachCirclesMod.java) | Name, health and distance of the entity in view; ring on the ground at reach. | `impl/hud/TargetInfoModule.java` | M |
| H2 | Minimap | [Soar MinimapMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/MinimapMod.java) and [ui/minimap](https://github.com/kazubon12/Soar-Client-v4.0/tree/main/src/main/java/me/eldodebug/soar/ui/minimap) | Soar embeds Xaero's minimap. Read it for the layout; write a small own map or use a separate mod. | `impl/hud/MinimapModule.java` | L |
| H2 | Waypoints | [luka waypoint](https://github.com/lukalul/luka-client/blob/main/envoy-ornithe/src/main/java/dev/envoy/module/waypoint/WaypointModule.java), [Mako waypoints.rs](https://github.com/makoclient/makoclient/blob/main/crates/mako-mods/src/waypoints.rs) | 1.8.9 waypoint store, beam and distance label. Aether's Forge tree already has a `waypoint/` package to move over. | `impl/hud/WaypointModule.java` | M |
| H2 | Compass | [Soar CompassMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/CompassMod.java), [Mako catalog.rs (Compass)](https://github.com/makoclient/makoclient/blob/main/crates/mako-mods/src/catalog.rs) | Strip compass at the top of the screen. | `impl/hud/CompassModule.java` | S |
| H2 | Speedometer | [Soar SpeedometerMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/SpeedometerMod.java), [Mako catalog.rs (Speedometer)](https://github.com/makoclient/makoclient/blob/main/crates/mako-mods/src/catalog.rs) | Blocks per second from the last tick. Forge has it; Fabric does not. | `impl/hud/SpeedModule.java` | S |
| H2 | Resource pack display | [luka ResourcePacksModule.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/info/ResourcePacksModule.java), [Mako catalog.rs (Pack display)](https://github.com/makoclient/makoclient/blob/main/crates/mako-mods/src/catalog.rs), [Soar PackDisplayMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/PackDisplayMod.java) | List the active packs on screen. | `impl/hud/PackDisplayModule.java` | S |
| H3 | Team HUD | [luka TeamHudModule.java](https://github.com/lukalul/luka-client/blob/main/cbui-ornithe/src/main/java/dev/cbui/hud/module/TeamHudModule.java), [envoy TeamModule.java](https://github.com/lukalul/luka-client/blob/main/envoy-ornithe/src/main/java/dev/envoy/module/team/TeamModule.java) | Teammate list with health. Needs a team source. | `impl/hud/TeamHudModule.java` | M |
| H3 | FPS profiler | [luka FpsProfilerModule.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/info/FpsProfilerModule.java), [FpsProfiler.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/info/FpsProfiler.java) | Break down where frame time goes. Pairs with `Bench.java`. | `impl/hud/FpsProfilerModule.java` | M |
| H3 | Music info | [Soar MusicInfoMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/MusicInfoMod.java), [Leaf Music.java](https://github.com/Lefiy/Leaf-Client/blob/main/leafclient-1.8.9/src/main/java/com/leafclient/mods/mod/Music.java) | Now-playing on screen. Needs a music player first. | `impl/hud/MusicModule.java` | M |

### 3.4 Interface, chat and notifications

| # | Port | Source file | What to take | Aether target | Effort |
| --- | --- | --- | --- | --- | --- |
| I1 | Tab list customiser | [luka TabListModule.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/chat/TabListModule.java), [Mako catalog.rs (Tab list)](https://github.com/makoclient/makoclient/blob/main/crates/mako-mods/src/catalog.rs), [Soar TabEditorMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/TabEditorMod.java) | Hide header and footer, reorder, ping bars. | `impl/interface_/TabListModule.java` + `GuiIngameMixin` | M |
| I1 | Scoreboard customiser | [luka ScoreboardModule.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/chat/ScoreboardModule.java), [Leaf ScoreBoard.java](https://github.com/Lefiy/Leaf-Client/blob/main/leafclient-1.8.9/src/main/java/com/leafclient/mods/mod/ScoreBoard.java) | Colours, background, hide numbers. | `impl/interface_/ScoreboardModule.java` | S |
| I1 | Nick hider | [Mako nick.rs](https://github.com/makoclient/makoclient/blob/main/crates/mako-mods/src/nick.rs), [Soar NameProtectMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/NameProtectMod.java), [Leaf NickHider.java](https://github.com/Lefiy/Leaf-Client/blob/main/leafclient-1.8.9/src/main/java/com/leafclient/mods/mod/NickHider.java) | Replace your name with text in chat and on nametags (for recording). | `impl/interface_/NickHiderModule.java` | S |
| I1 | Chat tools | [luka chat: AutoReconnectModule.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/chat/AutoReconnectModule.java), [ChatMacrosModule.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/chat/ChatMacrosModule.java), [ConfirmDisconnectModule.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/chat/ConfirmDisconnectModule.java), [ScrollTweaksModule.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/chat/ScrollTweaksModule.java), [NumericalEnchantmentsModule.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/chat/NumericalEnchantmentsModule.java) | Reconnect after a drop, one key per macro, confirm before leaving, scroll history, show enchant numbers. | `impl/interface_/ChatToolsModule.java` | M |
| I1 | Notifications | [Soar ui/notification](https://github.com/kazubon12/Soar-Client-v4.0/tree/main/src/main/java/me/eldodebug/soar/ui/notification), [luka NotificationModule.java](https://github.com/lukalul/luka-client/blob/main/envoy-ornithe/src/main/java/dev/envoy/module/notification/NotificationModule.java) | Toast on module on/off and on events. Aether's Forge tree has `NotificationsModule`; Fabric lost it. | `impl/interface_/NotificationsModule.java` | S |
| I2 | Chat rendering | [luka ChatModule.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/chat/ChatModule.java), [ChatLines.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/chat/ChatLines.java), [Soar ChatMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/ChatMod.java) | Text shadow, background alpha, timestamps, keep history. | `impl/interface_/ChatCustomizationModule.java` | M |
| I2 | Boss bar | [luka BossBarModule.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/chat/BossBarModule.java), [Soar BossbarMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/BossbarMod.java) | Text, colour, position. | `impl/interface_/BossBarModule.java` | S |
| I2 | Titles and action bar | [Mako catalog.rs (Titles, Action bar)](https://github.com/makoclient/makoclient/blob/main/crates/mako-mods/src/catalog.rs), [luka TitleModule.java](https://github.com/lukalul/luka-client/blob/main/envoy-ornithe/src/main/java/dev/envoy/module/title/TitleModule.java) | Scale and position of both. | `impl/interface_/TitlesModule.java` | S |
| I2 | Screenshot tools | [luka ScreenshotModule.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/chat/ScreenshotModule.java), [Soar ScreenshotViewerMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/ScreenshotViewerMod.java) | Upload on key, copy path, in-game viewer. There is a `ScreenshotModule` in Forge to bring over. | `impl/interface_/ScreenshotModule.java` | S |
| I3 | Server info (staff, team, hologram) | [luka envoy: staff](https://github.com/lukalul/luka-client/blob/main/envoy-ornithe/src/main/java/dev/envoy/module/staff/StaffModule.java), [team](https://github.com/lukalul/luka-client/blob/main/envoy-ornithe/src/main/java/dev/envoy/module/team/TeamModule.java), [hologram](https://github.com/lukalul/luka-client/blob/main/envoy-ornithe/src/main/java/dev/envoy/module/hologram/HologramModule.java) | Server plugins that send staff lists and team info. Only useful on servers that run them. | `impl/interface_/` | M |
| I3 | Rank icons and custom font | [luka IconRegistry.java](https://github.com/lukalul/luka-client/blob/main/envoy-ornithe/src/main/java/dev/envoy/module/icon/IconRegistry.java), [IconTextRenderer.java](https://github.com/lukalul/luka-client/blob/main/envoy-ornithe/src/main/java/dev/envoy/module/icon/IconTextRenderer.java), [cbui font](https://github.com/lukalul/luka-client/tree/main/cbui-ornithe/src/main/java/dev/cbui/font) | Draw rank icons inside chat text. Same problem the Lunar-style main menu solved with a real font. | `ui/AetherFont.java` | L |
| I3 | Custom GUIs from a pack | [Argentum CustomGuis.java](https://github.com/QuicksilverMC/Argentum/blob/main/cera/src/main/java/dev/rdh/cera/modules/CustomGuis.java), [CustomLoadingScreens.java](https://github.com/QuicksilverMC/Argentum/blob/main/cera/src/main/java/dev/rdh/cera/modules/CustomLoadingScreens.java), [CustomPanorama.java](https://github.com/QuicksilverMC/Argentum/blob/main/cera/src/main/java/dev/rdh/cera/modules/CustomPanorama.java) | Texture override for container screens, loading screen and panorama. Ideas only (see licence). | resource pack layer | L |

### 3.5 PvP, movement and player

Aether must stay inside `docs/FAIR_PLAY.md`. Anything that changes reach, aim or clicks is out.
The list below is visual, input or display only, with two marked cautions.

| # | Port | Source file | What to take | Aether target | Effort |
| --- | --- | --- | --- | --- | --- |
| V1 | Raw input | [Soar RawInputMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/RawInputMod.java), [luka RawInputModule.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/move/RawInputModule.java) | Read the mouse without OS acceleration. One of the most asked-for Lunar features. | `impl/movement/RawInputModule.java` | M |
| V1 | Zoom (existing) | [luka ZoomRamp.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/move/ZoomRamp.java), [Gandy ModPerspective.java](https://github.com/randall-sim/GandyClient-2.0/blob/master/src/main/java/GandyClient/core/modules/impl/ModPerspective.java) | Smooth ramp, scroll to change level, no smoothing while moving. | `impl/movement/ZoomModule.java` | S |
| V1 | Sprint and sneak | [Gandy ModToggleSprintSneak.java](https://github.com/randall-sim/GandyClient-2.0/blob/master/src/main/java/GandyClient/core/modules/impl/togglesprintsneak/ModToggleSprintSneak.java), [luka ToggleSprintModule.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/move/ToggleSprintModule.java) | Rework of the two existing Aether modules; keep behaviour, take the key logic. | `impl/movement/ToggleSprintModule.java` | S |
| V1 | Freelook | [Soar FreelookMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/FreelookMod.java) | Existing Aether module is a stub. Take the 1.8.9 camera hook. | `impl/movement/FreelookModule.java` | M |
| V1 | Tap look | [Soar TaplookMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/TaplookMod.java) | Snap the camera to a fixed yaw on a key. Aether has `SnaplookModule`; compare the two. | `impl/movement/SnaplookModule.java` | S |
| V2 | Bow zoom | [Soar BowZoomMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/BowZoomMod.java) | FOV change while drawing a bow. | `impl/movement/BowZoomModule.java` | S |
| V2 | Sun times and sky angle | [luka SunTimes.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/move/SunTimes.java), [SkyMath.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/move/SkyMath.java) | Where the sun is for a given time; fixes "sun in the wrong place" after a time change. | `impl/graphics/TimeChangerModule.java` | S |
| V2 | Hypixel helpers | [Soar HypixelQuickPlayMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/HypixelQuickPlayMod.java), [HypixelMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/HypixelMod.java) | Quick play keys for games. Server-specific. | `impl/interface_/QuickPlayModule.java` | S |
| V3 | AutoGG | [Gandy ModAutoGG.java](https://github.com/randall-sim/GandyClient-2.0/blob/master/src/main/java/GandyClient/core/modules/impl/autogg/ModAutoGG.java) | Sends "gg" at the end of a game. **Caution:** it types in chat for you. Check `docs/FAIR_PLAY.md` before porting; ideas only. | `impl/interface_/AutoGgModule.java` | S |
| V3 | Hit delay fix | [Soar HitDelayFixMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/HitDelayFixMod.java) | **Caution:** changes when an attack packet is sent. Servers may treat it as unfair. Do not port without a fair-play decision. | none yet | — |
| V3 | Creative fly boost | [Mako fly_boost.rs](https://github.com/makoclient/makoclient/blob/main/crates/mako-mods/src/fly_boost.rs) | Faster flight in creative mode. | `impl/movement/FlyBoostModule.java` | S |

### 3.6 Argentum's Cera engine: a category of its own

Argentum is not a client with HUD and PvP modules. It is a 1.8.9 resource-pack engine that behaves
like OptiFine. All of the code is under
[cera/src/main/java/dev/rdh/cera/modules](https://github.com/QuicksilverMC/Argentum/tree/main/cera/src/main/java/dev/rdh/cera/modules).

| Feature | Source file | What it does | Fit for Aether | Effort |
| --- | --- | --- | --- | --- |
| Dynamic lights | [DynamicLights.java](https://github.com/QuicksilverMC/Argentum/blob/main/cera/src/main/java/dev/rdh/cera/modules/DynamicLights.java) | Light from held and dropped items and from blazes, creepers and magma cubes. Reads `optifine/dynamic_lights.properties`. | **Best single feature in all six repos for Aether.** Aether has no light engine changes at all. | L |
| Custom colours | [colors/CustomColors.java](https://github.com/QuicksilverMC/Argentum/blob/main/cera/src/main/java/dev/rdh/cera/modules/colors/CustomColors.java), [CustomColormaps.java](https://github.com/QuicksilverMC/Argentum/blob/main/cera/src/main/java/dev/rdh/cera/modules/colors/CustomColormaps.java), [LightMaps.java](https://github.com/QuicksilverMC/Argentum/blob/main/cera/src/main/java/dev/rdh/cera/modules/colors/LightMaps.java) | Block, item, particle, sky and lightmap tints from a pack. | Half of this is already in luka's [customcolors-ornithe](https://github.com/lukalul/luka-client/tree/main/customcolors-ornithe/src/main/java/dev/customcolors) for 1.8.9. Use that one first (GPL). | L |
| Connected textures | [ctm/ConnectedTextures.java](https://github.com/QuicksilverMC/Argentum/blob/main/cera/src/main/java/dev/rdh/cera/modules/ctm/ConnectedTextures.java), [CompactCtm.java](https://github.com/QuicksilverMC/Argentum/blob/main/cera/src/main/java/dev/rdh/cera/modules/ctm/CompactCtm.java), [PaneCulling.java](https://github.com/QuicksilverMC/Argentum/blob/main/cera/src/main/java/dev/rdh/cera/modules/ctm/PaneCulling.java) | Glass panes join; OptiFine CTM files work. | High value on 1.8.9 PvP packs. | XL |
| Custom items | [cit/CustomItems.java](https://github.com/QuicksilverMC/Argentum/blob/main/cera/src/main/java/dev/rdh/cera/modules/cit/CustomItems.java), [NbtMatcher.java](https://github.com/QuicksilverMC/Argentum/blob/main/cera/src/main/java/dev/rdh/cera/modules/cit/NbtMatcher.java) | Swap an item texture by name, damage or NBT. | Useful for PvP packs: enchanted swords, potions. | L |
| Entity models | [cem/CustomEntityModels.java](https://github.com/QuicksilverMC/Argentum/blob/main/cera/src/main/java/dev/rdh/cera/modules/cem/CustomEntityModels.java), [ExpressionParser.java](https://github.com/QuicksilverMC/Argentum/blob/main/cera/src/main/java/dev/rdh/cera/modules/cem/ExpressionParser.java) | OptiFine CEM: change mob models from a pack. | Also drives OptiFine cosmetics. | XL |
| Shaders | [shaders/CeraShaderEngine.java](https://github.com/QuicksilverMC/Argentum/blob/main/cera/src/main/java/dev/rdh/cera/modules/shaders/CeraShaderEngine.java), [CeraShaderPackManager.java](https://github.com/QuicksilverMC/Argentum/blob/main/cera/src/main/java/dev/rdh/cera/modules/shaders/CeraShaderPackManager.java), [CeraShadowPassRenderer.java](https://github.com/QuicksilverMC/Argentum/blob/main/cera/src/main/java/dev/rdh/cera/modules/shaders/CeraShadowPassRenderer.java) | OptiFine shader packs on 1.8.9. | Overlaps the Vulkan work. Decide which renderer carries shaders first. | XL |
| Small wins | [EmissiveTextures.java](https://github.com/QuicksilverMC/Argentum/blob/main/cera/src/main/java/dev/rdh/cera/modules/EmissiveTextures.java), [AnimatedTextures.java](https://github.com/QuicksilverMC/Argentum/blob/main/cera/src/main/java/dev/rdh/cera/modules/AnimatedTextures.java), [NaturalTextures.java](https://github.com/QuicksilverMC/Argentum/blob/main/cera/src/main/java/dev/rdh/cera/modules/NaturalTextures.java), [BetterGrass.java](https://github.com/QuicksilverMC/Argentum/blob/main/cera/src/main/java/dev/rdh/cera/modules/BetterGrass.java), [HdFonts.java](https://github.com/QuicksilverMC/Argentum/blob/main/cera/src/main/java/dev/rdh/cera/modules/HdFonts.java) | Glowing pixels, more animation frames, grass sides, HD font. | One module size each (S to M). | M |

Argentum's licence is **all rights reserved**. Read the code to learn the file formats and the
hooks. Write Aether's own implementation. The luka `customcolors-ornithe`, `customsky-ornithe` and
`fullbright-ornithe` modules are 1.8.9 code under GPL-3.0 and cover part of the same ground.

### 3.7 Cosmetics

| # | Port | Source file | What to take | Aether target | Effort |
| --- | --- | --- | --- | --- | --- |
| C1 | Wings | [Soar WingsMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/WingsMod.java) | Wing model on the player's back. Forge has `CurrentWingsModule`. | `impl/cosmetics/WingsModule.java` | M |
| C1 | Kill effects | [Leaf KillEffect.java](https://github.com/Lefiy/Leaf-Client/blob/main/leafclient-1.8.9/src/main/java/com/leafclient/mods/mod/KillEffect.java), [Soar KillEffectsMod.java](https://github.com/kazubon12/Soar-Client-v4.0/blob/main/src/main/java/me/eldodebug/soar/management/mods/impl/KillEffectsMod.java), [Mako kill_sounds.rs](https://github.com/makoclient/makoclient/blob/main/crates/mako-mods/src/kill_sounds.rs) | Lightning, sound or particle on a kill. | `impl/cosmetics/KillEffectsModule.java` | S |
| C2 | Remote capes | [luka RemoteCapes.java](https://github.com/lukalul/luka-client/blob/main/luka-1.21.11/src/main/java/dev/luka/module/online/RemoteCapes.java), [RemoteCapes (cbui)](https://github.com/lukalul/luka-client/tree/main/cbui-ornithe/src/main/java/dev/cbui/cosmetics) | Download other players' capes from a server. Aether has `CapeManager`; add the remote part if wanted. | `cosmetic/CapeManager.java` | M |
| C3 | OptiFine cosmetics | [OptifineCosmetics.java](https://github.com/QuicksilverMC/Argentum/blob/main/cera/src/main/java/dev/rdh/cera/modules/OptifineCosmetics.java) | Hats and particles from OptiFine. Ideas only. | `impl/cosmetics/OptiFineCosmeticsModule.java` | M |

## 4. The top 15, in order

These give the most visible gain for the least work on the Fabric tree. All are 1.8.9 code.

1. **Hook every existing Fabric module** to a mixin. No new files; fixes 18 stubs. (M)
2. **HUD widget base** — `HudWidget.java`. Nothing in `impl/hud/` works without it. (M)
3. **Raw input** — luka, Soar. (M)
4. **Old animations** — luka, Gandy. (M)
5. **Glint colour** — luka, Soar. (S)
6. **Borderless fullscreen** — luka, Soar. (M)
7. **Item model cache, block check cache, tick cull, particle cull, cloud cache** — luka `hcfopt-ornithe`. Five performance modules in one set. (M each)
8. **Saturation, potion counter, item counter, stopwatch** — luka, Soar. (S each)
9. **TNT countdown and cooldowns** — luka, Soar. (S, M)
10. **Hitbox and block overlay** — luka, Soar. (S each)
11. **Clear water and glass, low fire, view model** — Soar, Mako. (S each)
12. **Tab list and scoreboard customiser** — luka, Soar. (M, S)
13. **Chat tools: reconnect, macros, scroll, enchant numbers** — luka. (M)
14. **Notifications** — Soar, luka. Forge version exists to copy. (S)
15. **Dynamic lights** — Argentum (re-implement) or luka's `hcfopt` light work. (L)

## 5. Licence gate

Before any code is copied, not just read:

- Soar, Mako, Leaf and luka are **GPL-3.0**. Code from them can go into Aether only if Aether ships
  under GPL-3.0 or a later version. Aether has no `LICENSE` file today. Choose a licence first, or
  treat these four as reading material and write new code.
- Argentum is **All Rights Reserved**, and Gandy has **no licence file**. Do not copy a line from
  either. Ideas and behaviour are fine; code is not.
- Porting GPL code into a non-GPL Aether would make the whole client a derivative work. That is a
  legal problem, not a style choice.

## 6. What was checked and what was not

Checked: the full file list and module list of all six repos; the licence file of each; the module
wiring of the Aether Fabric tree (which modules are referenced outside their own folder); sample
code reads of `DynamicLights.java`, `MinimapMod.java`, `BorderlessModule.java`, `ModOldAnimations`
and the `hcfopt` and `motionblur` file lists.

Not checked: line-by-line behaviour of the larger engines (`Cera` shaders, `hcfopt` mixins,
`SubFrame`, the Mako Rust crates). Every effort size above is a guess from file count and file size,
not from a build or a test. Check one item end to end before trusting its size.

## 7. Status update, 2026-12-15

The copy of `aether-fabric/` first pushed on 2026-12-12 was older than the working tree. The
current tree (49 Java files) was pushed on 2026-12-15. It already wires most modules, so the
counts in section 1 were wrong:

| Module | Hook |
| --- | --- |
| Fullbright, Particles, Time Changer | `effect/AetherModuleEffects.java` (gamma, particle setting, world time) |
| Toggle Sprint, Toggle Sneak, Snaplook | `effect/AetherModuleEffects.java` (sprint state, forced key, snap yaw) |
| No Hurt Cam, Zoom | `mixin/EntityRendererMixin.java` |
| Custom Crosshair, HUD text widgets | `mixin/GuiIngameMixin.java`, `ui/AetherHud.java` |
| Name Tag | `mixin/RenderNameMixin.java` |
| Particles (new particles off) | `mixin/EffectRendererMixin.java` |
| Motion Blur | `mixin/EntityRendererMixin.java`, `graphics/BlurRenderer.java` |
| Entity Culling, FPS Optimizer | `mixin/RenderManagerMixin.java`, `performance/EntityCullingModule.java` |
| Performance (render distance) | `performance/PerformanceModule.java` |
| Cape, HUD text (16 readouts) | `cosmetic/CapeManager.java`, `module/impl/hud/HudTextModule.java` |
| Block Overlay | `mixin/RenderGlobalMixin.java` (coloured outline, replaces vanilla box) |
| Sky Customization | `mixin/RenderGlobalMixin.java` (stars toggle only) |

The HUD widget base asked for in the top 15 is `module/impl/hud/HudTextModule.java` plus
`ui/AetherHud.java`: position in screen percent, optional background, colour.

Still unwired: `AnimationModule` (no clear meaning), `UiBlurModule` (needs a menu framebuffer
blur), `FreelookModule` (needs a camera hook that keeps movement on the old yaw), and the
`sun`/`moon` switches of `SkyCustomizationModule` (drawn inside `RenderGlobal.renderSky`).

Build note: OneConfig was rebuilt with Loom 1.19.7 on 2026-12-15, and Loom 1.18.4 refuses
mods built with a newer Loom. The tree now pins `loom_version=1.19.7` and Gradle 9.9.3, and
`modLocalRuntime` uses the `-remapped` OneConfig jar when present.

### Raw Input, 2026-12-15

Ported as Aether's own code (no GPL copy). `module/impl/movement/RawInputModule.java` holds the
module and its settings (`sensitivity` 10-300 %, default 100). `fabric/input/RawMouseInput.java`
polls the mouse through JInput's DirectInput backend on a daemon thread and keeps a running delta;
`fabric/input/RawMouseHelper.java` replaces `mc.mouseHelper` and hands those deltas to the game,
with Y flipped. `effect/AetherModuleEffects.java` turns the reader on only while the module is on,
no screen is open and the game has focus. When JInput or its native library is missing, the module
logs one line and does nothing. The Windows JInput native jar was added to the standalone
install's `lib/` so the feature can load there.

### Old Animations, 2026-12-15

Ported as Aether's own code (luka's 1.8.9 version is GPL-3.0, Gandy has no licence, Leaf's module
is a stub). `module/impl/graphics/OldAnimationsModule.java` has two switches: Block Hitting
(default on) and Always Swing (default off). `fabric/effect/OldAnimations.java` holds the rules.
`mixin/MinecraftMixin.java` hooks three vanilla spots: `clickMouse` (Always Swing), and
`sendClickBlockToController` plus `rightClickMouse` (Block Hitting: keep swinging while attack is
held on a block with an item in use, and let a right click use the item while mining). Swings are
visual only; no packet is sent.

Not ported from luka's set: 1.7 glint, 1.7 item angles first and third person, smooth sneaking,
1.7 health flashing, and the first-person swing-over-use pose.

Update, 2026-12-15: the first-person swing-over-use pose is in. `mixin/ItemRendererMixin.java`
replaces the swing argument of `transformFirstPersonItem` (index 1) with the player's real swing
progress while Block Hitting is on and an item is in use. MixinExtras is inside Fabric Loader but
not on Aether's compile class path, so `partialTicks` is captured instead by
`EntityRendererMixin` at the head of `renderWorldPass` and kept in `OldAnimations`. Still not
ported: 1.7 glint, 1.7 item angles, smooth sneaking, 1.7 health flashing.

### Glint Color (top 15, item 5), 2026-12-15

Ported as Aether's own code (luka is GPL-3.0, Soar is GPL-3.0). `module/impl/graphics/GlintColorModule.java`
has `color` (default 0xFF7C5CFF) and `noGlint` (default off). `fabric/effect/GlintTint.java` reads the
vanilla `textures/misc/enchanted_item_glint.png`, tints each pixel by the chosen colour at its own
brightness, and registers a dynamic texture per colour, falling back to vanilla on any error.
`mixin/RenderItemMixin.java` cancels `renderEffect` for No Glint and swaps `RES_ITEM_GLINT` for the
tinted texture. Armour glint and the 1.7 glint style are not covered.

### Batch 1 of the remaining ports, 2026-12-15

Added to `HudTextModule` (HUD base from item 2) four new readouts, registered in `AetherFabricClient`:
Saturation (saturation and food level), Potion Counter (number of active effects), Item Counter
(arrows and ender pearls in the main inventory), Stopwatch (mm:ss since the module was enabled,
reset on disable).

Added Low Fire (`LowFireModule`, id `low_fire`): Hide First-Person Fire cancels
`ItemRenderer.renderFireInFirstPerson` from `ItemRendererMixin`.

Borderless fullscreen (item 6) is NOT ported: luka's 1.8.9 code removes the window frame through
GLFW/pylon's SDL window by reflection, and Aether runs on vanilla LWJGL 2 `Display`, which cannot
remove window decorations. It needs Win32 window calls.

Still open from the plan: borderless fullscreen, the luka performance set, the rest of the small
HUD readouts (TNT countdown, cooldowns, reach), and the graphics toggles (hitbox, clear water/glass,
view model, chunk fade, motion blur sets, and others).

### Batch 2: graphics toggles and HUD readouts, 2026-12-15

HUD readouts added to `HudTextModule` and registered: TNT Countdown (nearest primed TNT: fuse
seconds and distance), Reach Display (eye to crosshair hit point), Target Health (health and max
health of the aimed living entity).

Graphics: Hitbox (`HitboxModule`, id `hitbox`): colour and Players Only settings;
`HitboxRenderer` draws the outline box and `RenderManagerMixin` calls it at the head of
`doRenderEntity`. View Model (`ViewModelModule`, id `view_model`): Hide Hand cancels
`ItemRenderer.renderItemInFirstPerson` from `ItemRendererMixin`. The plan's hand height and
offset sliders are NOT in yet.

Still open from the plan: borderless fullscreen (needs Win32), the hcfopt performance set, item
physics, hit colour, clear water and glass, sound tweaks, smooth zoom/FOV, custom sky, hit
effects, click effect, chunk borders, dropped item tweaks, environment, the remaining HUD entries
(cooldowns, compass, inventory HUD, minimap, waypoints, pack display, profiler, team HUD, music
info, health indicator) and the XL resource-pack engine.

Fix, 2026-12-15: `HitboxRenderer` no longer subtracts `entity.getYOffset()` from the box position. The
extra shift drew boxes low for entities with a non-zero Y offset. The box now uses the same
`x - posX`, `y - posY`, `z - posZ` shift as the entity render position.

### hcfopt-ornithe performance set (batch 3), 2026-12-15

luka is GPL-3.0, so these are new Aether implementations of the same ideas; luka's files were read
only. luka's mixins use MixinExtras @WrapOperation/@WrapMethod, which is not on Aether's compile
class path, so plain Redirect/Inject hooks are used.

Ported:
- Item Model Cache (`ItemModelCacheModule`, id `item_model_cache`): `fabric/performance/ItemModelCache.java`
  keeps up to 8 models per item and damage value, only for items with no model rule or a vanilla
  `RenderItem` rule; any table change (`rebuildCache`, `register`) drops the kept answers.
  `ItemModelMesherMixin` serves `getItemModel(ItemStack)` from it.
- Entity Tick Cull (`EntityTickCullModule`, id `entity_tick_cull`, distance 16-128, default 48):
  `fabric/performance/EntityTickCull.java`; `WorldTickCullMixin` redirects `Entity.onUpdate()` in
  `World.updateEntityWithOptionalForce` and runs `cheapTick` for far living entities in client
  worlds. Players are never skipped.
- Particle Cull (`ParticleCullModule`, id `particle_cull`, distance 8-64, default 24):
  `fabric/performance/ParticleCull.java`; `EntityParticleCullMixin` redirects
  `World.getCollidingBoundingBoxes` in `Entity.moveEntity` and returns an empty list for far
  particles. This is a simpler take than luka's per-particle block range cache.

NOT ported from hcfopt yet: block check cache, cloud mesh cache, light update queue, and luka's
full particle collision cache (rik's rig showed the full cache can be slower).

### Batch 4: Hit Color, Clear Water, Clear Glass, 2026-12-15

New Aether code; Soar (GPL-3.0) and luka were read for the hook points only.

- Hit Color (`HitColorModule`, id `hit_color`; color default 0xFFFF0000, alpha 0-100 default 30):
  `fabric/effect/HitColor.java` reads the settings; `HitColorMixin` on `RendererLivingEntity.setBrightness`
  replaces the constants (1, 0, 0, 0.3F) with @ModifyConstant (ordinals as in the bytecode). When the
  module is off each handler returns the original constant. Applies to the hurt flash on living entities;
  the damage indicator on the HUD is not touched.
- Clear Water (`ClearWaterModule`, id `clear_water`): `ItemRendererMixin` cancels
  `ItemRenderer.renderWaterOverlayTexture` while the module is on. This removes the underwater overlay
  picture (the same hook Soar uses). Water blocks and underwater fog are NOT changed, so it is not
  the "lower alpha of water" from the plan row.
- Clear Glass (`ClearGlassModule`, id `clear_glass`): `ClearGlassMixin` hooks
  `BlockBreakable.shouldSideBeRendered`, answers only for `BlockGlass` and `BlockStainedGlass`, and
  returns false while the module is on. Result: glass and stained glass faces are hidden (see-through
  glass). The module reloads world renderers on enable and disable so chunk meshes rebuild. This is
  not the "lower alpha of stained glass" from the plan row either; Soar does the same as here.

### Batch 5: Item Physics and Sound Tweaks, 2026-12-15

New Aether code; Soar and Gandy (item physics) and luka (sound tweaks) were read for hook points
and ideas only.

- Item Physics (`ItemPhysicsModule`, id `item_physics`, Spin Speed 0-360 deg/s, default 45):
  `fabric/effect/ItemPhysics.java` gives the spin angle from wall-clock time. `RenderEntityItemMixin`
  redirects the first `GlStateManager.translate` (lays items at y+0.02 or blocks at y+0.15 instead
  of the hover bob) and the `GlStateManager.rotate` inside `RenderEntityItem.m_34765557`. Non-block
  items turn -90 degrees on X to lie flat; both kinds then spin around Y by the module angle.
  `m_34765557` is the mapped name of the helper in the 1.8.9 named jar. Not ported from Soar/Gandy:
  the airborne tumble and the 3D/2D model-count offsets.
- Sound Tweaks (`SoundTweaksModule`, id `sound_tweaks`; Own Steps %, Other Steps %, Explosions %,
  each 0-200 default 100; Allow Above 100% default off): `fabric/effect/SoundTweaks.java` groups
  sounds by name (step sounds: own when within 1.5 blocks of the player, else other; explosions:
  names with explode/explosion/tnt or `random.fuse`). `SoundManagerMixin` redirects
  `ISound.getVolume()` in `SoundManager.getNormalizedVolume`, so the vanilla category and master
  volumes still apply after the tweak. This is a 3-group subset of luka's 30-group mixer; the rules
  file and the per-sound groups are not ported.

### Clear Water and Clear Glass changed to lower block alpha, 2026-12-15

This replaces the earlier overlay/face-hiding versions from batch 4.

- Clear Water (`ClearWaterModule`, new setting `opacity` = Water Opacity %, 0-100, default 50):
  `BlockFluidRendererMixin` records at the head of `BlockFluidRenderer.renderFluid` whether the
  fluid is water (`BlockLiquid` with `Material.water`), and redirects the
  `WorldRenderer.color(FFFF)` call that writes every fluid vertex: water alpha is multiplied by the
  opacity factor; lava and module-off keep the vanilla call. Old `ItemRendererMixin` water overlay
  cancel removed.
- Clear Glass (`ClearGlassModule`, new setting `opacity` = Stained Glass Opacity %, 0-100,
  default 50): `BlockModelRendererMixin` records the block at the head of both `renderModel`
  overloads and redirects `WorldRenderer.addVertexData(int[])` in `renderModelStandardQuads` and
  `renderModelAmbientOcclusionQuads`. For `BlockStainedGlass` quads it copies the data and scales
  the top byte (alpha) of the colour int at index 3 of each 7-int vertex. Old `ClearGlassMixin`
  (face hiding) deleted. Plain glass is not changed: it draws on the cutout layer, which does not
  blend, so vertex alpha cannot lower it.
- Both modules reload world renderers on enable and disable (chunk meshes store the vertex data).
  Changing the opacity slider applies on the next chunk rebuild or after toggling the module.

## 2026-12-15 - Clear Water / Clear Glass slider live reload
- `Setting` now has `onChange(Runnable)`. It fires when `setValue` or `reset` changes the value.
- `ClearWaterModule` and `ClearGlassModule` register a change listener on `opacity`. When the module is on, a slider change reloads the world renderers at once, so the new alpha shows without a chunk rebuild or a module toggle.
- Build check: `./gradlew build` passed. The game was not run.

## 2026-12-15 - Graphics batch: smooth zoom/FOV, click effect, chunk borders, dropped item tweaks
- Smooth zoom and FOV (plan row G2): `ZoomModule` gains `smooth` (default true) and `easeMs` (20-500 ms, default 150). New `fabric/effect/SmoothFov.java` eases the value from `EntityRendererMixin.getFOVModifier`; the zoom multiplier and sprint/bow/FOV changes glide, zoom out also eases, and the saved FOV setting is untouched. With Smooth Zoom off the FOV snaps as before.
- Click effect (G3): `ClickEffectModule` (`click_effect`, `color`, `radius` 4-32, `duration` 100-800 ms). New `fabric/effect/ClickEffect.java` polls mouse buttons in the HUD pass and draws an expanding, fading ring of dots from the pointer with `Gui.drawRect`. Called from `AetherHud.render`; only shows while no screen is open.
- Chunk borders (G3): `ChunkBordersModule` (`chunk_borders`, `color`, `radius` 1-4 chunks). New `fabric/effect/ChunkBordersRenderer.java` draws vertical 16-block grid lines from y 0 to 256 and a flat 16-block grid at the player's feet. Hooked in `EntityRendererMixin.renderWorldPass` before the first `RenderGlobal.drawSelectionBox` call, so it still runs when Block Overlay replaces the selection outline.
- Dropped item tweaks (G3): `ItemTweaksModule` (`item_tweaks`, `size` 25-300 %, `holdStill`, `heldSize` 25-200 %). New `fabric/effect/ItemTweaks.java`. `RenderEntityItemMixin` scales dropped items and removes the hover bob when Hold Items Still is on (the spin stays with Item Physics); `ItemRendererMixin` scales the first-person held item before `renderItem`.
- New modules registered in `AetherFabricClient`. No new mixin files; hooks were added to existing mixins. New code was written for Aether; Soar and luka were read for hook points and ideas only.
- Build check: `./gradlew build` passed (3 baseline warnings). The game was not run, so none of the visuals were seen in game. The chunk border hook and the held item hook use `require = 0` / mapped targets and may need a runtime log check.

## 2026-12-15 - Fix RenderItemMixin and BlockFluidRendererMixin apply failures
- `RenderItemMixin`: the glint texture redirect used `@At("GETSTATIC")`, which Mixin 0.8.7 rejects. It now uses `@At(value = "FIELD", opcode = Opcodes.GETSTATIC, target = ...)`. Both the No Glint cancel and the glint texture swap now apply.
- `BlockFluidRendererMixin`: `renderFluid` returns a boolean, so the HEAD capture must take `CallbackInfoReturnable<Boolean>` instead of `CallbackInfo`. The water capture and the alpha redirect now apply.
- Verified in a run of the standalone OpenGL client: both mixins log `Mixing ... from aether.mixins.json` with no warnings, and the exported classes contain `aether$noGlint`, `aether$glintTexture`, `aether$captureFluid` and `aether$waterAlpha`. Build check: `./gradlew build` passed. The game was not played, so the visual result was not seen.

## 2026-12-15 - World check fixes: chunk borders hook and click effect input
- Ran the standalone OpenGL client in `aether-autoworld` (temporary world probe, removed after the check) and took screenshots with each module on.
- Chunk borders did not draw: the hook was on the first `RenderGlobal.drawSelectionBox` call in `renderWorldPass`, which only runs under water or with a block target. Moved the hook to the unconditional `drawBlockDamageTexture` call just after. Borders now show in screenshots.
- Click effect did not show for short clicks: it polled `Mouse.isButtonDown`, which can miss a press and release between ticks, and read the mouse position, which is 0,0 while grabbed in game. `ClickEffect` now gets one call per click from `MinecraftMixin` (`clickMouse` and `rightClickMouse`, with the held right-click repeat skipped) and draws the ring around the crosshair at screen centre. Ring growth and fade seen in screenshots.
- Checked in game: smooth zoom/FOV frames ease in over the ease time; chunk borders draw; held item size shrinks the sword; dropped items are bigger with Item Tweaks on. Item Physics spin hook already applied.
- Build check: `./gradlew build` passed. Temporary probe files and test world/config changes were removed or restored.

## 2026-12-15 - Click effect rings on GUI screens
- Click effect now draws rings for clicks inside open GUI screens (for example the inventory and the OneConfig module menu). New `GuiScreenMixin` calls `ClickEffect.screenClick()` on each mouse button press in `GuiScreen.handleMouseInput`; the ring is placed at the real pointer position from the mouse event, scaled to the GUI size.
- `EntityRendererMixin` adds a hook after `GuiScreen.drawScreen` in `updateCameraAndRender` that draws the rings over the screen. It disables the scissor test and calls `setupOverlayRendering()` first, because OneConfig's Compose screen leaves its own projection/scissor behind and the ring did not show without the reset.
- Checked in the standalone OpenGL client with a temporary world probe (removed after the check): right-click in the inventory screen and left-click in the OneConfig module menu each added one ring. Screenshots show the rings on top of both screens at the mouse event position (the inventory ring sat on the hovered "Survival Inventory" button and its tooltip). Build check: `./gradlew build` passed. Temporary probe, test world and config changes were removed or restored.

## 2026-12-17 - Settings audit across all modules

Compared all Fabric modules with the Soar, Leaf, luka, Mako, Gandy and old Forge trees. The full
table is in `docs/MODULE_COMPARISON.md`. Added and wired: Hit Effects module (`HitEffectsModule`,
`HitEffects`, `PlayerControllerMPMixin`, tick kill watch); Sky Customization sun/moon/clouds;
Custom Crosshair shape/dot/outline/third-person; Hitbox line width/eye height/look vector;
Chunk Borders line width/vertical/feet grid; Glint Color strength; Sound Tweaks player/mob/block/
weather/music/records/portal/menu/note groups; Block Overlay outline/fill; View Model hand X/Y/Z
and scale; Fullbright brightness; Name Tag scale/hide sneaking; Freelook sensitivity/invert axes
with new `FreelookState`, `MouseHelperMixin`, `EntityMixin` and orientCamera hooks; Animation speed
via `EntityLivingBaseMixin`. Build passed and the standalone client started with no mixin errors.
Still not wired: UI Blur (needs a GUI blur pass).

## 2026-12-17 - Second feature batch

Added and wired scroll-to-zoom (`ZoomScroll`, `MinecraftMixin` wheel redirect); FPS Optimizer
Fast Graphics, Use VBO, Fast Smooth Lighting and Memory Cleanup; Toggle Sprint and Toggle Sneak
status HUD with background and colours; Block Overlay Through Walls; Chunk Borders Inner Lines
with inner colour; and Sound Tweaks Bow, Fire, Water/Lava, Chests/Doors, Anvils, Item Pickups,
Experience, Fireworks and Minecarts groups. Updated `docs/MODULE_COMPARISON.md` section 4. Build
passed and the standalone client started with no mixin errors.

## 2026-12-17 - UI Blur, Name Tag and Old Animations extras

Wired UI Blur with a new `UiBlurRenderer` (two-pass framebuffer blur, `amount` and `radius`);
wired Name Tag background, text colour, background colour and armour value through new
`NameTagRenderer`, with vanilla labels suppressed while the module is on; added Old Animations
`bowAnimation`, `rodAnimation` and `healthFlashing` through `ItemRendererMixin`,
`GuiIngameMixin` and `OldAnimations`. Updated `docs/MODULE_COMPARISON.md` section 5. Build passed
and the standalone client started with no mixin errors.

## 2026-12-17 - Removed vanilla duplicates

Removed the Particles module, the Performance module, Sky Customization `clouds`, FPS Optimizer
`fastGraphics`/`useVbo`/`fastLighting`, and the Sound Tweaks `players`/`mobs`/`blocks`/`weather`/
`music`/`records` groups. These repeated vanilla video and sound options. Removed
`EffectRendererMixin` and documented the removal in `docs/MODULE_COMPARISON.md` section 6.
Build passed and the standalone client started with no mixin errors.

## 2026-12-18 - Performance hot-path fixes and benchmark

Cached module lookup by id, the sorted module list and per-module settings; cached Texture
Animations flags once per atlas update instead of per sprite; cached the enabled HUD list;
turned Motion Blur off on a fresh install; removed FPS Optimizer Memory Cleanup and
`System.gc()`. Added deterministic `off` and `default` profiles to the benchmark. AETHER_BENCH
on the same static scene (1920x1080, 605 chunks, 20 s runs) gave modules off 189.0 FPS mean
(189.7, 188.3) and default profile 190.0 FPS mean (190.3, 189.6), within noise. Docs updated in
`docs/MODULE_COMPARISON.md` section 7.
