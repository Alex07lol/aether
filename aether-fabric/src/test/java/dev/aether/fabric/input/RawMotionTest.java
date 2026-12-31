package dev.aether.fabric.input;

/** Synthetic relative reports, with no dependency on a display or native input libraries. */
public final class RawMotionTest {
    public static void main(String[] args) {
        for (int hz : new int[]{125, 500, 1000, 2000, 8000}) {
            for (int fps : new int[]{30, 60, 144, 240, 500, 1000, 1500}) replay(hz, fps);
        }
        RawMotion motion = new RawMotion();
        motion.begin(0);
        motion.report(90, 80, 1);
        if (motion.drain(2)) throw new AssertionError("handoff");
        motion.report(1.25F, -2.25F, 3);
        if (!motion.drain(4) || motion.dx != 1 || motion.dy != 2) throw new AssertionError("axes");
        motion.reset();
        if (motion.drain(5)) throw new AssertionError("focus loss");
        motion.report(50, 50, 6);
        if (motion.drain(7)) throw new AssertionError("resume");
        motion.report(.25F, -.25F, 8);
        if (!motion.drain(9) || motion.dx != 0 || motion.dy != 0) throw new AssertionError("remainder");
        motion.report(200, -200, 10);
        if (motion.drain(100000010L)) throw new AssertionError("stale reader");
        motion.report(20, 30, 100000011L);
        if (motion.drain(100000012L)) throw new AssertionError("stale backlog");
        motion.report(Float.NaN, 1, 100000013L);
        if (motion.drain(100000014L)) throw new AssertionError("bad sample");
        System.out.println("RawMotionTest passed (35 report/frame combinations and lifecycle)");
    }

    private static void replay(int hz, int fps) {
        RawMotion motion = new RawMotion();
        motion.begin(0);
        if (motion.drain(0)) throw new AssertionError("startup");
        int sent = 0, x = 0, y = 0;
        double right = 0, down = 0;
        for (int frame = 1; frame <= fps; frame++) {
            while (sent < frame * hz / fps) {
                float a = (sent % 13 - 5) * .125F;
                float b = (sent % 9 - 5) * .25F;
                right += a;
                down += b;
                motion.report(a, b, ++sent * 1000000000L / hz);
            }
            long now = frame * 1000000000L / fps;
            if (!motion.drain(now)) throw new AssertionError("reader timeout");
            x += motion.dx;
            y += motion.dy;
            if (x != Math.round(right) || y != Math.round(-down)) throw new AssertionError(hz + "/" + fps);
            if (!motion.drain(now) || motion.dx != 0 || motion.dy != 0) throw new AssertionError("duplicate");
        }
    }
}
