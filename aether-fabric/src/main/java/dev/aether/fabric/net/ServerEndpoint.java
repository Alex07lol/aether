package dev.aether.fabric.net;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.IDN;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Pure Java 8 helpers for parsing host/port strings (domain, IPv4, IPv6),
 * deciding when SRV lookup applies, normalizing virtual-host handshake strings,
 * and isolating per-connection metadata without global mutable state.
 */
public final class ServerEndpoint {

    public static final int DEFAULT_PORT = 25565;

    private static final Map<Object, String> CONNECTION_HOSTS =
        Collections.synchronizedMap(new WeakHashMap<Object, String>());
    private static final ThreadLocal<String> PENDING_VIRTUAL_HOST = new ThreadLocal<String>();
    private static final long SRV_CACHE_TTL_NS = TimeUnit.SECONDS.toNanos(30);
    private static final Map<String, CachedSrv> SRV_CACHE = new ConcurrentHashMap<String, CachedSrv>();

    private static final class CachedSrv {
        final String[] target; // null if negative cache
        final long expiresAtNs;

        CachedSrv(String[] target, long expiresAtNs) {
            this.target = target;
            this.expiresAtNs = expiresAtNs;
        }
    }

    private ServerEndpoint() {}

    public static final class Parsed {
        public final String host;
        public final int port;
        public final boolean explicitPort;

        public Parsed(String host, int port, boolean explicitPort) {
            this.host = host;
            this.port = port;
            this.explicitPort = explicitPort;
        }
    }

    /**
     * Parses a user-entered server address ("example.com", "example.com:25566",
     * "1.2.3.4:25565", "[2001:db8::1]:25566", or "2001:db8::1").
     */
    public static Parsed parse(String raw, int fallbackPort) {
        int defaultPort = fallbackPort > 0 && fallbackPort <= 65535 ? fallbackPort : DEFAULT_PORT;
        if (raw == null) return new Parsed("", defaultPort, false);
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return new Parsed("", defaultPort, false);

        if (trimmed.startsWith("[")) {
            int close = trimmed.indexOf(']');
            if (close > 1) {
                String host = trimmed.substring(1, close).trim();
                String rest = trimmed.substring(close + 1).trim();
                if (rest.startsWith(":")) {
                    Integer p = parsePort(rest.substring(1));
                    if (p != null) return new Parsed(host, p, true);
                }
                return new Parsed(host, defaultPort, false);
            }
        }

        int firstColon = trimmed.indexOf(':');
        int lastColon = trimmed.lastIndexOf(':');
        if (firstColon > 0 && firstColon == lastColon) {
            String host = trimmed.substring(0, firstColon).trim();
            Integer p = parsePort(trimmed.substring(firstColon + 1));
            if (p != null) {
                return new Parsed(host, p, true);
            }
        }

        return new Parsed(trimmed, defaultPort, false);
    }

    private static Integer parsePort(String text) {
        try {
            int p = Integer.parseInt(text.trim());
            return (p >= 1 && p <= 65535) ? p : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    /**
     * SRV lookup should only run for domain names on the default port (25565)
     * when no explicit port was supplied.
     */
    public static boolean shouldResolveSrv(String host, int port, boolean explicitPort) {
        if (explicitPort || port != DEFAULT_PORT || host == null) return false;
        String trimmed = host.trim();
        if (trimmed.isEmpty()) return false;
        if (trimmed.indexOf(':') >= 0) return false; // IPv6 literal or host:port
        if (isIpv4Literal(trimmed)) return false;
        return !"localhost".equalsIgnoreCase(trimmed);
    }

    public static boolean isIpv4Literal(String host) {
        String[] parts = host.split("\\.", -1);
        if (parts.length != 4) return false;
        for (String part : parts) {
            if (part.isEmpty() || part.length() > 3) return false;
            for (int i = 0; i < part.length(); i++) {
                if (!Character.isDigit(part.charAt(i))) return false;
            }
            try {
                int v = Integer.parseInt(part);
                if (v < 0 || v > 255) return false;
            } catch (NumberFormatException ignored) {
                return false;
            }
        }
        return true;
    }

    /**
     * Normalizes an entered server address to the clean virtual hostname for
     * C00Handshake / server-list status without leaking ports or trailing dots.
     */
    public static String virtualHost(String entered, String fallbackEndpoint) {
        if (entered == null || entered.trim().isEmpty()) return fallbackEndpoint;
        String cleaned = entered.trim();
        if (cleaned.endsWith(".")) cleaned = cleaned.substring(0, cleaned.length() - 1);
        Parsed parsed = parse(cleaned, DEFAULT_PORT);
        String host = parsed.host;
        if (host.endsWith(".")) host = host.substring(0, host.length() - 1);
        if (host.isEmpty() || (fallbackEndpoint != null && fallbackEndpoint.indexOf('\0') >= 0)) {
            return fallbackEndpoint;
        }
        if (host.indexOf(':') >= 0) {
            // IPv6 literal: keep as-is without IDN mangling
            return host;
        }
        try {
            String ascii = IDN.toASCII(host, IDN.USE_STD3_ASCII_RULES);
            return ascii.length() <= 253 ? ascii : fallbackEndpoint;
        } catch (IllegalArgumentException invalid) {
            return fallbackEndpoint;
        }
    }

    public static void setPendingVirtualHost(String host) {
        if (host == null || host.isEmpty()) {
            PENDING_VIRTUAL_HOST.remove();
        } else {
            PENDING_VIRTUAL_HOST.set(host);
        }
    }

    public static String consumePendingVirtualHost() {
        String host = PENDING_VIRTUAL_HOST.get();
        PENDING_VIRTUAL_HOST.remove();
        return host;
    }

    public static void attachVirtualHost(Object connection, String host) {
        if (connection == null) return;
        if (host == null || host.isEmpty()) {
            CONNECTION_HOSTS.remove(connection);
        } else {
            CONNECTION_HOSTS.put(connection, host);
        }
    }

    public static String virtualHostFor(Object connection) {
        return connection == null ? null : CONNECTION_HOSTS.get(connection);
    }

    public static void clearConnection(Object connection) {
        if (connection != null) {
            CONNECTION_HOSTS.remove(connection);
        }
        PENDING_VIRTUAL_HOST.remove();
    }

    /**
     * Cross-platform SRV fallback via DNS-over-HTTPS when vanilla JNDI DNS
     * fails to answer _minecraft._tcp.<host> (e.g. IPv6-mapped local DNS stubs).
     */
    public static String[] resolveSrvFallback(String host) {
        if (!shouldResolveSrv(host, DEFAULT_PORT, false)) return null;
        String cleanHost = host.trim().toLowerCase(Locale.ROOT);
        if (cleanHost.endsWith(".")) cleanHost = cleanHost.substring(0, cleanHost.length() - 1);
        long now = System.nanoTime();
        CachedSrv cached = SRV_CACHE.get(cleanHost);
        if (cached != null && now < cached.expiresAtNs) {
            return cached.target == null ? null : new String[]{cached.target[0], cached.target[1]};
        }
        String srvName = "_minecraft._tcp." + cleanHost;
        String[] resolved = queryDohSrv("https://cloudflare-dns.com/dns-query?name=", srvName);
        if (resolved == null) {
            resolved = queryDohSrv("https://dns.google/resolve?name=", srvName);
        }
        if (SRV_CACHE.size() > 128) SRV_CACHE.clear();
        SRV_CACHE.put(cleanHost, new CachedSrv(resolved, now + SRV_CACHE_TTL_NS));
        return resolved == null ? null : new String[]{resolved[0], resolved[1]};
    }

    private static String[] queryDohSrv(String baseUrl, String srvName) {
        HttpURLConnection conn = null;
        try {
            String spec = baseUrl + URLEncoder.encode(srvName, "UTF-8") + "&type=SRV";
            conn = (HttpURLConnection) new URL(spec).openConnection();
            conn.setConnectTimeout(1500);
            conn.setReadTimeout(2000);
            conn.setRequestProperty("Accept", "application/dns-json");
            if (conn.getResponseCode() != 200) return null;
            try (InputStreamReader reader = new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8)) {
                JsonObject root = new JsonParser().parse(reader).getAsJsonObject();
                if (!root.has("Answer") || !root.get("Answer").isJsonArray()) return null;
                JsonArray answers = root.getAsJsonArray("Answer");
                String[] best = null;
                int bestPriority = Integer.MAX_VALUE;
                for (JsonElement elem : answers) {
                    if (!elem.isJsonObject()) continue;
                    JsonObject ans = elem.getAsJsonObject();
                    if (!ans.has("type") || ans.get("type").getAsInt() != 33 || !ans.has("data")) continue;
                    SrvRecord rec = parseSrvRecordData(ans.get("data").getAsString());
                    if (rec != null && rec.priority < bestPriority) {
                        bestPriority = rec.priority;
                        best = new String[]{rec.target, Integer.toString(rec.port)};
                    }
                }
                return best;
            }
        } catch (Exception ignored) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    public static final class SrvRecord {
        public final int priority;
        public final int weight;
        public final int port;
        public final String target;

        SrvRecord(int priority, int weight, int port, String target) {
            this.priority = priority;
            this.weight = weight;
            this.port = port;
            this.target = target;
        }
    }

    /** Parses DNS SRV RDATA ("priority weight port target"). */
    public static SrvRecord parseSrvRecordData(String data) {
        if (data == null) return null;
        String[] parts = data.trim().split("\\s+");
        if (parts.length < 4) return null;
        try {
            int priority = Integer.parseInt(parts[0]);
            int weight = Integer.parseInt(parts[1]);
            int port = Integer.parseInt(parts[2]);
            String target = parts[3].trim();
            if (target.endsWith(".")) target = target.substring(0, target.length() - 1);
            if (port < 1 || port > 65535 || target.isEmpty() || ".".equals(target)) return null;
            return new SrvRecord(priority, weight, port, target);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
