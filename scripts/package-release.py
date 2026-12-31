#!/usr/bin/env python3
"""Build the Aether release assets: launcher exe and verified client archive."""
from __future__ import annotations

import hashlib
import os
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DIST = ROOT / "dist" / "AetherClient"
RELEASE = ROOT / "dist" / "release"
LAUNCHER_EXE = Path(os.getenv("AETHER_LAUNCHER_DIR", ROOT.parent / "aether-launcher" / "fabric")) / "src-tauri" / "target" / "release" / "aether-launcher.exe"
FABRIC_JAR = ROOT / "aether-fabric" / "build" / "libs" / "aether-fabric-0.1.0.jar"
RUNTIME_DIRS = ("lib", "assets", "natives", "mods", "mods-disabled", "runtime")
JRE_MODULES = (
    "java.se,jdk.unsupported,jdk.unsupported.desktop,jdk.crypto.ec,"
    "jdk.localedata,jdk.zipfs,jdk.charsets,jdk.management,jdk.jfr,jdk.naming.dns"
)
MINIMUM_JAVA = 25
ZIP_NAME = "AetherClient-win64.zip"
SHA_NAME = ZIP_NAME + ".sha256"
SKIP_NAMES = {".DS_Store", "Thumbs.db", "desktop.ini"}


def java_major(home: Path) -> int:
    try:
        for line in (home / "release").read_text(encoding="utf-8", errors="ignore").splitlines():
            if line.startswith("JAVA_VERSION="):
                version = line.split("=", 1)[1].strip().strip('"')
                head = version.split(".")[0]
                return int(head) if head.isdigit() else 0
    except OSError:
        pass
    return 0


def find_jlink() -> Path | None:
    names = ("jlink.exe", "jlink") if os.name == "nt" else ("jlink",)
    homes: list[Path] = []
    for variable in ("JAVA_HOME", "AETHER_JAVA"):
        value = os.environ.get(variable)
        if value:
            home = Path(value)
            if home.is_file():
                home = home.parent.parent
            homes.append(home)
    found = shutil.which("jlink")
    if found:
        homes.append(Path(found).parent.parent)
    if os.name == "nt":
        for root in (
            Path("C:/Program Files/Eclipse Adoptium"),
            Path("C:/Program Files/Java"),
            Path("C:/Program Files/Microsoft"),
        ):
            if root.is_dir():
                homes.extend(sorted(root.iterdir()))
    for home in homes:
        if java_major(home) < MINIMUM_JAVA:
            continue
        for name in names:
            candidate = home / "bin" / name
            if candidate.is_file():
                return candidate
    return None


def ensure_bundled_runtime() -> None:
    runtime = DIST / "runtime"
    jlink = find_jlink()
    if jlink is None:
        print("jlink was not found. Set JAVA_HOME to a JDK 25 installation.", file=sys.stderr)
        raise SystemExit(1)
    if runtime.exists():
        shutil.rmtree(runtime)
    print(f"building bundled Java runtime with {jlink}...")
    subprocess.run(
        [
            str(jlink),
            "--add-modules",
            JRE_MODULES,
            "--strip-debug",
            "--no-header-files",
            "--no-man-pages",
            "--compress=2",
            "--output",
            str(runtime),
        ],
        check=True,
    )
    release = runtime / "release"
    java = runtime / "bin" / ("java.exe" if os.name == "nt" else "java")
    if not java.is_file() or not release.is_file():
        print("jlink did not produce a usable runtime", file=sys.stderr)
        raise SystemExit(1)
    version = ""
    for line in release.read_text(encoding="utf-8", errors="ignore").splitlines():
        if line.startswith("JAVA_VERSION="):
            version = line.split("=", 1)[1].strip().strip('"')
            break
    major = int(version.split(".")[0]) if version and version.split(".")[0].isdigit() else 0
    if major < MINIMUM_JAVA:
        print(f"bundled runtime is Java {version}, need Java {MINIMUM_JAVA}+", file=sys.stderr)
        raise SystemExit(1)
    print(f"  bundled runtime Java {version}")


def main() -> int:
    for required in (DIST, FABRIC_JAR):
        if not required.exists():
            print(f"missing required path: {required}", file=sys.stderr)
            return 1
    for name in ("lib", "assets", "natives", "mods"):
        if not (DIST / name).is_dir():
            print(f"missing runtime directory: {DIST / name}", file=sys.stderr)
            return 1
    ensure_bundled_runtime()
    if not (DIST / "assets" / "indexes" / "1.8.json").is_file():
        print("missing assets/indexes/1.8.json in dist runtime", file=sys.stderr)
        return 1

    RELEASE.mkdir(parents=True, exist_ok=True)
    zip_path = RELEASE / ZIP_NAME
    sha_path = RELEASE / SHA_NAME
    if zip_path.exists():
        zip_path.unlink()
    if sha_path.exists():
        sha_path.unlink()

    fabric_rel = Path("mods") / FABRIC_JAR.name
    entries: list[tuple[Path, str]] = []
    for directory in RUNTIME_DIRS:
        base = DIST / directory
        if not base.is_dir():
            continue
        for path in sorted(base.rglob("*")):
            if not path.is_file() or path.name in SKIP_NAMES:
                continue
            relative = path.relative_to(DIST).as_posix()
            if relative == fabric_rel.as_posix():
                continue  # replaced with the freshly built mod jar below
            entries.append((path, relative))
    entries.append((FABRIC_JAR, fabric_rel.as_posix()))

    # Never silently package a faster-to-build development executable. The
    # signed manifest authenticates this exact optimized binary.
    rust_exe = ROOT / "aether-rust" / "target" / "release" / "mako-client.exe"
    if not rust_exe.is_file():
        print(f"missing optimized Rust client: {rust_exe}", file=sys.stderr)
        return 1
    expected_rust_hash = os.environ.get("AETHER_RUST_SHA256")
    if expected_rust_hash:
        with rust_exe.open("rb") as source:
            actual_rust_hash = hashlib.file_digest(source, "sha256").hexdigest()
        if actual_rust_hash.lower() != expected_rust_hash.lower():
            print("Rust client hash differs from the expected build hash", file=sys.stderr)
            return 1
    entries.append((rust_exe, "aether-client.exe"))

    total_bytes = sum(path.stat().st_size for path, _ in entries)
    print(f"packing {len(entries)} files, {total_bytes / 1048576:.1f} MiB uncompressed...")
    with zipfile.ZipFile(zip_path, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=1, allowZip64=True) as archive:
        for index, (path, relative) in enumerate(entries, start=1):
            info = zipfile.ZipInfo.from_file(path, arcname=relative)
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = 0o644 << 16
            with path.open("rb") as source, archive.open(info, "w", force_zip64=True) as target:
                while True:
                    chunk = source.read(1024 * 1024)
                    if not chunk:
                        break
                    target.write(chunk)
            if index % 100 == 0 or index == len(entries):
                print(f"  packed {index}/{len(entries)}")

    digest = hashlib.sha256()
    with zip_path.open("rb") as finished:
        while True:
            chunk = finished.read(1024 * 1024)
            if not chunk:
                break
            digest.update(chunk)
    sha256 = digest.hexdigest()
    sha_path.write_text(f"{sha256}  {ZIP_NAME}\n", encoding="ascii", newline="\n")

    launcher_out = RELEASE / "AetherLauncher.exe"
    if LAUNCHER_EXE.is_file():
        shutil.copy2(LAUNCHER_EXE, launcher_out)

    print(f"created {zip_path} ({zip_path.stat().st_size / 1048576:.1f} MiB)")
    print(f"created {sha_path}: {sha256}")
    if launcher_out.is_file():
        print(f"created {launcher_out} ({launcher_out.stat().st_size} bytes)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
