package dev.aether.menu.comp;

/**
 * A short confirmation line a screen shows after an action ("Copied 12 options", "Configuration
 * saved."), held for a fixed time and then gone.
 * <p>
 * The module page and the Settings page both carry one, so the message, its timestamp and its expiry
 * live here instead of in a field pair per screen.
 */
public final class Flash {

    private final long durationMs;
    private String message;
    private long shownAt;

    public Flash(long durationMs) {
        this.durationMs = durationMs;
    }

    public void show(String message) {
        this.message = message;
        this.shownAt = System.currentTimeMillis();
    }

    /** @return the message while it is still fresh, otherwise null. */
    public String message() {
        if (message == null || System.currentTimeMillis() - shownAt >= durationMs) {
            return null;
        }
        return message;
    }
}
