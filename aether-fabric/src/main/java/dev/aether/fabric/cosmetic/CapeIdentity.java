package dev.aether.fabric.cosmetic;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.function.Predicate;

/** Registry keys for one player. Never resolve a name alias on authenticated servers. */
final class CapeIdentity {
    final String name, primary, alias;

    CapeIdentity(UUID id, String name, boolean offlineServer) {
        this.name = name;
        primary = key(id);
        String candidate = offlineServer && name != null && name.matches("[A-Za-z0-9_]{3,16}")
                ? key(offlineId(name)) : null;
        alias = primary.equals(candidate) ? null : candidate;
    }

    static UUID offlineId(String name) {
        return UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
    }

    private static String key(UUID id) {
        return id.toString().replace("-", "");
    }

    String resolve(Predicate<String> available) {
        if (available.test(primary)) return primary;
        return alias != null && available.test(alias) ? alias : null;
    }
}
