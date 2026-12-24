package dev.aether.module.impl.interface_;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/**
 * Bounded auto-reconnect configuration. Never retries on bans, invalid sessions, or auth failures.
 */
public final class AutoReconnectModule extends AbstractModule {

    public static final String ID = "qol_auto_reconnect";

    public AutoReconnectModule() {
        super(ModuleMetadata.builder(ID, "Auto Reconnect")
            .category(ModuleCategory.INTERFACE)
            .description("Bounded reconnect with exponential backoff (never retries bans/auth errors)")
            .build());
        addNumber("delaySeconds", "Initial Delay (s)", 5, 2, 30, 1);
        addNumber("maxAttempts", "Max Attempts", 3, 1, 10, 1);
    }

    public static boolean shouldAbortForReason(String disconnectReason) {
        if (disconnectReason == null) return false;
        String lower = disconnectReason.toLowerCase(java.util.Locale.ROOT);
        return lower.contains("banned") || lower.contains("invalid session")
            || lower.contains("not authenticated") || lower.contains("kicked");
    }
}
