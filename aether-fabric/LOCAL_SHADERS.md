# Local world shaders

Aether Fabric can use one local GLSL fragment shader for the world color pass on OpenGL. The HUD and menus stay outside the pass. The shader reuses the world texture when dynamic resolution is active.

## Try the included example

1. Copy the [Aether Sample folder](examples/shaderpacks/Aether%20Sample) into the game instance's `shaderpacks` directory. The final path should be `shaderpacks/Aether Sample/shaders/final.fsh`.
2. Open Graphics → World Shader and enable the module. Enter `Aether Sample` under Pack Folder or ZIP Name and press Enter. Turn on Use Local Shader Pack.
3. Return to the world. The example gently darkens the edges while leaving the center unchanged at 100% contrast and saturation.
4. Edit the file and press F3+T to reload. Disable Use Local Shader Pack to return to the built-in controls.

A ZIP can also be selected by its complete filename including `.zip`. Place `shaders/final.fsh` at the archive root without a wrapping pack directory. Select only trusted local shaders. Aether does not read these programs from server resource packs. A faulty shader can still slow down the GPU.

## Supported interface

Use UTF-8 GLSL 1.20. The built-in vertex shader provides `varying vec2 texcoord` and `gl_TexCoord[0].xy`. A fragment program must sample the world texture. It replaces the built-in color pass and can use the optional controls below.

| Uniform | Type | Value |
| --- | --- | --- |
| `colortex0`, `scene` or `gcolor` | sampler2D | World color on texture unit 0 |
| `stepUV` | vec2 | Reciprocal input width and height |
| `controls` | vec3 | Saturation, contrast and sharpness as factors |
| `viewWidth`, `viewHeight` | float | Input dimensions in pixels |
| `frameTimeCounter` | float | Monotonic time in seconds, wrapping hourly |

Only the final fragment file is read. Packs relying on custom vertex stages, includes, depth or shadow maps, additional buffers or multiple passes are unsupported. The fragment source limit is 128 KiB and the ZIP limit is 32 MiB.

Files load on a background worker. Compilation and linking happen on the render thread and can briefly pause a frame. A missing file, failed compile or unsupported active uniform restores the built-in settings. Check the game log for details, then fix the file and press F3+T. A shader that compiles but produces incorrect output requires manual disabling.
