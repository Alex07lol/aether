package dev.aether.launcher;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Reads and writes the game's own {@code servers.dat} (gzip-compressed NBT), so the launcher's
 * server list is the same one Minecraft shows in its multiplayer screen rather than a parallel
 * list that drifts away from it.
 */
final class ServerStore {

    static final class Entry {
        final String name;
        final String ip;

        Entry(String name, String ip) {
            this.name = name;
            this.ip = ip;
        }
    }

    private final Path file;

    ServerStore(Path gameDir) {
        this.file = gameDir.resolve("servers.dat");
    }

    Path file() {
        return file;
    }

    List<Entry> load() {
        List<Entry> servers = new ArrayList<>();
        if (!Files.isRegularFile(file)) {
            return servers;
        }
        try (InputStream raw = Files.newInputStream(file);
             DataInputStream in = new DataInputStream(new GZIPInputStream(raw))) {
            byte type = in.readByte();
            if (type != 10) {
                return servers;
            }
            readString(in);
            Object root = readPayload(in, type);
            Object list = root instanceof Map ? ((Map<?, ?>) root).get("servers") : null;
            if (!(list instanceof List)) {
                return servers;
            }
            for (Object item : (List<?>) list) {
                if (!(item instanceof Map)) {
                    continue;
                }
                Map<?, ?> server = (Map<?, ?>) item;
                Object name = server.get("name");
                Object ip = server.get("ip");
                if (ip instanceof String && !((String) ip).trim().isEmpty()) {
                    servers.add(new Entry(name instanceof String ? (String) name : (String) ip, (String) ip));
                }
            }
        } catch (IOException | RuntimeException unreadable) {
            return servers;
        }
        return servers;
    }

    /** Appends a server, rewriting the file only after the new bytes parse back correctly. */
    boolean add(String name, String ip) {
        if (name == null || name.trim().isEmpty() || ip == null || ip.trim().isEmpty()) {
            return false;
        }
        List<Entry> servers = load();
        servers.add(new Entry(name.trim(), ip.trim()));
        return save(servers);
    }

    private boolean save(List<Entry> servers) {
        try {
            byte[] encoded = encode(servers);
            if (decodeNames(encoded).size() != servers.size()) {
                return false;
            }
            Path temp = file.resolveSibling("servers.dat.tmp");
            Files.write(temp, encoded);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException | RuntimeException failure) {
            return false;
        }
    }

    private static List<String> decodeNames(byte[] data) throws IOException {
        List<String> names = new ArrayList<>();
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(data)))) {
            if (in.readByte() != 10) {
                return names;
            }
            readString(in);
            Object root = readPayload(in, (byte) 10);
            Object list = root instanceof Map ? ((Map<?, ?>) root).get("servers") : null;
            if (list instanceof List) {
                for (Object item : (List<?>) list) {
                    if (item instanceof Map) {
                        Object name = ((Map<?, ?>) item).get("name");
                        names.add(String.valueOf(name));
                    }
                }
            }
        }
        return names;
    }

    private static byte[] encode(List<Entry> servers) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (OutputStream gzip = new GZIPOutputStream(bytes);
             DataOutputStream out = new DataOutputStream(gzip)) {
            out.writeByte(10);
            writeString(out, "");
            writeNamed(servers, out);
            out.writeByte(0);
        }
        return bytes.toByteArray();
    }

    private static void writeNamed(List<Entry> servers, DataOutputStream out) throws IOException {
        out.writeByte(9);
        writeString(out, "servers");
        out.writeByte(10);
        out.writeInt(servers.size());
        for (Entry server : servers) {
            out.writeByte(8);
            writeString(out, "name");
            writeString(out, server.name);
            out.writeByte(8);
            writeString(out, "ip");
            writeString(out, server.ip);
            out.writeByte(8);
            writeString(out, "icon");
            writeString(out, "");
            out.writeByte(1);
            writeString(out, "acceptTextures");
            out.writeByte(0);
            out.writeByte(0);
        }
    }

    private static void writeString(DataOutputStream out, String value) throws IOException {
        byte[] utf = value.getBytes("UTF-8");
        out.writeShort(utf.length);
        out.write(utf);
    }

    private static String readString(DataInputStream in) throws IOException {
        int length = in.readUnsignedShort();
        byte[] utf = new byte[length];
        in.readFully(utf);
        return new String(utf, "UTF-8");
    }

    private static Object readPayload(DataInputStream in, byte type) throws IOException {
        switch (type) {
            case 1:
                return in.readByte();
            case 2:
                return in.readShort();
            case 3:
                return in.readInt();
            case 4:
                return in.readLong();
            case 5:
                return in.readFloat();
            case 6:
                return in.readDouble();
            case 7: {
                byte[] data = new byte[in.readInt()];
                in.readFully(data);
                return data;
            }
            case 8:
                return readString(in);
            case 9: {
                byte elementType = in.readByte();
                int size = in.readInt();
                List<Object> values = new ArrayList<>(Math.max(0, size));
                for (int i = 0; i < size; i++) {
                    values.add(readPayload(in, elementType));
                }
                return values;
            }
            case 10: {
                Map<String, Object> values = new LinkedHashMap<>();
                byte childType;
                while ((childType = in.readByte()) != 0) {
                    String name = readString(in);
                    values.put(name, readPayload(in, childType));
                }
                return values;
            }
            case 11: {
                int[] values = new int[in.readInt()];
                for (int i = 0; i < values.length; i++) {
                    values[i] = in.readInt();
                }
                return values;
            }
            default:
                return null;
        }
    }
}
