package dev.aether.fabric.net;

/**
 * Optional, default-off developer diagnostics for tracing the multiplayer
 * connection and authentication lifecycle without exposing credentials.
 * Enable with -Daether.networkDiagnostics=true.
 */
public final class NetworkDiagnostics {

    private static volatile boolean enabled = Boolean.getBoolean("aether.networkDiagnostics");
    private static volatile long attemptStartNs;

    private NetworkDiagnostics() {}

    public static boolean isEnabled() {
        return enabled;
    }

    public static void setEnabled(boolean value) {
        enabled = value;
    }

    public static void startAttempt(String host, int port) {
        if (!enabled) return;
        attemptStartNs = System.nanoTime();
        logNet("Connection attempt started");
        logNet("Requested host: " + (host == null ? "<none>" : host));
        logNet("Requested port: " + port);
    }

    public static void logSrv(String host, int port) {
        if (!enabled) return;
        logNet("SRV lookup completed -> " + host + ":" + port + elapsedSuffix());
    }

    public static void logEndpoint(String host, int port) {
        if (!enabled) return;
        logNet("Resolved endpoint: " + host + ":" + port + elapsedSuffix());
    }

    public static void logTcpConnected(String host, int port) {
        if (!enabled) return;
        logNet("TCP connection established (" + host + ":" + port + ")" + elapsedSuffix());
    }

    public static void logHandshake(int protocol, String wireHost, int port) {
        if (!enabled) return;
        logNet("Protocol version: " + protocol);
        logNet("Handshake sent (host=" + wireHost + ", port=" + port + ")" + elapsedSuffix());
    }

    public static void logAuthSession(String sessionType, boolean initialized, boolean expired) {
        if (!enabled) return;
        logAuth("Session type: " + sessionType);
        logAuth("Session initialized: " + initialized);
        logAuth("Session expired: " + expired);
    }

    public static void logEncryptionRequested() {
        if (!enabled) return;
        logNet("Encryption requested" + elapsedSuffix());
    }

    public static void logAuthCompleted() {
        if (!enabled) return;
        logAuth("Session authentication completed" + elapsedSuffix());
    }

    public static void logLoginSuccess() {
        if (!enabled) return;
        logNet("Login successful" + elapsedSuffix());
    }

    public static void logWorldInitialized() {
        if (!enabled) return;
        logNet("World initialized" + elapsedSuffix());
    }

    public static void logFailure(String category, String detail, Throwable error) {
        if (!enabled) return;
        String msg = category + (detail != null && !detail.isEmpty() ? ": " + detail : "");
        if (error != null) {
            msg += " (" + error.getClass().getSimpleName()
                + (error.getMessage() != null ? ": " + error.getMessage() : "") + ")";
        }
        logNet(msg + elapsedSuffix());
    }

    private static String elapsedSuffix() {
        long start = attemptStartNs;
        if (start == 0L) return "";
        long ms = Math.max(0L, (System.nanoTime() - start) / 1_000_000L);
        return " [" + ms + " ms]";
    }

    private static void logNet(String message) {
        System.out.println("[Aether/Network] " + message);
    }

    private static void logAuth(String message) {
        System.out.println("[Aether/Auth] " + message);
    }
}
