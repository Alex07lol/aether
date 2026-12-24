package dev.aether.rendering;

import java.util.Locale;

/**
 * The description of one native renderer binary: what it is called, which platform and
 * architecture it was built for, its version and the SHA-256 it must hash to.
 * <p>
 * The digest is not optional. Everything in {@link NativeLoader} exists because a client that loads
 * a native library from a writable folder is one corrupted download or one malicious file away from
 * running arbitrary code at game start; pinning the expected hash turns that into a refusal with a
 * message instead.
 */
public final class NativeLibrarySpec {

    /** The platform identifiers this client can select a binary for. */
    public enum Platform {
        WINDOWS_X64("windows-x64", "windows", "amd64"),
        LINUX_X64("linux-x64", "linux", "amd64");

        private final String key;
        private final String osToken;
        private final String archToken;

        Platform(String key, String osToken, String archToken) {
            this.key = key;
            this.osToken = osToken;
            this.archToken = archToken;
        }

        public String key() {
            return key;
        }

        /** @return the platform for this JVM, or null when it is not one Aether ships natives for. */
        public static Platform current() {
            String os = System.getProperty("os.name", "").toLowerCase(Locale.ENGLISH);
            String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ENGLISH);
            boolean x64 = arch.contains("amd64") || arch.contains("x86_64") || arch.equals("x64");
            if (!x64) {
                return null;
            }
            if (os.contains("win")) {
                return WINDOWS_X64;
            }
            if (os.contains("linux")) {
                return LINUX_X64;
            }
            return null;
        }
    }

    private final String id;
    private final String version;
    private final Platform platform;
    private final String fileName;
    private final String sha256;

    public NativeLibrarySpec(String id, String version, Platform platform, String fileName, String sha256) {
        if (id == null || id.trim().isEmpty()) {
            throw new IllegalArgumentException("A native library needs an id.");
        }
        if (version == null || version.trim().isEmpty()) {
            throw new IllegalArgumentException("A native library needs a version.");
        }
        if (platform == null) {
            throw new IllegalArgumentException("A native library needs a platform.");
        }
        if (!isSafeFileName(fileName)) {
            throw new IllegalArgumentException("Unsafe native library file name: " + fileName);
        }
        if (sha256 == null || !sha256.matches("[0-9a-fA-F]{64}")) {
            throw new IllegalArgumentException("A native library needs a SHA-256 digest.");
        }
        this.id = id.trim();
        this.version = version.trim();
        this.platform = platform;
        this.fileName = fileName;
        this.sha256 = sha256.toLowerCase(Locale.ENGLISH);
    }

    /**
     * @return true when the name is a bare file name: no separators, no parent step, no drive
     *     letter. This is the check that stops a spec (or a config file that produced one) from
     *     pointing the loader at a path of its choosing.
     */
    public static boolean isSafeFileName(String candidate) {
        if (candidate == null || candidate.isEmpty() || candidate.length() > 128) {
            return false;
        }
        if (candidate.contains("/") || candidate.contains("\\") || candidate.contains("..")) {
            return false;
        }
        if (candidate.contains(":") || candidate.startsWith(".")) {
            return false;
        }
        for (int i = 0; i < candidate.length(); i++) {
            char c = candidate.charAt(i);
            if (c < 0x20 || c == 0x7F) {
                return false;
            }
        }
        return true;
    }

    public String id() {
        return id;
    }

    public String version() {
        return version;
    }

    public Platform platform() {
        return platform;
    }

    public String fileName() {
        return fileName;
    }

    public String sha256() {
        return sha256;
    }

    /** The folder name a verified copy is cached under: stable per id and version. */
    public String cacheDirectoryName() {
        return id + "-" + version + "-" + platform.key();
    }

    @Override
    public String toString() {
        return id + " " + version + " (" + platform.key() + ", " + fileName + ")";
    }
}
