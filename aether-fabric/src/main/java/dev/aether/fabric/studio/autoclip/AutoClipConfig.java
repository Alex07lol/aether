package dev.aether.fabric.studio.autoclip;

import org.lwjgl.input.Keyboard;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Persistent configuration for Aether Studio's AutoClip highlight system.
 * Disabled by default so ordinary Minecraft gameplay pays zero runtime overhead.
 */
public final class AutoClipConfig {

    public enum InterruptionPolicy {
        TRACKED_OPPONENT_ONLY("Tracked Opponent Only"),
        ANY_PLAYER_DAMAGE("Any Player Damage"),
        ANY_DAMAGE("Any Damage");

        public final String label;
        InterruptionPolicy(String label) { this.label = label; }
        public InterruptionPolicy next() {
            InterruptionPolicy[] v = values();
            return v[(ordinal() + 1) % v.length];
        }
    }

    public enum AmbiguousDamagePolicy {
        CONSERVATIVE_RESET("Conservative Reset"),
        IGNORE_AMBIGUOUS("Ignore Ambiguous");

        public final String label;
        AmbiguousDamagePolicy(String label) { this.label = label; }
        public AmbiguousDamagePolicy next() {
            return this == CONSERVATIVE_RESET ? IGNORE_AMBIGUOUS : CONSERVATIVE_RESET;
        }
    }

    public enum ServerDetectionMode {
        AUTO("Auto"),
        HYPIXEL("Hypixel"),
        GENERIC("Generic");

        public final String label;
        ServerDetectionMode(String label) { this.label = label; }
        public ServerDetectionMode next() {
            ServerDetectionMode[] v = values();
            return v[(ordinal() + 1) % v.length];
        }
    }

    public enum NotificationPosition {
        BOTTOM_RIGHT("Bottom Right"),
        TOP_RIGHT("Top Right");

        public final String label;
        NotificationPosition(String label) { this.label = label; }
        public NotificationPosition next() {
            return this == BOTTOM_RIGHT ? TOP_RIGHT : BOTTOM_RIGHT;
        }
    }

    private static final AutoClipConfig INSTANCE = new AutoClipConfig();

    // General
    public volatile boolean enabled = false;
    public volatile boolean normalKills = true;
    public volatile boolean finalKills = true;
    public volatile boolean bedDestruction = true;
    public volatile boolean longCombos = false;
    public volatile boolean multiKills = false;
    public volatile int manualClipKey = Keyboard.KEY_F7;

    // Combat
    public volatile int minConsecutiveHits = 4;
    public volatile int comboInactivitySec = 6;
    public volatile InterruptionPolicy interruptionPolicy = InterruptionPolicy.TRACKED_OPPONENT_ONLY;
    public volatile AmbiguousDamagePolicy ambiguousDamagePolicy = AmbiguousDamagePolicy.CONSERVATIVE_RESET;
    public volatile int longComboThreshold = 8;
    public volatile int maxCandidateDurationSec = 60;
    public volatile ServerDetectionMode serverDetectionMode = ServerDetectionMode.AUTO;

    // Recording & Buffer
    public volatile int preCombatSec = 10;
    public volatile int postEventSec = 5;
    public volatile int replayBufferSec = 60;
    public volatile int maxRetainedSec = 180;
    public volatile int memoryLimitMb = 128;
    public volatile boolean tempDiskBuffer = true;
    public volatile int diskBufferLimitMb = 512;

    // Confirmation
    public volatile int acceptKey = Keyboard.KEY_F8;
    public volatile int rejectKey = Keyboard.KEY_F6;
    public volatile int confirmationTimeoutSec = 15;
    public volatile int maxPendingHighlights = 4;
    public volatile NotificationPosition notificationPosition = NotificationPosition.BOTTOM_RIGHT;
    public volatile boolean overlapMerging = true;
    public volatile int mergeIntervalSec = 10;

    // Processing
    public volatile boolean autoProcessWithBlur = false;
    public volatile String blurConfigName = "";
    public volatile boolean deferProcessingUntilIdle = true;

    private Path configFile;

    AutoClipConfig() {}

    public static AutoClipConfig instance() {
        return INSTANCE;
    }

    public synchronized void load(File gameDir) {
        if (gameDir == null) return;
        configFile = gameDir.toPath().resolve("aether").resolve("autoclip.properties");
        if (!Files.isRegularFile(configFile)) return;
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(configFile)) {
            p.load(in);
            enabled = bool(p, "enabled", enabled);
            normalKills = bool(p, "normalKills", normalKills);
            finalKills = bool(p, "finalKills", finalKills);
            bedDestruction = bool(p, "bedDestruction", bedDestruction);
            longCombos = bool(p, "longCombos", longCombos);
            multiKills = bool(p, "multiKills", multiKills);
            manualClipKey = integer(p, "manualClipKey", manualClipKey, 0, 255);

            minConsecutiveHits = integer(p, "minConsecutiveHits", minConsecutiveHits, 1, 20);
            comboInactivitySec = integer(p, "comboInactivitySec", comboInactivitySec, 2, 30);
            interruptionPolicy = parseEnum(p.getProperty("interruptionPolicy"), InterruptionPolicy.class, interruptionPolicy);
            ambiguousDamagePolicy = parseEnum(p.getProperty("ambiguousDamagePolicy"), AmbiguousDamagePolicy.class, ambiguousDamagePolicy);
            longComboThreshold = integer(p, "longComboThreshold", longComboThreshold, 4, 30);
            maxCandidateDurationSec = integer(p, "maxCandidateDurationSec", maxCandidateDurationSec, 15, 180);
            serverDetectionMode = parseEnum(p.getProperty("serverDetectionMode"), ServerDetectionMode.class, serverDetectionMode);

            preCombatSec = integer(p, "preCombatSec", preCombatSec, 0, 30);
            postEventSec = integer(p, "postEventSec", postEventSec, 1, 20);
            replayBufferSec = integer(p, "replayBufferSec", replayBufferSec, 15, 300);
            maxRetainedSec = integer(p, "maxRetainedSec", maxRetainedSec, 30, 600);
            memoryLimitMb = integer(p, "memoryLimitMb", memoryLimitMb, 32, 512);
            tempDiskBuffer = bool(p, "tempDiskBuffer", tempDiskBuffer);
            diskBufferLimitMb = integer(p, "diskBufferLimitMb", diskBufferLimitMb, 128, 4096);

            acceptKey = integer(p, "acceptKey", acceptKey, 0, 255);
            rejectKey = integer(p, "rejectKey", rejectKey, 0, 255);
            confirmationTimeoutSec = integer(p, "confirmationTimeoutSec", confirmationTimeoutSec, 5, 60);
            maxPendingHighlights = integer(p, "maxPendingHighlights", maxPendingHighlights, 1, 10);
            notificationPosition = parseEnum(p.getProperty("notificationPosition"), NotificationPosition.class, notificationPosition);
            overlapMerging = bool(p, "overlapMerging", overlapMerging);
            mergeIntervalSec = integer(p, "mergeIntervalSec", mergeIntervalSec, 3, 30);

            autoProcessWithBlur = bool(p, "autoProcessWithBlur", autoProcessWithBlur);
            blurConfigName = p.getProperty("blurConfigName", blurConfigName);
            deferProcessingUntilIdle = bool(p, "deferProcessingUntilIdle", deferProcessingUntilIdle);
        } catch (IOException ignored) {
        }
    }

    public synchronized void save() {
        if (configFile == null) return;
        Properties p = new Properties();
        p.setProperty("enabled", Boolean.toString(enabled));
        p.setProperty("normalKills", Boolean.toString(normalKills));
        p.setProperty("finalKills", Boolean.toString(finalKills));
        p.setProperty("bedDestruction", Boolean.toString(bedDestruction));
        p.setProperty("longCombos", Boolean.toString(longCombos));
        p.setProperty("multiKills", Boolean.toString(multiKills));
        p.setProperty("manualClipKey", Integer.toString(manualClipKey));

        p.setProperty("minConsecutiveHits", Integer.toString(minConsecutiveHits));
        p.setProperty("comboInactivitySec", Integer.toString(comboInactivitySec));
        p.setProperty("interruptionPolicy", interruptionPolicy.name());
        p.setProperty("ambiguousDamagePolicy", ambiguousDamagePolicy.name());
        p.setProperty("longComboThreshold", Integer.toString(longComboThreshold));
        p.setProperty("maxCandidateDurationSec", Integer.toString(maxCandidateDurationSec));
        p.setProperty("serverDetectionMode", serverDetectionMode.name());

        p.setProperty("preCombatSec", Integer.toString(preCombatSec));
        p.setProperty("postEventSec", Integer.toString(postEventSec));
        p.setProperty("replayBufferSec", Integer.toString(replayBufferSec));
        p.setProperty("maxRetainedSec", Integer.toString(maxRetainedSec));
        p.setProperty("memoryLimitMb", Integer.toString(memoryLimitMb));
        p.setProperty("tempDiskBuffer", Boolean.toString(tempDiskBuffer));
        p.setProperty("diskBufferLimitMb", Integer.toString(diskBufferLimitMb));

        p.setProperty("acceptKey", Integer.toString(acceptKey));
        p.setProperty("rejectKey", Integer.toString(rejectKey));
        p.setProperty("confirmationTimeoutSec", Integer.toString(confirmationTimeoutSec));
        p.setProperty("maxPendingHighlights", Integer.toString(maxPendingHighlights));
        p.setProperty("notificationPosition", notificationPosition.name());
        p.setProperty("overlapMerging", Boolean.toString(overlapMerging));
        p.setProperty("mergeIntervalSec", Integer.toString(mergeIntervalSec));

        p.setProperty("autoProcessWithBlur", Boolean.toString(autoProcessWithBlur));
        p.setProperty("blurConfigName", blurConfigName != null ? blurConfigName : "");
        p.setProperty("deferProcessingUntilIdle", Boolean.toString(deferProcessingUntilIdle));

        try {
            Files.createDirectories(configFile.getParent());
            try (OutputStream out = Files.newOutputStream(configFile)) {
                p.store(out, "Aether Studio AutoClip Configuration");
            }
        } catch (IOException ignored) {
        }
    }

    private static boolean bool(Properties p, String k, boolean def) {
        String v = p.getProperty(k);
        return v == null ? def : Boolean.parseBoolean(v);
    }

    private static int integer(Properties p, String k, int def, int min, int max) {
        String v = p.getProperty(k);
        if (v == null) return def;
        try {
            return Math.max(min, Math.min(max, Integer.parseInt(v.trim())));
        } catch (NumberFormatException ignored) {
            return def;
        }
    }

    private static <E extends Enum<E>> E parseEnum(String val, Class<E> cls, E def) {
        if (val == null || val.trim().isEmpty()) return def;
        try {
            return Enum.valueOf(cls, val.trim());
        } catch (IllegalArgumentException ignored) {
            return def;
        }
    }
}
