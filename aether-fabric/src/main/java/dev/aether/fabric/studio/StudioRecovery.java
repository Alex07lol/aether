package dev.aether.fabric.studio;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Atomic recording manifest writer and interrupted-recording crash recovery helper.
 * Never deletes potentially recoverable recordings automatically.
 */
public final class StudioRecovery {

    public static final String MANIFEST_NAME = "recording.manifest";

    private StudioRecovery() {}

    public static void writeManifest(File sessionDir, String state, long durationMs, boolean incomplete)
            throws IOException {
        if (!sessionDir.isDirectory() && !sessionDir.mkdirs()) {
            throw new IOException("Cannot create studio session directory: " + sessionDir);
        }
        File target = new File(sessionDir, MANIFEST_NAME);
        File tmp = new File(sessionDir, MANIFEST_NAME + ".tmp");
        String content = "state=" + state + "\ndurationMs=" + durationMs + "\nincomplete=" + incomplete + "\n";
        Files.write(tmp.toPath(), content.getBytes(StandardCharsets.UTF_8));
        Files.move(tmp.toPath(), target.toPath(),
            StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    public static List<File> findInterruptedSessions(File studioRoot) {
        List<File> out = new ArrayList<File>();
        if (studioRoot == null || !studioRoot.isDirectory()) return out;
        File[] dirs = studioRoot.listFiles();
        if (dirs == null) return out;
        for (File dir : dirs) {
            if (!dir.isDirectory()) continue;
            File manifest = new File(dir, MANIFEST_NAME);
            if (!manifest.isFile()) continue;
            try {
                String text = new String(Files.readAllBytes(manifest.toPath()), StandardCharsets.UTF_8);
                if (text.contains("state=RECORDING")) {
                    out.add(dir);
                }
            } catch (IOException ignored) {
            }
        }
        return out;
    }
}
