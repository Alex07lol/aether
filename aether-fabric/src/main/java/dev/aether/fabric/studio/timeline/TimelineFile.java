package dev.aether.fabric.studio.timeline;

import java.io.*;
import java.nio.file.*;
import dev.aether.fabric.studio.timeline.TimelineProject.Clip;
import dev.aether.fabric.studio.timeline.TimelineProject.TrackType;

/** Single-recording edit list. Source paths are never read from the sidecar. */
public final class TimelineFile {
    private static final int MAGIC = 0x41455401;
    private static final int LIMIT = 4096;
    private TimelineFile() {}

    public static File sidecar(File source) {
        return new File(source.getAbsolutePath() + ".edits");
    }

    public static void save(File source, TimelineProject project) throws IOException {
        if (source == null || !source.isFile() || project.clips().isEmpty()
                || project.clips().size() > LIMIT || project.markers().size() > LIMIT)
            throw new IOException("Invalid recording or edit count");
        Path target = sidecar(source).toPath();
        Path temp = Files.createTempFile(target.getParent(), "studio-", ".tmp");
        try {
            try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(temp)))) {
                out.writeInt(MAGIC);
                out.writeLong(source.length());
                out.writeLong(source.lastModified());
                out.writeBoolean(project.isSnapEnabled());
                out.writeInt(project.clips().size());
                for (Clip c : project.clips()) {
                    if (c.track != TrackType.VIDEO || !source.getAbsolutePath().equals(c.sourcePath))
                        throw new IOException("Unexpected source");
                    out.writeLong(c.inMs);
                    out.writeLong(c.outMs);
                    out.writeFloat(c.speed);
                }
                out.writeInt(project.markers().size());
                for (long marker : project.markers()) out.writeLong(marker);
            }
            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    public static TimelineProject load(File source, long duration) throws IOException {
        File file = sidecar(source);
        if (!file.isFile()) return null;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(file)))) {
            if (in.readInt() != MAGIC || in.readLong() != source.length() || in.readLong() != source.lastModified())
                throw new IOException("Recording changed");
            TimelineProject project = new TimelineProject(source.getName());
            project.setSnapEnabled(in.readBoolean());
            int count = in.readInt();
            if (count < 1 || count > LIMIT) throw new IOException("Invalid clip count");
            long start = 0, previous = 0;
            for (int i = 0; i < count; i++) {
                long from = in.readLong(), to = in.readLong();
                float speed = in.readFloat();
                if (from < previous || to <= from || to > duration || (speed != .5F && speed != 1F && speed != 2F))
                    throw new IOException("Invalid edit");
                Clip clip = project.appendSavedClip(source.getAbsolutePath(), start, from, to, speed);
                start = clip.endMs();
                previous = to;
            }
            int markers = in.readInt();
            if (markers < 0 || markers > LIMIT) throw new IOException("Invalid marker count");
            previous = -1;
            for (int i = 0; i < markers; i++) {
                long marker = in.readLong();
                if (marker <= previous || marker > duration) throw new IOException("Invalid marker");
                project.addMarker(marker);
                previous = marker;
            }
            return project;
        }
    }
}
