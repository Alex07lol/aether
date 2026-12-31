use std::path::{Path, PathBuf};

const MAX_BYTES: u64 = 64 * 1024 * 1024;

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

fn cache_path(adapter_info: &wgpu::AdapterInfo) -> Option<PathBuf> {
    let key = wgpu::util::pipeline_cache_key(adapter_info)?;
    Some(cache_dir()?.join("pipelines").join(format!("{key}.bin")))
}

fn read_cache(path: &Path) -> Option<Vec<u8>> {
    let meta = std::fs::metadata(path).ok()?;
    if !meta.is_file() || meta.len() == 0 || meta.len() > MAX_BYTES {
        return None;
    }
    std::fs::read(path).ok()
}

#[allow(unsafe_code)]
fn create(device: &wgpu::Device, data: Option<&[u8]>) -> wgpu::PipelineCache {
    // SAFETY: `data` comes from `PipelineCache::get_data` of wgpu itself (our own cache file),
    // and wgpu validates its header and adapter key before the driver sees it.
    unsafe {
        device.create_pipeline_cache(&wgpu::PipelineCacheDescriptor {
            label: Some("mako"),
            data,
            fallback: true,
        })
    }
}

/// Opens the cache for this adapter when the backend supports it (Vulkan only).
pub fn open(
    device: &wgpu::Device,
    adapter_info: &wgpu::AdapterInfo,
) -> Option<(wgpu::PipelineCache, PathBuf)> {
    if !device.features().contains(wgpu::Features::PIPELINE_CACHE) {
        return None;
    }
    let path = cache_path(adapter_info)?;
    let data = read_cache(&path);
    let loaded = data.is_some();
    let cache = create(device, data.as_deref());
    log::info!(
        "pipeline cache {} ({})",
        if loaded { "loaded" } else { "empty" },
        path.display()
    );
    Some((cache, path))
}

pub fn save(cache: &wgpu::PipelineCache, path: &Path) {
    let Some(data) = cache.get_data() else {
        return;
    };
    if data.is_empty() || data.len() as u64 > MAX_BYTES {
        return;
    }
    let Some(parent) = path.parent() else {
        return;
    };
    if std::fs::create_dir_all(parent).is_err() {
        return;
    }
    let temp = path.with_extension(format!("tmp{}", std::process::id()));
    if std::fs::write(&temp, &data).is_err() {
        let _ = std::fs::remove_file(&temp);
        return;
    }
    if std::fs::rename(&temp, path).is_err() {
        let _ = std::fs::remove_file(&temp);
        return;
    }
    log::info!("pipeline cache saved ({} bytes)", data.len());
}

#[cfg(test)]
mod tests {
    use super::*;

    fn temp(name: &str) -> PathBuf {
        std::env::temp_dir().join(format!("mako-pipeline-{}-{name}", std::process::id()))
    }

    #[test]
    fn read_cache_skips_missing_empty_and_too_large_files() {
        let missing = temp("missing");
        assert!(read_cache(&missing).is_none());
        let empty = temp("empty");
        std::fs::write(&empty, b"").unwrap_or_else(|err| panic!("{err}"));
        assert!(read_cache(&empty).is_none());
        let big = temp("big");
        let file = std::fs::File::create(&big).unwrap_or_else(|err| panic!("{err}"));
        let _ = file.set_len(MAX_BYTES + 1);
        assert!(read_cache(&big).is_none());
        let ok = temp("ok");
        std::fs::write(&ok, b"data").unwrap_or_else(|err| panic!("{err}"));
        assert_eq!(read_cache(&ok).as_deref(), Some(&b"data"[..]));
        let _ = std::fs::remove_file(&empty);
        let _ = std::fs::remove_file(&big);
        let _ = std::fs::remove_file(&ok);
    }
}
