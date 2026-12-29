param(
    [ValidateRange(5, 120)][int]$Seconds = 12,
    [ValidateSet('Baseline','MAX','COMPETITIVE','BALANCED','QUALITY','Setup','Torch','Menu')][string]$Preset='MAX',
    [switch]$NativeScale,
    [ValidateSet('Both','Vulkan','OpenGL')][string]$Renderer='Both',
    [string]$FabricJar='aether-fabric/build/libs/aether-fabric-0.1.0.jar',
    [string]$VulkanJar='luka-vulkan/mc1.8.9/build/libs/astatine-0.1.0+mc1.8.9.jar'
)

$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent $PSScriptRoot
$dist = Join-Path $repo 'dist/AetherClient'
$java = (Get-Command java -ErrorAction Stop).Source
$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$out = Join-Path $repo "bench/renderers-$stamp"
New-Item -ItemType Directory -Path $out -Force | Out-Null

$runs = if ($Renderer -eq 'Both') { @('vulkan','opengl') } else { $Renderer.ToLowerInvariant() }
$results = @()
$previous=@{}
foreach ($key in 'AETHER_BENCH','AETHER_BENCH_CFG','AETHER_BENCH_SCENARIO','AETHER_VIDEO_PRESET','AETHER_NATIVE_SCALE','AETHER_BENCH_CSV') {
    $previous[$key]=[Environment]::GetEnvironmentVariable($key)
    Remove-Item -LiteralPath "Env:$key" -ErrorAction SilentlyContinue
}
try {
foreach ($name in $runs) {
    $run = Join-Path $out $name
    New-Item -ItemType Directory -Path (Join-Path $run 'saves') -Force | Out-Null
    $mods=New-Item -ItemType Directory -Path (Join-Path $run 'mods') -Force
    Get-ChildItem (Join-Path $dist 'mods') -Filter '*.jar' | Where-Object { $_.Name -notmatch '^(astatine-|aether-fabric-)' } | Copy-Item -Destination $mods.FullName
    Copy-Item -LiteralPath (Join-Path $dist 'saves/aether-autoworld') `
        -Destination (Join-Path $run 'saves/aether-autoworld') -Recurse
    if ($name.StartsWith('vulkan')) {
        Copy-Item -LiteralPath (Join-Path $repo $VulkanJar) `
            -Destination (Join-Path $run 'mods/astatine-0.1.0+mc1.8.9.jar')
    }
    $options = Get-Content -LiteralPath (Join-Path $dist 'options.txt')
    $options = $options -replace '^fullscreen:.*$', 'fullscreen:false'
    $options = $options -replace '^enableVsync:.*$', 'enableVsync:false'
    $options = $options -replace '^maxFps:.*$', 'maxFps:260'
    $options = $options -replace '^renderDistance:.*$', 'renderDistance:12'
    $options = $options -replace '^fancyGraphics:.*$', 'fancyGraphics:true' -replace '^renderClouds:.*$', 'renderClouds:true' -replace '^ao:.*$', 'ao:2'
    Set-Content -LiteralPath (Join-Path $run 'options.txt') -Value $options

    $width=1920
    $height=1080
    if ($Preset -eq 'Setup') {
        $width=1280
        $height=720
        New-Item -ItemType File -Path (Join-Path $run '.setup-test') | Out-Null
    } else { $env:AETHER_BENCH = [string]$Seconds }
    Copy-Item (Join-Path $repo $FabricJar) (Join-Path $run 'mods/aether-fabric-0.1.0.jar') -Force
    $env:AETHER_BENCH_CFG = 'optimized'
    if ($NativeScale) { $env:AETHER_NATIVE_SCALE='1' }
    if ($Preset -eq 'Torch') { $env:AETHER_VIDEO_PRESET='QUALITY' }
    elseif ($Preset -notin 'Baseline','Setup','Menu') { $env:AETHER_VIDEO_PRESET=$Preset.ToUpperInvariant() }
    $env:AETHER_BENCH_SCENARIO = 'flight'
    $env:AETHER_BENCH_CSV = Join-Path $out "$name-frames.csv"
    $log = Join-Path $out "$name.log"
    $arguments = @('-Xmx2G',"-Daether.verifyMenu=$($Preset -eq 'Menu')","-Daether.verifySetup=$($Preset -eq 'Setup')","-Daether.verifyTerrain=$($Preset -eq 'Torch')", '--enable-native-access=ALL-UNNAMED',
        "-Djava.library.path=$(Join-Path $dist 'natives')",
        '-DFabricMcEmu=net.minecraft.client.main.Main', '-cp', (Join-Path $dist 'lib/*'),
        'net.fabricmc.loader.impl.launch.knot.KnotClient', '--gameDir', $run,
        '--assetsDir', (Join-Path $dist 'assets'), '--assetIndex', '1.8',
        '--width', "$width", '--height', "$height", '--username', 'Bench',
        '--uuid', '00000000-0000-3000-8000-000000000000', '--accessToken', '0',
        '--version', '1.8.9')
    Write-Host "Running $name"
    $arguments=$arguments | ForEach-Object { if ($_ -match '\s') { '"'+$_+'"' } else { $_ } }
    $proc=Start-Process -FilePath $java -ArgumentList $arguments -RedirectStandardOutput $log -RedirectStandardError "$log.err" -PassThru
    if (!$proc.WaitForExit(($Seconds+140)*1000)) {
        $proc.Kill()
        throw "Timed out. See $log"
    }
    $LASTEXITCODE=$proc.ExitCode
    if ($LASTEXITCODE -ne 0) { throw "$name exited with $LASTEXITCODE; see $log" }
    if ($Preset -eq 'Torch' -and (!(Select-String -Path $log -SimpleMatch 'grass mask') -or !(Select-String -Path $log -SimpleMatch 'light sampled'))) {
        throw "Terrain hooks did not fire. See $log"
    }
    $pattern=if ($Preset -eq 'Menu') {'menu checks passed'} elseif ($Preset -eq 'Setup') {'setup checks passed'} else {'\[Aether\]\[bench\] result'}
    $result = Select-String -LiteralPath $log -Pattern $pattern |
        Select-Object -Last 1
    if (-not $result) { throw "No benchmark result for $name; see $log" }
    $timing = Select-String -LiteralPath $log -SimpleMatch '[Aether][timing]' | Select-Object -Last 1
    if ($timing) {
        Write-Host $timing.Line
        $results += "$name $($timing.Line)"
    }
    Write-Host $result.Line
    $results += "$name $($result.Line)"
}
 } finally {
    foreach ($key in $previous.Keys) {
        if ($null -eq $previous[$key]) { Remove-Item -LiteralPath "Env:$key" -ErrorAction SilentlyContinue }
        else { [Environment]::SetEnvironmentVariable($key,$previous[$key]) }
    }
}
$results | Set-Content -LiteralPath (Join-Path $out 'results.txt')
Write-Host "Results: $out"
