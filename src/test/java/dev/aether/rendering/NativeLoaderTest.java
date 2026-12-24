package dev.aether.rendering;

import dev.aether.TestSupport;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Guards the native runtime pipeline without loading anything: a binary is only handed on when its
 * digest matches, a file name cannot escape the client's folder, a missing or corrupt file is
 * reported by status (never an exception), and an extraction that was interrupted is repaired on the
 * next attempt.
 */
public final class NativeLoaderTest {

    public static void main(String[] args) throws Exception {
        NativeLibrarySpec.Platform platform = NativeLibrarySpec.Platform.current();
        TestSupport.assertTrue(platform != null,
            "the test host must be a platform Aether publishes natives for");
        TestSupport.assertEquals("windows-x64", NativeLibrarySpec.Platform.WINDOWS_X64.key(),
            "platform keys are stable strings");

        Path root = Files.createTempDirectory("aether-native");
        Path resources = root.resolve("natives");
        Path cache = root.resolve("cache");
        Files.createDirectories(resources);
        try {
            Path binary = resources.resolve("aether_vk.dll");
            byte[] payload = "not really a library, but a real file".getBytes(StandardCharsets.UTF_8);
            Files.write(binary, payload);
            String digest = NativeLoader.sha256(binary);
            TestSupport.assertEquals(64, digest.length(), "SHA-256 is a 64-character hex string");
            TestSupport.assertEquals(digest, digest.toLowerCase(), "reported in lower case");

            NativeLibrarySpec spec = new NativeLibrarySpec("aether_vk", "1.0.0", platform,
                "aether_vk.dll", digest.toUpperCase());
            NativeLoader.Result ready = NativeLoader.prepare(spec, resources, cache);
            TestSupport.assertTrue(ready.isReady(), "a verified binary is accepted: " + ready.message());
            TestSupport.assertTrue(Files.isRegularFile(ready.path()), "and copied into the cache");
            TestSupport.assertEquals(digest, NativeLoader.sha256(ready.path()), "with a matching digest");
            TestSupport.assertTrue(ready.path().startsWith(cache.toAbsolutePath().normalize()),
                "inside the client's own folder");
            TestSupport.assertTrue(ready.path().getParent().getFileName().toString().contains("1.0.0"),
                "under a versioned directory");

            NativeLoader.Result again = NativeLoader.prepare(spec, resources, cache);
            TestSupport.assertTrue(again.isReady(), "a second prepare reuses the verified copy");
            TestSupport.assertEquals(ready.path(), again.path(), "the same path");

            // A corrupted extraction is repaired rather than trusted.
            Files.write(ready.path(), "tampered".getBytes(StandardCharsets.UTF_8));
            NativeLoader.Result repaired = NativeLoader.prepare(spec, resources, cache);
            TestSupport.assertTrue(repaired.isReady(), "a tampered cache copy is replaced");
            TestSupport.assertEquals(digest, NativeLoader.sha256(repaired.path()), "with the real bytes");

            NativeLibrarySpec wrongDigest = new NativeLibrarySpec("aether_vk", "1.0.0", platform,
                "aether_vk.dll", repeat('a', 64));
            NativeLoader.Result mismatch = NativeLoader.prepare(wrongDigest, resources, cache);
            TestSupport.assertEquals(NativeLoader.Status.CHECKSUM_MISMATCH, mismatch.status(),
                "a digest that does not match is refused");
            TestSupport.assertTrue(mismatch.message().contains("integrity"), "with a clear message");

            NativeLibrarySpec missing = new NativeLibrarySpec("aether_vk", "1.0.0", platform,
                "missing.dll", repeat('b', 64));
            NativeLoader.Result absent = NativeLoader.prepare(missing, resources, cache);
            TestSupport.assertEquals(NativeLoader.Status.MISSING, absent.status(),
                "an absent binary is reported missing");

            NativeLibrarySpec.Platform other = platform == NativeLibrarySpec.Platform.WINDOWS_X64
                ? NativeLibrarySpec.Platform.LINUX_X64 : NativeLibrarySpec.Platform.WINDOWS_X64;
            NativeLoader.Result unsupported = NativeLoader.prepare(
                new NativeLibrarySpec("aether_vk", "1.0.0", other, "aether_vk.dll", digest), resources, cache);
            TestSupport.assertEquals(NativeLoader.Status.UNSUPPORTED_PLATFORM, unsupported.status(),
                "a binary for another platform is refused");

            boolean refused = false;
            try {
                new NativeLibrarySpec("aether_vk", "1.0.0", platform, "../escape.dll", digest);
            } catch (IllegalArgumentException expected) {
                refused = true;
            }
            TestSupport.assertTrue(refused, "a file name with a parent step is refused at construction");

            refused = false;
            try {
                new NativeLibrarySpec("aether_vk", "1.0.0", platform, "sub/dir.dll", digest);
            } catch (IllegalArgumentException expected) {
                refused = true;
            }
            TestSupport.assertTrue(refused, "so is one with a separator");

            refused = false;
            try {
                new NativeLibrarySpec("aether_vk", "1.0.0", platform, "aether_vk.dll", "not-a-digest");
            } catch (IllegalArgumentException expected) {
                refused = true;
            }
            TestSupport.assertTrue(refused, "a spec without a real digest is refused");

            TestSupport.assertEquals("", NativeLoader.sha256(root.resolve("nothing.bin")),
                "an unreadable file hashes to nothing rather than throwing");
            TestSupport.assertEquals(12, NativeLoader.shortDigest(digest).length(),
                "short digests are comparable by eye");
            TestSupport.assertTrue(!NativeLoader.loadIntoJvm(root.resolve("nothing.bin")),
                "the JVM loader refuses a path that is not a file");
        } finally {
            deleteTree(root);
        }
    }

    private static String repeat(char c, int count) {
        StringBuilder out = new StringBuilder(count);
        for (int i = 0; i < count; i++) {
            out.append(c);
        }
        return out.toString();
    }

    private static void deleteTree(Path root) {
        try {
            Files.walk(root)
                .sorted(java.util.Comparator.reverseOrder())
                .forEach(path -> {
                    try {
                        Files.deleteIfExists(path);
                    } catch (java.io.IOException ignored) {
                    }
                });
        } catch (java.io.IOException ignored) {
        }
    }
}
