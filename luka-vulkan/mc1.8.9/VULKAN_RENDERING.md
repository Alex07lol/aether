# Weighted models and terrain submission

## Model integration

Stock 1.8.9 humanoid limbs have no weight data. The renderer assigns each shoulder
and hip a socket and a rotating joint. The maximum socket contribution is 12%
at the pivot, falling to zero five model pixels away. This keeps the held-item
end rigid. Use the JVM option `-Dastatine.rigidLimbs=true` to disable this
automatic binding. Other stock parts keep the rigid path.

For authored geometry, construct a `WeightedRig` with parent indices (roots
use -1), local bind matrices, and four joint indices and weights per baked
vertex. Order vertices by box, face, then polygon vertex, just as ModelBaker
does. Repeat influences at UV seams. Use zero weights and valid indices for
unused slots. Up to 256 joints and 65,536 vertices are supported per leaf mesh.
Bind the rig with `((SkinnedPart) part).astatine$bindRig(rig)` after creating
the boxes and update `rig.localPose(joint)` before rendering. The pose replaces
the leaf transform, in scaled model units relative to its parent. Detach with
a null rig. Only use finite, invertible affine matrices.

The render thread evaluates parents, inverse bind transforms and normal
matrices. The fixed Vulkan vertex shader blends positions and normals with
normalized weights. Dynamic skins bypass static sphere rejection. External
shader packs, custom programs and parts with children use their regular
model transforms. No animation file importer is included.

## Terrain

### Layer draw state

Each call to `Terrain::draw` allocates a single draw record before submitting
its arena runs. The fast vertex shader receives this index as a four-byte
push constant. It can fetch the layer state in parallel with the section
position. Compute culling and the generic vertex path still use the record
in the section table.

All vertices and fragments in a terrain draw share the same atlas and
lightmap descriptors. This lets the fast shaders use dynamically uniform
sampler indices on the bindless path. If future work combines layers with
different descriptors, split them into separate draws or restore nonuniform
indexing and per-section record selection. Entity and immediate batches
may mix textures and retain nonuniform indexing.

### Submission

A compute workgroup tests up to 64 section candidates, selects face buckets,
compacts disjoint ranges with a stable prefix sum, and writes both commands
and counts for vkCmdDrawIndexedIndirectCount. Translucent draws reuse sorted
index slices in reverse section order. A second Vulkan queue in the
graphics family runs terrain jobs on behalf
of the existing chunk, visibility and translucent-sort workers.

- The traversal kernel expands the section portal graph in breadth-first order,
  applying incoming face masks, angular limits, and both regular and wide view
  ranges. Up to 64 nodes expand in parallel. Atomic OR combines incoming
  faces and atomic minimum selects the first edge that reached each node.
  A shared 384-bit mask assigns queue positions in parent and face order.
  Only the count and ordered slots return to the CPU for scheduling and
  raster occlusion. The incoming masks and edge owners stay in GPU scratch.
- The face kernel uses the 20-cubed snapshot including its two-block border.
  It produces six visibility bits per block and the section opacity bitset.
  With all six faces hidden, the mesher skips the resolved model only if
  it also has no directionless quads. Known empty sections without extra
  geometry skip compute and publish an empty mesh with open portals.
  The same dispatch samples packed sky and block light, height maps,
  neighbour brightness, slab fallback, emissive minimums and fluid levels.
  A second dispatch floods six boundary faces against the opacity mask
  to compute portal connectivity. Winding paths exceeding 96 iterations
  use the original flood fill.
- The mesh kernel evaluates corner occlusion, partial-face weights, light
  interpolation, model tint, UV quantization and section slot encoding.
  The light and flag table covers the two-block border. Colour conversion
  uses the same 256 normalized channel values as the CPU implementation.
  In fullbright greedy mode a plane kernel merges matching faces. This mode
  still requires both luka.fullbright and luka.greedyMeshing JVM properties.
- The sort kernel computes stable back-to-front order for up to 65,536
  translucent quads per section. Tiles of 2,048 keys use shared memory.
  Larger jobs rank each key across sorted tiles in a second dispatch.
  Both initial and camera-driven sorts emit six triangle indices per quad
  directly. The original vertex and centroid order stays intact.
- CPU code still prepares snapshots, resolves model variants, builds input
  quads, selects connected textures, constructs fluid geometry, performs
  raster occlusion and manages uploads. Greedy solids need colour before
  merging and retain CPU corner shading. Separate-AO and shader-pack layouts
  retain their compatibility paths. Game simulation and world light updates
  are unchanged. These jobs share an 8 MiB mapped workspace and a worker
  fence for readback.

The displayed section count is the number of candidates before GPU culling.

The CPU submission path remains available for external and shadow passes,
oversized opaque sections, insufficient ring space and devices without the
required compute, bindless and indirect-count features. Set the environment
variable ASTATINE_CPU_TERRAIN=1 before startup to force the fallback.
Worker jobs independently fall back on single-queue devices or oversized
inputs. Missing camera sections and positions outside the vertical graph
use CPU traversal. Extended shader-pack meshes and mesh dumps keep the
original vertex generation path.

## Checks

Run the Gradle test task for WeightedRigCheck. In isolated
AETHER_PROBE=hooks runs the renderer checks increasing batch sizes after the
frame fence, including index counts, instance fields and translucent ordering.
Indirect command inspection is disabled during normal play. Probe runs also
compare traversal with both CPU lists, face masks with neighbour rules,
sky/block light with the CPU sampler, liquids with the height calculation,
portal links with flood fill, shaded vertices with the CPU packer, and
sorted indices with camera distances and triangle winding.
They check merged rectangle coverage and exercise a synthetic 4,513-quad
sort with repeated distances and four camera positions.

## Repeating the FPS comparison

From the Aether workspace, run the following PowerShell commands with a
copy of each renderer JAR. Use the process ID of the competing game on
this machine at test time, or omit the optional counter for an idle run.

    .\scripts\bench-terrain.ps1 -Label before-a -Jar bench/lighting-comparison/before.jar -CompetingProcess $otherPid
    .\scripts\bench-terrain.ps1 -Label after-a -Jar bench/lighting-comparison/after.jar -CompetingProcess $otherPid
    .\scripts\bench-terrain.ps1 -Label after-b -Jar bench/lighting-comparison/after.jar -CompetingProcess $otherPid
    .\scripts\bench-terrain.ps1 -Label before-b -Jar bench/lighting-comparison/before.jar -CompetingProcess $otherPid

Each run creates a new game directory, copies the packaged world, disables
client modules, turns VSync off and sets 1920 x 1080 and 12 chunks. The
benchmark samples Minecraft debug FPS at tick frequency for 15 seconds.
Its minimum 300-tick warmup includes an intentional delay and does not
measure mesh build latency. GPU samples cover the competing process's
Windows 3D engine counters during the measurement. Concurrent load is
uncontrolled, so compare individual runs as well as the averages.

### Moving camera

Build the Fabric harness with `gradlew.bat --offline remapJar` in
`aether-fabric`. From the workspace root, use the same harness for both
renderer JARs and run each pair in both orders.

    .\scripts\bench-terrain.ps1 -Scenario flight -Label prev-a -Jar bench/flight-fast.jar
    .\scripts\bench-terrain.ps1 -Scenario flight -Label parallel-a -Jar bench/flight-parallel.jar

Use the flight line in results.txt. It counts frame intervals and reports
median, p95 and p99 durations in milliseconds. The separate debug FPS
samples are tick-based. Keep ASTATINE_PROFILE and AETHER_PROBE unset
for timing. For a separate correctness run set AETHER_PROBE to terrain
and check the log for traversal verification and mismatches.
