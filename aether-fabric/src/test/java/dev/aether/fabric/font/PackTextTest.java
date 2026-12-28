package dev.aether.fabric.font;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

public final class PackTextTest {
    public static void main(String[] args) throws Exception {
        int[] base = new int[32];
        java.util.Arrays.fill(base, 123);
        String props = "text.code.0=000000\ntext.code.31=#ABCDEF\ntext.code.2=oops\ntext.code.32=ffffff\n";
        int[] colors = PackTextColors.load(new ByteArrayInputStream(props.getBytes(StandardCharsets.US_ASCII)), base);
        if (colors[0] != 0 || colors[31] != 0xabcdef || colors[2] != 123 || base[0] != 123)
            throw new AssertionError("palette");
        if (PackTextColors.load(new ByteArrayInputStream(new byte[65537]), base) != base)
            throw new AssertionError("size guard");
    }
}
