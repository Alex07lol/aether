package dev.aether.fabric.net;

import net.minecraft.client.multiplayer.ServerData;

/** Tracks the most recent multiplayer target and bounded reconnect attempt count. */
public final class AutoReconnectState {

    private static final java.util.ArrayList<ServerData> recent = new java.util.ArrayList<>();
    public static java.util.List<ServerData> recent() { return new java.util.ArrayList<>(recent); }
    private static volatile ServerData lastServer;
    private static volatile int attempts;

    private AutoReconnectState() {}

    public static void recordServer(ServerData data) {
        if (data != null && lastServer != data) {
            recent.removeIf(s -> java.util.Objects.equals(s.serverIP, data.serverIP));
            recent.add(0,data);
            if (recent.size()>3) recent.remove(3);
            lastServer = data;
        }
    }

    public static ServerData lastServer() {
        return lastServer;
    }

    public static int attempts() {
        return attempts;
    }

    public static int incrementAttempts() {
        return ++attempts;
    }

    public static void resetAttempts() {
        attempts = 0;
    }
}
