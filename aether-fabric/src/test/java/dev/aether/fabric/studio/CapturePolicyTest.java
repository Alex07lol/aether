package dev.aether.fabric.studio;

import static dev.aether.fabric.studio.CapturePolicy.Action.*;

public final class CapturePolicyTest {
    public static void main(String[] args) {
        CapturePolicy policy = new CapturePolicy();
        check(NONE, policy.next(false, false, false, false, false, false, false));
        check(BUFFER, policy.next(false, false, true, false, false, false, false));
        // AutoClip alone, both consumers, and manual replay alone share one start.
        for (int i = 0; i < 10000; i++) {
            check(NONE, policy.next(false, i >= 5000, i < 7500, false, false, true, false));
        }
        check(STOP_BUFFER, policy.next(false, false, false, false, false, true, false));
        check(NONE, policy.next(false, false, true, true, false, false, false));
        check(BUFFER, policy.next(false, false, true, false, false, false, false));
        for (int i = 0; i < 10000; i++) {
            check(NONE, policy.next(false, false, true, false, false, false, true));
        }
        check(NONE, policy.next(false, false, false, false, false, false, true));
        check(BUFFER, policy.next(false, false, true, false, false, false, true));
        // Full recording takes priority. A manual stop must stick even with auto-record enabled.
        check(RECORD, policy.next(true, false, true, false, false, true, false));
        check(NONE, policy.next(true, false, true, true, false, false, false));
        check(NONE, policy.next(true, false, true, false, true, false, false));
        check(NONE, policy.next(true, false, true, true, false, false, false));
        check(BUFFER, policy.next(true, false, true, false, false, false, false));
        policy.reset();
        check(RECORD, policy.next(true, true, true, false, false, false, false));
        check(NONE, policy.next(true, true, true, false, true, false, false));
        System.out.println("CapturePolicyTest passed");
    }

    private static void check(CapturePolicy.Action expected, CapturePolicy.Action actual) {
        if (expected != actual) throw new AssertionError(expected + " != " + actual);
    }
}
