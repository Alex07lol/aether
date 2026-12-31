package dev.aether.fabric.ui;

import dev.aether.fabric.studio.ReplaySession;
import dev.aether.fabric.util.AetherExecutors;
import java.io.File;
import java.util.*;
import java.util.concurrent.*;

/** One worker snapshot at a time. Only the client thread consumes or invalidates it. */
final class RecordingIndex {
    private static final class Snapshot {
        final List<File> files = new ArrayList<>();
        final Map<File,Long> sizes = new HashMap<>();
        final Map<File,File> sources = new HashMap<>();
        final List<Long> stamps = new ArrayList<>();

        Snapshot(File dir) {
            if (dir == null) return;
            for (File file : ReplaySession.listRecordings(dir)) {
                File mp4 = ReplaySession.mp4FileFor(file);
                File legacy = ReplaySession.videoFileFor(file);
                files.add(file);
                sizes.put(file, file.length() + legacy.length() + (mp4 == null ? 0 : mp4.length()));
                stamps.add(file.lastModified());
                stamps.add(legacy.lastModified());
                stamps.add(mp4 == null ? 0L : mp4.lastModified());
                if (mp4 != null && mp4.isFile()) sources.put(file, mp4);
                else if (legacy.isFile()) sources.put(file, legacy);
            }
        }

        boolean same(Snapshot other) {
            return files.equals(other.files) && sizes.equals(other.sizes)
                && sources.equals(other.sources) && stamps.equals(other.stamps);
        }
    }

    private Snapshot current = new Snapshot(null);
    private Future<Snapshot> pending;
    private long nextScan;
    private boolean stale, initialized;
    private String query;
    private int filter, sort;
    private List<File> results;
    private long total;

    boolean loading() { return !initialized; }

    void invalidate() {
        stale = pending != null;
        nextScan = 0;
    }

    boolean poll(File dir, Set<File> selected) {
        long now = System.currentTimeMillis();
        if (pending == null && now >= nextScan) {
            Snapshot previous = current;
            pending = AetherExecutors.io().submit(() -> {
                Snapshot next = new Snapshot(dir);
                return previous.same(next) ? previous : next;
            });
            nextScan = now + 3000;
        }
        if (pending == null || !pending.isDone()) return false;
        try {
            if (stale) return false;
            Snapshot next = pending.get();
            if (initialized && next == current) return false;
            initialized = true;
            current = next;
            selected.retainAll(current.sizes.keySet());
            results = null;
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException e) {
            // Retain the last successful snapshot until the next refresh.
            if (!initialized) {
                initialized = true;
                return true;
            }
        } finally {
            pending = null;
            stale = false;
        }
        return false;
    }

    File source(File file) { return current.sources.get(file); }
    long bytes(File file) { return current.sizes.getOrDefault(file, 0L); }
    long totalBytes() { return total; }

    List<File> filtered(String search, int mode, int order) {
        if (results != null && search.equals(query) && mode == filter && sort == order) return results;
        query = search;
        filter = mode;
        sort = order;
        String q = search.trim().toLowerCase(Locale.ROOT);
        results = new ArrayList<>();
        total = 0;
        for (File file : current.files) {
            if (mode == 1 && !file.getName().startsWith("clip-")) continue;
            if (mode == 2 && bytes(file) < 100L * 1024 * 1024) continue;
            if (!q.isEmpty() && !file.getName().toLowerCase(Locale.ROOT).contains(q)) continue;
            results.add(file);
            total += bytes(file);
        }
        if (order == 1) results.sort(Comparator.comparing(File::getName));
        else if (order == 2) results.sort((a,b) -> Long.compare(bytes(b), bytes(a)));
        return results;
    }
}
