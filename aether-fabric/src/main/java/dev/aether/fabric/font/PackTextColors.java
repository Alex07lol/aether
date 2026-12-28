package dev.aether.fabric.font;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/** OptiFine/MCPatcher color.properties text.code.0 through text.code.31. */
public final class PackTextColors {
    private PackTextColors() {}

    public static int[] load(InputStream input, int[] vanilla) throws IOException {
        byte[] buffer = new byte[65537];
        int size = 0;
        while (size < buffer.length) {
            int read = input.read(buffer, size, buffer.length - size);
            if (read <= 0) break;
            size += read;
        }
        if (size == buffer.length) return vanilla;
        Properties props = new Properties();
        try {
            props.load(new ByteArrayInputStream(buffer, 0, size));
        } catch (IllegalArgumentException malformed) {
            return vanilla;
        }
        int[] palette = vanilla.clone();
        for (int i = 0; i < Math.min(32, palette.length); i++) {
            String rgb = props.getProperty("text.code." + i, "").trim();
            if (rgb.startsWith("#")) rgb = rgb.substring(1);
            if (rgb.matches("[a-fA-F0-9]{6}")) palette[i] = Integer.parseInt(rgb, 16);
        }
        return palette;
    }
}
