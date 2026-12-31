use super::*;

pub(super) const VERSION: &str = "1.8.9-rust";
const HASH: Option<&str> = option_env!("AETHER_RUST_SHA256");

fn binary(game_dir: Option<&Path>) -> Result<PathBuf, String> {
    #[cfg(test)]
    if let Some(file) = env::var_os("AETHER_TEST_CLIENT") {
        return Ok(file.into());
    }
    if let Ok(exe) = env::current_exe() {
        let beside = exe.with_file_name("aether-client.exe");
        if beside.is_file() {
            return Ok(beside);
        }
    }
    if let Some(dir) = game_dir {
        let in_dir = dir.join("aether-client.exe");
        if in_dir.is_file() {
            return Ok(in_dir);
        }
    }
    Ok(env::current_exe()
        .map_err(|e| e.to_string())?
        .with_file_name("aether-client.exe"))
}

pub(super) fn installed(game_dir: &Path) -> bool {
    HASH.is_some() && binary(Some(game_dir)).is_ok_and(|path| path.is_file())
}

fn command(exe: &Path, settings: &LauncherSettings, server: Option<&str>) -> Command {
    let mut cmd = Command::new(exe);
    cmd.args([
        "--game-version",
        "1.8.9",
        "--backend",
        if settings.renderer == "vulkan" {
            "vulkan"
        } else {
            "gl"
        },
    ])
    .env(
        "MAKO_WINDOW_SIZE",
        format!(
            "{}x{}",
            settings.width.clamp(640, 7680),
            settings.height.clamp(480, 4320)
        ),
    );
    if settings.safe_mode {
        cmd.arg("--safe-mode");
    }
    if let Some(host) = server.map(str::trim).filter(|s| !s.is_empty()) {
        cmd.arg("--connect").arg(host);
    }
    cmd
}

pub(super) fn launch(
    state: &AppState,
    mut settings: LauncherSettings,
    server: Option<String>,
) -> Result<(), String> {
    let mut guard = state.child.lock().map_err(|_| "Game process unavailable")?;
    if child_is_running(&mut guard)? {
        return Err("Minecraft is already running.".into());
    }
    if state.installing.load(std::sync::atomic::Ordering::Acquire) {
        return Err("Installation in progress.".into());
    }
    let exe = binary(Some(&state.game_dir))?;
    let expected = HASH.ok_or("This launcher was built without Aether Rust.")?;
    // Only hand an authenticated session to the client paired at packaging time.
    let mut file = fs::File::open(&exe).map_err(|e| e.to_string())?;
    let mut hash = Sha256::new();
    std::io::copy(&mut file, &mut hash).map_err(|e| e.to_string())?;
    if !format!("{:x}", hash.finalize()).eq_ignore_ascii_case(expected) {
        return Err("Aether Rust does not match this launcher build. Rebuild the pair.".into());
    }
    let dir = state.game_dir.join("rust");
    fs::create_dir_all(&dir).map_err(|e| e.to_string())?;
    let shared_options = state.game_dir.join("options.txt");
    let legacy_rust_options = dir.join("options.txt");
    if !shared_options.is_file() && legacy_rust_options.is_file() {
        let _ = fs::copy(&legacy_rust_options, &shared_options);
    }
    settings.username = clean_username(&settings.username);
    let mut cmd = command(&exe, &settings, server.as_deref());
    let log = fs::File::create(dir.join("game.log")).map_err(|e| e.to_string())?;
    cmd.env("AETHER_GAME_DIR", &state.game_dir)
        .env("AETHER_CAPE_DIR", state.game_dir.join("aether/capes"))
        .env("AETHER_REPLAY_DIR", state.game_dir.join("aether/replays"))
        .current_dir(&dir)
        .env("AETHER_RUST_CONFIG_DIR", &dir)
        .stdout(log.try_clone().map_err(|e| e.to_string())?)
        .stderr(log);
    #[cfg(test)]
    cmd.arg("--smoke");
    let account = state.account.lock().map_err(|_| "Account unavailable")?;
    if let Some(profile) = account.as_ref() {
        profile.validate()?;
        cmd.arg("--session-from-stdin").stdin(Stdio::piped());
    } else {
        cmd.arg("--name")
            .arg(&settings.username)
            .stdin(Stdio::null());
    }
    save_settings_file(&state.game_dir, &settings)?;
    let mut child = cmd
        .spawn()
        .map_err(|e| format!("Could not start Aether Rust: {e}"))?;
    if let Some(profile) = account.as_ref() {
        let sent = child.stdin.take().is_some_and(|mut pipe| {
            let session = serde_json::json!({"uuid":profile.id.replace('-',""),"name":profile.name,"access_token":profile.token});
            serde_json::to_writer(&mut pipe,&session).is_ok() && writeln!(pipe).is_ok()
        });
        if !sent {
            let _ = child.kill();
            let _ = child.wait();
            return Err("Could not deliver the Minecraft session.".into());
        }
    }
    *guard = Some(child);
    Ok(())
}

#[test]
fn native_options() {
    for (renderer, backend) in [("vulkan", "vulkan"), ("opengl", "gl")] {
        let mut settings = LauncherSettings::default();
        settings.renderer = renderer.into();
        settings.safe_mode = true;
        let cmd = command(Path::new("client"), &settings, Some(" localhost:25565 "));
        assert_eq!(
            cmd.get_args().collect::<Vec<_>>(),
            [
                "--game-version",
                "1.8.9",
                "--backend",
                backend,
                "--safe-mode",
                "--connect",
                "localhost:25565"
            ]
        );
    }
}

#[test]
#[ignore = "needs a packaged client, local game assets and graphics driver"]
fn paired_client_smoke() {
    let settings = LauncherSettings {
        version_id: VERSION.into(),
        renderer: env::var("AETHER_TEST_RENDERER").unwrap_or_else(|_| "vulkan".into()),
        ..Default::default()
    };
    let root = env::temp_dir().join(format!(
        "native-{}-{}",
        settings.renderer,
        std::process::id()
    ));
    fs::create_dir(&root).unwrap();
    let state = AppState {
        game_dir: root.clone(),
        child: Mutex::new(None),
        account: Mutex::new(None),
        skin_cache: Default::default(),
        cancel: Default::default(),
        busy: Default::default(),
        installing: Default::default(),
    };
    assert!(installed());
    launch(&state, settings, None).unwrap();
    assert_eq!(load_settings(&root).version_id, VERSION);
    let mut child = state.child.lock().unwrap().take().unwrap();
    let deadline = Instant::now() + Duration::from_secs(60);
    loop {
        if let Some(status) = child.try_wait().unwrap() {
            let log = fs::read_to_string(root.join("rust/game.log")).unwrap();
            assert!(
                status.success() && log.lines().any(|line| {
                    line.strip_prefix("smoke ok: ")
                        .and_then(|n| n.strip_suffix(" frames"))
                        .and_then(|n| n.parse::<u32>().ok())
                        .is_some_and(|frames| frames >= 120)
                }),
                "{log}"
            );
            break;
        }
        if Instant::now() > deadline {
            let _ = child.kill();
            let _ = child.wait();
            panic!("game did not finish smoke test");
        }
        std::thread::sleep(Duration::from_millis(100));
    }
}
