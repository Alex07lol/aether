package dev.aether.fabric.studio.autoclip;

import dev.aether.fabric.service.NotificationService;
import dev.aether.fabric.studio.autoclip.HighlightVerifier.HighlightKind;

import java.io.File;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Manages the bounded queue of pending AutoClip highlights, overlap merging,
 * expiration, keyboard/UI confirmation, and accepted clip history.
 */
public final class PendingHighlightManager {

    public static final class HighlightEntry {
        public final String id;
        public final long createdEpochMs;
        public final long eventEpochMs;
        public final String serverHost;
        public long clipStartEpochMs;
        public long clipEndEpochMs;
        public long expiresEpochMs;
        public int maxCombo;
        public final List<HighlightKind> events = new ArrayList<HighlightKind>();
        public final List<String> opponents = new ArrayList<String>();
        public final List<String> pinnedKeys = new ArrayList<String>();
        public volatile File savedFile;
        public volatile String processingStatus = "Pending";
        public volatile String blurConfigName = "";

        HighlightEntry(String id, long createdEpochMs, long eventEpochMs, String serverHost,
                       long clipStartEpochMs, long clipEndEpochMs, long expiresEpochMs,
                       HighlightKind kind, String opponent, int combo) {
            this.id = id;
            this.createdEpochMs = createdEpochMs;
            this.eventEpochMs = eventEpochMs;
            this.serverHost = serverHost != null ? serverHost : "Singleplayer";
            this.clipStartEpochMs = clipStartEpochMs;
            this.clipEndEpochMs = clipEndEpochMs;
            this.expiresEpochMs = expiresEpochMs;
            this.maxCombo = combo;
            this.events.add(kind);
            if (opponent != null && !opponent.isEmpty()) this.opponents.add(opponent);
        }

        public String primaryLabel() {
            String base = events.isEmpty() ? "Highlight" : events.get(events.size() - 1).label;
            if (events.size() > 1) base = base + " (+" + (events.size() - 1) + ")";
            if (maxCombo > 0) base = base + " · " + maxCombo + "-hit combo";
            return base;
        }
    }

    private static final PendingHighlightManager INSTANCE = new PendingHighlightManager();

    private final List<HighlightEntry> pending = new ArrayList<HighlightEntry>();
    private final List<HighlightEntry> accepted = new CopyOnWriteArrayList<HighlightEntry>();
    private final ReplaySegmentBuffer segmentBuffer = new ReplaySegmentBuffer();
    private int selectedIndex;
    private int seq;

    private PendingHighlightManager() {}

    public static PendingHighlightManager instance() {
        return INSTANCE;
    }

    public ReplaySegmentBuffer segmentBuffer() {
        return segmentBuffer;
    }

    public synchronized HighlightEntry offerHighlight(
            File gameDir, File bufferDir,
            HighlightKind kind, String opponent, int combo,
            long clipStartEpochMs, long eventEpochMs, String serverHost,
            AutoClipConfig cfg, long nowMs) {
        pruneExpired(nowMs);
        long clipEndEpochMs = eventEpochMs + (long) cfg.postEventSec * 1000L;
        long expiresAt = nowMs + (long) cfg.confirmationTimeoutSec * 1000L;

        if (cfg.overlapMerging && !pending.isEmpty()) {
            long mergeWindowMs = (long) cfg.mergeIntervalSec * 1000L;
            HighlightEntry tail = pending.get(pending.size() - 1);
            if ((eventEpochMs - tail.eventEpochMs) <= mergeWindowMs && clipStartEpochMs <= tail.clipEndEpochMs) {
                long maxCombinedMs = (long) cfg.maxCandidateDurationSec * 1000L;
                long proposedEnd = Math.max(tail.clipEndEpochMs, clipEndEpochMs);
                long proposedStart = Math.min(tail.clipStartEpochMs, clipStartEpochMs);
                if ((proposedEnd - proposedStart) <= maxCombinedMs) {
                    tail.clipStartEpochMs = proposedStart;
                    tail.clipEndEpochMs = proposedEnd;
                    tail.expiresEpochMs = Math.max(tail.expiresEpochMs, expiresAt);
                    if (combo > tail.maxCombo) tail.maxCombo = combo;
                    if (!tail.events.contains(kind)) tail.events.add(kind);
                    if (opponent != null && !opponent.isEmpty() && !tail.opponents.contains(opponent)) {
                        tail.opponents.add(opponent);
                    }
                    List<String> moreKeys = segmentBuffer.retainRange(gameDir, bufferDir, proposedStart, proposedEnd, cfg);
                    for (String k : moreKeys) {
                        if (!tail.pinnedKeys.contains(k)) tail.pinnedKeys.add(k);
                        else segmentBuffer.releaseKeys(java.util.Collections.singletonList(k));
                    }
                    return tail;
                }
            }
        }

        if (pending.size() >= cfg.maxPendingHighlights) {
            HighlightEntry dropped = pending.remove(0);
            segmentBuffer.releaseKeys(dropped.pinnedKeys);
        }

        HighlightEntry entry = new HighlightEntry("hl-" + (++seq), nowMs, eventEpochMs, serverHost,
            clipStartEpochMs, clipEndEpochMs, expiresAt, kind, opponent, combo);
        List<String> keys = segmentBuffer.retainRange(gameDir, bufferDir, clipStartEpochMs, clipEndEpochMs, cfg);
        entry.pinnedKeys.addAll(keys);
        pending.add(entry);
        selectedIndex = pending.size() - 1;
        return entry;
    }

    public synchronized void pruneExpired(long nowMs) {
        boolean removed = false;
        Iterator<HighlightEntry> it = pending.iterator();
        while (it.hasNext()) {
            HighlightEntry e = it.next();
            if (e.expiresEpochMs <= nowMs) {
                segmentBuffer.releaseKeys(e.pinnedKeys);
                it.remove();
                removed = true;
            }
        }
        if (removed && selectedIndex >= pending.size()) {
            selectedIndex = Math.max(0, pending.size() - 1);
        }
    }

    public synchronized HighlightEntry activePending(long nowMs) {
        pruneExpired(nowMs);
        if (pending.isEmpty()) return null;
        int idx = Math.max(0, Math.min(pending.size() - 1, selectedIndex));
        return pending.get(idx);
    }

    public synchronized List<HighlightEntry> pendingSnapshot(long nowMs) {
        pruneExpired(nowMs);
        return new ArrayList<HighlightEntry>(pending);
    }

    public List<HighlightEntry> acceptedHistory() {
        return new ArrayList<HighlightEntry>(accepted);
    }

    public synchronized void cycleSelection(int delta) {
        if (pending.isEmpty()) return;
        selectedIndex = (selectedIndex + delta % pending.size() + pending.size()) % pending.size();
    }

    public synchronized HighlightEntry acceptActive(File gameDir, File bufferDir, AutoClipConfig cfg,
                                                    long nowMs, java.util.function.Consumer<File> onSaved) {
        pruneExpired(nowMs);
        if (pending.isEmpty()) return null;
        int idx = Math.max(0, Math.min(pending.size() - 1, selectedIndex));
        return acceptEntry(pending.remove(idx), gameDir, bufferDir, cfg, onSaved);
    }

    public synchronized HighlightEntry acceptById(String id, File gameDir, File bufferDir, AutoClipConfig cfg,
                                                  java.util.function.Consumer<File> onSaved) {
        for (int i = 0; i < pending.size(); i++) {
            if (pending.get(i).id.equals(id)) {
                return acceptEntry(pending.remove(i), gameDir, bufferDir, cfg, onSaved);
            }
        }
        return null;
    }

    private HighlightEntry acceptEntry(HighlightEntry entry, File gameDir, File bufferDir, AutoClipConfig cfg,
                                       java.util.function.Consumer<File> onSaved) {
        if (selectedIndex >= pending.size()) selectedIndex = Math.max(0, pending.size() - 1);
        entry.processingStatus = "Saving...";
        entry.blurConfigName = cfg.autoProcessWithBlur && cfg.blurConfigName != null ? cfg.blurConfigName : "";
        accepted.add(0, entry);
        while (accepted.size() > 50) accepted.remove(accepted.size() - 1);
        NotificationService.push(NotificationService.Level.INFO, "AutoClip Accepted",
            "Saving " + entry.primaryLabel(), 2200L);
        segmentBuffer.exportAcceptedAsync(gameDir, bufferDir, entry, cfg, onSaved);
        return entry;
    }

    public synchronized HighlightEntry rejectActive(long nowMs) {
        pruneExpired(nowMs);
        if (pending.isEmpty()) return null;
        int idx = Math.max(0, Math.min(pending.size() - 1, selectedIndex));
        HighlightEntry removed = pending.remove(idx);
        segmentBuffer.releaseKeys(removed.pinnedKeys);
        if (selectedIndex >= pending.size()) selectedIndex = Math.max(0, pending.size() - 1);
        NotificationService.push(NotificationService.Level.INFO, "AutoClip Discarded",
            removed.primaryLabel(), 1800L);
        return removed;
    }

    public synchronized HighlightEntry rejectById(String id) {
        for (int i = 0; i < pending.size(); i++) {
            if (pending.get(i).id.equals(id)) {
                HighlightEntry removed = pending.remove(i);
                segmentBuffer.releaseKeys(removed.pinnedKeys);
                if (selectedIndex >= pending.size()) selectedIndex = Math.max(0, pending.size() - 1);
                return removed;
            }
        }
        return null;
    }

    public synchronized void clearPending() {
        for (HighlightEntry e : pending) {
            segmentBuffer.releaseKeys(e.pinnedKeys);
        }
        pending.clear();
        selectedIndex = 0;
    }
}
