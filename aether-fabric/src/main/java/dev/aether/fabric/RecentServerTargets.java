package dev.aether.fabric;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** Shared by the server-list ping threads and the Join screen. */
public final class RecentServerTargets {
    private static final long LIFETIME = TimeUnit.SECONDS.toNanos(60);
    private final Map<String, Target> recent = new LinkedHashMap<>();
    private static volatile String directHost;

    /** Original host from a launcher --server join, used to keep the virtual host on the wire. */
    public static void setDirectHost(String host) {
        directHost = host;
    }

    public static String directHost() {
        return directHost;
    }

    public static String virtualHost(String entered, String endpoint) {
        String host = entered.trim();
        if (host.endsWith(":25565")) host = host.substring(0, host.length() - 6);
        if (host.endsWith(".")) host = host.substring(0, host.length() - 1);
        if (host.isEmpty() || host.indexOf(':') >= 0 || endpoint.indexOf('\0') >= 0) return endpoint;
        try {
            String ascii = java.net.IDN.toASCII(host, java.net.IDN.USE_STD3_ASCII_RULES);
            return ascii.length() <= 253 ? ascii : endpoint;
        } catch (IllegalArgumentException invalid) {
            return endpoint;
        }
    }

    private static final class Target {
        final String host, port;
        final long time;

        Target(String[] address, long now) {
            host = address[0];
            port = address[1];
            time = now;
        }
    }

    // Reuse the successful list lookup for Join, including when the OS resolver is intermittent.
    public synchronized String[] cached(String host, long now) {
        String key = host.toLowerCase(Locale.ROOT);
        Target saved = recent.get(key);
        if (saved == null) return null;
        if (now - saved.time < LIFETIME) return new String[]{saved.host, saved.port};
        recent.remove(key);
        return null;
    }

    public synchronized String[] resolve(String host, String[] address, long now) {
        if (address == null || address.length != 2 || host.isEmpty()) return address;
        String key = host.toLowerCase(Locale.ROOT);
        if (host.equalsIgnoreCase(address[0]) && "25565".equals(address[1])) {
            String[] previous = cached(host, now);
            if (previous != null) return previous;
        } else {
            recent.remove(key);
            if (recent.size() >= 128) recent.remove(recent.keySet().iterator().next());
            recent.put(key, new Target(address, now));
        }
        return address;
    }
}
