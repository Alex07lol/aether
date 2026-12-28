package dev.aether.fabric.service;

/** Unit tests for FrametimeRingBuffer, NotificationService, and CombatSessionTracker. */
public final class ExpansionServicesTest {

    public static void main(String[] args) {
        testFrametimeRingPercentilesAndLowFps();
        testRollingWindow();
        testNotificationDeduplicationAndDnd();
        testCombatSessionConfirmedHits();
        testDiscordIpcFramingAndValidation();
        System.out.println("ExpansionServicesTest passed");
    }

    private static void testRollingWindow() {
        FrametimeRingBuffer ring = new FrametimeRingBuffer(120);
        for (int i = 0; i < 360; i++) ring.record(10 + (i & 1));
        assertTrue(ring.jitter() == 1.0, "evict old deltas");
        assertTrue(ring.percentile(.99) == 11, "initial sort");
        ring.record(50);
        assertTrue(ring.lowFps(.001) == 20, "new sample invalidates sorted snapshot");
        assertTrue(ring.percentile(1) == 50, "percentile and lows share the latest snapshot");
        for (int i = 0; i < 120; i++) ring.record(7);
        assertTrue(ring.jitter() == 0, "constant window");
        ring.clear();
        ring.record(Double.NaN);
        ring.record(3);
        assertTrue(ring.percentile(.95) == 3 && ring.jitter() == 0, "reset");
    }

    private static void testFrametimeRingPercentilesAndLowFps() {
        FrametimeRingBuffer ring = new FrametimeRingBuffer(100);
        for (int i = 0; i < 99; i++) {
            ring.record(5.0D); // 200 FPS
        }
        ring.record(20.0D); // 1% slowest = 50 FPS
        assertEq(100, ring.count(), "ring count");
        assertTrue(Math.abs(ring.percentile(0.99D) - 5.0D) < 0.01D, "P99 is 5ms");
        assertTrue(Math.abs(ring.percentile(1.0D) - 20.0D) < 0.01D, "max is 20ms");
        assertTrue(Math.abs(ring.lowFps(0.01D) - 50.0D) < 0.1D, "1% low FPS is 50");
    }

    private static void testNotificationDeduplicationAndDnd() {
        NotificationService.clear();
        NotificationService.setDoNotDisturb(false);
        NotificationService.push(NotificationService.Level.INFO, "Test", "Hello", 3000L);
        NotificationService.push(NotificationService.Level.INFO, "Test", "Hello", 3000L);
        assertEq(1, NotificationService.active().size(), "duplicate notification suppressed");

        NotificationService.setDoNotDisturb(true);
        NotificationService.push(NotificationService.Level.WARNING, "Warn", "Blocked", 3000L);
        assertEq(1, NotificationService.active().size(), "DND suppresses new notifications");
        NotificationService.setDoNotDisturb(false);
        NotificationService.clear();
    }

    private static void testCombatSessionConfirmedHits() {
        CombatSessionTracker.resetSession();
        CombatSessionTracker.recordAttackAttempt(42);
        assertEq(0, CombatSessionTracker.comboCount(2000L), "swing attempt alone does not increment combo");
        CombatSessionTracker.recordConfirmedHit(42, 2000L);
        CombatSessionTracker.recordConfirmedHit(42, 2000L);
        assertEq(2, CombatSessionTracker.comboCount(2000L), "confirmed hits increment combo");
        CombatSessionTracker.recordSelfDamaged();
        assertEq(0, CombatSessionTracker.comboCount(2000L), "self damage resets combo");
    }

    private static void testDiscordIpcFramingAndValidation() {
        assertTrue(!DiscordIpcClient.isValidAppId(""), "empty app id rejected");
        assertTrue(!DiscordIpcClient.isValidAppId("abc123"), "non-numeric app id rejected");
        assertTrue(DiscordIpcClient.isValidAppId("123456789012345678"), "numeric snowflake accepted");
        byte[] pkt = DiscordIpcClient.encodePacket(1, "{\"v\":1}");
        assertEq(15, pkt.length, "8-byte header + 7-byte json");
        assertEq(1, pkt[0], "little-endian op=1");
        assertEq(7, pkt[4], "little-endian length=7");
        com.google.gson.JsonObject root = DiscordIpcClient.buildSetActivityPayload("Aether", "Playing Singleplayer", 1700000000L);
        assertTrue("SET_ACTIVITY".equals(root.get("cmd").getAsString()), "SET_ACTIVITY cmd");
    }

    private static void assertEq(int expected, int actual, String msg) {
        if (expected != actual) throw new AssertionError(msg + ": expected " + expected + " got " + actual);
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }
}
