package dev.aether.fabric.service;

import com.google.gson.JsonObject;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.interface_.DiscordRpcModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Pure-Java Discord Rich Presence IPC client (Windows named pipes + Unix domain sockets).
 * Runs all IPC I/O on a background daemon thread so the render thread never blocks.
 */
public final class DiscordIpcClient {

    private static final int OP_HANDSHAKE = 0;
    private static final int OP_FRAME = 1;
    private static final int OP_CLOSE = 2;

    private static final DiscordIpcClient INSTANCE = new DiscordIpcClient();

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> INSTANCE.shutdown(), "Aether-Discord-RPC-Shutdown"));
    }

    private interface Transport extends Closeable {
        void write(byte[] data) throws IOException;
        byte[] readPacket() throws IOException;
    }

    private final Object lock = new Object();
    private Transport transport;
    private String connectedClientId = "";
    private String lastSignature = "";
    private long startEpochSec = System.currentTimeMillis() / 1000L;
    private long lastPollMs;
    private long nextConnectAttemptMs;
    private volatile boolean busy;

    private DiscordIpcClient() {}

    public static DiscordIpcClient instance() {
        return INSTANCE;
    }

    public void tick(Minecraft mc) {
        long now = System.currentTimeMillis();
        if (now - lastPollMs < 1500L) return;
        lastPollMs = now;

        AbstractModule mod = AbstractModule.getModule(DiscordRpcModule.ID);
        boolean enabled = mod != null && mod.isEnabled();
        String rawId = mod != null ? mod.stringValue("clientId", DiscordRpcModule.DEFAULT_APP_ID).trim() : "";
        final String clientId = rawId.isEmpty() ? DiscordRpcModule.DEFAULT_APP_ID : rawId;
        if (!enabled || !isValidAppId(clientId)) {
            if (transport != null) shutdown();
            return;
        }

        boolean showServer = mod.boolValue("showServer", true);
        boolean showDetails = mod.boolValue("showDetails", true);
        boolean showTimer = mod.boolValue("showTimer", true);

        String details = "Minecraft 1.8.9 · Aether";
        String state = "In Menus";
        if (mc != null && mc.theWorld != null) {
            if (mc.isSingleplayer()) {
                state = "Playing Singleplayer";
            } else {
                ServerData sd = mc.getCurrentServerData();
                if (sd != null && sd.serverIP != null && !sd.serverIP.isEmpty()) {
                    state = showServer ? ("Playing on " + sd.serverIP) : "Playing Multiplayer";
                } else {
                    state = "Playing Multiplayer";
                }
            }
        }
        if (!showDetails) {
            details = "Aether Client 1.8.9";
            state = null;
        }

        final String sig = clientId + "|" + details + "|" + (state == null ? "" : state) + "|" + showTimer;
        synchronized (lock) {
            if (transport != null && sig.equals(lastSignature) && clientId.equals(connectedClientId)) {
                return;
            }
            if (transport == null && now < nextConnectAttemptMs) {
                return;
            }
            if (busy) return;
            busy = true;
        }

        final String fDetails = details;
        final String fState = state;
        final long fStart = showTimer ? startEpochSec : 0L;
        Thread t = new Thread(() -> {
            try {
                updatePresence(clientId, fDetails, fState, fStart, sig);
            } finally {
                synchronized (lock) {
                    busy = false;
                }
            }
        }, "Aether-Discord-RPC");
        t.setDaemon(true);
        t.start();
    }

    private void updatePresence(String clientId, String details, String state, long startSec, String sig) {
        synchronized (lock) {
            if (transport != null && !clientId.equals(connectedClientId)) {
                closeTransportLocked();
            }
            if (transport == null) {
                try {
                    transport = openAndHandshake(clientId);
                    connectedClientId = clientId;
                    startEpochSec = System.currentTimeMillis() / 1000L;
                } catch (IOException e) {
                    nextConnectAttemptMs = System.currentTimeMillis() + 15_000L;
                    closeTransportLocked();
                    return;
                }
            }
            try {
                JsonObject payload = buildSetActivityPayload(details, state, startSec);
                transport.write(encodePacket(OP_FRAME, payload.toString()));
                lastSignature = sig;
            } catch (IOException e) {
                nextConnectAttemptMs = System.currentTimeMillis() + 15_000L;
                closeTransportLocked();
            }
        }
    }

    public void shutdown() {
        synchronized (lock) {
            if (transport != null) {
                try {
                    transport.write(encodePacket(OP_CLOSE, "{}"));
                } catch (IOException ignored) {
                }
                closeTransportLocked();
            }
            lastSignature = "";
            connectedClientId = "";
        }
    }

    private void closeTransportLocked() {
        if (transport != null) {
            try {
                transport.close();
            } catch (IOException ignored) {
            }
            transport = null;
        }
    }

    static boolean isValidAppId(String clientId) {
        if (clientId == null || clientId.length() < 16 || clientId.length() > 22) return false;
        for (int i = 0; i < clientId.length(); i++) {
            if (!Character.isDigit(clientId.charAt(i))) return false;
        }
        return true;
    }

    static byte[] encodePacket(int op, String json) {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        ByteBuffer buf = ByteBuffer.allocate(8 + body.length).order(ByteOrder.LITTLE_ENDIAN);
        buf.putInt(op);
        buf.putInt(body.length);
        buf.put(body);
        return buf.array();
    }

    static JsonObject buildSetActivityPayload(String details, String state, long startEpochSec) {
        JsonObject activity = new JsonObject();
        if (details != null && !details.isEmpty()) activity.addProperty("details", details);
        if (state != null && !state.isEmpty()) activity.addProperty("state", state);
        if (startEpochSec > 0L) {
            JsonObject timestamps = new JsonObject();
            timestamps.addProperty("start", startEpochSec);
            activity.add("timestamps", timestamps);
        }
        JsonObject assets = new JsonObject();
        assets.addProperty("large_image", "aether_logo");
        assets.addProperty("large_text", "Aether Client 1.8.9");
        activity.add("assets", assets);

        JsonObject args = new JsonObject();
        args.addProperty("pid", currentPid());
        args.add("activity", activity);

        JsonObject root = new JsonObject();
        root.addProperty("cmd", "SET_ACTIVITY");
        root.add("args", args);
        root.addProperty("nonce", UUID.randomUUID().toString());
        return root;
    }

    private static long currentPid() {
        try {
            String name = java.lang.management.ManagementFactory.getRuntimeMXBean().getName();
            int at = name.indexOf('@');
            if (at > 0) return Long.parseLong(name.substring(0, at));
        } catch (Exception ignored) {
        }
        return 1L;
    }

    private static Transport openAndHandshake(String clientId) throws IOException {
        Transport t = connectPipe();
        try {
            JsonObject hs = new JsonObject();
            hs.addProperty("v", 1);
            hs.addProperty("client_id", clientId);
            t.write(encodePacket(OP_HANDSHAKE, hs.toString()));
            t.readPacket();
            return t;
        } catch (IOException e) {
            try { t.close(); } catch (IOException ignored) {}
            throw e;
        }
    }

    private static Transport connectPipe() throws IOException {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            for (int i = 0; i < 10; i++) {
                String pipe = "\\\\.\\pipe\\discord-ipc-" + i;
                try {
                    final RandomAccessFile raf = new RandomAccessFile(pipe, "rw");
                    return new Transport() {
                        @Override
                        public void write(byte[] data) throws IOException {
                            raf.write(data);
                        }

                        @Override
                        public byte[] readPacket() throws IOException {
                            byte[] hdr = new byte[8];
                            raf.readFully(hdr);
                            int len = ByteBuffer.wrap(hdr).order(ByteOrder.LITTLE_ENDIAN).getInt(4);
                            if (len < 0 || len > 1024 * 1024) throw new IOException("Invalid Discord IPC length");
                            byte[] body = new byte[len];
                            raf.readFully(body);
                            return body;
                        }

                        @Override
                        public void close() throws IOException {
                            raf.close();
                        }
                    };
                } catch (IOException ignored) {
                }
            }
            throw new IOException("Discord IPC pipe not found");
        }

        List<String> dirs = new ArrayList<String>();
        for (String env : new String[] { "XDG_RUNTIME_DIR", "TMPDIR", "TMP", "TEMP" }) {
            String val = System.getenv(env);
            if (val != null && !val.isEmpty()) dirs.add(val);
        }
        dirs.add("/tmp");
        for (String dir : dirs) {
            for (String sub : new String[] { "", "/app/com.discordapp.Discord", "/snap.discord" }) {
                for (int i = 0; i < 10; i++) {
                    File sock = new File(dir + sub, "discord-ipc-" + i);
                    if (!sock.exists()) continue;
                    try {
                        final SocketChannel ch = openUnixSocket(sock.getAbsolutePath());
                        return new Transport() {
                            @Override
                            public void write(byte[] data) throws IOException {
                                ByteBuffer buf = ByteBuffer.wrap(data);
                                while (buf.hasRemaining()) ch.write(buf);
                            }

                            @Override
                            public byte[] readPacket() throws IOException {
                                ByteBuffer hdr = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
                                readFully(ch, hdr);
                                hdr.flip();
                                int len = hdr.getInt(4);
                                if (len < 0 || len > 1024 * 1024) throw new IOException("Invalid Discord IPC length");
                                ByteBuffer body = ByteBuffer.allocate(len);
                                readFully(ch, body);
                                return body.array();
                            }

                            @Override
                            public void close() throws IOException {
                                ch.close();
                            }
                        };
                    } catch (IOException ignored) {
                    }
                }
            }
        }
        throw new IOException("Discord IPC socket not found");
    }

    private static SocketChannel openUnixSocket(String path) throws IOException {
        try {
            Class<?> addrCls = Class.forName("java.net.UnixDomainSocketAddress");
            Method ofMethod = addrCls.getMethod("of", String.class);
            Object addr = ofMethod.invoke(null, path);
            Method openMethod = SocketChannel.class.getMethod("open", java.net.SocketAddress.class);
            return (SocketChannel) openMethod.invoke(null, addr);
        } catch (Exception e) {
            throw new IOException("Unix domain socket unavailable", e);
        }
    }

    private static void readFully(SocketChannel ch, ByteBuffer dst) throws IOException {
        while (dst.hasRemaining()) {
            if (ch.read(dst) < 0) throw new IOException("Discord IPC closed");
        }
    }
}
