# Connected textures on Fabric 1.8.9

Enable **Graphics → Pack Connected Textures**. Toggling the module reloads resources and rebuilds the block atlas. Use F3+T after editing a pack. The separate Connected Glass module trims borders when a pack rule does not replace the quad.

## Example pack

For a standard 47-tile glass set, put the following in `assets/minecraft/optifine/ctm/glass/glass.properties` in a selected resource pack. Place the 47 square PNGs named `0.png` through `46.png` next to it.

```properties
matchBlocks=glass
method=ctm
connect=state
tiles=0-46
```

A four-tile bookshelf strip can use `assets/minecraft/mcpatcher/ctm/shelves/shelves.properties` with four PNGs in the same directory.

```properties
matchTiles=bookshelf
method=horizontal
faces=sides
tiles=0-3
```

For horizontal strips the tile order is right only, both, left only, isolated. For vertical strips it is above only, both, below only, isolated.

## Supported subset

- Local folder and ZIP packs under the Minecraft namespace. Rules in higher-priority packs are considered first. Within a pack, filenames sort lexically.
- Full cube faces. The mesh builder changes the UVs in a copy of the vertex data, preserving orientation, tint and light data.
- Methods `ctm` (47), `horizontal` (4), `vertical` (4), `horizontal+vertical` and `vertical+horizontal` (7), `random`, `repeat`, `fixed` (1) and `top` (1). Tile references use local names or inclusive numeric ranges.
- Up to 32 simple block names or numeric IDs per rule. A single vanilla `matchTiles` name can narrow the source sprite. Without `matchBlocks`, Aether infers a same-name block or a glass, wool or plank variant. Supply the block name explicitly for other mappings.
- Block or exact state connections. Sprite selectors use exact neighboring states. Different colors of stained glass stay separate.
- Faces can be all, sides, top, bottom or individual compass directions.
- Up to 128 rule files (16 KiB each) and 256 tile registrations. Each tile must be a square power-of-two PNG no larger than 256 pixels per side. Missing tiles and invalid PNG headers skip the rule before registration.

- Random rules accept one nonnegative integer weight per tile and none, opposite or all symmetry. Selection is deterministic per position and may differ from another client's random sequence.
- Repeating rules accept width and height up to 64 and at most 256 tiles. Negative coordinates wrap.
- Optional filters include metadata (0–15), heights (0–255), minHeight, maxHeight and legacy biome names. Prefix the biome list with ! to exclude it. Ranges are inclusive.

## Limits and checks

Compact CTM, overlays, linked random rules, animated strips, general tile-to-tile matching and custom models are outside this subset. Use a fresh pack when testing to avoid competing rules.

1. Place a 3×3 glass wall across a chunk boundary. Remove a corner, then an edge. Verify both sides and the top and bottom of a horizontal platform.
2. Switch packs and reload. Verify that no tile from the first pack remains.
3. Remove one tile and reload. Verify the original glass or the procedural Connected Glass fallback.
4. Check the bookshelf strip on each side and confirm the top and bottom retain their original texture.
5. Disable the module and verify vanilla textures return after the reload.
