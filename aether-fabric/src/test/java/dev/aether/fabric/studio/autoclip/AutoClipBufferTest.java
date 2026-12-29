package dev.aether.fabric.studio.autoclip;

import dev.aether.fabric.studio.autoclip.HighlightVerifier.HighlightKind;
import dev.aether.fabric.studio.autoclip.PendingHighlightManager.HighlightEntry;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

/** Deterministic tests for segment retention, ref-counting, overlap merging, bounded queues, and zero-leak cleanup. */
public final class AutoClipBufferTest {

    public static void main(String[] args) throws Exception {
        testRetentionOverlapMergeAndRejectionCleanup();
        testBoundedQueueAndExpirationCleanup();
        testDisabledAutoClipZeroOverhead();
        System.out.println("AutoClipBufferTest passed");
    }

    private static void writeSeg(File dir, String name, int bytes, long lastModifiedMs) throws IOException {
        File f = new File(dir, name);
        Files.write(f.toPath(), new byte[bytes]);
        f.setLastModified(lastModifiedMs);
    }

    private static void testRetentionOverlapMergeAndRejectionCleanup() throws Exception {
        File gameDir = Files.createTempDirectory("aether-ac-game").toFile();
        File bufDir = new File(gameDir, "aether/replays/.buffer");
        bufDir.mkdirs();

        long base = 100_000L;
        writeSeg(bufDir, "seg_0001.ts", 4096, base);
        writeSeg(bufDir, "seg_0002.ts", 4096, base + 2000L);
        writeSeg(bufDir, "seg_0003.ts", 4096, base + 4000L);
        writeSeg(bufDir, "seg_0004.ts", 4096, base + 6000L);

        AutoClipConfig cfg = new AutoClipConfig();
        cfg.enabled = true;
        cfg.confirmationTimeoutSec = 15;
        cfg.overlapMerging = true;
        cfg.mergeIntervalSec = 12;
        cfg.maxCandidateDurationSec = 90;
        cfg.postEventSec = 5;

        PendingHighlightManager mgr = PendingHighlightManager.instance();
        mgr.clearPending();
        mgr.segmentBuffer().clearAll();

        // Highlight 1: Bed broken
        HighlightEntry e1 = mgr.offerHighlight(gameDir, bufDir, HighlightKind.BED_DESTRUCTION,
            "", 0, base - 500L, base + 2000L, "mc.hypixel.net", cfg, base + 2100L);
        assertTrue(e1 != null && mgr.pendingSnapshot(base + 2200L).size() == 1, "first highlight queued");
        assertTrue(mgr.segmentBuffer().pinnedSegmentCount() > 0, "segments retained");

        // Highlight 2 overlaps within merge interval -> merges into 1 highlight sharing retained segments!
        HighlightEntry e2 = mgr.offerHighlight(gameDir, bufDir, HighlightKind.FINAL_KILL,
            "Enemy", 5, base + 500L, base + 4500L, "mc.hypixel.net", cfg, base + 4600L);
        assertTrue(e2 == e1, "overlapping continuous events merged cleanly");
        assertTrue(e1.events.size() == 2 && e1.maxCombo == 5, "merged highlight preserves both events");

        // Rejecting discards retained segments cleanly and creates ZERO permanent highlight files
        mgr.rejectActive(base + 5000L);
        assertTrue(mgr.pendingSnapshot(base + 5000L).isEmpty(), "pending cleared after reject");
        assertTrue(mgr.segmentBuffer().pinnedSegmentCount() == 0, "all retained segments released");
        assertTrue(mgr.segmentBuffer().retainedBytes() == 0L, "retained byte count returned to 0");
        File hlDir = new File(gameDir, "aether/replays/highlights");
        assertTrue(!hlDir.exists() || hlDir.list() == null || hlDir.list().length == 0,
            "rejected highlight must never leave permanent files");

        deleteTree(gameDir);
    }

    private static void testBoundedQueueAndExpirationCleanup() throws Exception {
        File gameDir = Files.createTempDirectory("aether-ac-queue").toFile();
        File bufDir = new File(gameDir, "aether/replays/.buffer");
        bufDir.mkdirs();
        long base = 200_000L;
        writeSeg(bufDir, "seg_0001.ts", 2048, base);

        AutoClipConfig cfg = new AutoClipConfig();
        cfg.enabled = true;
        cfg.overlapMerging = false;
        cfg.maxPendingHighlights = 2;
        cfg.confirmationTimeoutSec = 10;

        PendingHighlightManager mgr = PendingHighlightManager.instance();
        mgr.clearPending();
        mgr.segmentBuffer().clearAll();

        mgr.offerHighlight(gameDir, bufDir, HighlightKind.NORMAL_KILL, "A", 4, base - 500L, base, "s", cfg, base);
        mgr.offerHighlight(gameDir, bufDir, HighlightKind.NORMAL_KILL, "B", 4, base - 500L, base + 100L, "s", cfg, base + 100L);
        mgr.offerHighlight(gameDir, bufDir, HighlightKind.NORMAL_KILL, "C", 5, base - 500L, base + 200L, "s", cfg, base + 200L);
        assertTrue(mgr.pendingSnapshot(base + 500L).size() == 2, "queue bounded to maxPendingHighlights=2");

        // Advance past confirmation timeout (10s) -> automatically expires & releases segments
        assertTrue(mgr.pendingSnapshot(base + 15_000L).isEmpty(), "expired highlights cleaned automatically");
        assertTrue(mgr.segmentBuffer().pinnedSegmentCount() == 0, "expired retained segments freed");

        deleteTree(gameDir);
    }

    private static void testDisabledAutoClipZeroOverhead() {
        AutoClipConfig cfg = AutoClipConfig.instance();
        boolean prev = cfg.enabled;
        cfg.enabled = false;
        AutoClipService svc = AutoClipService.instance();
        svc.onWorldOrConnectionChange();
        svc.onAttackEntity(null);
        svc.onLocalBedBroken(1, 2, 3);
        svc.onEntityStatus(123, (byte) 2);
        svc.onChatMessage("Someone was killed by Player", 1);
        assertTrue(svc.combat().activeCandidates().isEmpty(), "disabled AutoClip tracks no combat state");
        cfg.enabled = prev;
    }

    private static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        f.delete();
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }
}
