import hashlib
import json
from pathlib import Path
import subprocess
import tempfile
import unittest
import zipfile
import zlib
from update_feed import index, sign


class FeedTest(unittest.TestCase):
    def test_signed_zip64_ranges(self):
        with tempfile.TemporaryDirectory() as temp:
            directory = Path(temp)
            path = directory / "test.zip"
            with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as archive:
                for name in ("mods/client.jar", "assets/empty", "runtime/bin/java.exe"):
                    with archive.open(name, "w", force_zip64=True) as stream:
                        stream.write(name.encode() if "empty" not in name else b"")
            manifest = index(path)
            data = path.read_bytes()
            for entry in manifest["files"]:
                start = entry["offset"]
                raw = zlib.decompress(data[start:start + entry["compressed"]], -15)
                self.assertEqual(hashlib.sha256(raw).hexdigest(), entry["sha256"])
            pem = subprocess.check_output(["openssl", "genpkey", "-algorithm", "ED25519"])
            envelope = json.loads(sign(manifest, pem.decode()))
            msg = directory / "msg"
            msg.write_bytes(envelope["payload"].encode())
            sig = directory / "sig"
            sig.write_bytes(bytes.fromhex(envelope["signature"]))
            key = directory / "key.pem"
            key.write_bytes(pem)
            verify = ["openssl", "pkeyutl", "-verify", "-inkey", str(key), "-rawin",
                      "-in", str(msg), "-sigfile", str(sig)]
            subprocess.run(verify, check=True)
            msg.write_bytes(b"modified")
            self.assertNotEqual(subprocess.run(verify, capture_output=True).returncode, 0)

    def test_unsafe_or_duplicate(self):
        with tempfile.TemporaryDirectory() as temp:
            path = Path(temp) / "test.zip"
            for name in ("mods/../x", "mods/JAR", "saves/level.dat"):
                with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as archive:
                    archive.writestr("mods/jar", b"x")
                    archive.writestr(name, b"x")
                with self.assertRaises(ValueError):
                    index(path)
