"""Publish a signed index of individually downloadable DEFLATE streams."""
import hashlib
import json
import os
from pathlib import Path
import struct
import subprocess
import tempfile
import zipfile


def index(path):
    files = []
    seen = set()
    with zipfile.ZipFile(path) as archive, path.open("rb") as stream:
        for item in archive.infolist():
            name = item.filename
            if (name.lower() in seen or not name.isascii() or
                    any(part in ("", ".", "..") for part in name.split("/")) or
                    "\\" in name or ":" in name or
                    (name != "aether-client.exe" and name.split("/")[0] not in
                     {"lib", "assets", "runtime", "mods", "mods-disabled", "natives"}) or
                    item.compress_type != zipfile.ZIP_DEFLATED or item.flag_bits & 1):
                raise ValueError(f"Unsupported update entry {name!r}")
            seen.add(name.lower())
            stream.seek(item.header_offset + 26)
            filename, extra = struct.unpack("<HH", stream.read(4))
            offset = stream.tell() + filename + extra
            with archive.open(item) as src:
                digest = hashlib.file_digest(src, "sha256").hexdigest()
            files.append(dict(path=name, size=item.file_size, sha256=digest,
                              offset=offset, compressed=item.compress_size))
    with path.open("rb") as src:
        return dict(files=files, archive_size=path.stat().st_size,
                    archive_sha256=hashlib.file_digest(src, "sha256").hexdigest())


def sign(payload, pem):
    raw = json.dumps(payload, separators=(",", ":"), sort_keys=True)
    with tempfile.TemporaryDirectory() as temp:
        message = Path(temp) / "manifest"
        message.write_bytes(raw.encode())
        key = Path(temp) / "key.pem"
        key.write_bytes(pem.encode())
        result = subprocess.run(["openssl", "pkeyutl", "-sign", "-rawin",
                                 "-inkey", str(key), "-in", str(message)],
                                capture_output=True, check=True)
        if len(result.stdout) != 64:
            raise ValueError("Expected an Ed25519 signature")
    return json.dumps(dict(payload=raw, signature=result.stdout.hex()), separators=(",", ":"))


if __name__ == "__main__":
    root = Path("dist/release")
    payload = index(root / "AetherClient-win64.zip")
    payload.update(schema=1, channel=os.environ["CHANNEL"], commit=os.environ["GITHUB_SHA"],
                   sequence=int(os.environ["GITHUB_RUN_NUMBER"]) * 10000 + int(os.environ["GITHUB_RUN_ATTEMPT"]),
                   tag=os.environ["BUILD_TAG"],
                   changelog=subprocess.check_output(["git", "log", "-1", "--format=%s"], encoding="utf8").strip())
    (root / "AetherClient-win64.json").write_text(
        sign(payload, os.environ["SIGNING_KEY"]), encoding="utf8")
