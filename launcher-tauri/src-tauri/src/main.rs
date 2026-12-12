#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

use flate2::{read::GzDecoder, write::GzEncoder, Compression};
use serde::{Deserialize, Serialize};
use std::{
    collections::HashSet,
    env, fs,
    io::{Read, Write},
    path::{Path, PathBuf},
    process::{Child, Command, Stdio},
    sync::Mutex,
};
use tauri::{AppHandle, Manager, State};

const CLIENT_VERSION: &str = "2.1.0";

#[derive(Default)]
struct AppState {
    game_dir: PathBuf,
    child: Mutex<Option<Child>>,
}

#[derive(Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
struct LauncherSettings {
    version_id: String,
    renderer: String,
    java_path: String,
    heap_mb: u32,
    width: u32,
    height: u32,
    username: String,
    safe_mode: bool,
    extra_jvm_args: String,
}

impl Default for LauncherSettings {
    fn default() -> Self {
        Self {
            version_id: "1.8.9-fabric".into(),
            renderer: "opengl".into(),
            java_path: String::new(),
            heap_mb: 2048,
            width: 854,
            height: 480,
            username: "Player".into(),
            safe_mode: false,
            extra_jvm_args: String::new(),
        }
    }
}

#[derive(Clone, Serialize)]
#[serde(rename_all = "camelCase")]
struct JavaRuntime {
    label: String,
    path: String,
    major: u32,
}

#[derive(Clone, Serialize)]
#[serde(rename_all = "camelCase")]
struct GameVersion {
    id: String,
    label: String,
    installed: bool,
}

#[derive(Clone, Serialize)]
#[serde(rename_all = "camelCase")]
struct ServerEntry {
    name: String,
    host: String,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct LauncherState {
    client_version: String,
    game_dir: String,
    settings: LauncherSettings,
    runtimes: Vec<JavaRuntime>,
    selected_java_label: String,
    versions: Vec<GameVersion>,
    servers: Vec<ServerEntry>,
    mod_count: usize,
    install_problems: Vec<String>,
    game_running: bool,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct VerifyResult {
    problems: Vec<String>,
    mod_count: usize,
}

fn main() {
    tauri::Builder::default()
        .setup(|app| {
            let game_dir = resolve_game_dir(app.handle());
            app.manage(AppState {
                game_dir,
                child: Mutex::new(None),
            });
            Ok(())
        })
        .invoke_handler(tauri::generate_handler![
            get_launcher_state,
            save_settings,
            launch_game,
            game_status,
            stop_game,
            sync_servers,
            add_server,
            verify_install
        ])
        .run(tauri::generate_context!())
        .expect("Aether Launcher failed to start");
}

fn resolve_game_dir(app: &AppHandle) -> PathBuf {
    if let Some(path) = env::var_os("AETHER_GAME_DIR") {
        let candidate = PathBuf::from(path);
        if candidate.exists() {
            return candidate;
        }
    }
    let mut candidates = Vec::new();
    if let Ok(resource) = app.path().resource_dir() {
        candidates.push(resource.clone());
        candidates.push(resource.join("AetherClient"));
        if let Some(parent) = resource.parent() {
            candidates.push(parent.join("AetherClient"));
        }
    }
    if let Ok(current) = env::current_dir() {
        let mut ancestor = Some(current);
        for _ in 0..6 {
            if let Some(path) = ancestor {
                candidates.push(path.join("dist").join("AetherClient"));
                candidates.push(path.clone());
                ancestor = path.parent().map(Path::to_path_buf);
            }
        }
    }
    if let Ok(exe) = env::current_exe() {
        let mut ancestor = exe.parent().map(Path::to_path_buf);
        for _ in 0..6 {
            if let Some(path) = ancestor {
                candidates.push(path.join("dist").join("AetherClient"));
                candidates.push(path.clone());
                ancestor = path.parent().map(Path::to_path_buf);
            }
        }
    }
    candidates
        .into_iter()
        .find(|path| path.join("lib").is_dir() && path.join("assets").is_dir())
        .unwrap_or_else(|| env::current_dir().unwrap_or_else(|_| PathBuf::from(".")))
}

fn settings_path(game_dir: &Path) -> PathBuf {
    game_dir.join("aether-launcher.json")
}

fn load_settings(game_dir: &Path) -> LauncherSettings {
    let path = settings_path(game_dir);
    let mut settings = fs::read_to_string(path)
        .ok()
        .and_then(|text| serde_json::from_str::<LauncherSettings>(&text).ok())
        .unwrap_or_default();
    settings.heap_mb = settings.heap_mb.clamp(1024, 16384);
    settings.width = settings.width.clamp(640, 7680);
    settings.height = settings.height.clamp(480, 4320);
    settings.username = clean_username(&settings.username);
    settings.renderer = if settings.renderer == "vulkan" {
        "vulkan"
    } else {
        "opengl"
    }
    .into();
    settings.version_id = "1.8.9-fabric".into();
    settings
}

fn save_settings_file(game_dir: &Path, settings: &LauncherSettings) -> Result<(), String> {
    fs::create_dir_all(game_dir).map_err(|e| e.to_string())?;
    let path = settings_path(game_dir);
    let data = serde_json::to_vec_pretty(settings).map_err(|e| e.to_string())?;
    fs::write(path, data).map_err(|e| e.to_string())
}

fn clean_username(value: &str) -> String {
    let filtered: String = value
        .chars()
        .filter(|c| c.is_ascii_alphanumeric() || *c == '_')
        .take(16)
        .collect();
    if filtered.is_empty() {
        "Player".into()
    } else {
        filtered
    }
}

fn java_path(path: &Path) -> String {
    let value = path.to_string_lossy();
    if cfg!(windows) {
        if let Some(unc) = value.strip_prefix(r"\\?\UNC\") {
            return format!(r"\\{unc}");
        }
        if let Some(local) = value.strip_prefix(r"\\?\") {
            return local.into();
        }
    }
    value.into_owned()
}

#[tauri::command]
fn get_launcher_state(state: State<'_, AppState>) -> Result<LauncherState, String> {
    let game_dir = &state.game_dir;
    let mut settings = load_settings(game_dir);
    let runtimes = detect_java();
    if settings.java_path.is_empty() {
        settings.java_path = runtimes
            .iter()
            .find(|runtime| runtime.major == 17)
            .or_else(|| runtimes.iter().find(|runtime| runtime.major >= 17))
            .map(|runtime| runtime.path.clone())
            .unwrap_or_default();
    }
    let selected_java_label = runtimes
        .iter()
        .find(|runtime| runtime.path == settings.java_path)
        .map(|runtime| runtime.label.clone())
        .unwrap_or_default();
    let servers = read_servers(&game_dir.join("servers.dat")).unwrap_or_default();
    let problems = install_problems(game_dir);
    let game_running = {
        let mut child_guard = state
            .child
            .lock()
            .map_err(|_| "game process lock was poisoned")?;
        child_is_running(&mut child_guard)?
    };
    Ok(LauncherState {
        client_version: CLIENT_VERSION.into(),
        game_dir: game_dir.display().to_string(),
        settings,
        runtimes,
        selected_java_label,
        versions: vec![GameVersion {
            id: "1.8.9-fabric".into(),
            label: "Minecraft 1.8.9 · Fabric".into(),
            installed: true,
        }],
        servers,
        mod_count: jar_count(&game_dir.join("mods")),
        install_problems: problems,
        game_running,
    })
}

#[tauri::command]
fn save_settings(state: State<'_, AppState>, mut settings: LauncherSettings) -> Result<(), String> {
    settings.heap_mb = settings.heap_mb.clamp(1024, 16384);
    settings.width = settings.width.clamp(640, 7680);
    settings.height = settings.height.clamp(480, 4320);
    settings.username = clean_username(&settings.username);
    settings.version_id = "1.8.9-fabric".into();
    settings.renderer = if settings.renderer == "vulkan" {
        "vulkan"
    } else {
        "opengl"
    }
    .into();
    save_settings_file(&state.game_dir, &settings)
}

#[tauri::command]
fn launch_game(
    state: State<'_, AppState>,
    mut settings: LauncherSettings,
    version_id: String,
    server_host: Option<String>,
) -> Result<(), String> {
    if version_id != "1.8.9-fabric" {
        return Err("That game version is not installed yet.".into());
    }
    settings.username = clean_username(&settings.username);
    settings.renderer = if settings.renderer == "vulkan" {
        "vulkan"
    } else {
        "opengl"
    }
    .into();
    let problems = install_problems(&state.game_dir);
    if !problems.is_empty() {
        return Err(problems.join("\n"));
    }
    let runtimes = detect_java();
    let runtime = runtimes
        .iter()
        .find(|item| item.path == settings.java_path)
        .or_else(|| runtimes.iter().find(|item| item.major == 17))
        .or_else(|| runtimes.iter().find(|item| item.major >= 17))
        .ok_or("Install Java 17 or newer to launch the Fabric client.")?;
    let minimum_java = if settings.renderer == "vulkan" {
        25
    } else {
        17
    };
    if runtime.major < minimum_java {
        return Err(format!(
            "{} requires Java {} or newer.",
            settings.renderer, minimum_java
        ));
    }
    let mut child_guard = state
        .child
        .lock()
        .map_err(|_| "game process lock was poisoned")?;
    if child_is_running(&mut child_guard)? {
        return Err("Minecraft is already running.".into());
    }
    clear_incomplete_remaps(&state.game_dir);
    select_renderer(&state.game_dir, &settings.renderer)?;
    save_settings_file(&state.game_dir, &settings)?;
    let game_dir = &state.game_dir;
    let mut command = Command::new(&runtime.path);
    command
        .current_dir(game_dir)
        .arg(format!("-Xms{}M", settings.heap_mb.min(1024).max(256)))
        .arg(format!("-Xmx{}M", settings.heap_mb));
    if cfg!(windows) {
        command.arg("--enable-native-access=ALL-UNNAMED");
    }
    command
        .arg(format!(
            "-Djava.library.path={}",
            java_path(&game_dir.join("natives"))
        ))
        .arg("-DFabricMcEmu=net.minecraft.client.main.Main")
        .arg(format!("-Daether.renderer={}", settings.renderer));
    if settings.safe_mode {
        command.arg("-Daether.safeMode=true");
    }
    for argument in split_args(&settings.extra_jvm_args) {
        command.arg(argument);
    }
    command
        .arg("-cp")
        .arg(format!(
            "{}{}*",
            java_path(&game_dir.join("lib")),
            std::path::MAIN_SEPARATOR
        ))
        .arg("net.fabricmc.loader.impl.launch.knot.KnotClient")
        .arg("--gameDir")
        .arg(java_path(game_dir))
        .arg("--assetsDir")
        .arg(java_path(&game_dir.join("assets")))
        .arg("--assetIndex")
        .arg("1.8")
        .arg("--username")
        .arg(&settings.username)
        .arg("--uuid")
        .arg(offline_uuid(&settings.username))
        .arg("--accessToken")
        .arg("0")
        .arg("--version")
        .arg("1.8.9")
        .arg("--width")
        .arg(settings.width.to_string())
        .arg("--height")
        .arg(settings.height.to_string());
    if let Some(host) = server_host.filter(|value| !value.trim().is_empty()) {
        command.arg("--server").arg(host.trim());
    }
    let logs = game_dir.join("logs");
    fs::create_dir_all(&logs).map_err(|e| e.to_string())?;
    let output = fs::File::create(logs.join("aether-game.log")).map_err(|e| e.to_string())?;
    let error = output.try_clone().map_err(|e| e.to_string())?;
    command
        .stdout(Stdio::from(output))
        .stderr(Stdio::from(error));
    let child = command
        .spawn()
        .map_err(|e| format!("Could not start Java: {e}"))?;
    *child_guard = Some(child);
    Ok(())
}

fn child_is_running(child_guard: &mut Option<Child>) -> Result<bool, String> {
    let Some(child) = child_guard.as_mut() else {
        return Ok(false);
    };
    if child
        .try_wait()
        .map_err(|error| error.to_string())?
        .is_some()
    {
        *child_guard = None;
        return Ok(false);
    }
    Ok(true)
}

fn clear_incomplete_remaps(game_dir: &Path) {
    let root = game_dir.join(".fabric").join("remappedJars");
    let Ok(versions) = fs::read_dir(root) else {
        return;
    };
    for version in versions.flatten() {
        let Ok(files) = fs::read_dir(version.path()) else {
            continue;
        };
        for file in files.flatten() {
            if file.file_name().to_string_lossy().ends_with(".jar.tmp") {
                let _ = fs::remove_file(file.path());
            }
        }
    }
}

#[tauri::command]
fn game_status(state: State<'_, AppState>) -> Result<bool, String> {
    let mut child_guard = state
        .child
        .lock()
        .map_err(|_| "game process lock was poisoned")?;
    child_is_running(&mut child_guard)
}

#[tauri::command]
fn stop_game(state: State<'_, AppState>) -> Result<bool, String> {
    let mut child_guard = state
        .child
        .lock()
        .map_err(|_| "game process lock was poisoned")?;
    if !child_is_running(&mut child_guard)? {
        return Ok(false);
    }
    let child = child_guard.as_mut().expect("running child must exist");
    if let Err(error) = child.kill() {
        if child_is_running(&mut child_guard)? {
            return Err(format!("Could not stop Minecraft: {error}"));
        }
        return Ok(false);
    }
    child.wait().map_err(|error| error.to_string())?;
    clear_incomplete_remaps(&state.game_dir);
    *child_guard = None;
    Ok(true)
}

#[tauri::command]
fn sync_servers(state: State<'_, AppState>) -> Result<Vec<ServerEntry>, String> {
    read_servers(&state.game_dir.join("servers.dat"))
}

#[tauri::command]
fn add_server(
    state: State<'_, AppState>,
    name: String,
    host: String,
) -> Result<Vec<ServerEntry>, String> {
    let name = name.trim();
    let host = host.trim();
    if name.is_empty()
        || host.is_empty()
        || name.len() > 64
        || host.len() > 255
        || host.chars().any(|c| c.is_control() || c.is_whitespace())
        || name.chars().any(char::is_control)
    {
        return Err("Enter a valid server name and address.".into());
    }
    let path = state.game_dir.join("servers.dat");
    let mut servers = read_servers(&path)?;
    if servers
        .iter()
        .any(|server| server.host.eq_ignore_ascii_case(host))
    {
        return Err("That server is already in the in-game list.".into());
    }
    servers.push(ServerEntry {
        name: name.into(),
        host: host.into(),
    });
    write_servers(&path, &servers)?;
    Ok(servers)
}

#[tauri::command]
fn verify_install(state: State<'_, AppState>) -> VerifyResult {
    VerifyResult {
        problems: install_problems(&state.game_dir),
        mod_count: jar_count(&state.game_dir.join("mods")),
    }
}

fn install_problems(dir: &Path) -> Vec<String> {
    let mut problems = Vec::new();
    if !dir.join("lib").is_dir() {
        problems.push("Game lib directory is missing.".into());
    }
    if !dir
        .join("assets")
        .join("indexes")
        .join("1.8.json")
        .is_file()
    {
        problems.push("Minecraft 1.8 assets index is missing.".into());
    }
    if !dir.join("natives").is_dir() {
        problems.push("LWJGL native libraries are missing.".into());
    }
    if !dir.join("lib").is_dir()
        || !fs::read_dir(dir.join("lib"))
            .ok()
            .into_iter()
            .flatten()
            .flatten()
            .any(|entry| {
                entry
                    .file_name()
                    .to_string_lossy()
                    .starts_with("fabric-loader")
            })
    {
        problems.push("Fabric Loader libraries are missing.".into());
    }
    if !dir.join("mods").is_dir()
        || !fs::read_dir(dir.join("mods"))
            .ok()
            .into_iter()
            .flatten()
            .flatten()
            .any(|entry| {
                entry
                    .file_name()
                    .to_string_lossy()
                    .starts_with("aether-fabric")
            })
    {
        problems.push("Aether Fabric mod is missing from mods/.".into());
    }
    problems
}

fn jar_count(dir: &Path) -> usize {
    fs::read_dir(dir)
        .ok()
        .into_iter()
        .flatten()
        .flatten()
        .filter(|entry| {
            entry
                .path()
                .extension()
                .map(|ext| ext.eq_ignore_ascii_case("jar"))
                .unwrap_or(false)
        })
        .count()
}

fn select_renderer(game_dir: &Path, renderer: &str) -> Result<(), String> {
    let enabled = game_dir.join("mods");
    let disabled = game_dir.join("mods-disabled");
    fs::create_dir_all(&enabled).map_err(|e| e.to_string())?;
    fs::create_dir_all(&disabled).map_err(|e| e.to_string())?;
    let mut active = jars_matching(&enabled, "astatine-");
    let mut parked = jars_matching(&disabled, "astatine-");
    if active.len() > 1 || parked.len() > 1 || (!active.is_empty() && !parked.is_empty()) {
        return Err("Multiple Astatine renderer jars are installed; repair the installation before switching.".into());
    }
    if renderer == "vulkan" && active.is_empty() && parked.is_empty() {
        return Err("Vulkan renderer files are not installed in this client.".into());
    }
    if renderer == "vulkan" {
        if let Some(source) = parked.pop() {
            let destination = enabled.join(source.file_name().unwrap_or_default());
            fs::rename(source, destination).map_err(|e| e.to_string())?;
        }
    } else if let Some(source) = active.pop() {
        let destination = disabled.join(source.file_name().unwrap_or_default());
        fs::rename(source, destination).map_err(|e| e.to_string())?;
    }
    Ok(())
}

fn jars_matching(dir: &Path, prefix: &str) -> Vec<PathBuf> {
    fs::read_dir(dir)
        .ok()
        .into_iter()
        .flatten()
        .flatten()
        .map(|entry| entry.path())
        .filter(|path| {
            path.extension()
                .map(|ext| ext.eq_ignore_ascii_case("jar"))
                .unwrap_or(false)
                && path
                    .file_name()
                    .unwrap_or_default()
                    .to_string_lossy()
                    .to_lowercase()
                    .starts_with(prefix)
        })
        .collect()
}

fn split_args(raw: &str) -> Vec<String> {
    let mut values = Vec::new();
    let mut current = String::new();
    let mut quote = None;
    for ch in raw.chars() {
        match (quote, ch) {
            (Some(q), c) if q == c => quote = None,
            (None, '"' | '\'') => quote = Some(ch),
            (None, c) if c.is_whitespace() => {
                if !current.is_empty() {
                    values.push(std::mem::take(&mut current));
                }
            }
            _ => current.push(ch),
        }
    }
    if !current.is_empty() {
        values.push(current);
    }
    values
}

fn detect_java() -> Vec<JavaRuntime> {
    let mut candidates = Vec::<PathBuf>::new();
    if let Some(home) = env::var_os("JAVA_HOME") {
        candidates.push(PathBuf::from(home));
    }
    if let Some(path) = env::var_os("AETHER_JAVA") {
        candidates.push(PathBuf::from(path));
    }
    if let Some(paths) = env::var_os("PATH") {
        for path in env::split_paths(&paths) {
            candidates.push(path.parent().unwrap_or(&path).to_path_buf());
        }
    }
    if cfg!(windows) {
        for root in [
            r"C:\Program Files\Eclipse Adoptium",
            r"C:\Program Files\Microsoft",
            r"C:\Program Files\Java",
        ] {
            if let Ok(entries) = fs::read_dir(root) {
                candidates.extend(entries.flatten().map(|entry| entry.path()));
            }
        }
    } else if cfg!(target_os = "macos") {
        candidates.push(PathBuf::from("/Library/Java/JavaVirtualMachines"));
    } else {
        candidates.push(PathBuf::from("/usr/lib/jvm"));
    }
    let mut seen = HashSet::new();
    let mut runtimes = Vec::new();
    for mut home in candidates {
        if home.is_file() {
            home = home
                .parent()
                .and_then(Path::parent)
                .unwrap_or(&home)
                .to_path_buf();
        }
        if home.file_name().map(|name| name == "bin").unwrap_or(false) {
            if let Some(parent) = home.parent() {
                home = parent.to_path_buf();
            }
        }
        let normalized = fs::canonicalize(&home).unwrap_or(home.clone());
        if !seen.insert(normalized.clone()) {
            continue;
        }
        let release = match fs::read_to_string(normalized.join("release")) {
            Ok(text) => text,
            Err(_) => continue,
        };
        let version = release
            .lines()
            .find_map(|line| line.strip_prefix("JAVA_VERSION="))
            .unwrap_or("")
            .trim_matches('"');
        let arch = release
            .lines()
            .find_map(|line| line.strip_prefix("OS_ARCH="))
            .unwrap_or("")
            .trim_matches('"');
        let major = version
            .split(['.', '_', '+', '-'])
            .next()
            .and_then(|s| s.parse::<u32>().ok())
            .unwrap_or(0);
        let exe = normalized
            .join("bin")
            .join(if cfg!(windows) { "java.exe" } else { "java" });
        if major < 17 || !exe.is_file() {
            continue;
        }
        runtimes.push(JavaRuntime {
            label: format!("Java {major} · {version} · {arch}"),
            path: exe.display().to_string(),
            major,
        });
    }
    runtimes.sort_by(|a, b| a.major.cmp(&b.major).then(a.label.cmp(&b.label)));
    runtimes
}

fn read_servers(path: &Path) -> Result<Vec<ServerEntry>, String> {
    if !path.is_file() {
        return Ok(Vec::new());
    }
    let compressed = fs::read(path).map_err(|e| e.to_string())?;
    let mut decoder = GzDecoder::new(compressed.as_slice());
    let mut bytes = Vec::new();
    decoder
        .read_to_end(&mut bytes)
        .map_err(|e| format!("Invalid servers.dat gzip data: {e}"))?;
    let mut cursor = NbtCursor {
        bytes: &bytes,
        pos: 0,
    };
    if cursor.byte()? != 10 {
        return Err("servers.dat root is not an NBT compound.".into());
    }
    cursor.string()?;
    loop {
        let tag = cursor.byte()?;
        if tag == 0 {
            break;
        }
        let key = cursor.string()?;
        if key == "servers" && tag == 9 {
            let element = cursor.byte()?;
            let count = cursor.int()? as usize;
            if count > 1000 {
                return Err("servers.dat list is unexpectedly large.".into());
            }
            if element != 10 {
                return Err("servers.dat list has an unsupported format.".into());
            }
            let mut servers = Vec::new();
            for _ in 0..count {
                let mut name = String::new();
                let mut host = String::new();
                loop {
                    let field = cursor.byte()?;
                    if field == 0 {
                        break;
                    }
                    let field_name = cursor.string()?;
                    if field == 8 {
                        let value = cursor.string()?;
                        if field_name == "name" {
                            name = value;
                        } else if field_name == "ip" {
                            host = value;
                        }
                    } else {
                        cursor.skip(field)?;
                    }
                }
                if !host.trim().is_empty() {
                    if name.trim().is_empty() {
                        name = host.clone();
                    }
                    servers.push(ServerEntry { name, host });
                }
            }
            return Ok(servers);
        }
        cursor.skip(tag)?;
    }
    Ok(Vec::new())
}

fn write_servers(path: &Path, servers: &[ServerEntry]) -> Result<(), String> {
    let mut nbt = Vec::new();
    nbt.push(10);
    nbt_string(&mut nbt, "");
    nbt.push(9);
    nbt_string(&mut nbt, "servers");
    nbt.push(10);
    nbt.extend_from_slice(&(servers.len() as i32).to_be_bytes());
    for server in servers {
        for (name, value) in [
            ("name", server.name.as_str()),
            ("ip", server.host.as_str()),
            ("icon", ""),
        ] {
            nbt.push(8);
            nbt_string(&mut nbt, name);
            nbt_string(&mut nbt, value);
        }
        nbt.push(1);
        nbt_string(&mut nbt, "acceptTextures");
        nbt.push(0);
        nbt.push(0);
    }
    nbt.push(0);
    let mut encoder = GzEncoder::new(Vec::new(), Compression::default());
    encoder.write_all(&nbt).map_err(|e| e.to_string())?;
    let compressed = encoder.finish().map_err(|e| e.to_string())?;
    if let Some(parent) = path.parent() {
        fs::create_dir_all(parent).map_err(|e| e.to_string())?;
    }
    fs::write(path, compressed).map_err(|e| e.to_string())
}

fn nbt_string(buffer: &mut Vec<u8>, value: &str) {
    let bytes = value.as_bytes();
    buffer.extend_from_slice(&(bytes.len().min(u16::MAX as usize) as u16).to_be_bytes());
    buffer.extend_from_slice(&bytes[..bytes.len().min(u16::MAX as usize)]);
}

struct NbtCursor<'a> {
    bytes: &'a [u8],
    pos: usize,
}
impl<'a> NbtCursor<'a> {
    fn take(&mut self, count: usize) -> Result<&'a [u8], String> {
        let end = self
            .pos
            .checked_add(count)
            .filter(|end| *end <= self.bytes.len())
            .ok_or("Truncated NBT data.")?;
        let out = &self.bytes[self.pos..end];
        self.pos = end;
        Ok(out)
    }
    fn byte(&mut self) -> Result<u8, String> {
        Ok(self.take(1)?[0])
    }
    fn short(&mut self) -> Result<u16, String> {
        Ok(u16::from_be_bytes(self.take(2)?.try_into().unwrap()))
    }
    fn int(&mut self) -> Result<i32, String> {
        Ok(i32::from_be_bytes(self.take(4)?.try_into().unwrap()))
    }
    fn string(&mut self) -> Result<String, String> {
        let n = self.short()? as usize;
        String::from_utf8(self.take(n)?.to_vec()).map_err(|e| e.to_string())
    }
    fn skip(&mut self, tag: u8) -> Result<(), String> {
        match tag {
            1 => {
                self.take(1)?;
            }
            2 => {
                self.take(2)?;
            }
            3 | 5 => {
                self.take(4)?;
            }
            4 | 6 => {
                self.take(8)?;
            }
            7 => {
                let n = self.int()?;
                if n < 0 || n > 16_000_000 {
                    return Err("Invalid NBT byte array size.".into());
                }
                self.take(n as usize)?;
            }
            8 => {
                self.string()?;
            }
            9 => {
                let ty = self.byte()?;
                let n = self.int()?;
                if n < 0 || n > 1_000_000 {
                    return Err("Invalid NBT list size.".into());
                }
                for _ in 0..n {
                    self.skip(ty)?;
                }
            }
            10 => loop {
                let ty = self.byte()?;
                if ty == 0 {
                    break;
                }
                self.string()?;
                self.skip(ty)?;
            },
            11 => {
                let n = self.int()?;
                if n < 0 || n > 4_000_000 {
                    return Err("Invalid NBT int array size.".into());
                }
                self.take(n as usize * 4)?;
            }
            12 => {
                let n = self.int()?;
                if n < 0 || n > 2_000_000 {
                    return Err("Invalid NBT long array size.".into());
                }
                self.take(n as usize * 8)?;
            }
            _ => return Err(format!("Unsupported NBT tag type {tag}.")),
        }
        Ok(())
    }
}

fn offline_uuid(name: &str) -> String {
    let mut bytes = format!("OfflinePlayer:{}", clean_username(name)).into_bytes();
    let bit_len = (bytes.len() as u64) * 8;
    bytes.push(0x80);
    while bytes.len() % 64 != 56 {
        bytes.push(0);
    }
    bytes.extend_from_slice(&bit_len.to_le_bytes());
    let shifts: [u32; 64] = [
        7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22, 5, 9, 14, 20, 5, 9, 14, 20, 5,
        9, 14, 20, 5, 9, 14, 20, 4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23, 6, 10,
        15, 21, 6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21,
    ];
    let mut digest = [0x67452301u32, 0xefcdab89, 0x98badcfe, 0x10325476];
    for chunk in bytes.chunks_exact(64) {
        let mut words = [0u32; 16];
        for (i, word) in words.iter_mut().enumerate() {
            *word = u32::from_le_bytes(chunk[i * 4..i * 4 + 4].try_into().unwrap());
        }
        let (mut a, mut b, mut c, mut d) = (digest[0], digest[1], digest[2], digest[3]);
        for i in 0..64 {
            let (f, g) = match i {
                0..=15 => ((b & c) | (!b & d), i),
                16..=31 => ((d & b) | (!d & c), (5 * i + 1) % 16),
                32..=47 => (b ^ c ^ d, (3 * i + 5) % 16),
                _ => (c ^ (b | !d), (7 * i) % 16),
            };
            let k = ((f64::sin((i + 1) as f64).abs() * 4_294_967_296.0) as u64) as u32;
            let next = a.wrapping_add(f).wrapping_add(k).wrapping_add(words[g]);
            let next = b.wrapping_add(next.rotate_left(shifts[i]));
            (a, b, c, d) = (d, next, b, c);
        }
        digest[0] = digest[0].wrapping_add(a);
        digest[1] = digest[1].wrapping_add(b);
        digest[2] = digest[2].wrapping_add(c);
        digest[3] = digest[3].wrapping_add(d);
    }
    let mut raw = Vec::new();
    for word in digest {
        raw.extend_from_slice(&word.to_le_bytes());
    }
    raw[6] = (raw[6] & 0x0f) | 0x30;
    raw[8] = (raw[8] & 0x3f) | 0x80;
    let hex = raw
        .iter()
        .map(|byte| format!("{byte:02x}"))
        .collect::<String>();
    format!(
        "{}-{}-{}-{}-{}",
        &hex[0..8],
        &hex[8..12],
        &hex[12..16],
        &hex[16..20],
        &hex[20..32]
    )
}
