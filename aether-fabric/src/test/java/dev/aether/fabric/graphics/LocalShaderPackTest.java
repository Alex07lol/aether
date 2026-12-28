package dev.aether.fabric.graphics;

import java.io.IOException;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.zip.*;

public final class LocalShaderPackTest {
    private static void reject(Path game, String name) throws Exception {
        try { LocalShaderPack.read(game, name); throw new AssertionError("Accepted " + name); }
        catch (IOException expected) { }
    }

    public static void main(String[] args) throws Exception {
        Path game = Files.createTempDirectory("aether-shader");
        try {
            Path root = game.resolve("shaderpacks");
            Path file = root.resolve("Sample One/shaders/final.fsh");
            Files.createDirectories(file.getParent());
            String source = "#version 120\nvoid main() {}";
            Files.write(file, ("\uFEFF" + source).getBytes(StandardCharsets.UTF_8));
            if (!source.equals(LocalShaderPack.read(game,"Sample One"))) throw new AssertionError("folder");
            try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(root.resolve("Sample.zip")))) {
                zip.putNextEntry(new ZipEntry("shaders/final.fsh"));
                zip.write(source.getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
            if (!source.equals(LocalShaderPack.read(game,"Sample.zip"))) throw new AssertionError("zip");
            for (String name : new String[]{"../Sample One", "a/b", "a\\b", "C:pack", "", "Missing"}) reject(game,name);
            for (byte[] invalid : new byte[][]{new byte[0], new byte[131073], {0,1}, {(byte)0xff}}) {
                Files.write(file, invalid);
                reject(game,"Sample One");
            }
            Files.delete(file);
            reject(game,"Sample One");
        } finally {
            try (java.util.stream.Stream<Path> all = Files.walk(game)) {
                for (Path file : all.sorted(Comparator.reverseOrder()).toArray(Path[]::new)) Files.delete(file);
            }
        }
    }
}
