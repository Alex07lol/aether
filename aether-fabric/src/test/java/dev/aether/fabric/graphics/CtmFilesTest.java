package dev.aether.fabric.graphics;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

public final class CtmFilesTest {
    private static InputStream image(int w, int h) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(w,h,2), "png", out);
        return new ByteArrayInputStream(out.toByteArray());
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("aether-ctm");
        String base = "assets/minecraft/";
        String name = "optifine/ctm/glass/glass.properties";
        Path ruleFile = root.resolve(base + name);
        try {
            Files.createDirectories(ruleFile.getParent());
            byte[] props = "method=horizontal\nmatchBlocks=glass\ntiles=0-3\n".getBytes("UTF-8");
            Files.write(ruleFile, props);
            Set<String> files = new TreeSet<>();
            CtmFiles.collect(root.toFile(), files);
            if (!files.equals(Collections.singleton(name))) throw new AssertionError("folder");
            Path zip = root.resolve("test.zip");
            try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zip))) {
                for (String entry : new String[]{base + name, base + "optifine/ctm/../bad.properties",
                        base + "other/test.properties", base + "optifine/ctm/glass/0.png"}) {
                    out.putNextEntry(new ZipEntry(entry));
                    out.write(props);
                    out.closeEntry();
                }
            }
            files.clear();
            CtmFiles.collect(zip.toFile(), files);
            if (!files.equals(Collections.singleton(name))) throw new AssertionError("zip");
            CtmRule rule = new CtmRule(CtmFiles.read(new ByteArrayInputStream(props)), name);
            if (!CtmFiles.complete(rule, p -> image(16,16))) throw new AssertionError("valid tiles");
            if (CtmFiles.complete(rule, p -> {
                if (p.endsWith("/3.png")) throw new FileNotFoundException();
                return image(16,16);
            })) throw new AssertionError("missing tile");
            if (CtmFiles.complete(rule, p -> image(32,16)) || CtmFiles.complete(rule, p -> image(512,512)))
                throw new AssertionError("tile dimensions");
            try {
                CtmFiles.read(new ByteArrayInputStream(new byte[16385]));
                throw new AssertionError("oversize");
            } catch (IOException expected) {}
        } finally {
            try (java.util.stream.Stream<Path> entries = Files.walk(root)) {
                for (Path path : entries.sorted(Comparator.reverseOrder()).toArray(Path[]::new)) Files.delete(path);
            }
        }
        int[] original = new int[28];
        for (int i = 0; i < 4; i++) {
            original[i*7+4] = Float.floatToIntBits(i >> 1);
            original[i*7+5] = Float.floatToIntBits(1-(i & 1));
            original[i*7+3] = -1;
        }
        int[] result = CtmUv.map(original,.25F,.5F,.125F,.375F);
        if (result == original || original[4] != 0 || result[3] != -1
                || Float.intBitsToFloat(result[4]) != .25F || Float.intBitsToFloat(result[5]) != .375F
                || Float.intBitsToFloat(result[25]) != .5F || Float.intBitsToFloat(result[26]) != .125F)
            throw new AssertionError("UV orientation or source mutation");
        if (!CtmUv.inside(result,.25F,.5F,.125F,.375F) || CtmUv.inside(original,.25F,.5F,.125F,.375F))
            throw new AssertionError("source tile filter");
        if (!"stained_glass".equals(CtmRule.owner(CtmRule.sprite("minecraft:blocks/glass_red.png")))
                || !"bookshelf".equals(CtmRule.sprite("bookshelf"))) throw new AssertionError("tile owner");
        original[4] = Float.floatToIntBits(.4F);
        if (CtmUv.map(original,0,1,0,1) != original) throw new AssertionError("custom face");
    }
}
