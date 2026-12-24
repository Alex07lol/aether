package dev.aether.launcher;

/**
 * Picks and validates the {@code -Xmx} heap size a profile launches with.
 * <p>
 * The rule is deliberately boring: half of the machine's physical RAM, clamped into a range
 * that both keeps tiny laptops from over-committing and stops people from asking for 32 GB on
 * a 16 GB box. A fixed default covers the case where the OS RAM cannot be read.
 */
public final class MemoryPlan {

    /** Hard floor: Minecraft 1.8.9 with Forge needs roughly this much heap. */
    public static final int MIN_MB = 512;
    /** Hard ceiling: beyond this the GC spends more time than the game. */
    public static final int MAX_MB = 8192;
    /** Used when the physical RAM cannot be read. */
    public static final int FALLBACK_MB = 2048;

    private MemoryPlan() {
    }

    /**
     * Half of the physical RAM, clamped into [{@link #MIN_MB}, {@link #MAX_MB}].
     *
     * @param physicalMb total physical RAM in megabytes, or 0/negative when unknown
     */
    public static int recommend(long physicalMb) {
        if (physicalMb <= 0) {
            return FALLBACK_MB;
        }
        long half = physicalMb / 2;
        int clamped = (int) Math.min(MAX_MB, Math.max(MIN_MB, half));
        return clamped;
    }

    /** @return the request clamped into the supported range. */
    public static int clamp(int requestedMb) {
        if (requestedMb < MIN_MB) {
            return MIN_MB;
        }
        if (requestedMb > MAX_MB) {
            return MAX_MB;
        }
        return requestedMb;
    }

    /**
     * Parse a {@code -Xmx} style value into megabytes.
     *
     * @return -1 when the text is not a recognised size
     */
    public static int parseMegabytes(String text) {
        if (text == null) {
            return -1;
        }
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            return -1;
        }
        String upper = trimmed.toUpperCase();
        long factor = 1;
        if (upper.endsWith("G")) {
            factor = 1024;
            upper = upper.substring(0, upper.length() - 1);
        } else if (upper.endsWith("M")) {
            factor = 1;
            upper = upper.substring(0, upper.length() - 1);
        } else if (upper.endsWith("K")) {
            factor = 1;
            upper = upper.substring(0, upper.length() - 1);
            // kilobytes -> megabytes, rounded up
            try {
                long kilobytes = Long.parseLong(upper.trim());
                return (int) ((kilobytes + 1023) / 1024);
            } catch (NumberFormatException ignored) {
                return -1;
            }
        }
        try {
            long value = Long.parseLong(upper.trim());
            return (int) (value * factor);
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    /** @return the flag that should go on the command line. */
    public static String flag(int memoryMb) {
        return "-Xmx" + clamp(memoryMb) + "M";
    }
}
