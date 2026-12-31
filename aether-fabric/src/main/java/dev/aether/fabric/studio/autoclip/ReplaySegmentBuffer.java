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
import dev.aether.fabric.studio.autoclip.PendingHighlightManager.HighlightEntry;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ScheduledFuture;
import java.util.function.Consumer;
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
        public final long mediaStartMs;
        public final long startEpochMs;
        public final long endEpochMs;
        public final long sizeBytes;
        public int refCount;

        RetainedSegment(File file, long mediaStartMs, long startEpochMs, long endEpochMs, long sizeBytes) {
            this.mediaStartMs = mediaStartMs;
            this.file = file;
            this.startEpochMs = startEpochMs;
            this.endEpochMs = endEpochMs;
            this.sizeBytes = sizeBytes;
        }
    }

    private final Map<String, RetainedSegment> pinned = new LinkedHashMap<String, RetainedSegment>();
    // This single worker owns the pin map, all file operations and request ordering.
    // Neither the render thread nor the client tick waits for its locks.
    private final ScheduledThreadPoolExecutor io = new ScheduledThreadPoolExecutor(1, task -> {
        Thread t = new Thread(task, "Aether-Clip-Retention");
        t.setDaemon(true);
        return t;
    });
    private final Map<HighlightEntry, Request> requests = new LinkedHashMap<>();
    private long retainedMs;
    private volatile long retainedBytes;
    private volatile int count;

    public ReplaySegmentBuffer() {
        io.setRemoveOnCancelPolicy(true);
    }

    public long retainedBytes() { return retainedBytes; }
    public int pinnedSegmentCount() { return count; }

    private static final class Request {
        final File game;
        final HighlightEntry entry;
        final long start, end, limit, maxMs;
        ScheduledFuture<?> timer;
        Runnable export;

        Request(File game, HighlightEntry entry, AutoClipConfig cfg) {
            this.game = game;
            this.entry = entry;
            end = entry.clipEndEpochMs;
            maxMs = cfg.maxRetainedSec * 1000L;
            start = Math.max(entry.clipStartEpochMs, end - maxMs);
            limit = (long) cfg.diskBufferLimitMb << 20;
        }
    }

    void pin(File game, HighlightEntry entry, AutoClipConfig cfg) {
        Request r = new Request(game, entry, cfg);
        io.execute(() -> {
            Request previous = requests.put(entry, r);
            if (previous != null && previous.timer != null) previous.timer.cancel(false);
            retain(r);
            schedulePostRoll(r);
        });
    }

    private void schedulePostRoll(Request r) {
        // Preserve the middle of long post-rolls even on a 15-second ring.
        long delay = Math.max(0L, r.end + 2250L - System.currentTimeMillis());
        if (delay <= 10000L) {
            r.timer = io.schedule(() -> complete(r), delay, TimeUnit.MILLISECONDS);
        } else {
            r.timer = io.schedule(() -> {
                retain(r);
                schedulePostRoll(r);
            }, 8, TimeUnit.SECONDS);
        }
    }

    private void complete(Request r) {
        if (requests.remove(r.entry) == null) return;
        if (r.timer != null) r.timer.cancel(false);
        retain(r);
        if (r.export != null) r.export.run();
    }

    public void finishSession(File source) {
        // Called only by the recorder finalizer, after FFmpeg closes its last segment.
        io.execute(() -> {
            for (Request r : new ArrayList<>(requests.values())) {
                if (r.entry.source == source) complete(r);
            }
        });
        awaitIdle();
    }

    void awaitIdle() {
        java.util.concurrent.CompletableFuture.runAsync(() -> {}, io).join();
    }

    public void clearAll() {
        io.execute(() -> {
            for (Request r : requests.values()) if (r.timer != null) r.timer.cancel(false);
            requests.clear();
            for (RetainedSegment segment : pinned.values()) segment.file.delete();
            pinned.clear();
            retainedMs = retainedBytes = count = 0;
        });
        awaitIdle();
    }

    void discard(HighlightEntry entry) {
        io.execute(() -> {
            Request r = requests.remove(entry);
            if (r != null && r.timer != null) r.timer.cancel(false);
            release(entry);
        });
    }

    private void retain(Request r) {
        File source = r.entry.source;
        if (source == null) return;
        File dir = new File(ReplaySession.replaysDir(r.game), ".autoclip-retained");
        if (!dir.isDirectory() && !dir.mkdirs()) return;
        for (SegmentIndex seg : SegmentIndex.read(source)) {
            if (seg.endMs <= r.start || seg.startMs >= r.end) continue;
            String key = seg.file.getName() + "_" + seg.endMs + "_" + seg.mediaStartMs;
            if (r.entry.pinnedKeys.contains(key)) continue;
            RetainedSegment existing = pinned.get(key);
            if (existing == null) {
                if (retainedBytes + seg.file.length() > r.limit
                        || retainedMs + seg.endMs - seg.startMs > r.maxMs) {
                    NotificationService.push(NotificationService.Level.WARNING, "AutoClip Buffer",
                        "Retention limit reached", 3500L);
                    break;
                }
                File copy = null;
                try {
                    copy = File.createTempFile("clip-", ".ts", dir);
                    Files.copy(seg.file.toPath(), copy.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    if (!seg.unchanged() || copy.length() != seg.file.length()) {
                        copy.delete();
                        continue;
                    }
                    existing = new RetainedSegment(copy, seg.mediaStartMs, seg.startMs, seg.endMs, copy.length());
                    pinned.put(key, existing);
                    retainedMs += seg.endMs - seg.startMs;
                    retainedBytes += existing.sizeBytes;
                    count = pinned.size();
                } catch (IOException error) {
                    if (copy != null) copy.delete();
                    continue;
                }
            }
            existing.refCount++;
            r.entry.pinnedKeys.add(key);
        }
    }

    private void release(HighlightEntry entry) {
        for (String key : entry.pinnedKeys) {
            RetainedSegment seg = pinned.get(key);
            if (seg != null && --seg.refCount == 0) {
                pinned.remove(key);
                retainedMs -= seg.endEpochMs - seg.startEpochMs;
                retainedBytes -= seg.sizeBytes;
                seg.file.delete();
            }
        }
        entry.pinnedKeys.clear();
        count = pinned.size();
    }

    void accept(File game, HighlightEntry entry, Consumer<File> callback) {
        io.execute(() -> {
            Request r = requests.get(entry);
            Runnable save = () -> {
                List<RetainedSegment> snapshot = new ArrayList<>();
                for (String key : entry.pinnedKeys) {
                    RetainedSegment segment = pinned.get(key);
                    if (segment != null) snapshot.add(segment);
                }
                snapshot.sort(Comparator.comparingLong(seg -> seg.mediaStartMs));
                exportAcceptedAsync(game, entry, snapshot, callback);
            };
            if (r == null) save.run();
            else r.export = save;
        });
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
    private void exportAcceptedAsync(File gameDir, HighlightEntry entry,
                                     List<RetainedSegment> segmentFiles, Consumer<File> onComplete) {
        AetherExecutors.io().execute(() -> {
            Process process = null;
            try {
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
                String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.ROOT).format(new Date(entry.eventEpochMs)) + "-" + entry.id;
                File tmpMp4 = new File(outDir, ".highlight-" + stamp + ".tmp.mp4");
                File finalMp4 = new File(outDir, "highlight-" + stamp + ".mp4");
                File concatTxt = new File(outDir, ".concat-" + stamp + ".txt");
                try {
                    StringBuilder sb = new StringBuilder();
                    for (RetainedSegment segment : segmentFiles) {
                        File s = segment.file;
                        sb.append("file '").append(s.getAbsolutePath().replace("'", "'\\''")).append("'\n");
                    }
                    Files.write(concatTxt.toPath(), sb.toString().getBytes(StandardCharsets.UTF_8));
                    long earliestStart = segmentFiles.get(0).startEpochMs;
                    // Stream copy must start on a keyframe. Preserve the first overlapping
                    // segment (at most one extra GOP) rather than skipping the first hit.
                    double durationSec = Math.max(1.0D, (entry.clipEndEpochMs - earliestStart) / 1000.0D);
                    ProcessBuilder pb = new ProcessBuilder(
                        ffmpeg, "-y", "-loglevel", "error",
                        "-f", "concat", "-safe", "0", "-i", concatTxt.getAbsolutePath(),
                        "-t", String.format(Locale.ROOT, "%.3f", durationSec),
                        "-c", "copy", "-movflags", "+faststart",
                        tmpMp4.getAbsolutePath()
                    );
                    pb.redirectErrorStream(true);
                    Process p = process = pb.start();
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
                    if (process != null && process.isAlive()) {
                        process.destroyForcibly();
                        process.waitFor(2, TimeUnit.SECONDS);
                    }
                    concatTxt.delete();
                    if (tmpMp4.isFile() && !finalMp4.equals(tmpMp4)) tmpMp4.delete();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                entry.processingStatus = "Interrupted";
            } catch (Throwable t) {
                entry.processingStatus = "Error: " + t.getMessage();
            } finally {
                io.execute(() -> release(entry));
            }
        });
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
