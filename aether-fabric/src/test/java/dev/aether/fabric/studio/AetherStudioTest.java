package dev.aether.fabric.studio;

import dev.aether.fabric.studio.BoundedRecordQueue.Priority;
import dev.aether.fabric.studio.BoundedRecordQueue.Record;
import dev.aether.fabric.studio.CameraPathMath.Curve;
import dev.aether.fabric.studio.CameraPathMath.Keyframe;
import dev.aether.fabric.studio.InstantReplayRing.Segment;
import java.util.Arrays;
import java.util.List;

/** Unit tests for Aether Studio bounded queue, instant replay ring, and camera keyframe interpolation. */
public final class AetherStudioTest {

    public static void main(String[] args) {
        testBoundedQueueBackpressure();
        testInstantReplayPinningAndExpiration();
        testCameraAngleWrapping();
        testReplayRoundTrip();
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

    private static void assertEq(int expected, int actual, String msg) {
        if (expected != actual) throw new AssertionError(msg + ": expected " + expected + " got " + actual);
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }
}
