package dev.aether.fabric.net;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Mako/Apollo-inspired server module restriction policy.
 * Temporarily restricts specified modules for the duration of a server connection,
 * preserves user preferences, and restores them automatically on disconnect.
 */
public final class ServerModulePolicy {

    private static final Map<String, String> RESTRICTIONS = new LinkedHashMap<String, String>();
    private static final Map<String, Boolean> SAVED_STATES = new LinkedHashMap<String, Boolean>();

    private ServerModulePolicy() {}

    public static synchronized void applyRestriction(String moduleId, String reason,
                                                     boolean currentlyEnabled, Runnable disableAction) {
        if (moduleId == null || moduleId.trim().isEmpty()) return;
        String id = moduleId.trim();
        RESTRICTIONS.put(id, (reason == null || reason.trim().isEmpty()) ? "Restricted by server" : reason.trim());
        if (!SAVED_STATES.containsKey(id)) {
            SAVED_STATES.put(id, currentlyEnabled);
        }
        if (currentlyEnabled && disableAction != null) {
            disableAction.run();
        }
    }

    public static synchronized boolean isRestricted(String moduleId) {
        return moduleId != null && RESTRICTIONS.containsKey(moduleId);
    }

    public static synchronized String reason(String moduleId) {
        return moduleId == null ? null : RESTRICTIONS.get(moduleId);
    }

    public static synchronized Set<String> restrictedIds() {
        return Collections.unmodifiableSet(RESTRICTIONS.keySet());
    }

    public static synchronized Map<String, Boolean> clearAll() {
        Map<String, Boolean> toRestore = new LinkedHashMap<String, Boolean>(SAVED_STATES);
        RESTRICTIONS.clear();
        SAVED_STATES.clear();
        return toRestore;
    }
}
