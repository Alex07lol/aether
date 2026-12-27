package dev.aether.fabric.studio.storage;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.CRC32;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Versioned {@code .aethercin} cinematic replay container with periodic checkpoints,
 * compressed event chunks, CRC32 integrity checks, and atomic finalization.
 * Never stores authentication tokens or session secrets.
 */
public final class CinematicContainer {

    public static final int MAGIC = 0x41455443; // AETC
    public static final short VERSION = 1;

    public enum EventType {
        WORLD_INIT(1),
        CHUNK_SNAPSHOT(2),
        BLOCK_CHANGE(3),
        ENTITY_SPAWN(4),
        ENTITY_MOVE(5),
        ENTITY_REMOVE(6),
        PLAYER_STATE(7),
        CHAT_EVENT(8),
        WEATHER_TIME(9),
        PARTICLE_SOUND(10),
        CHECKPOINT(11);

        public final int code;
        EventType(int code) { this.code = code; }

        public static EventType fromCode(int c) {
            for (EventType t : values()) {
                if (t.code == c) return t;
            }
            return PLAYER_STATE;
        }
    }

    public static final class Event {
        public final long timeMs;
        public final EventType type;
        public final byte[] data;

        public Event(long timeMs, EventType type, byte[] data) {
            this.timeMs = timeMs;
            this.type = type == null ? EventType.PLAYER_STATE : type;
            this.data = data == null ? new byte[0] : data;
        }
    }

    public static final class Checkpoint {
        public final long timeMs;
        public final int eventIndex;
        public Checkpoint(long timeMs, int eventIndex) {
            this.timeMs = timeMs;
            this.eventIndex = eventIndex;
        }
    }

    public static final class LoadedReplay {
        public final int dimensionId;
        public final long createdAtMs;
        public final List<Event> events;
        public final List<Checkpoint> checkpoints;
        public final boolean truncated;

        public LoadedReplay(int dimensionId, long createdAtMs, List<Event> events,
                            List<Checkpoint> checkpoints, boolean truncated) {
            this.dimensionId = dimensionId;
            this.createdAtMs = createdAtMs;
            this.events = events;
            this.checkpoints = checkpoints;
            this.truncated = truncated;
        }
    }

    private CinematicContainer() {}

    public static void writeAtomic(File targetFile, int dimensionId, long createdAtMs,
                                   List<Event> events) throws IOException {
        File parent = targetFile.getParentFile();
        if (parent != null && !parent.isDirectory()) parent.mkdirs();
        File tmp = new File(parent, targetFile.getName() + ".tmp");
        try (DataOutputStream out = new DataOutputStream(
                new BufferedOutputStream(new GZIPOutputStream(new FileOutputStream(tmp))))) {
            out.writeInt(MAGIC);
            out.writeShort(VERSION);
            out.writeInt(dimensionId);
            out.writeLong(createdAtMs);
            for (Event ev : events) {
                CRC32 crc = new CRC32();
                crc.update(ev.data);
                out.writeLong(ev.timeMs);
                out.writeByte(ev.type.code);
                out.writeInt(ev.data.length);
                out.writeLong(crc.getValue());
                out.write(ev.data);
            }
        }
        Files.move(tmp.toPath(), targetFile.toPath(),
            StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    public static LoadedReplay readStreaming(File file) throws IOException {
        List<Event> events = new ArrayList<Event>();
        List<Checkpoint> checkpoints = new ArrayList<Checkpoint>();
        boolean truncated = false;
        int dim = 0;
        long created = 0L;
        try (DataInputStream in = new DataInputStream(
                new BufferedInputStream(new GZIPInputStream(new FileInputStream(file))))) {
            int magic = in.readInt();
            if (magic != MAGIC) throw new IOException("Invalid .aethercin magic");
            in.readShort();
            dim = in.readInt();
            created = in.readLong();
            while (true) {
                long timeMs;
                int typeCode;
                int len;
                long expectedCrc;
                try {
                    timeMs = in.readLong();
                    typeCode = in.readUnsignedByte();
                    len = in.readInt();
                    expectedCrc = in.readLong();
                } catch (EOFException eof) {
                    break;
                }
                if (len < 0 || len > 8 * 1024 * 1024) {
                    truncated = true;
                    break;
                }
                byte[] data = new byte[len];
                try {
                    in.readFully(data);
                } catch (EOFException eof) {
                    truncated = true;
                    break;
                }
                CRC32 crc = new CRC32();
                crc.update(data);
                if (crc.getValue() != expectedCrc) {
                    truncated = true;
                    break;
                }
                EventType type = EventType.fromCode(typeCode);
                if (type == EventType.CHECKPOINT) {
                    checkpoints.add(new Checkpoint(timeMs, events.size()));
                }
                events.add(new Event(timeMs, type, data));
            }
        } catch (EOFException eof) {
            truncated = true;
        }
        return new LoadedReplay(dim, created, events, checkpoints, truncated);
    }
}
