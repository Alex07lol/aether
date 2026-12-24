package dev.aether.fabric.net;

import net.minecraft.client.multiplayer.ServerData;

/** Tracks the most recent multiplayer target and bounded reconnect attempt count. */
public final class AutoReconnectState {

    private static volatile ServerData lastServer;
    private static volatile int attempts;

    private AutoReconnectState() {}

    public static void recordServer(ServerData data) {
        if (data != null) {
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
