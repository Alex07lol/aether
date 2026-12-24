package dev.aether.fabric.ui;

/**
 * Tracks vertical scroll offset for oversized item tooltips (Cloud Client ScrollHelper style).
 * Pure Java 8 state so it can be unit-tested headlessly.
 */
public final class TooltipScrollState {

    private static int scrollY;
    private static int lastLineCount = -1;
    private static long lastDrawNs;

    private TooltipScrollState() {}

    public static void onDraw(int lineCount, int screenHeight) {
        long now = System.nanoTime();
        if (lineCount != lastLineCount || now - lastDrawNs > 250_000_000L) {
            scrollY = 0;
            lastLineCount = lineCount;
        }
        lastDrawNs = now;
        int estHeight = lineCount * 10 + 8;
        int maxScroll = Math.max(0, estHeight - Math.max(40, screenHeight - 16));
        scrollY = Math.max(0, Math.min(scrollY, maxScroll));
    }

    public static boolean isActive() {
        return lastLineCount > 0 && (System.nanoTime() - lastDrawNs) < 100_000_000L;
    }

    public static void onWheel(int wheelDelta, int screenHeight) {
        if (wheelDelta == 0 || !isActive()) return;
        int dir = wheelDelta > 0 ? -1 : 1;
        int estHeight = lastLineCount * 10 + 8;
        int maxScroll = Math.max(0, estHeight - Math.max(40, screenHeight - 16));
        scrollY = Math.max(0, Math.min(maxScroll, scrollY + dir * 18));
    }

    public static int scrollY() {
        return scrollY;
    }

    public static void reset() {
        scrollY = 0;
        lastLineCount = -1;
    }
}
