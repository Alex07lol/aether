# Aether Rust for Windows

Development fork of [MakoClient](https://github.com/makoclient/makoclient/tree/313a5392524007bb99c7245ddef10945cfdd6e6d), GPL-3.0-only. Upstream copyrights and notices remain with their respective authors. Modified by the Aether project on 2026-12-27. Changes include Aether menus, artwork, module navigation, Snaplook, Confirm Disconnect, local cape support, disabled upstream service integrations, OpenGL shader compatibility and a session interface for the existing Aether launcher.

## Run

Keep AetherLauncher.exe and aether-client.exe together. Open AetherLauncher.exe, select Minecraft 1.8.9 · Rust and choose Vulkan or OpenGL. This version uses your own Minecraft assets, including %APPDATA%/.minecraft/versions/1.8.9/1.8.9.jar. No Java runtime is required for native play. Fabric remains a separate version with its own modules and settings.

The launcher checks the paired executable hash and sends an authenticated session over a private stdin pipe. Use the launcher for Microsoft login. In-game account switching currently supports offline names only. Online-mode servers require a valid Minecraft session.

Settings and game.log live in the rust subdirectory of the launcher game directory. For standalone use, AETHER_RUST_CONFIG_DIR overrides the default %APPDATA%/aether-rust. Open the cape picker to load local PNG and GIF files from aether/capes under the launcher game directory. Imported images are resampled for display and the originals are preserved. Click a cape to equip or remove it. Reopen the picker after adding files.

By default cape selection stays local. Setting AETHER_SHARED_CAPES=1 before startup enables read-only built-in cape lookup. This sends other players' UUIDs to Aether's cape registry without the server address or session credentials. Publishing and downloading custom capes are not implemented. Studio lists local aether/replays files only. The HUD editor, secondary menus and module set still differ from Fabric.

## Build

From aether-rust run ./build-with-launcher.ps1 using Rust with MSVC and the existing sibling launcher-tauri project. Rebuild both after every game binary change so the embedded hash stays current. The output is target/AetherRust. Only the existing Aether launcher is packaged. To regenerate the Aether control artwork from sibling aether-fabric sources, run python tools/fabric_art.py with JDK 25. The prebuilt art is included in this tree.

This is a local development build. Review artwork permissions before redistribution and provide the complete corresponding source and build scripts for this modified GPL game. See LICENSE and THIRD_PARTY_NOTICES.md. Independent of Mojang, Microsoft and the upstream Mako team.
