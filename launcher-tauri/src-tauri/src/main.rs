#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

use flate2::{read::GzDecoder, write::GzEncoder, Compression};
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::{
    collections::{HashMap, HashSet},
    env, fs,
    io::{BufReader, BufWriter, Read, Write},
    path::{Component, Path, PathBuf},
    process::{Child, Command, Stdio},
    sync::Mutex,
    time::{Duration, Instant, SystemTime, UNIX_EPOCH},
};
use tauri::{AppHandle, Manager, State};
use zip::ZipArchive;

mod native;
const CLIENT_VERSION: &str = "2.2.10";
const CLIENT_ASSET_NAME: &str = "AetherClient-win64.zip";
const CLIENT_SHA_FILE: &str = ".aether-client-sha256";
const DEFAULT_CLIENT_URL: &str =
    "https://github.com/Alex07lol/aether/releases/latest/download/AetherClient-win64.zip";
const RUNTIME_DIRS: [&str; 6] = [
    "lib",
    "assets",
    "natives",
    "mods",
    "mods-disabled",
    "runtime",
];
const MINIMUM_JAVA: u32 = 25;

#[derive(Default)]
struct AppState {
    game_dir: PathBuf,
    child: Mutex<Option<Child>>,
    account: Mutex<Option<OnlineAccount>>,
    skin_cache: Mutex<HashMap<String, String>>,
    cancel: std::sync::Arc<std::sync::atomic::AtomicBool>,
    busy: std::sync::atomic::AtomicBool,
    installing: std::sync::atomic::AtomicBool,
}

#[derive(Clone, Serialize)]
#[serde(rename_all = "camelCase")]
struct ClientProgress {
    stage: String,
    message: String,
    received: u64,
    total: u64,
    percent: u64,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct InstallResult {
    mod_count: usize,
    problems: Vec<String>,
}

#[derive(Deserialize)]
struct OnlineAccount {
    name: String,
    id: String,
    token: String,
    expires: u64,
    #[serde(default)]
    remembered: bool,
}

impl OnlineAccount {
    fn validate(&self) -> Result<(), String> {
        if self.id.len() != 32
            || !self.id.bytes().all(|c| c.is_ascii_hexdigit())
            || self.name.is_empty()
            || self.name.len() > 16
            || !self
                .name
                .bytes()
                .all(|c| c.is_ascii_alphanumeric() || c == b'_')
            || self.token.len() < 16
            || !self.token.bytes().all(|c| c.is_ascii_graphic())
        {
            return Err("Invalid Minecraft session".into());
        }
        let now = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map_err(|_| "Check your system clock")?
            .as_secs();
        if self.expires <= now + 60 {
            return Err("Session expired. Sign out and sign in again.".into());
        }
        Ok(())
    }
}

fn open_system_browser(app: &AppHandle, url: &str) -> Result<(), String> {
    if url != "https://microsoft.com/devicelogin"
        && !url.starts_with("https://login.microsoftonline.com/consumers/oauth2/v2.0/authorize?")
        || !url
            .bytes()
            .all(|c| c.is_ascii_alphanumeric() || b":/?%=&._-+".contains(&c))
    {
        return Err("Invalid Microsoft sign-in URL".into());
    }
    #[cfg(target_os = "windows")]
    let mut cmd = {
        let mut c = Command::new("rundll32");
        c.args(["url.dll,FileProtocolHandler", url]);
        c
    };
    #[cfg(target_os = "macos")]
    let mut cmd = {
        let mut c = Command::new("open");
        c.arg(url);
        c
    };
    #[cfg(all(unix, not(target_os = "macos")))]
    let mut cmd = {
        let mut c = Command::new("xdg-open");
        c.arg(url);
        c
    };
    let launched = cmd
        .env_remove("WEBVIEW2_USER_DATA_FOLDER")
        .stdin(Stdio::null())
        .stdout(Stdio::null())
        .stderr(Stdio::null())
        .spawn();
    match launched {
        Ok(mut browser) => {
            for _ in 0..10 {
                if let Ok(Some(exit)) = browser.try_wait() {
                    if !exit.success() {
                        return tauri::Emitter::emit_to(app, "main", "login-link", url)
                            .map_err(|_| "Unable to open browser".to_string());
                    }
                    break;
                }
                std::thread::sleep(std::time::Duration::from_millis(80));
            }
            Ok(())
        }
        Err(_) => tauri::Emitter::emit_to(app, "main", "login-link", url)
            .map_err(|_| "Unable to open browser".to_string()),
    }
}

fn authenticate(
    root: PathBuf,
    app: AppHandle,
    method: String,
    remember: bool,
    cancel: std::sync::Arc<std::sync::atomic::AtomicBool>,
) -> Result<Option<OnlineAccount>, String> {
    let runtimes = detect_java(&root);
    let runtime = preferred_runtime(&runtimes)
        .cloned()
        .ok_or("Install Java 25 or newer.")?;
    let classpath = env::join_paths([
        "mods/aether-fabric-0.1.0.jar",
        "lib/gson-2.10.jar",
        "lib/jna-3.4.0.jar",
    ])
    .map_err(|_| "Invalid game path")?;
    let java = PathBuf::from(runtime.path);
    let windowless = java.with_file_name("javaw.exe");
    let mut cmd = Command::new(if cfg!(windows) && windowless.is_file() {
        windowless
    } else {
        java
    });
    let mut child = cmd
        .current_dir(java_path(&root))
        .arg("-cp")
        .arg(classpath)
        .args([
            "dev.aether.fabric.account.MicrosoftLogin",
            "--launcher-pipe",
            &method,
            if remember { "true" } else { "false" },
        ])
        .stdin(Stdio::null())
        .stdout(Stdio::piped())
        .stderr(Stdio::null())
        .spawn()
        .map_err(|_| "Unable to start Microsoft login")?;
    // The response and PKCE verifier never enter the WebView.
    let pipe = child.stdout.take().ok_or("Login pipe unavailable")?;
    let (send, recv) = std::sync::mpsc::channel();
    std::thread::spawn(move || {
        for line in std::io::BufRead::lines(std::io::BufReader::new(pipe)).map_while(Result::ok) {
            if send.send(line).is_err() {
                break;
            }
        }
    });
    let result = (|| -> Result<String, String> {
        let deadline = std::time::Instant::now() + std::time::Duration::from_secs(1000);
        loop {
            if cancel.load(std::sync::atomic::Ordering::Acquire) {
                return Err("Sign-in cancelled".into());
            }
            if std::time::Instant::now() >= deadline {
                return Err("Sign-in timed out".into());
            }
            match recv.recv_timeout(std::time::Duration::from_millis(150)) {
                Ok(line) if line.starts_with("https://") => open_system_browser(&app, &line)?,
                Ok(line) if line.starts_with("DEVICE ") => {
                    let code = &line[7..];
                    if code.len() > 20
                        || !code
                            .bytes()
                            .all(|c| c.is_ascii_uppercase() || c.is_ascii_digit() || c == b'-')
                    {
                        return Err("Invalid code".into());
                    }
                    tauri::Emitter::emit_to(&app, "main", "device-code", code)
                        .map_err(|_| "Unable to display code")?;
                    let _ = open_system_browser(&app, "https://microsoft.com/devicelogin");
                }
                Ok(line) => return Ok(line),
                Err(std::sync::mpsc::RecvTimeoutError::Timeout) => continue,
                Err(_) => return Err("Login helper stopped".into()),
            }
        }
    })();
    if result.is_err() {
        let _ = child.kill();
    }
    let status = child.wait().map_err(|_| "Sign-in interrupted")?;
    let line = result?;
    if !status.success() {
        let message = line.trim();
        if message == "Device login disabled" {
            return Err("Device sign-in disabled in Entra. Use browser sign-in.".into());
        }
        if message == "App access denied 403" {
            return Err(
                "Minecraft Services denied Aether access (403). Check AppID approval.".into(),
            );
        }
        if matches!(
            message,
            "No Java entitlement"
                | "Sign in again"
                | "Cannot save account"
                | "Cannot forget account"
                | "Refresh unavailable"
                | "Device flow unavailable"
                | "Brave failed to open"
                | "Sign-in timed out"
                | "Sign-in declined"
                | "Brave not found"
                | "App ID not configured"
                | "Linux keyring (secret-tool) unavailable"
                | "Keyring interrupted"
        ) || [
            "Microsoft",
            "Xbox Live",
            "Xbox XSTS",
            "Minecraft",
            "Ownership",
            "Refresh",
            "Device",
            "Java profile",
        ]
        .iter()
        .any(|stage| {
            message
                .strip_prefix(&format!("{stage} error "))
                .is_some_and(|s| s.parse::<u16>().is_ok())
        }) {
            return Err(message.into());
        }
        return Err("Sign-in unavailable. Check the game installation and connection.".into());
    }
    if method.starts_with("forget:") && line == "null" {
        return Ok(None);
    }
    let mut profile: OnlineAccount =
        serde_json::from_str(&line).map_err(|_| "Invalid login response")?;
    profile.validate()?;
    profile.remembered = remember || valid_id(&method);
    Ok(Some(profile))
}

#[tauri::command]
fn offline_profiles(
    state: State<'_, AppState>,
    name: Option<String>,
) -> Result<Vec<String>, String> {
    let dir = state.game_dir.join("config");
    let path = dir.join("aether-offline-accounts.txt");
    let valid = |s: &str| {
        (3..=16).contains(&s.len()) && s.bytes().all(|b| b.is_ascii_alphanumeric() || b == b'_')
    };
    let mut names: Vec<String> = fs::read_to_string(&path)
        .unwrap_or_default()
        .lines()
        .filter(|s| valid(s))
        .take(64)
        .map(String::from)
        .collect();
    if let Some(value) = name {
        if !valid(&value) {
            return Err("Invalid offline name".into());
        }
        names.retain(|n| !n.eq_ignore_ascii_case(&value));
        names.insert(0, value);
        names.truncate(64);
        fs::create_dir_all(dir).map_err(|_| "Cannot create account directory")?;
        fs::write(path, names.join("\n")).map_err(|_| "Cannot save offline names")?;
    }
    Ok(names)
}

#[tauri::command]
fn remove_offline_account(
    state: State<'_, AppState>,
    name: String,
) -> Result<Vec<String>, String> {
    let dir = state.game_dir.join("config");
    let path = dir.join("aether-offline-accounts.txt");
    let valid = |s: &str| {
        (3..=16).contains(&s.len()) && s.bytes().all(|b| b.is_ascii_alphanumeric() || b == b'_')
    };
    let mut names: Vec<String> = fs::read_to_string(&path)
        .unwrap_or_default()
        .lines()
        .filter(|s| valid(s))
        .take(64)
        .map(String::from)
        .collect();
    names.retain(|n| !n.eq_ignore_ascii_case(&name));
    fs::create_dir_all(dir).map_err(|_| "Cannot create account directory")?;
    fs::write(&path, names.join("\n")).map_err(|_| "Cannot save offline names")?;
    Ok(names)
}

fn valid_id(id: &str) -> bool {
    id.len() == 32
        && id
            .bytes()
            .all(|c| c.is_ascii_hexdigit() && !c.is_ascii_uppercase())
}

#[tauri::command]
fn saved_accounts(state: State<'_, AppState>) -> std::collections::BTreeMap<String, String> {
    let mut names = std::collections::BTreeMap::new();
    if let Ok(files) = fs::read_dir(state.game_dir.join("config/aether-microsoft")) {
        for entry in files.flatten() {
            let id = entry.file_name().to_string_lossy().to_string();
            if !valid_id(&id)
                || !entry.file_type().is_ok_and(|t| t.is_file())
                || !entry.metadata().is_ok_and(|m| m.len() <= 16)
            {
                continue;
            }
            if let Ok(name) = fs::read_to_string(entry.path()) {
                if !name.is_empty() && name.bytes().all(|b| b.is_ascii_alphanumeric() || b == b'_')
                {
                    names.insert(id, name);
                }
            }
        }
    }
    names
}

#[tauri::command]
fn cancel_login(state: State<'_, AppState>) {
    state
        .cancel
        .store(true, std::sync::atomic::Ordering::Release);
}

#[tauri::command]
async fn microsoft_login(
    state: State<'_, AppState>,
    app: AppHandle,
    method: String,
    remember: bool,
) -> Result<Option<(String, String, u64, bool)>, String> {
    let forget = method.strip_prefix("forget:").filter(|id| valid_id(id));
    if !matches!(method.as_str(), "device" | "browser") && !valid_id(&method) && forget.is_none() {
        return Err("Invalid account selection".into());
    }
    if state.busy.swap(true, std::sync::atomic::Ordering::AcqRel) {
        return Err("Login in progress".into());
    }
    let root = state.game_dir.clone();
    let cancel = state.cancel.clone();
    cancel.store(false, std::sync::atomic::Ordering::Release);
    let action = method.clone();
    let result = tauri::async_runtime::spawn_blocking(move || {
        authenticate(root, app, action, remember, cancel)
    })
    .await
    .map_err(|_| "Sign-in interrupted");
    state
        .busy
        .store(false, std::sync::atomic::Ordering::Release);
    let profile = result??;
    if state.cancel.load(std::sync::atomic::Ordering::Acquire) {
        return Err("Sign-in cancelled".into());
    }
    let mut current = state.account.lock().map_err(|_| "Account unavailable")?;
    if let Some(id) = forget {
        if current.as_ref().is_some_and(|p| p.id == id) {
            *current = None;
        }
    } else {
        *current = Some(profile.ok_or("Missing profile")?);
    }
    Ok(current
        .as_ref()
        .map(|a| (a.name.clone(), a.id.clone(), a.expires, a.remembered)))
}

#[tauri::command]
fn microsoft_logout(state: State<'_, AppState>) -> Result<(), String> {
    *state.account.lock().map_err(|_| "Account unavailable")? = None;
    Ok(())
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
    bundled: bool,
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
    installing: bool,
    online_profile: Option<(String, String, u64, bool)>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct VerifyResult {
    problems: Vec<String>,
    mod_count: usize,
}

fn main() {
    // Portable installs may have a writable game directory but no usable
    // WebView2 profile under LocalAppData. Respect explicit host overrides.
    #[cfg(windows)]
    if env::var_os("WEBVIEW2_USER_DATA_FOLDER").is_none() {
        if let Ok(exe) = env::current_exe() {
            if let Some(root) = exe.parent().filter(|dir| dir.join("mods").is_dir()) {
                let profile = root.join(".launcher-webview");
                if fs::create_dir_all(&profile).is_ok() {
                    env::set_var("WEBVIEW2_USER_DATA_FOLDER", profile);
                }
            }
        }
    }
    tauri::Builder::default()
        .setup(|app| {
            let game_dir = resolve_game_dir(app.handle());
            app.manage(AppState {
                game_dir,
                child: Mutex::new(None),
                account: Mutex::new(None),
                skin_cache: Default::default(),
                cancel: Default::default(),
                busy: Default::default(),
                installing: Default::default(),
            });
            Ok(())
        })
        .invoke_handler(tauri::generate_handler![
            get_launcher_state,
            microsoft_login,
            saved_accounts,
            offline_profiles,
            remove_offline_account,
            cancel_login,
            microsoft_logout,
            save_settings,
            launch_game,
            game_status,
            stop_game,
            sync_servers,
            add_server,
            verify_install,
            install_client,
            check_client_update,
            fetch_skin_head
        ])
        .run(tauri::generate_context!())
        .expect("Aether Launcher failed to start");
}

fn resolve_game_dir(app: &AppHandle) -> PathBuf {
    if let Some(path) = env::var_os("AETHER_GAME_DIR") {
        let candidate = PathBuf::from(path);
        if !candidate.as_os_str().is_empty() {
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
        .unwrap_or_else(default_client_dir)
}

fn default_client_dir() -> PathBuf {
    if cfg!(windows) {
        if let Some(local) = env::var_os("LOCALAPPDATA") {
            return PathBuf::from(local).join("Aether").join("Client");
        }
    } else if cfg!(target_os = "macos") {
        if let Some(home) = env::var_os("HOME") {
            return PathBuf::from(home).join("Library/Application Support/Aether/Client");
        }
    } else {
        if let Some(data) = env::var_os("XDG_DATA_HOME") {
            return PathBuf::from(data).join("aether/client");
        }
        if let Some(home) = env::var_os("HOME") {
            return PathBuf::from(home).join(".local/share/aether/client");
        }
    }
    env::current_exe()
        .ok()
        .and_then(|exe| exe.parent().map(|dir| dir.join("AetherClient")))
        .unwrap_or_else(|| PathBuf::from("AetherClient"))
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
    if settings.version_id != native::VERSION || !native::installed(&game_dir) {
        settings.version_id = "1.8.9-fabric".into();
    }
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
    let runtimes = detect_java(game_dir);
    let selected_valid = runtimes
        .iter()
        .any(|runtime| runtime.path == settings.java_path && runtime.major >= MINIMUM_JAVA);
    if !selected_valid {
        settings.java_path = preferred_runtime(&runtimes)
            .map(|runtime| runtime.path.clone())
            .unwrap_or_default();
    }
    let selected_java_label = runtimes
        .iter()
        .find(|runtime| runtime.path == settings.java_path)
        .map(|runtime| runtime.label.clone())
        .unwrap_or_default();
    let servers = read_servers(&game_dir.join("servers.dat")).unwrap_or_default();
    let problems = if settings.version_id == native::VERSION {
        vec![]
    } else {
        install_problems(game_dir)
    };
    let game_running = {
        let mut child_guard = state
            .child
            .lock()
            .map_err(|_| "game process lock was poisoned")?;
        child_is_running(&mut child_guard)?
    };
    let online_profile = state
        .account
        .lock()
        .map_err(|_| "Account unavailable")?
        .as_ref()
        .map(|a| (a.name.clone(), a.id.clone(), a.expires, a.remembered));
    Ok(LauncherState {
        online_profile,
        client_version: CLIENT_VERSION.into(),
        game_dir: game_dir.display().to_string(),
        settings,
        runtimes,
        selected_java_label,
        versions: vec![GameVersion {
            id: "1.8.9-fabric".into(),
            label: "Minecraft 1.8.9 · Fabric".into(),
            installed: true,
        }, GameVersion {
            id: native::VERSION.into(),
            label: "Minecraft 1.8.9 · Rust".into(),
            installed: native::installed(&game_dir),
        }],
        servers,
        mod_count: jar_count(&game_dir.join("mods")),
        install_problems: problems,
        game_running,
        installing: state
            .installing
            .load(std::sync::atomic::Ordering::Acquire),
    })
}

#[tauri::command]
fn save_settings(state: State<'_, AppState>, mut settings: LauncherSettings) -> Result<(), String> {
    settings.heap_mb = settings.heap_mb.clamp(1024, 16384);
    settings.width = settings.width.clamp(640, 7680);
    settings.height = settings.height.clamp(480, 4320);
    settings.username = clean_username(&settings.username);
    if settings.version_id != native::VERSION || !native::installed(&state.game_dir) {
        settings.version_id = "1.8.9-fabric".into();
    }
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
    app: AppHandle,
    mut settings: LauncherSettings,
    version_id: String,
    server_host: Option<String>,
) -> Result<(), String> {
    settings.version_id = version_id.clone();
    if version_id == native::VERSION {
        return native::launch(&state, settings, server_host);
    }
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
    let needs_install = !install_problems(&state.game_dir).is_empty();
    let has_update = if !needs_install {
        remote_client_update_available(&state.game_dir)
    } else {
        false
    };
    if needs_install || has_update {
        let running = {
            let mut guard = state
                .child
                .lock()
                .map_err(|_| "game process lock was poisoned")?;
            child_is_running(&mut guard)?
        };
        if running {
            return Err("Minecraft is already running.".into());
        }
        if state
            .installing
            .swap(true, std::sync::atomic::Ordering::AcqRel)
        {
            return Err("Client download is already in progress.".into());
        }
        let result = install_client_inner(&state.game_dir, &app, has_update);
        state
            .installing
            .store(false, std::sync::atomic::Ordering::Release);
        result.map_err(|error| format!("Could not install Aether client: {error}"))?;
    }
    let problems = install_problems(&state.game_dir);
    if !problems.is_empty() {
        return Err(problems.join("\n"));
    }
    let runtimes = detect_java(&state.game_dir);
    let runtime = runtimes
        .iter()
        .find(|item| item.path == settings.java_path && item.major >= MINIMUM_JAVA)
        .or_else(|| preferred_runtime(&runtimes))
        .ok_or("Aether requires Java 25 or newer. Repair the client to restore the bundled runtime.")?;
    let mut child_guard = state
        .child
        .lock()
        .map_err(|_| "game process lock was poisoned")?;
    if child_is_running(&mut child_guard)? {
        return Err("Minecraft is already running.".into());
    }
    clear_incomplete_remaps(&state.game_dir);
    let account = state.account.lock().map_err(|_| "Account unavailable")?;
    let mut uuid = offline_uuid(&settings.username);
    let mut player = &settings.username;
    if let Some(profile) = account.as_ref() {
        profile.validate()?;
        player = &profile.name;
        uuid = profile.id.clone();
    }
    select_renderer(&state.game_dir, &settings.renderer)?;
    save_settings_file(&state.game_dir, &settings)?;
    let game_dir = &state.game_dir;
    let java_bin = {
        let p = PathBuf::from(&runtime.path);
        let javaw = p.with_file_name("javaw.exe");
        if cfg!(windows) && javaw.is_file() {
            javaw
        } else {
            p
        }
    };
    let mut command = Command::new(&java_bin);
    #[cfg(windows)]
    {
        use std::os::windows::process::CommandExt;
        // CREATE_NO_WINDOW (0x08000000) | ABOVE_NORMAL_PRIORITY_CLASS (0x00008000)
        command.creation_flags(0x08000000 | 0x00008000);
    }
    command
        .current_dir(game_dir)
        .arg(format!("-Xms{}M", settings.heap_mb.min(1024).max(256)))
        .arg(format!("-Xmx{}M", settings.heap_mb))
        .args([
            "-XX:+UseZGC",
            "-XX:+UseCompactObjectHeaders",
            "-XX:+UseStringDeduplication",
            "-XX:+UnlockExperimentalVMOptions",
            "-XX:+ParallelRefProcEnabled",
            "-XX:+DisableExplicitGC",
            "-XX:+PerfDisableSharedMem",
            "-XX:+AlwaysPreTouch",
            "--enable-native-access=ALL-UNNAMED",
            "--add-opens",
            "java.base/java.nio=ALL-UNNAMED",
            "--add-opens",
            "java.base/java.lang=ALL-UNNAMED",
            "-Dfml.ignoreInvalidMinecraftCertificates=true",
            "-Dfml.ignorePatchDiscrepancies=true",
        ]);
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
    if let Some(profile) = account.as_ref() {
        command
            .arg(format!("-Daether.remembered={}", profile.remembered))
            .arg(format!("-Daether.sessionExpiry={}", profile.expires));
        command
            .arg("-Daether.sessionPipe=true")
            .stdin(Stdio::piped());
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
        .arg(player)
        .arg("--uuid")
        .arg(uuid)
        .arg("--accessToken")
        .arg("0")
        .arg("--version")
        .arg("1.8.9")
        .arg("--width")
        .arg(settings.width.to_string())
        .arg("--height")
        .arg(settings.height.to_string());
    if let Some(raw_server) = server_host.clone().filter(|value| !value.trim().is_empty()) {
        let (host, port) = split_server_host_port(raw_server.trim());
        if !host.is_empty() {
            command.arg("--server").arg(host);
            if let Some(p) = port {
                command.arg("--port").arg(p.to_string());
            }
        }
    }
    launcher_log(
        game_dir,
        &format!(
            "launching username={} java={} renderer={} server={:?}",
            player, runtime.path, settings.renderer, server_host
        ),
    );
    let logs = game_dir.join("logs");
    fs::create_dir_all(&logs).map_err(|e| e.to_string())?;
    let output = fs::File::create(logs.join("aether-game.log")).map_err(|e| e.to_string())?;
    let error = output.try_clone().map_err(|e| e.to_string())?;
    command
        .stdout(Stdio::from(output))
        .stderr(Stdio::from(error));
    let mut child = command
        .spawn()
        .map_err(|e| format!("Could not start Java: {e}"))?;
    if let Some(profile) = account.as_ref() {
        // No bearer token in command lines, settings, logs or WebView state.
        let sent = child
            .stdin
            .take()
            .is_some_and(|mut pipe| writeln!(pipe, "{}", profile.token).is_ok());
        if !sent {
            let _ = child.kill();
            let _ = child.wait();
            return Err("Could not deliver the Minecraft session.".into());
        }
    }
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

fn launcher_log(game_dir: &Path, message: &str) {
    let logs = game_dir.join("logs");
    let _ = fs::create_dir_all(&logs);
    let stamp = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0);
    if let Ok(mut file) = fs::OpenOptions::new()
        .create(true)
        .append(true)
        .open(logs.join("launcher.log"))
    {
        let _ = writeln!(file, "[{stamp}] {message}");
    }
}

fn emit_client_progress(
    app: &AppHandle,
    stage: &str,
    message: &str,
    received: u64,
    total: u64,
    percent: u64,
) {
    let _ = tauri::Emitter::emit_to(
        app,
        "main",
        "client-progress",
        ClientProgress {
            stage: stage.into(),
            message: message.into(),
            received,
            total,
            percent,
        },
    );
}

fn client_download_url() -> String {
    env::var("AETHER_CLIENT_URL")
        .ok()
        .filter(|value| !value.trim().is_empty())
        .unwrap_or_else(|| DEFAULT_CLIENT_URL.into())
}

fn client_checksum_url(zip_url: &str) -> String {
    env::var("AETHER_CLIENT_SHA256_URL")
        .ok()
        .filter(|value| !value.trim().is_empty())
        .unwrap_or_else(|| format!("{zip_url}.sha256"))
}

#[tauri::command]
async fn fetch_skin_head(
    identifier: String,
    size: u32,
    state: State<'_, AppState>,
) -> Result<String, String> {
    let trimmed = identifier.trim();
    let is_uuid = trimmed.len() == 32 && trimmed.chars().all(|c| c.is_ascii_hexdigit())
        || (trimmed.len() == 36
            && trimmed
                .chars()
                .all(|c| c.is_ascii_hexdigit() || c == '-'));
    let is_username = (3..=16).contains(&trimmed.len())
        && trimmed.chars().all(|c| c.is_ascii_alphanumeric() || c == '_');
    if !is_uuid && !is_username {
        return Err("Invalid skin identifier".to_string());
    }
    let px = size.clamp(16, 128);
    let cache_key = format!("{}:{}", trimmed.to_ascii_lowercase(), px);
    if let Some(cached) = state.skin_cache.lock().unwrap().get(&cache_key).cloned() {
        return Ok(cached);
    }
    let clean = trimmed.to_string();
    let data_uri = tauri::async_runtime::spawn_blocking(move || fetch_skin_bytes(&clean, px))
        .await
        .map_err(|e| format!("Skin fetch task failed: {e}"))??;
    state.skin_cache.lock().unwrap().insert(cache_key, data_uri.clone());
    Ok(data_uri)
}

fn fetch_skin_bytes(identifier: &str, size: u32) -> Result<String, String> {
    let agent = ureq::AgentBuilder::new()
        .timeout_connect(Duration::from_secs(5))
        .timeout_read(Duration::from_secs(8))
        .build();
    let urls = [
        format!("https://mc-heads.net/avatar/{identifier}/{size}"),
        format!("https://minotar.net/helm/{identifier}/{size}.png"),
    ];
    for url in &urls {
        let Ok(response) = agent.get(url).call() else {
            continue;
        };
        if response.status() != 200 {
            continue;
        }
        let mut bytes = Vec::new();
        if response.into_reader().take(262_144).read_to_end(&mut bytes).is_err() {
            continue;
        }
        let mime = if bytes.starts_with(b"\x89PNG\r\n\x1a\n") {
            "image/png"
        } else if bytes.starts_with(&[0xFF, 0xD8, 0xFF]) {
            "image/jpeg"
        } else {
            continue;
        };
        return Ok(format!("data:{mime};base64,{}", encode_base64(&bytes)));
    }
    Err("Could not fetch skin head".to_string())
}

fn encode_base64(input: &[u8]) -> String {
    const TABLE: &[u8; 64] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    let mut out = String::with_capacity(((input.len() + 2) / 3) * 4);
    for chunk in input.chunks(3) {
        let b0 = chunk[0] as u32;
        let b1 = if chunk.len() > 1 { chunk[1] as u32 } else { 0 };
        let b2 = if chunk.len() > 2 { chunk[2] as u32 } else { 0 };
        let n = (b0 << 16) | (b1 << 8) | b2;
        out.push(TABLE[((n >> 18) & 0x3F) as usize] as char);
        out.push(TABLE[((n >> 12) & 0x3F) as usize] as char);
        out.push(if chunk.len() > 1 { TABLE[((n >> 6) & 0x3F) as usize] as char } else { '=' });
        out.push(if chunk.len() > 2 { TABLE[(n & 0x3F) as usize] as char } else { '=' });
    }
    out
}

fn split_server_host_port(raw: &str) -> (&str, Option<u16>) {
    let trimmed = raw.trim();
    if let Some(rest) = trimmed.strip_prefix('[') {
        if let Some(close) = rest.find(']') {
            let host = rest[..close].trim();
            let after = rest[close + 1..].trim();
            if let Some(port_str) = after.strip_prefix(':') {
                if let Ok(port) = port_str.trim().parse::<u16>() {
                    if port > 0 {
                        return (host, Some(port));
                    }
                }
            }
            return (host, None);
        }
    }
    if let (Some(first), Some(last)) = (trimmed.find(':'), trimmed.rfind(':')) {
        if first == last && first > 0 {
            if let Ok(port) = trimmed[first + 1..].trim().parse::<u16>() {
                if port > 0 {
                    return (trimmed[..first].trim(), Some(port));
                }
            }
        }
    }
    (trimmed, None)
}

fn fetch_checksum_text(url: &str) -> Result<String, String> {
    let agent = ureq::AgentBuilder::new()
        .timeout_connect(Duration::from_secs(20))
        .timeout_read(Duration::from_secs(30))
        .build();
    let response = agent
        .get(url)
        .call()
        .map_err(|error| format!("Download failed ({url}): {error}"))?;
    if response.status() != 200 {
        return Err(format!("Download failed ({url}): HTTP {}", response.status()));
    }
    let mut text = String::new();
    response
        .into_reader()
        .take(4096)
        .read_to_string(&mut text)
        .map_err(|error| format!("Could not read checksum: {error}"))?;
    Ok(text)
}

fn parse_sha256(text: &str) -> Option<String> {
    let token = text.split_whitespace().next()?;
    if token.len() == 64 && token.bytes().all(|b| b.is_ascii_hexdigit()) {
        Some(token.to_ascii_lowercase())
    } else {
        None
    }
}

fn download_client_archive(
    url: &str,
    destination: &Path,
    app: &AppHandle,
) -> Result<u64, String> {
    let agent = ureq::AgentBuilder::new()
        .timeout_connect(Duration::from_secs(30))
        .timeout_read(Duration::from_secs(120))
        .build();
    let response = agent
        .get(url)
        .call()
        .map_err(|error| format!("Client download failed: {error}"))?;
    if response.status() != 200 {
        return Err(format!(
            "Client download failed: HTTP {}",
            response.status()
        ));
    }
    let total = response
        .header("Content-Length")
        .and_then(|value| value.parse::<u64>().ok())
        .unwrap_or(0);
    let mut reader = response.into_reader();
    let mut writer = BufWriter::new(
        fs::File::create(destination).map_err(|e| format!("Cannot write client download: {e}"))?,
    );
    let mut buffer = vec![0u8; 128 * 1024];
    let mut received: u64 = 0;
    let mut last_emit: u64 = 0;
    let mut last_time = Instant::now();
    loop {
        let read = reader
            .read(&mut buffer)
            .map_err(|error| format!("Client download interrupted: {error}"))?;
        if read == 0 {
            break;
        }
        writer
            .write_all(&buffer[..read])
            .map_err(|error| format!("Cannot write client download: {error}"))?;
        received += read as u64;
        let percent = if total > 0 {
            (received.saturating_mul(100) / total).min(100)
        } else {
            0
        };
        if received - last_emit >= 512 * 1024
            || last_time.elapsed() >= Duration::from_millis(600)
            || (total > 0 && received >= total)
        {
            emit_client_progress(
                app,
                "download",
                "Downloading Aether client from GitHub…",
                received,
                total,
                percent,
            );
            last_emit = received;
            last_time = Instant::now();
        }
    }
    writer
        .flush()
        .map_err(|error| format!("Cannot finish client download: {error}"))?;
    emit_client_progress(
        app,
        "download",
        "Downloading Aether client from GitHub…",
        received,
        total,
        100,
    );
    Ok(received)
}

fn extract_client_archive(zip_path: &Path, staging: &Path) -> Result<usize, String> {
    fs::create_dir_all(staging).map_err(|e| format!("Cannot create staging directory: {e}"))?;
    let file = fs::File::open(zip_path).map_err(|e| format!("Cannot open client archive: {e}"))?;
    let mut archive =
        ZipArchive::new(file).map_err(|e| format!("Invalid client archive: {e}"))?;
    if archive.len() > 200_000 {
        return Err("Client archive has too many entries.".into());
    }
    let mut total_size: u64 = 0;
    let mut files = 0usize;
    for index in 0..archive.len() {
        let mut entry = archive
            .by_index(index)
            .map_err(|e| format!("Archive read error: {e}"))?;
        let Some(relative) = entry.enclosed_name() else {
            return Err("Client archive contains an unsafe path.".into());
        };
        if relative.as_os_str().is_empty() {
            continue;
        }
        if relative
            .components()
            .any(|part| !matches!(part, Component::Normal(_)))
        {
            return Err("Client archive contains an unsafe path.".into());
        }
        let out_path = staging.join(&relative);
        if entry.is_dir() {
            fs::create_dir_all(&out_path)
                .map_err(|e| format!("Cannot create client directory: {e}"))?;
            continue;
        }
        total_size = total_size.saturating_add(entry.size());
        if total_size > 4 * 1024 * 1024 * 1024 {
            return Err("Client archive is too large.".into());
        }
        if let Some(parent) = out_path.parent() {
            fs::create_dir_all(parent).map_err(|e| format!("Cannot create client directory: {e}"))?;
        }
        let mut output =
            fs::File::create(&out_path).map_err(|e| format!("Cannot extract client file: {e}"))?;
        std::io::copy(&mut entry, &mut output)
            .map_err(|e| format!("Cannot extract client file: {e}"))?;
        files += 1;
    }
    Ok(files)
}

fn remote_client_update_available(game_dir: &Path) -> bool {
    if !install_problems(game_dir).is_empty() {
        return true;
    }
    let url = client_download_url();
    let checksum_url = client_checksum_url(&url);
    let agent = ureq::AgentBuilder::new()
        .timeout_connect(Duration::from_secs(4))
        .timeout_read(Duration::from_secs(5))
        .build();
    let Ok(response) = agent.get(&checksum_url).call() else {
        return false;
    };
    if response.status() != 200 {
        return false;
    }
    let mut text = String::new();
    if response.into_reader().take(4096).read_to_string(&mut text).is_err() {
        return false;
    }
    let Some(expected) = parse_sha256(&text) else {
        return false;
    };
    let local = fs::read_to_string(game_dir.join(CLIENT_SHA_FILE))
        .ok()
        .map(|s| s.trim().to_ascii_lowercase())
        .unwrap_or_default();
    local != expected
}

fn install_client_inner(game_dir: &Path, app: &AppHandle, force: bool) -> Result<(), String> {
    fs::create_dir_all(game_dir).map_err(|e| format!("Cannot create client directory: {e}"))?;
    if !force && install_problems(game_dir).is_empty() {
        launcher_log(game_dir, "client already installed; skipping download");
        return Ok(());
    }
    let url = client_download_url();
    let checksum_url = client_checksum_url(&url);
    launcher_log(
        game_dir,
        &format!(
            "client install start dir={} url={} checksumUrl={} force={force}",
            game_dir.display(),
            url,
            checksum_url
        ),
    );
    emit_client_progress(app, "prepare", "Checking client download…", 0, 0, 0);
    let expected = {
        let text = fetch_checksum_text(&checksum_url)
            .map_err(|error| format!("Could not get client checksum: {error}"))?;
        parse_sha256(&text).ok_or_else(|| "Client checksum file is invalid.".to_string())?
    };
    let temp = game_dir.join(".aether-install");
    if temp.exists() {
        fs::remove_dir_all(&temp)
            .map_err(|e| format!("Cannot clean temporary install files: {e}"))?;
    }
    fs::create_dir_all(&temp).map_err(|e| format!("Cannot create temporary install directory: {e}"))?;
    let zip_path = temp.join(CLIENT_ASSET_NAME);
    let result = (|| -> Result<(), String> {
        let bytes = download_client_archive(&url, &zip_path, app)?;
        emit_client_progress(
            app,
            "verify",
            "Verifying client download…",
            bytes,
            bytes,
            100,
        );
        let mut reader = BufReader::new(
            fs::File::open(&zip_path).map_err(|e| format!("Cannot open client download: {e}"))?,
        );
        let mut hasher = Sha256::new();
        let mut buffer = vec![0u8; 128 * 1024];
        loop {
            let read = reader
                .read(&mut buffer)
                .map_err(|e| format!("Cannot verify client download: {e}"))?;
            if read == 0 {
                break;
            }
            hasher.update(&buffer[..read]);
        }
        let actual = format!("{:x}", hasher.finalize());
        if actual != expected {
            return Err(format!(
                "Client download checksum mismatch (expected {expected}, got {actual})."
            ));
        }
        launcher_log(
            game_dir,
            &format!("client download verified bytes={bytes} sha256={actual}"),
        );
        let staging = temp.join("staging");
        emit_client_progress(
            app,
            "extract",
            "Installing Aether client files…",
            bytes,
            bytes,
            100,
        );
        let files = extract_client_archive(&zip_path, &staging)?;
        let staging_problems = install_problems(&staging);
        if !staging_problems.is_empty() {
            return Err(format!(
                "The downloaded client package is incomplete: {}",
                staging_problems.join(" ")
            ));
        }
        let mut backups: Vec<(String, PathBuf)> = Vec::new();
        for name in RUNTIME_DIRS {
            let target = game_dir.join(name);
            if target.exists() {
                let backup = temp.join(format!("old-{name}"));
                if let Err(error) = fs::rename(&target, &backup) {
                    for (previous_name, previous_path) in backups.iter().rev() {
                        let _ = fs::rename(previous_path, game_dir.join(previous_name));
                    }
                    return Err(format!("Cannot replace client directory {name}: {error}"));
                }
                backups.push((name.to_string(), backup));
            }
        }
        let mut placed: Vec<String> = Vec::new();
        for name in RUNTIME_DIRS {
            let staged = staging.join(name);
            if staged.exists() {
                let target = game_dir.join(name);
                if let Err(error) = fs::rename(&staged, &target) {
                    for placed_name in &placed {
                        let _ = fs::remove_dir_all(game_dir.join(placed_name));
                    }
                    for (backup_name, backup_path) in &backups {
                        let old_target = game_dir.join(backup_name);
                        let _ = fs::remove_dir_all(&old_target);
                        let _ = fs::rename(backup_path, &old_target);
                    }
                    return Err(format!("Cannot install client directory {name}: {error}"));
                }
                placed.push(name.to_string());
            }
        }
        let staged_rust = staging.join("aether-client.exe");
        if staged_rust.is_file() {
            let target_rust = game_dir.join("aether-client.exe");
            let _ = fs::copy(&staged_rust, &target_rust);
        }
        launcher_log(
            game_dir,
            &format!(
                "client extracted files={files} mods={}",
                jar_count(&game_dir.join("mods"))
            ),
        );
        let _ = fs::write(game_dir.join(CLIENT_SHA_FILE), format!("{expected}\n"));
        Ok(())
    })();
    let _ = fs::remove_dir_all(&temp);
    match result {
        Ok(()) => {
            let problems = install_problems(game_dir);
            if !problems.is_empty() {
                return Err(format!(
                    "Client install incomplete: {}",
                    problems.join(" ")
                ));
            }
            launcher_log(game_dir, "client install complete");
            emit_client_progress(app, "done", "Aether client is ready.", 0, 0, 100);
            Ok(())
        }
        Err(error) => {
            launcher_log(game_dir, &format!("client install failed: {error}"));
            emit_client_progress(
                app,
                "error",
                &format!("Client download failed: {error}"),
                0,
                0,
                0,
            );
            Err(error)
        }
    }
}

#[tauri::command]
async fn check_client_update(state: State<'_, AppState>) -> Result<bool, String> {
    let root = state.game_dir.clone();
    let update = tauri::async_runtime::spawn_blocking(move || remote_client_update_available(&root))
        .await
        .map_err(|_| "Update check interrupted.".to_string())?;
    Ok(update)
}

#[tauri::command]
async fn install_client(
    state: State<'_, AppState>,
    app: AppHandle,
    force: Option<bool>,
) -> Result<InstallResult, String> {
    if state
        .installing
        .swap(true, std::sync::atomic::Ordering::AcqRel)
    {
        return Err("Client download is already in progress.".into());
    }
    let root = state.game_dir.clone();
    let running = {
        let mut guard = state
            .child
            .lock()
            .map_err(|_| "game process lock was poisoned")?;
        child_is_running(&mut guard)?
    };
    if running {
        state
            .installing
            .store(false, std::sync::atomic::Ordering::Release);
        return Err("Close Minecraft before installing the client.".into());
    }
    let force = force.unwrap_or(false);
    let result = tauri::async_runtime::spawn_blocking(move || {
        install_client_inner(&root, &app, force)
    })
    .await
    .map_err(|_| "Client installation interrupted.".to_string());
    state
        .installing
        .store(false, std::sync::atomic::Ordering::Release);
    result??;
    Ok(InstallResult {
        mod_count: jar_count(&state.game_dir.join("mods")),
        problems: install_problems(&state.game_dir),
    })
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
    if !bundled_java_path(dir).is_file() {
        problems.push("Bundled Java 25 runtime is missing.".into());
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

fn bundled_java_path(game_dir: &Path) -> PathBuf {
    game_dir
        .join("runtime")
        .join("bin")
        .join(if cfg!(windows) { "java.exe" } else { "java" })
}

fn preferred_runtime(runtimes: &[JavaRuntime]) -> Option<&JavaRuntime> {
    runtimes
        .iter()
        .find(|runtime| runtime.bundled && runtime.major >= MINIMUM_JAVA)
        .or_else(|| {
            runtimes
                .iter()
                .filter(|runtime| runtime.major >= MINIMUM_JAVA)
                .max_by_key(|runtime| runtime.major)
        })
}

fn detect_java(game_dir: &Path) -> Vec<JavaRuntime> {
    let bundled_home = game_dir.join("runtime");
    let mut candidates = Vec::<PathBuf>::new();
    if bundled_java_path(game_dir).is_file() {
        candidates.push(bundled_home.clone());
    }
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
        let arch_value = release
            .lines()
            .find_map(|line| line.strip_prefix("OS_ARCH="))
            .unwrap_or("")
            .trim_matches('"')
            .to_string();
        let arch = if arch_value.is_empty() {
            env::consts::ARCH.to_string()
        } else {
            arch_value
        };
        let major = version
            .split(['.', '_', '+', '-'])
            .next()
            .and_then(|s| s.parse::<u32>().ok())
            .unwrap_or(0);
        let exe = normalized
            .join("bin")
            .join(if cfg!(windows) { "java.exe" } else { "java" });
        if major < MINIMUM_JAVA || !exe.is_file() {
            continue;
        }
        let bundled = normalized
            == fs::canonicalize(&bundled_home).unwrap_or_else(|_| bundled_home.clone());
        runtimes.push(JavaRuntime {
            label: if bundled {
                format!("Java {major} · {version} · {arch} · Bundled")
            } else {
                format!("Java {major} · {version} · {arch}")
            },
            path: exe.display().to_string(),
            major,
            bundled,
        });
    }
    runtimes.sort_by(|a, b| {
        b.bundled
            .cmp(&a.bundled)
            .then(a.major.cmp(&b.major))
            .then(a.label.cmp(&b.label))
    });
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
