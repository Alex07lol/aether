package dev.aether.fabric.graphics;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Enumerate names only. Minecraft's active resource manager resolves the winning file. */
public final class CtmFiles {
    private static final String BASE = "assets/minecraft/";
    private CtmFiles() {}

    private static void accept(Set<String> files, String name) {
        if (name.length() > 240 || !name.startsWith(BASE)) return;
        String key = name.substring(BASE.length());
        if (key.matches("(optifine|mcpatcher)/ctm/[a-zA-Z0-9_./-]+\\.properties")
                && !key.contains("..")) files.add(key);
    }

    public static void collect(File pack, Set<String> files) throws IOException {
        if (files.size() >= 128) return;
        if (pack.isDirectory()) {
            Path base = pack.toPath().toRealPath();
            for (String root : new String[]{"optifine","mcpatcher"}) {
                Path dir = base.resolve(BASE + root + "/ctm");
                if (!Files.isDirectory(dir) || !dir.toRealPath().startsWith(base)) continue;
                try (java.util.stream.Stream<Path> walk = Files.walk(dir, 8)) {
                    Iterator<Path> it = walk.limit(4096).iterator();
                    while (files.size() < 128 && it.hasNext()) {
                        Path path = it.next();
                        if (Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
                            accept(files, base.relativize(path).toString().replace(File.separatorChar, '/'));
                    }
                }
            }
        } else if (pack.isFile()) {
            try (ZipFile zip = new ZipFile(pack)) {
                Enumeration<? extends ZipEntry> entries = zip.entries();
                for (int n = 0; n < 32768 && files.size() < 128 && entries.hasMoreElements(); n++)
                    accept(files, entries.nextElement().getName());
            }
        }
    }

    public interface Source {
        InputStream open(String path) throws IOException;
    }

    /** Check all files before registering any sprites for this rule. */
    public static boolean complete(CtmRule rule, Source source) {
        for (String path : rule.paths) {
            try (DataInputStream png = new DataInputStream(source.open(path + ".png"))) {
                if (png.readLong() != 0x89504e470d0a1a0aL || png.readInt() != 13 || png.readInt() != 0x49484452)
                    return false;
                int w = png.readInt();
                if (w < 1 || w > 256 || (w & (w-1)) != 0 || png.readInt() != w) return false;
            } catch (IOException badTile) {
                return false;
            }
        }
        return true;
    }

    public static Properties read(InputStream in) throws IOException {
        byte[] data = new byte[16385];
        int n = 0, r;
        while (n < data.length && (r = in.read(data, n, data.length - n)) > 0) n += r;
        if (n == data.length) throw new IOException("Oversize properties");
        Properties p = new Properties();
        p.load(new ByteArrayInputStream(data,0,n));
        return p;
    }
}
