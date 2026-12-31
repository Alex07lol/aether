package dev.aether.fabric.graphics;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Explicitly selected local packs only. Never resolve shaders through server resources. */
final class LocalShaderPack {
    private static final String ENTRY = "shaders/final.fsh";
    private static final int MAX_BYTES = 128 * 1024;

    private LocalShaderPack() {}

    static String read(Path game, String name) throws IOException {
        if (name.isEmpty() || name.length() > 80 || name.startsWith(".")
                || name.contains("/") || name.contains("\\") || name.contains(":") || name.indexOf(0) >= 0)
            throw new IOException("Choose a pack name inside shaderpacks");
        Path root = game.resolve("shaderpacks").toRealPath();
        Path pack = root.resolve(name).toRealPath();
        if (!root.equals(pack.getParent())) throw new IOException("Invalid shader pack location");
        if (Files.isDirectory(pack)) {
            Path source = pack.resolve(ENTRY).toRealPath();
            if (!source.startsWith(pack) || !Files.isRegularFile(source))
                throw new IOException("Invalid shader source");
            try (InputStream in = Files.newInputStream(source)) { return decode(in); }
        }
        if (!Files.isRegularFile(pack) || !name.toLowerCase(java.util.Locale.ROOT).endsWith(".zip")
                || Files.size(pack) > 32L * 1024 * 1024) throw new IOException("Expected a folder or ZIP up to 32 MiB");
        try (ZipFile zip = new ZipFile(pack.toFile())) {
            ZipEntry entry = zip.getEntry(ENTRY);
            if (entry == null || entry.isDirectory()) throw new IOException("Missing " + ENTRY);
            if (entry.getSize() > MAX_BYTES) throw new IOException("Shader exceeds 128 KiB");
            try (InputStream in = zip.getInputStream(entry)) { return decode(in); }
        }
    }

    private static String decode(InputStream in) throws IOException {
        byte[] bytes = new byte[MAX_BYTES + 1];
        int size = 0, n;
        while (size < bytes.length && (n = in.read(bytes, size, bytes.length - size)) > 0) size += n;
        if (size > MAX_BYTES) throw new IOException("Shader exceeds 128 KiB");
        String source = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes, 0, size)).toString();
        if (source.startsWith("\uFEFF")) source = source.substring(1);
        if (source.trim().isEmpty() || source.indexOf(0) >= 0) throw new IOException("Empty or binary shader");
        return source;
    }
}
