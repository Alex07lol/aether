use std::path::{Path, PathBuf};

use anyhow::{Context, Result, bail};
use glam::Vec3;
use mako_assets::{BlockAtlas, Image, decode_png, encode_png};
use mako_render::{Camera, Mesher, Renderer, SectionMesh, checker_atlas};
use mako_world::{BlockState, Column, ColumnPos, SectionPos, World};

pub struct Settings {
    pub reference: Option<PathBuf>,
    pub save: Option<PathBuf>,
    pub diff: Option<PathBuf>,
    pub size: (u32, u32),
    pub tolerance: u8,
}

/// A flat stone floor in the x/z plane with one raised step. Full cube faces merge into
/// large quads with a tiled bit, while the old face path draws each block face separately.
fn scene() -> (World, Vec<SectionPos>) {
    const STONE: BlockState = BlockState::new(1, 0);
    let mut world = World::new();
    for x in -4..4 {
        for z in -4..4 {
            world.insert_column(ColumnPos { x, z }, Column::empty());
        }
    }
    for x in -64..64 {
        for z in -64..64 {
            world.set_block(x, 64, z, STONE);
            if x < -32 && z < 16 {
                world.set_block(x, 65, z, STONE);
            }
        }
    }
    world.compute_light();
    let mut positions = Vec::new();
    for x in -4..4 {
        for z in -4..4 {
            let pos = SectionPos { x, y: 4, z };
            if world.section(pos).is_some() {
                positions.push(pos);
            }
        }
    }
    (world, positions)
}

fn meshes(world: &World, positions: &[SectionPos], greedy: bool) -> Vec<(SectionPos, SectionMesh)> {
    let mut mesher = Mesher::new().with_greedy(greedy);
    positions
        .iter()
        .map(|&pos| (pos, mesher.mesh_section(world, pos)))
        .collect()
}

fn open_renderer(size: (u32, u32), atlas: &BlockAtlas) -> Result<Renderer> {
    let mut last = String::new();
    for backends in mako_render::backend_candidates() {
        let instance = wgpu::Instance::new(wgpu::InstanceDescriptor {
            backends,
            flags: mako_render::instance_flags(),
            ..wgpu::InstanceDescriptor::new_without_display_handle()
        });
        match pollster::block_on(Renderer::offscreen(&instance, size, atlas)) {
            Ok(renderer) => return Ok(renderer),
            Err(error) => last = format!("{backends:?}: {error}"),
        }
    }
    bail!("no graphics backend could start offscreen (last error: {last})")
}

struct Diff {
    differing: u64,
    total: u64,
    max: u8,
    mean: f64,
}

fn compare(expected: &Image, actual: &Image, tolerance: u8) -> Result<Diff> {
    if expected.width != actual.width || expected.height != actual.height {
        bail!(
            "size mismatch: reference is {}x{}, rendered is {}x{}",
            expected.width,
            expected.height,
            actual.width,
            actual.height
        );
    }
    let pixels = expected.width as usize * expected.height as usize;
    if expected.rgba.len() != pixels * 4 || actual.rgba.len() != pixels * 4 {
        bail!("image data does not match its size");
    }
    let mut differing = 0u64;
    let mut max = 0u8;
    let mut sum = 0u64;
    for (a, b) in expected
        .rgba
        .as_chunks::<4>()
        .0
        .iter()
        .zip(actual.rgba.as_chunks::<4>().0)
    {
        let mut delta = 0u8;
        for i in 0..4 {
            let d = a[i].abs_diff(b[i]);
            delta = delta.max(d);
            sum += u64::from(d);
        }
        max = max.max(delta);
        if delta > tolerance {
            differing += 1;
        }
    }
    Ok(Diff {
        differing,
        total: pixels as u64,
        max,
        mean: sum as f64 / (expected.rgba.len() as f64),
    })
}

fn diff_image(expected: &Image, actual: &Image, tolerance: u8) -> Image {
    let mut rgba = Vec::with_capacity(expected.rgba.len());
    for (a, b) in expected
        .rgba
        .as_chunks::<4>()
        .0
        .iter()
        .zip(actual.rgba.as_chunks::<4>().0)
    {
        let differs = (0..4).any(|i| a[i].abs_diff(b[i]) > tolerance);
        rgba.extend_from_slice(if differs {
            &[255, 0, 0, 255]
        } else {
            &[0, 0, 0, 255]
        });
    }
    Image {
        width: expected.width,
        height: expected.height,
        rgba,
    }
}

fn write_png(path: &Path, image: &Image) -> Result<()> {
    let png = encode_png(image)?;
    std::fs::write(path, png).with_context(|| format!("cannot write {}", path.display()))
}

pub fn run(settings: &Settings) -> Result<()> {
    let (world, positions) = scene();
    let old_meshes = meshes(&world, &positions, false);
    let greedy_meshes = meshes(&world, &positions, true);
    let old_quads: usize = old_meshes.iter().map(|(_, mesh)| mesh.quad_count()).sum();
    let greedy_quads: usize = greedy_meshes
        .iter()
        .map(|(_, mesh)| mesh.quad_count())
        .sum();

    let atlas = checker_atlas();
    let mut renderer = open_renderer(settings.size, &atlas)?;
    let camera = Camera::new(Vec3::new(0.5, 68.0, 40.0), 0.0, -0.32);

    let expected = if let Some(path) = &settings.reference {
        let bytes = std::fs::read(path)
            .with_context(|| format!("cannot read reference {}", path.display()))?;
        decode_png(&bytes).with_context(|| format!("cannot decode reference {}", path.display()))?
    } else {
        for (pos, mesh) in old_meshes {
            renderer.world_mut().update_section(pos, mesh);
        }
        renderer
            .capture(&camera)
            .context("cannot render the reference scene offscreen")?
    };

    for (pos, mesh) in greedy_meshes {
        renderer.world_mut().update_section(pos, mesh);
    }
    let actual = renderer
        .capture(&camera)
        .context("cannot render the greedy scene offscreen")?;
    if let Some(path) = &settings.save {
        write_png(path, &actual)?;
        println!(
            "saved {}x{} to {}",
            actual.width,
            actual.height,
            path.display()
        );
    }
    let diff = compare(&expected, &actual, settings.tolerance)?;
    if let Some(path) = &settings.diff {
        write_png(path, &diff_image(&expected, &actual, settings.tolerance))?;
        println!("saved diff image to {}", path.display());
    }
    println!(
        "scene: {} sections, {} quads old path, {} quads greedy",
        positions.len(),
        old_quads,
        greedy_quads
    );
    println!(
        "compare: {} of {} pixels differ over tolerance {} (max channel delta {}, mean {:.4})",
        diff.differing, diff.total, settings.tolerance, diff.max, diff.mean
    );
    if diff.differing > 0 {
        bail!(
            "{} of {} pixels differ (max channel delta {}, tolerance {})",
            diff.differing,
            diff.total,
            diff.max,
            settings.tolerance
        );
    }
    println!("images match");
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    fn image(width: u32, height: u32, pixel: [u8; 4]) -> Image {
        Image {
            width,
            height,
            rgba: pixel.repeat((width * height) as usize),
        }
    }

    #[test]
    fn compare_reports_zero_for_equal_images() {
        let a = image(2, 2, [10, 20, 30, 255]);
        let diff = compare(&a, &a, 0).unwrap();
        assert_eq!(
            (diff.differing, diff.total, diff.max, diff.mean),
            (0, 4, 0, 0.0)
        );
    }

    #[test]
    fn compare_counts_pixels_over_tolerance() {
        let a = image(2, 2, [10, 20, 30, 255]);
        let mut b = a.clone();
        let at = (1 * 2 + 1) * 4;
        b.rgba[at] = 13;
        let diff = compare(&a, &b, 0).unwrap();
        assert_eq!((diff.differing, diff.max), (1, 3));
        assert_eq!(compare(&a, &b, 3).unwrap().differing, 0);
        assert_eq!(compare(&a, &b, 2).unwrap().differing, 1);
    }

    #[test]
    fn compare_rejects_different_sizes() {
        let a = image(2, 2, [0, 0, 0, 255]);
        let b = image(3, 2, [0, 0, 0, 255]);
        assert!(compare(&a, &b, 0).is_err());
    }

    #[test]
    fn scene_meshes_with_tiled_merged_quads() {
        let (world, positions) = scene();
        let greedy = meshes(&world, &positions, true);
        let old = meshes(&world, &positions, false);
        let greedy_quads: usize = greedy.iter().map(|(_, mesh)| mesh.quad_count()).sum();
        let old_quads: usize = old.iter().map(|(_, mesh)| mesh.quad_count()).sum();
        assert!(greedy_quads < old_quads);
        assert!(
            greedy
                .iter()
                .any(|(_, mesh)| mesh.vertices.iter().any(|v| v.tiled()))
        );
        assert!(
            old.iter()
                .all(|(_, mesh)| mesh.vertices.iter().all(|v| !v.tiled()))
        );
    }
}
