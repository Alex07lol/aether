package dev.aether.fabric.studio;

import dev.aether.fabric.studio.BoundedRecordQueue.Priority;
import dev.aether.fabric.studio.BoundedRecordQueue.Record;
import dev.aether.fabric.studio.CameraPathMath.Curve;
import dev.aether.fabric.studio.CameraPathMath.Keyframe;
import dev.aether.fabric.studio.InstantReplayRing.Segment;
import dev.aether.fabric.studio.audio.AudioTrackManager;
import dev.aether.fabric.studio.camera.FreeCamController;
import dev.aether.fabric.studio.capture.FramePacer;
import dev.aether.fabric.studio.encode.RenderPreset;
import dev.aether.fabric.studio.jobs.RenderQueueManager;
import dev.aether.fabric.studio.render.OffscreenHiResRenderer;
import dev.aether.fabric.studio.render.TemporalAccumulator;
import dev.aether.fabric.studio.replay.DeterministicReplayEngine;
import dev.aether.fabric.studio.storage.CinematicContainer;
import dev.aether.fabric.studio.timeline.TimelineProject;
import java.util.Arrays;
import java.util.List;

/** Unit tests for Aether Studio bounded queue, instant replay ring, and camera keyframe interpolation. */
public final class AetherStudioTest {

    public static void main(String[] args) {
        testBoundedQueueBackpressure();
        testInstantReplayPinningAndExpiration();
        testCameraAngleWrapping();
        testReplayRoundTrip();
        testFramePacerAndContainerSeeking();
        testFreeCamTimelineTemporalAndQueue();
        testCustomFpsAndReplayWindowControls();
        System.out.println("AetherStudioTest passed");
    }

    private static void testBoundedQueueBackpressure() {
        BoundedRecordQueue q = new BoundedRecordQueue(4096L);
        assertTrue(q.offer(new Record(Priority.OPTIONAL, 1L, new byte[3000])), "optional fits");
        assertTrue(!q.offer(new Record(Priority.OPTIONAL, 2L, new byte[2000])), "optional over budget dropped");
        assertTrue(q.droppedOptionalCount() == 1, "optional drop counted");
        assertTrue(q.offer(new Record(Priority.ESSENTIAL, 3L, new byte[2000])), "essential evicts optional");
        assertTrue(!q.isIncomplete(), "essential fit after evicting optional");
    }

    private static void testInstantReplayPinningAndExpiration() {
        InstantReplayRing ring = new InstantReplayRing(15, 1024L * 1024L * 10L);
        ring.addSegment(new Segment(1, 0L, 5000L, 1000L), 5000L);
        ring.addSegment(new Segment(2, 5000L, 10000L, 1000L), 10000L);
        List<Segment> pinned = ring.pinClip(10000L);
        assertEq(2, pinned.size(), "both segments pinned");
        ring.expireOld(50000L);
        assertEq(2, ring.segmentCount(), "pinned segments must not expire");
        ring.unpin(pinned, 50000L);
        assertEq(0, ring.segmentCount(), "unpinned expired segments removed");
    }

    private static void testCameraAngleWrapping() {
        Keyframe a = new Keyframe(0L, 0, 64, 0, 170.0F, 0.0F, 0.0F, 70.0F);
        Keyframe b = new Keyframe(1000L, 10, 64, 0, -170.0F, 0.0F, 0.0F, 90.0F);
        Keyframe mid = CameraPathMath.sample(Arrays.asList(a, b), 500L, Curve.LINEAR);
        assertTrue(mid != null, "midpoint sample exists");
        assertTrue(Math.abs(Math.abs(mid.yaw) - 180.0F) < 0.1F, "yaw wraps shortest path through 180");
        assertTrue(Math.abs(mid.fov - 80.0F) < 0.1F, "fov interpolated");
    }

    private static void testReplayRoundTrip() {
        try {
            java.io.File tmp = java.io.File.createTempFile("aether-replay-", ".aetherrec");
            tmp.deleteOnExit();
            try (java.io.DataOutputStream out = new java.io.DataOutputStream(
                    new java.util.zip.GZIPOutputStream(new java.io.FileOutputStream(tmp)))) {
                out.writeInt(0x41455452);
                out.writeShort(1);
                java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
                java.io.DataOutputStream frame = new java.io.DataOutputStream(baos);
                frame.writeLong(250L);
                frame.writeDouble(12.5D);
                frame.writeDouble(64.0D);
                frame.writeDouble(-8.25D);
                frame.writeFloat(90.0F);
                frame.writeFloat(15.0F);
                frame.writeLong(6000L);
                frame.writeShort(1);
                frame.writeInt(42);
                frame.writeFloat(14.0F);
                frame.writeFloat(64.0F);
                frame.writeFloat(-6.0F);
                frame.writeFloat(0.0F);
                frame.flush();
                byte[] payload = baos.toByteArray();
                out.writeInt(payload.length);
                out.write(payload);
            }
            ReplayPlayer player = ReplayPlayer.instance();
            assertTrue(player.load(tmp), "replay loads cleanly");
            assertEq(1, player.frames().size(), "one frame parsed");
            ReplayPlayer.Frame f = player.currentFrame();
            assertTrue(f != null && Math.abs(f.x - 12.5D) < 0.001D, "frame coordinates preserved");
            assertEq(1, f.entities.size(), "entity sample preserved");
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
    }

    private static void testFramePacerAndContainerSeeking() {
        FramePacer pacer = new FramePacer(60);
        pacer.reset(1_000_000_000L);
        assertEq(1, pacer.framesDue(1_000_000_000L), "first frame due");
        assertEq(0, pacer.framesDue(1_005_000_000L), "ahead of schedule");
        assertTrue(pacer.framesDue(1_050_000_000L) >= 2, "duplicates due frames on FPS dip");

        try {
            java.io.File cin = java.io.File.createTempFile("aether-cin-", ".aethercin");
            cin.deleteOnExit();
            List<CinematicContainer.Event> events = Arrays.asList(
                new CinematicContainer.Event(0L, CinematicContainer.EventType.CHECKPOINT, new byte[]{1}),
                new CinematicContainer.Event(500L, CinematicContainer.EventType.PLAYER_STATE, new byte[]{2}),
                new CinematicContainer.Event(1000L, CinematicContainer.EventType.CHECKPOINT, new byte[]{3}),
                new CinematicContainer.Event(1500L, CinematicContainer.EventType.ENTITY_MOVE, new byte[]{4})
            );
            CinematicContainer.writeAtomic(cin, 0, 12345L, events);
            CinematicContainer.LoadedReplay loaded = CinematicContainer.readStreaming(cin);
            assertEq(4, loaded.events.size(), "4 events read");
            assertEq(2, loaded.checkpoints.size(), "2 checkpoints indexed");
            assertTrue(!loaded.truncated, "not truncated");

            DeterministicReplayEngine engine = DeterministicReplayEngine.instance();
            engine.openSession(loaded);
            engine.seekToMs(1200L);
            assertEq(3, engine.eventCursor(), "checkpoint seek lands on event 3");
            engine.closeSession();
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
    }

    private static void testFreeCamTimelineTemporalAndQueue() {
        FreeCamController cam = new FreeCamController();
        cam.setPose(0, 64, 0, 0, 0, 0, 70); cam.addKeyframe(0L);
        cam.setPose(10, 64, 0, 90, 0, 0, 80); cam.addKeyframe(1000L);
        cam.setPose(20, 68, 0, 180, 0, 0, 90); cam.addKeyframe(2000L);
        cam.setPose(30, 64, 0, -90, 0, 0, 70); cam.addKeyframe(3000L);
        assertTrue(cam.sampleCatmullRom(1500L) != null, "catmull-rom sample");
        assertTrue(cam.undo() && cam.keyframes().size() == 3, "freecam undo");
        assertTrue(cam.redo() && cam.keyframes().size() == 4, "freecam redo");

        double[] w = TemporalAccumulator.computeWeights(16, TemporalAccumulator.WeightCurve.GAUSSIAN);
        double sum = 0.0D;
        for (double v : w) sum += v;
        assertTrue(Math.abs(sum - 1.0D) < 1e-6, "temporal weights normalized");

        int[] dims = OffscreenHiResRenderer.clampDimensions(3840, 2160, 2, 4096);
        assertEq(4096, dims[2], "supersample clamped to max texture");

        TimelineProject tl = new TimelineProject("Test");
        TimelineProject.Clip c = tl.addClip(TimelineProject.TrackType.VIDEO, "a.mp4", 0L, 0L, 20000L);
        assertTrue(tl.splitAt(c.id, 5000L), "split at 5s");
        TimelineProject.Clip mid = tl.clips().get(1);
        assertTrue(tl.splitAt(mid.id, 10000L), "split at 10s");
        assertEq(3, tl.clips().size(), "three clips after two splits");
        assertTrue(tl.rippleDelete(mid.id), "remove 5-10s segment");
        assertTrue(Math.abs(tl.totalDurationMs() - 15000L) < 100L, "15s duration after removing 5-10s");
        assertTrue(tl.undo() && Math.abs(tl.totalDurationMs() - 20000L) < 100L, "undo restores 20s duration");

        AudioTrackManager audio = new AudioTrackManager();
        assertTrue(!audio.track(AudioTrackManager.SourceType.MICROPHONE).enabled, "mic disabled by default");
        assertTrue(!audio.track(AudioTrackManager.SourceType.DESKTOP_AUDIO).enabled, "desktop disabled by default");

        RenderQueueManager rq = RenderQueueManager.instance();
        RenderQueueManager.Job job = rq.enqueue("clip", new java.io.File("a.mp4"), new java.io.File("out.mp4"), RenderPreset.CINEMATIC);
        TimelineProject retryEdit = new TimelineProject("retry");
        retryEdit.addClip(TimelineProject.TrackType.VIDEO, "a.mp4", 0L, 500L, 3500L);
        job.timeline = new RenderQueueManager.Job.TimelineRequest(retryEdit.frozenClips(), 720, 60, 5, 4000L);
        retryEdit.editAt(1000L, 'I');
        rq.cancel(job.id);
        assertTrue(job.status == RenderQueueManager.Status.CANCELLED, "job cancelled");
        rq.retry(job.id);
        assertTrue(job.status == RenderQueueManager.Status.QUEUED, "job retried");
        assertTrue(job.timeline.clips.get(0).inMs == 500L && retryEdit.clips().get(0).inMs == 1000L,
                "retry keeps the original cut");
        assertTrue(job.timeline.height == 720 && job.timeline.fps == 60 && job.timeline.tracks == 5
                && job.timeline.sourceDuration == 4000L, "retry retains export settings");
    }

    private static void testCustomFpsAndReplayWindowControls() {
        ReplaySession session = ReplaySession.instance();
        int origFps = session.targetFps();
        int origWin = session.instantReplaySeconds();
        try {
            session.setTargetFps(5);
            assertEq(15, session.targetFps(), "fps clamped to min 15");
            session.setTargetFps(144);
            assertEq(144, session.targetFps(), "custom fps 144 accepted");
            session.setTargetFps(500);
            assertEq(240, session.targetFps(), "fps clamped to max 240");

            session.setInstantReplaySeconds(5);
            assertEq(15, session.instantReplaySeconds(), "replay window clamped to min 15");
            session.setInstantReplaySeconds(45);
            assertEq(45, session.instantReplaySeconds(), "custom replay window 45s accepted");
            session.setInstantReplaySeconds(999);
            assertEq(300, session.instantReplaySeconds(), "replay window clamped to max 300");
        } finally {
            session.setTargetFps(origFps);
            session.setInstantReplaySeconds(origWin);
        }
    }

    private static void assertEq(int expected, int actual, String msg) {
        if (expected != actual) throw new AssertionError(msg + ": expected " + expected + " got " + actual);
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }
}
