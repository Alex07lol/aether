package dev.aether.rendering;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Prepares a native renderer binary for loading, without ever loading it.
 * <p>
 * The loader's job is to answer three questions safely: is there a binary for this platform, is it
 * the binary we shipped (digest match), and can it be placed somewhere only this client writes. It
 * returns a status rather than throwing so the launch path can turn each failure into the sentence
 * the player needs - "your GPU has no Vulkan 1.2 device" is actionable, a stack trace is not - and
 * so a failed renderer can never take the OpenGL path down with it.
 * <p>
 * The copy is atomic (temp file then move) and the digest is re-checked after the move, which
 * covers a download that was still in flight and an antivirus rewrite in the same step.
 */
public final class NativeLoader {

    /** Why preparation ended the way it did. */
    public enum Status {
        /** The binary is present, verified and in place. */
        READY,
        /** No binary is published for this operating system or architecture. */
        UNSUPPORTED_PLATFORM,
        /** The packaged resource is not there. */
        MISSING,
        /** The file's digest does not match the spec. */
        CHECKSUM_MISMATCH,
        /** The copy itself failed (permissions, disk, a locked file). */
        EXTRACT_FAILED,
        /** The spec or the paths would leave the sandbox. */
        UNSAFE_PATH
    }

    /** The outcome of one preparation. */
    public static final class Result {
        private final Status status;
        private final Path path;
        private final String detail;

        private Result(Status status, Path path, String detail) {
            this.status = status;
            this.path = path;
            this.detail = detail == null ? "" : detail;
        }

        public static Result ready(Path path) {
            return new Result(Status.READY, path, "");
        }

        public static Result failed(Status status, String detail) {
            return new Result(status, null, detail);
        }

        public Status status() {
            return status;
        }

        public boolean isReady() {
            return status == Status.READY;
        }

        public Path path() {
            return path;
        }

        public String detail() {
            return detail;
        }

        /** The single line the launcher or the settings row shows. */
        public String message() {
            switch (status) {
                case READY:
                    return "Renderer native library verified.";
                case UNSUPPORTED_PLATFORM:
                    return "No renderer binary is published for this platform" + suffix();
                case MISSING:
                    return "The renderer native library is missing from the installation" + suffix();
                case CHECKSUM_MISMATCH:
                    return "The renderer native library failed its integrity check" + suffix();
                case EXTRACT_FAILED:
                    return "The renderer native library could not be unpacked" + suffix();
                case UNSAFE_PATH:
                default:
                    return "Refused an unsafe renderer library path" + suffix();
            }
        }

        private String suffix() {
            return detail.isEmpty() ? "." : ": " + detail + ".";
        }

        @Override
        public String toString() {
            return status + (path == null ? "" : " " + path);
        }
    }

    private NativeLoader() {
    }

    /**
     * Verifies the packaged binary and copies it into the client's own cache folder.
     *
     * @param spec the published binary
     * @param resourceDirectory where the jar unpacked its natives (inside the client folder)
     * @param cacheRoot the folder the client owns for extracted natives
     */
    public static Result prepare(NativeLibrarySpec spec, Path resourceDirectory, Path cacheRoot) {
        if (spec == null || resourceDirectory == null || cacheRoot == null) {
            return Result.failed(Status.UNSAFE_PATH, "no spec or directory");
        }
        NativeLibrarySpec.Platform current = NativeLibrarySpec.Platform.current();
        if (current == null || current != spec.platform()) {
            return Result.failed(Status.UNSUPPORTED_PLATFORM,
                current == null ? "unknown platform" : current.key() + " needs " + spec.platform().key());
        }
        try {
            Path sourceRoot = resourceDirectory.toAbsolutePath().normalize();
            Path source = sourceRoot.resolve(spec.fileName()).normalize();
            if (!source.startsWith(sourceRoot)) {
                return Result.failed(Status.UNSAFE_PATH, spec.fileName());
            }
            if (!Files.isRegularFile(source)) {
                return Result.failed(Status.MISSING, source.getFileName().toString());
            }
            String sourceDigest = sha256(source);
            if (!sourceDigest.equals(spec.sha256())) {
                return Result.failed(Status.CHECKSUM_MISMATCH,
                    "expected " + shortDigest(spec.sha256()) + ", found " + shortDigest(sourceDigest));
            }

            Path targetRoot = cacheRoot.toAbsolutePath().normalize();
            Path targetDirectory = targetRoot.resolve(spec.cacheDirectoryName()).normalize();
            if (!targetDirectory.startsWith(targetRoot)) {
                return Result.failed(Status.UNSAFE_PATH, spec.cacheDirectoryName());
            }
            Path target = targetDirectory.resolve(spec.fileName()).normalize();
            if (!target.startsWith(targetRoot)) {
                return Result.failed(Status.UNSAFE_PATH, spec.fileName());
            }
            Files.createDirectories(targetDirectory);

            if (Files.isRegularFile(target) && spec.sha256().equals(sha256(target))) {
                return Result.ready(target);
            }

            Path staging = targetDirectory.resolve(spec.fileName() + ".partial");
            copy(source, staging);
            if (!spec.sha256().equals(sha256(staging))) {
                Files.deleteIfExists(staging);
                return Result.failed(Status.CHECKSUM_MISMATCH, "the copy did not verify");
            }
            try {
                Files.move(staging, target, StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicUnsupported) {
                Files.move(staging, target, StandardCopyOption.REPLACE_EXISTING);
            }
            if (!spec.sha256().equals(sha256(target))) {
                return Result.failed(Status.EXTRACT_FAILED, "the file changed while it was written");
            }
            return Result.ready(target);
        } catch (IOException failed) {
            return Result.failed(Status.EXTRACT_FAILED, failed.getMessage());
        } catch (RuntimeException failed) {
            return Result.failed(Status.EXTRACT_FAILED, String.valueOf(failed.getMessage()));
        }
    }

    /** @return the lower-case hex SHA-256 of a file, or "" when it cannot be read. */
    public static String sha256(Path file) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            InputStream input = Files.newInputStream(file);
            try {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = input.read(buffer)) > 0) {
                    digest.update(buffer, 0, read);
                }
            } finally {
                input.close();
            }
            byte[] bytes = digest.digest();
            StringBuilder hex = new StringBuilder(bytes.length * 2);
            for (byte value : bytes) {
                hex.append(Character.forDigit((value >> 4) & 0xF, 16));
                hex.append(Character.forDigit(value & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException impossible) {
            return "";
        } catch (IOException unreadable) {
            return "";
        }
    }

    /** @return the first twelve hex characters, enough to compare two digests by eye. */
    public static String shortDigest(String digest) {
        if (digest == null) {
            return "";
        }
        return digest.length() <= 12 ? digest : digest.substring(0, 12);
    }

    private static void copy(Path source, Path target) throws IOException {
        Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
    }

    /**
     * Hands a verified path to the JVM.
     * <p>
     * Kept separate from {@link #prepare} so the file pipeline is testable without loading anything,
     * and so the call site must pass a path that came from a {@link Result#isReady() ready} result.
     *
     * @return true when the library was accepted; a {@link UnsatisfiedLinkError} is reported, not
     *     thrown, because the caller's job is to fall back to OpenGL
     */
    public static boolean loadIntoJvm(Path verifiedPath) {
        if (verifiedPath == null || !Files.isRegularFile(verifiedPath)) {
            return false;
        }
        try {
            System.load(verifiedPath.toAbsolutePath().toString());
            return true;
        } catch (UnsatisfiedLinkError failed) {
            return false;
        } catch (SecurityException blocked) {
            return false;
        }
    }
}
