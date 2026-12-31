package dev.aether.fabric.cosmetic;

public final class CapeSyncTest {
    private static void expect(String actual, String wanted) {
        if (!java.util.Objects.equals(actual, wanted)) throw new AssertionError(actual + " != " + wanted);
    }

    public static void main(String[] args) {
        CapeSync sync = new CapeSync();
        sync.select("midnight", 0, false);
        sync.select("midnight", 500, false);
        expect(sync.take(599), null);
        expect(sync.take(600), "midnight");
        sync.select("crimson", 800, true);
        sync.select("frost", 900, true);
        expect(sync.take(1500), null);
        if (sync.finish(true, 1600)) throw new AssertionError("stale completion");
        expect(sync.take(1600), "frost");
        sync.finish(false, 1800);
        sync.select("frost", 1900, false);
        expect(sync.take(99999), null);

        sync.select("local:custom.gif", 100000, true);
        expect(sync.take(100600), "local:custom.gif");
        sync.select("", 100700, true);
        sync.finish(false, 100800);
        expect(sync.take(100800), "");
        sync.finish(true, 101000);
        expect(sync.take(110999), null);
        expect(sync.take(111000), "");
        sync.finish(true, 111000);
        expect(sync.take(171000), "");
        sync.finish(true, 171000);
        expect(sync.take(231000), "");
        sync.finish(true, 231000);
        expect(sync.take(999999), null);

        CapeSync privateSession = new CapeSync();
        privateSession.select("", 0, false);
        expect(privateSession.take(1000), null);
        privateSession.select("void", 1200, true);
        privateSession.select("", 1300, true);
        expect(privateSession.take(1300), "");
        System.out.println("CapeSyncTest passed");
    }
}
