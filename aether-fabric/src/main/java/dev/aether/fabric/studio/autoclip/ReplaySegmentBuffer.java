package dev.aether.fabric.studio.autoclip;

import dev.aether.fabric.service.NotificationService;
import dev.aether.fabric.studio.ReplaySession;
import dev.aether.fabric.studio.StudioExporter;
import dev.aether.fabric.util.AetherExecutors;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Reference-counted segment retention & zero-reencode clip exporter layered on top of
 * {@link ReplaySession}'s existing {@code .buffer/seg_*.ts} rolling buffer.
 */
public final class ReplaySegmentBuffer {

    public static final class RetainedSegment {
        public final File file;
        public final long startEpochMs;
        public final long endEpochMs;
        public final long sizeBytes;
        public int refCount;

        RetainedSegment(File file, long startEpochMs, long endEpochMs, long sizeBytes) {
            this.file = file;
            this.startEpochMs = startEpochMs;
            this.endEpochMs = endEpochMs;
            this.sizeBytes = sizeBytes;
        }
    }

    private final Map<String, RetainedSegment> pinned = new LinkedHashMap<String, RetainedSegment>();
    private File retainedDir;
    private long retainedBytes;

    public synchronized void clearAll() {
        for (RetainedSegment seg : pinned.values()) {
            if (seg.file.getParentFile() != null && seg.file.getParentFile().equals(retainedDir)) {
                seg.file.delete();
            }
        }
        pinned.clear();
        retainedBytes = 0L;
    }

    public synchronized long retainedBytes() {
        return retainedBytes;
    }

    public synchronized int pinnedSegmentCount() {
        return pinned.size();
    }

    /**
     * Snapshots/pins existing buffer segments overlapping {@code [startEpochMs, endEpochMs]}
     * into a dedicated retained cache directory so the rolling ring can wrap without losing footage.
     *
     * @return list of pinned segment file paths, or empty if resource limits prevent retention.
     */
    public synchronized List<String> retainRange(File gameDir, File bufferDir,
                                                 long startEpochMs, long endEpochMs,
                                                 AutoClipConfig cfg) {
        if (bufferDir == null || !bufferDir.isDirectory()) return java.util.Collections.emptyList();
        if (retainedDir == null) {
            retainedDir = new File(ReplaySession.replaysDir(gameDir), ".autoclip-retained");
        }
        if (!retainedDir.isDirectory() && !retainedDir.mkdirs()) {
            return java.util.Collections.emptyList();
        }
        File[] segs = bufferDir.listFiles((d, name) -> name.startsWith("seg_") && name.endsWith(".ts"));
        if (segs == null || segs.length == 0) return java.util.Collections.emptyList();
        Arrays.sort(segs, Comparator.comparingLong(File::lastModified));

        long maxDiskBytes = (long) Math.max(128, cfg.diskBufferLimitMb) * 1024L * 1024L;
        List<String> keys = new ArrayList<String>();
        for (File seg : segs) {
            long len = seg.length();
            if (len <= 0L) continue;
            long segEnd = seg.lastModified();
            long segStart = segEnd - 2500L;
            if (segEnd < startEpochMs - 2500L || segStart > endEpochMs + 2500L) continue;

            String key = seg.getName() + "_" + segEnd;
            RetainedSegment existing = pinned.get(key);
            if (existing != null) {
                existing.refCount++;
                keys.add(key);
                continue;
            }
            if (retainedBytes + len > maxDiskBytes) {
                NotificationService.push(NotificationService.Level.WARNING, "AutoClip Buffer",
                    "Disk retention limit (" + cfg.diskBufferLimitMb + " MB) reached", 3500L);
                break;
            }
            File copy = new File(retainedDir, key + ".ts");
            try {
                if (!copy.isFile()) {
                    Files.copy(seg.toPath(), copy.toPath());
                }
                RetainedSegment rs = new RetainedSegment(copy, segStart, segEnd, copy.length());
                rs.refCount = 1;
                pinned.put(key, rs);
                retainedBytes += rs.sizeBytes;
                keys.add(key);
            } catch (IOException ignored) {
            }
        }
        return keys;
    }

    public synchronized void releaseKeys(List<String> keys) {
        if (keys == null || keys.isEmpty()) return;
        for (String key : keys) {
            RetainedSegment seg = pinned.get(key);
            if (seg == null) continue;
            seg.refCount--;
            if (seg.refCount <= 0) {
                pinned.remove(key);
                retainedBytes = Math.max(0L, retainedBytes - seg.sizeBytes);
                seg.file.delete();
            }
        }
    }

    public static File highlightsDir(File gameDir) {
        File dir = new File(ReplaySession.replaysDir(gameDir), "highlights");
        if (!dir.isDirectory()) dir.mkdirs();
        return dir;
    }

    /**
     * Exports an accepted highlight cleanly using FFmpeg stream copy (keyframe-aware trim)
     * after post-event footage finishes arriving, then releases retained segment references.
     */
    public void exportAcceptedAsync(File gameDir, File bufferDir,
                                    PendingHighlightManager.HighlightEntry entry,
                                    AutoClipConfig cfg,
                                    java.util.function.Consumer<File> onComplete) {
        AetherExecutors.io().execute(() -> {
            List<String> finalKeys = new ArrayList<String>(entry.pinnedKeys);
            try {
                long waitMs = entry.clipEndEpochMs - System.currentTimeMillis();
                if (waitMs > 0L && waitMs <= 25000L) {
                    Thread.sleep(waitMs + 350L);
                }
                // Capture post-event segments once postEventSec has elapsed
                if (bufferDir != null && bufferDir.isDirectory()) {
                    List<String> post = retainRange(gameDir, bufferDir,
                        entry.eventEpochMs - 2000L, entry.clipEndEpochMs + 1000L, cfg);
                    for (String k : post) {
                        if (!finalKeys.contains(k)) finalKeys.add(k);
                        else releaseKeys(java.util.Collections.singletonList(k));
                    }
                }
                List<File> segmentFiles = snapshotFiles(finalKeys);
                if (segmentFiles.isEmpty()) {
                    entry.processingStatus = "No video segments available";
                    return;
                }
                String ffmpeg = StudioExporter.findFfmpeg(gameDir);
                if (ffmpeg == null) {
                    entry.processingStatus = "FFmpeg unavailable";
                    return;
                }
                File outDir = highlightsDir(gameDir);
                String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.ROOT).format(new Date(entry.eventEpochMs));
                File tmpMp4 = new File(outDir, ".highlight-" + stamp + ".tmp.mp4");
                File finalMp4 = new File(outDir, "highlight-" + stamp + ".mp4");
                File concatTxt = new File(outDir, ".concat-" + stamp + ".txt");
                try {
                    StringBuilder sb = new StringBuilder();
                    for (File s : segmentFiles) {
                        sb.append("file '").append(s.getAbsolutePath().replace("'", "'\\''")).append("'\n");
                    }
                    Files.write(concatTxt.toPath(), sb.toString().getBytes(StandardCharsets.UTF_8));
                    long earliestStart = segmentFiles.get(0).lastModified() - 2500L;
                    double trimStartSec = Math.max(0.0D, (entry.clipStartEpochMs - earliestStart) / 1000.0D);
                    double durationSec = Math.max(1.0D, (entry.clipEndEpochMs - entry.clipStartEpochMs) / 1000.0D);
                    ProcessBuilder pb = new ProcessBuilder(
                        ffmpeg, "-y", "-loglevel", "error",
                        "-f", "concat", "-safe", "0", "-i", concatTxt.getAbsolutePath(),
                        "-ss", String.format(Locale.ROOT, "%.3f", trimStartSec),
                        "-t", String.format(Locale.ROOT, "%.3f", durationSec),
                        "-c", "copy", "-movflags", "+faststart",
                        tmpMp4.getAbsolutePath()
                    );
                    pb.redirectErrorStream(true);
                    Process p = pb.start();
                    StudioExporter.drainAsync(p);
                    if (p.waitFor(45, TimeUnit.SECONDS) && p.exitValue() == 0 && tmpMp4.isFile() && tmpMp4.length() > 0L) {
                        Files.move(tmpMp4.toPath(), finalMp4.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                        entry.savedFile = finalMp4;
                        entry.processingStatus = "Saved";
                        writeMetadataJson(entry, finalMp4);
                        NotificationService.push(NotificationService.Level.SUCCESS, "AutoClip Saved",
                            entry.primaryLabel() + " (" + finalMp4.getName() + ")", 3000L);
                        if (onComplete != null) onComplete.accept(finalMp4);
                    } else {
                        entry.processingStatus = "Save failed";
                        tmpMp4.delete();
                    }
                } finally {
                    concatTxt.delete();
                    if (tmpMp4.isFile() && !finalMp4.equals(tmpMp4)) tmpMp4.delete();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                entry.processingStatus = "Interrupted";
            } catch (Throwable t) {
                entry.processingStatus = "Error: " + t.getMessage();
            } finally {
                releaseKeys(finalKeys);
                entry.pinnedKeys.clear();
            }
        });
    }

    private synchronized List<File> snapshotFiles(List<String> keys) {
        List<File> out = new ArrayList<File>();
        for (String k : keys) {
            RetainedSegment seg = pinned.get(k);
            if (seg != null && seg.file.isFile() && seg.file.length() > 0L) {
                out.add(seg.file);
            }
        }
        out.sort(Comparator.comparingLong(File::lastModified));
        return out;
    }

    private static void writeMetadataJson(PendingHighlightManager.HighlightEntry entry, File mp4) {
        String base = mp4.getName().replaceFirst("\\.mp4$", "");
        File meta = new File(mp4.getParentFile(), base + ".autoclip.json");
        StringBuilder json = new StringBuilder();
        json.append("{\n");
        json.append("  \"id\": \"").append(escape(entry.id)).append("\",\n");
        json.append("  \"createdAtMs\": ").append(entry.createdEpochMs).append(",\n");
        json.append("  \"server\": \"").append(escape(entry.serverHost)).append("\",\n");
        json.append("  \"events\": [");
        for (int i = 0; i < entry.events.size(); i++) {
            if (i > 0) json.append(", ");
            json.append("\"").append(escape(entry.events.get(i).label)).append("\"");
        }
        json.append("],\n");
        json.append("  \"opponents\": [");
        for (int i = 0; i < entry.opponents.size(); i++) {
            if (i > 0) json.append(", ");
            json.append("\"").append(escape(entry.opponents.get(i))).append("\"");
        }
        json.append("],\n");
        json.append("  \"maxCombo\": ").append(entry.maxCombo).append(",\n");
        json.append("  \"clipStartEpochMs\": ").append(entry.clipStartEpochMs).append(",\n");
        json.append("  \"clipEndEpochMs\": ").append(entry.clipEndEpochMs).append(",\n");
        json.append("  \"durationMs\": ").append(Math.max(1000L, entry.clipEndEpochMs - entry.clipStartEpochMs)).append(",\n");
        json.append("  \"blurConfig\": \"").append(escape(entry.blurConfigName)).append("\"\n");
        json.append("}\n");
        try {
            Files.write(meta.toPath(), json.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
        }
    }

    private static String escape(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
