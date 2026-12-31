package dev.aether.fabric.cosmetic;

/** Client-thread publication queue. Empty string means unpublish, null means idle. */
final class CapeSync {
    private String desired;
    private long due;
    private boolean pending, busy;
    private int retries;

    void select(String value, long now, boolean explicit) {
        if (!explicit && value.equals(desired)) return;
        boolean initial = desired == null;
        desired = value;
        pending = explicit || !initial || !value.isEmpty();
        retries = 0;
        due = now + (value.isEmpty() ? 0 : 600);
    }

    String take(long now) {
        if (!pending || busy || now < due) return null;
        pending = false;
        busy = true;
        return desired;
    }

    boolean finish(boolean retry, long now) {
        busy = false;
        if (pending) return false; // A new selection superseded this upload.
        if (retry && retries < 3) {
            due = now + (retries == 0 ? 10000 : 60000);
            retries++;
            pending = true;
        }
        return true;
    }

    boolean waiting() { return pending; }
    boolean busy() { return busy; }
}
