use std::collections::HashMap;
use std::io::Read;
use std::path::{Path, PathBuf};

use sha2::{Digest, Sha256};

use crate::pack::ResourcePack;
use crate::{BlockAtlas, DecodedBlocks, Image, UvRect, VersionJar};

pub const FORMAT_VERSION: u32 = 1;
const MAX_CACHE_BYTES: u64 = 256 * 1024 * 1024;
const MAX_DIM: u32 = 16384;
const MAX_STRING: usize = 4096;

/// The client cache folder (`MAKO_CACHE_DIR` overrides it).
pub fn cache_dir() -> Option<PathBuf> {
    if let Some(dir) = std::env::var_os("MAKO_CACHE_DIR").filter(|d| !d.is_empty()) {
        return Some(PathBuf::from(dir));
    }
    if cfg!(windows) {
        return std::env::var_os("LOCALAPPDATA").map(|p| PathBuf::from(p).join("aether-rust"));
    }
    let home = std::env::var_os("HOME").map(PathBuf::from);
    if cfg!(target_os = "macos") {
        return home.map(|h| h.join("Library/Caches/aether-rust"));
    }
    std::env::var_os("XDG_CACHE_HOME")
        .filter(|d| !d.is_empty())
        .map(PathBuf::from)
        .or_else(|| home.map(|h| h.join(".cache")))
        .map(|d| d.join("aether-rust"))
}

fn cache_path(kind: &str, key: &str) -> Option<PathBuf> {
    if !kind
        .bytes()
        .all(|b| b.is_ascii_lowercase() || b.is_ascii_digit() || b == b'-')
        || !key.bytes().all(|b| b.is_ascii_hexdigit())
    {
        return None;
    }
    Some(
        cache_dir()?
            .join("assets")
            .join(format!("{kind}-{key}.bin")),
    )
}

/// A key from the jar hash, the resource packs and a tag.
pub fn cache_key(jar_hash: &[u8; 32], packs: &[ResourcePack], tag: &str) -> String {
    let mut hash = Sha256::new();
    hash.update(jar_hash);
    hash.update(FORMAT_VERSION.to_le_bytes());
    hash.update(tag.as_bytes());
    for pack in packs {
        hash.update(pack.fingerprint());
    }
    let digest = hash.finalize();
    let mut out = String::with_capacity(64);
    for byte in digest {
        out.push_str(&format!("{byte:02x}"));
    }
    out
}

pub(crate) fn hash_file(path: &Path) -> std::io::Result<[u8; 32]> {
    let mut file = std::fs::File::open(path)?;
    let mut hash = Sha256::new();
    let mut buf = vec![0u8; 64 * 1024];
    loop {
        let read = file.read(&mut buf)?;
        if read == 0 {
            break;
        }
        hash.update(&buf[..read]);
    }
    let digest = hash.finalize();
    let mut out = [0u8; 32];
    out.copy_from_slice(&digest);
    Ok(out)
}

pub fn load<T>(
    kind: &str,
    key: &str,
    decode: impl FnOnce(&mut Reader<'_>) -> Option<T>,
) -> Option<T> {
    let path = cache_path(kind, key)?;
    let meta = std::fs::metadata(&path).ok()?;
    if !meta.is_file() || meta.len() == 0 || meta.len() > MAX_CACHE_BYTES {
        return None;
    }
    let data = std::fs::read(&path).ok()?;
    let mut reader = Reader::new(&data);
    if reader.u32()? != FORMAT_VERSION {
        return None;
    }
    let value = decode(&mut reader)?;
    reader.done().then_some(value)
}

pub fn store(kind: &str, key: &str, data: &[u8]) {
    let Some(path) = cache_path(kind, key) else {
        return;
    };
    if data.is_empty() || data.len() as u64 > MAX_CACHE_BYTES {
        return;
    }
    let Some(parent) = path.parent() else {
        return;
    };
    if std::fs::create_dir_all(parent).is_err() {
        return;
    }
    let temp = path.with_extension(format!("tmp{}", std::process::id()));
    if std::fs::write(&temp, data).is_err() {
        let _ = std::fs::remove_file(&temp);
        return;
    }
    if std::fs::rename(&temp, &path).is_err() {
        let _ = std::fs::remove_file(&temp);
    }
}

impl VersionJar {
    pub fn cache_key(&self, tag: &str) -> String {
        cache_key(&self.hash, &self.packs, tag)
    }

    pub fn jar_hash(&self) -> [u8; 32] {
        self.hash
    }

    /// The decoded block textures and their packed atlas, from the disk cache when the jar and
    /// packs match a saved copy.
    pub fn cached_block_atlas(&mut self, tag: &str) -> crate::Result<(DecodedBlocks, BlockAtlas)> {
        let key = self.cache_key(tag);
        if let Some(pair) = load("atlas", &key, decode_pair) {
            log::info!("block atlas loaded from the disk cache");
            return Ok(pair);
        }
        let decoded = self.decode_block_textures()?;
        let atlas = self.block_atlas_from(&decoded)?;
        let mut writer = Writer::new();
        writer.u32(FORMAT_VERSION);
        encode_decoded(&mut writer, &decoded);
        encode_atlas(&mut writer, &atlas);
        store("atlas", &key, &writer.finish());
        Ok((decoded, atlas))
    }

    /// The 1.21.11 block atlas (with the entity block tiles) from the disk cache when possible.
    pub fn cached_block_atlas_with_entities(&mut self, tag: &str) -> crate::Result<BlockAtlas> {
        let key = self.cache_key(tag);
        if let Some(atlas) = load("atlas", &key, decode_atlas) {
            log::info!("block atlas loaded from the disk cache");
            return Ok(atlas);
        }
        let atlas = self.block_atlas_with_entities()?;
        let mut writer = Writer::new();
        writer.u32(FORMAT_VERSION);
        encode_atlas(&mut writer, &atlas);
        store("atlas", &key, &writer.finish());
        Ok(atlas)
    }
}

fn decode_pair(reader: &mut Reader<'_>) -> Option<(DecodedBlocks, BlockAtlas)> {
    let decoded = decode_decoded(reader)?;
    let atlas = decode_atlas(reader)?;
    Some((decoded, atlas))
}

fn encode_image(writer: &mut Writer, image: &Image) {
    writer.u32(image.width);
    writer.u32(image.height);
    writer.bytes(&image.rgba);
}

fn decode_image(reader: &mut Reader<'_>) -> Option<Image> {
    let width = reader.u32()?;
    let height = reader.u32()?;
    if width == 0 || height == 0 || width > MAX_DIM || height > MAX_DIM {
        return None;
    }
    let len = (width as usize)
        .checked_mul(height as usize)?
        .checked_mul(4)?;
    let rgba = reader.take(len)?.to_vec();
    Some(Image {
        width,
        height,
        rgba,
    })
}

pub fn encode_atlas(writer: &mut Writer, atlas: &BlockAtlas) {
    encode_image(writer, &atlas.image);
    writer.count(atlas.tiles.len());
    let mut names: Vec<&String> = atlas.tiles.keys().collect();
    names.sort_unstable();
    for name in names {
        let rect = atlas.tiles[name];
        writer.str(name);
        writer.f32(rect.u0);
        writer.f32(rect.v0);
        writer.f32(rect.u1);
        writer.f32(rect.v1);
    }
}

pub fn decode_atlas(reader: &mut Reader<'_>) -> Option<BlockAtlas> {
    let image = decode_image(reader)?;
    let count = reader.count(1, 1_000_000)?;
    let mut tiles = HashMap::with_capacity(count);
    for _ in 0..count {
        let name = reader.string(MAX_STRING)?;
        let u0 = reader.f32()?;
        let v0 = reader.f32()?;
        let u1 = reader.f32()?;
        let v1 = reader.f32()?;
        if ![u0, v0, u1, v1].iter().all(|v| v.is_finite()) {
            return None;
        }
        tiles.insert(name, UvRect { u0, v0, u1, v1 });
    }
    Some(BlockAtlas { image, tiles })
}

fn decode_decoded(reader: &mut Reader<'_>) -> Option<DecodedBlocks> {
    let dir = match reader.u8()? {
        0 => crate::BLOCK_TEXTURE_DIRS[0],
        1 => crate::BLOCK_TEXTURE_DIRS[1],
        _ => return None,
    };
    let count = reader.count(16, 1_000_000)?;
    let mut tiles = Vec::with_capacity(count);
    for _ in 0..count {
        let name = reader.string(MAX_STRING)?;
        let image = decode_image(reader)?;
        tiles.push((name, image));
    }
    Some(DecodedBlocks { dir, tiles })
}

fn encode_decoded(writer: &mut Writer, decoded: &DecodedBlocks) {
    let dir = usize::from(decoded.dir == crate::BLOCK_TEXTURE_DIRS[1]);
    writer.u8(dir as u8);
    writer.count(decoded.tiles.len());
    for (name, image) in &decoded.tiles {
        writer.str(name);
        encode_image(writer, image);
    }
}

pub struct Writer {
    buf: Vec<u8>,
}

impl Writer {
    pub fn new() -> Self {
        Self { buf: Vec::new() }
    }

    pub fn u8(&mut self, value: u8) {
        self.buf.push(value);
    }

    pub fn u16(&mut self, value: u16) {
        self.buf.extend_from_slice(&value.to_le_bytes());
    }

    pub fn u32(&mut self, value: u32) {
        self.buf.extend_from_slice(&value.to_le_bytes());
    }

    pub fn i32(&mut self, value: i32) {
        self.buf.extend_from_slice(&value.to_le_bytes());
    }

    pub fn f32(&mut self, value: f32) {
        self.buf.extend_from_slice(&value.to_bits().to_le_bytes());
    }

    pub fn bool(&mut self, value: bool) {
        self.u8(u8::from(value));
    }

    pub fn bytes(&mut self, value: &[u8]) {
        self.buf.extend_from_slice(value);
    }

    pub fn count(&mut self, value: usize) {
        self.u32(value as u32);
    }

    pub fn str(&mut self, value: &str) {
        self.u32(value.len() as u32);
        self.bytes(value.as_bytes());
    }

    pub fn finish(self) -> Vec<u8> {
        self.buf
    }
}

impl Default for Writer {
    fn default() -> Self {
        Self::new()
    }
}

pub struct Reader<'a> {
    data: &'a [u8],
    at: usize,
}

impl<'a> Reader<'a> {
    pub fn new(data: &'a [u8]) -> Self {
        Self { data, at: 0 }
    }

    pub fn done(&self) -> bool {
        self.at == self.data.len()
    }

    fn take(&mut self, n: usize) -> Option<&'a [u8]> {
        let end = self.at.checked_add(n)?;
        let slice = self.data.get(self.at..end)?;
        self.at = end;
        Some(slice)
    }

    pub fn u8(&mut self) -> Option<u8> {
        Some(self.take(1)?[0])
    }

    pub fn u16(&mut self) -> Option<u16> {
        let b = self.take(2)?;
        Some(u16::from_le_bytes([b[0], b[1]]))
    }

    pub fn u32(&mut self) -> Option<u32> {
        let b = self.take(4)?;
        Some(u32::from_le_bytes([b[0], b[1], b[2], b[3]]))
    }

    pub fn i32(&mut self) -> Option<i32> {
        let b = self.take(4)?;
        Some(i32::from_le_bytes([b[0], b[1], b[2], b[3]]))
    }

    pub fn f32(&mut self) -> Option<f32> {
        Some(f32::from_bits(self.u32()?))
    }

    pub fn bool(&mut self) -> Option<bool> {
        match self.u8()? {
            0 => Some(false),
            1 => Some(true),
            _ => None,
        }
    }

    pub fn take_bytes(&mut self, n: usize) -> Option<&'a [u8]> {
        self.take(n)
    }

    /// A length that must fit `max` items of at least `min_bytes` each in the rest of the data.
    pub fn count(&mut self, min_bytes: usize, max: usize) -> Option<usize> {
        let count = usize::try_from(self.u32()?).ok()?;
        if count > max {
            return None;
        }
        let needed = count.checked_mul(min_bytes)?;
        (needed <= self.data.len().saturating_sub(self.at)).then_some(count)
    }

    pub fn string(&mut self, max: usize) -> Option<String> {
        let len = usize::try_from(self.u32()?).ok()?;
        if len > max {
            return None;
        }
        let bytes = self.take(len)?;
        String::from_utf8(bytes.to_vec()).ok()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn atlas() -> BlockAtlas {
        let mut tiles = HashMap::new();
        tiles.insert(
            "stone".to_string(),
            UvRect {
                u0: 0.0,
                v0: 0.0,
                u1: 0.5,
                v1: 0.5,
            },
        );
        BlockAtlas {
            image: Image {
                width: 2,
                height: 1,
                rgba: vec![1, 2, 3, 4, 5, 6, 7, 8],
            },
            tiles,
        }
    }

    #[test]
    fn atlas_round_trips_through_the_binary_format() {
        let atlas = atlas();
        let mut writer = Writer::new();
        writer.u32(FORMAT_VERSION);
        encode_atlas(&mut writer, &atlas);
        let data = writer.finish();
        let mut reader = Reader::new(&data);
        assert_eq!(reader.u32(), Some(FORMAT_VERSION));
        let back = decode_atlas(&mut reader).unwrap();
        assert!(reader.done());
        assert_eq!(back.image, atlas.image);
        assert_eq!(back.tiles.len(), 1);
        assert_eq!(back.tiles["stone"], atlas.tiles["stone"]);
    }

    #[test]
    fn malformed_cache_data_is_rejected() {
        assert!(decode_atlas(&mut Reader::new(&[0; 4])).is_none());
        let mut writer = Writer::new();
        writer.u32(100000);
        writer.u32(100000);
        assert!(decode_atlas(&mut Reader::new(&writer.finish())).is_none());
    }

    #[test]
    fn cache_keys_depend_on_the_jar_hash_and_tag() {
        let packs: Vec<ResourcePack> = Vec::new();
        let a = cache_key(&[1; 32], &packs, "atlas");
        let b = cache_key(&[2; 32], &packs, "atlas");
        let c = cache_key(&[1; 32], &packs, "models");
        assert_ne!(a, b);
        assert_ne!(a, c);
        assert_eq!(a.len(), 64);
    }
}
