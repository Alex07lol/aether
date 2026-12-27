//! Import local Fabric cape files. Only the renderer copy is resampled.
use crate::cosmetics::{self, CapeArt, Catalog, HdArt, ItemMeta, Source};
use image::{
    AnimationDecoder, ImageDecoder, ImageFormat, RgbaImage,
    imageops::{self, FilterType},
};
use sha2::{Digest, Sha256};
use std::{
    io::{Cursor, Read},
    path::{Path, PathBuf},
    sync::atomic::{AtomicBool, Ordering},
    time::Duration,
};

pub fn folder() -> Option<PathBuf> {
    std::env::var_os("AETHER_CAPE_DIR")
        .map(PathBuf::from)
        .or_else(|| mako_mods::config_dir().map(|dir| dir.join("capes")))
}
fn encode(image: &RgbaImage) -> Option<Vec<u8>> {
    let mut buf = Cursor::new(Vec::new());
    image.write_to(&mut buf, ImageFormat::Png).ok()?;
    Some(buf.into_inner())
}
fn dimensions(w: u32, h: u32, n: u32) -> bool {
    (16..=1024).contains(&w)
        && (8..=1024).contains(&h)
        && (1..=64).contains(&n)
        && w * h * n <= 4194304
}

fn decode(bytes: &[u8], name: &str) -> Option<(Vec<RgbaImage>, u64)> {
    let mut frames = Vec::new();
    if name.ends_with(".gif") {
        let decoder = image::codecs::gif::GifDecoder::new(Cursor::new(bytes)).ok()?;
        let (w, h) = decoder.dimensions();
        if !dimensions(w, h, 1) {
            return None;
        }
        let mut time = 0u64;
        for frame in decoder.into_frames() {
            if !dimensions(w, h, frames.len() as u32 + 1) {
                return None;
            }
            let frame = frame.ok()?;
            let (num, den) = frame.delay().numer_denom_ms();
            time += u64::from((num / den.max(1)).clamp(20, 655350));
            frames.push(frame.into_buffer());
        }
        let delay = time.checked_div(frames.len() as u64)?;
        return Some((frames, delay));
    }
    let (w, h) = image::ImageReader::with_format(Cursor::new(bytes), ImageFormat::Png)
        .into_dimensions()
        .ok()?;
    let height = if name.ends_with(".anim.png") {
        if w < 16 || w % 2 != 0 {
            return None;
        }
        w / 2
    } else {
        h
    };
    if height == 0 || h % height != 0 || !dimensions(w, height, h / height) {
        return None;
    }
    let strip = image::load_from_memory_with_format(bytes, ImageFormat::Png)
        .ok()?
        .into_rgba8();
    for y in (0..h).step_by(height as usize) {
        frames.push(imageops::crop_imm(&strip, 0, y, w, height).to_image());
    }
    Some((frames, 100))
}

fn load(path: &Path, order: i64) -> Option<(String, CapeArt)> {
    const MAX: u64 = 24 * 1024 * 1024;
    let meta = path.symlink_metadata().ok()?;
    if !meta.is_file() || meta.len() > MAX {
        return None;
    }
    let name = path.file_name()?.to_str()?;
    let lower = name.to_ascii_lowercase();
    if !lower.ends_with(".gif") && !lower.ends_with(".png") {
        return None;
    }
    let mut bytes = Vec::new();
    std::fs::File::open(path)
        .ok()?
        .take(MAX + 1)
        .read_to_end(&mut bytes)
        .ok()?;
    if bytes.len() as u64 > MAX {
        return None;
    }
    let (frames, delay) = decode(&bytes, &lower)?;
    let id = format!(
        "local_{}",
        Sha256::digest(&bytes)[..24]
            .iter()
            .map(|b| format!("{b:02x}"))
            .collect::<String>()
    );
    let first = frames.first()?;
    let panel = first.width() * 16 == first.height() * 10;
    let mut small = RgbaImage::new(64, 32);
    if panel {
        let face = imageops::resize(first, 10, 16, FilterType::Triangle);
        for x in [1, 12] {
            imageops::replace(&mut small, &face, x, 1);
        }
    } else {
        small = imageops::resize(first, 64, 32, FilterType::Triangle);
    }
    let (fw, fh) = mako_render::HD_CAPE_FRONT;
    let count = frames.len() as u32;
    let cols = (1..=16)
        .rev()
        .find(|c| count % c == 0 && count / c <= 16)
        .unwrap_or(16);
    let mut grid = RgbaImage::new(fw * cols, fh * count.div_ceil(cols));
    for i in 0..count.div_ceil(cols) * cols {
        let frame = &frames[i.min(count - 1) as usize];
        let (w, h) = frame.dimensions();
        let front = if panel {
            imageops::crop_imm(frame, 0, 0, w, h)
        } else {
            imageops::crop_imm(frame, w / 64, h / 32, w * 10 / 64, h / 2)
        };
        let face = imageops::resize(&*front, fw, fh, FilterType::Triangle);
        imageops::replace(
            &mut grid,
            &face,
            (fw * (i % cols)).into(),
            (fh * (i / cols)).into(),
        );
    }
    let label = &name[..name.len() - if lower.ends_with(".anim.png") { 9 } else { 4 }];
    Some((
        id.clone(),
        CapeArt {
            label: label.into(),
            hint: "Local cape".into(),
            locked: "".into(),
            about: "Local cape".into(),
            order,
            key: id.into(),
            png: encode(&small)?.into(),
            hd: Some(HdArt {
                frames: encode(&grid)?.into(),
                frame: Duration::from_millis(delay),
            }),
            meta: ItemMeta {
                source: Source::Free,
                ..Default::default()
            },
        },
    ))
}

pub fn refresh() {
    static BUSY: AtomicBool = AtomicBool::new(false);
    let Some(dir) = folder() else { return };
    if BUSY.swap(true, Ordering::AcqRel) {
        return;
    }
    std::thread::spawn(move || {
        let mut files: Vec<_> = dir
            .read_dir()
            .into_iter()
            .flatten()
            .flatten()
            .map(|e| e.path())
            .collect();
        files.sort_by_key(|p| {
            p.file_name()
                .unwrap_or_default()
                .to_string_lossy()
                .to_lowercase()
        });
        let mut catalog = Catalog::default();
        let mut bytes = 0;
        for (i, path) in files.iter().take(256).enumerate() {
            if let Some((id, art)) = load(path, 100 + i as i64) {
                if catalog.capes.iter().any(|(k, _)| *k == id) {
                    continue;
                }
                bytes += art.hd.as_ref().map_or(0, |a| a.frames.len());
                if bytes > 64 * 1024 * 1024 {
                    break;
                }
                catalog.capes.push((id, art));
            }
        }
        cosmetics::apply_catalog(catalog);
        BUSY.store(false, Ordering::Release);
    });
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn png_strip_and_limits() {
        let bytes = encode(&RgbaImage::new(64, 96)).unwrap();
        assert_eq!(decode(&bytes, "test.anim.png").unwrap().0.len(), 3);
        assert_eq!(decode(&bytes, "test.png").unwrap().0.len(), 1);
        assert!(decode(&bytes[..8], "bad.png").is_none());
        assert!(!dimensions(1024, 1024, 5));
        assert!(!dimensions(64, 32, 65));
    }
    #[test]
    fn animated_gif() {
        let mut out = Vec::new();
        {
            let mut encoder = image::codecs::gif::GifEncoder::new(&mut out);
            for _ in 0..2 {
                encoder
                    .encode_frame(image::Frame::new(RgbaImage::new(20, 32)))
                    .unwrap();
            }
        }
        let (frames, delay) = decode(&out, "test.gif").unwrap();
        assert_eq!((frames.len(), delay), (2, 20));
    }
}
