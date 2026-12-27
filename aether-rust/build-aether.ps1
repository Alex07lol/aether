$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
try {
    cargo build --locked --profile release-fast -p mako-client --features dev
    if ($LASTEXITCODE -ne 0) { throw 'Aether Rust compilation failed' }
    $out = New-Item -ItemType Directory -Force -Path 'target/AetherRust'
    $source = 'target/release-fast/mako-client.exe'
    $dest = Join-Path $out.FullName 'aether-client.exe'
    Copy-Item -LiteralPath $source -Destination $dest -Force
    if ((Get-FileHash $source).Hash -ne (Get-FileHash $dest).Hash) {
        throw 'Failed to verify the Aether Rust binary'
    }
    Copy-Item -LiteralPath 'LICENSE','THIRD_PARTY_NOTICES.md','AETHER.md' -Destination $out.FullName -Force
    Copy-Item -LiteralPath 'crates/mako-client/assets/aether/OFL.txt' -Destination (Join-Path $out.FullName 'Inter-OFL.txt') -Force
    Copy-Item -LiteralPath 'crates/mako-render/assets/fonts/Tektur-OFL.txt','launcher/licenses/TAURI-MIT.txt','launcher/licenses/TAURI-APACHE-2.0.txt' -Destination $out.FullName -Force
    Copy-Item -LiteralPath 'crates/mako-render/assets/fonts/OFL.txt' -Destination (Join-Path $out.FullName 'Poppins-OFL.txt') -Force
    Write-Output "Aether Rust game ready at $dest"
} finally {
    Pop-Location
}
