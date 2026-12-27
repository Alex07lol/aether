# Pair this workspace's existing Tauri launcher with the verified native game.
$ErrorActionPreference = 'Stop'
$previous = $env:AETHER_RUST_SHA256
Push-Location $PSScriptRoot
try {
    & ./build-aether.ps1
    $env:AETHER_RUST_SHA256 = (Get-FileHash target/AetherRust/aether-client.exe -Algorithm SHA256).Hash
    $manifest = '../launcher-tauri/src-tauri/Cargo.toml'
    cargo build --locked --release --manifest-path $manifest
    if ($LASTEXITCODE -ne 0) { throw 'Aether Launcher build failed' }
    $metadata = cargo metadata --no-deps --locked --format-version 1 --manifest-path $manifest | ConvertFrom-Json
    $launcher = Join-Path $metadata.target_directory 'release/aether-launcher.exe'
    Copy-Item -LiteralPath $launcher -Destination target/AetherRust/AetherLauncher.exe -Force
    Write-Output "Use target/AetherRust/AetherLauncher.exe and select Minecraft 1.8.9 - Rust."
} finally {
    $env:AETHER_RUST_SHA256 = $previous
    Pop-Location
}
