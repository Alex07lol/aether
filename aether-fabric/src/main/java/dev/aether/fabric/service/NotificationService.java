package dev.aether.fabric.service;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Centralized bounded notification queue with duplicate suppression and Do-Not-Disturb support.
 */
public final class NotificationService {

    public enum Level { INFO, SUCCESS, WARNING, ERROR }

    public static final class Entry {
        public final Level level;
        public final String title;
        public final String message;
        public final long createdMs;
        public final long expiresMs;

        public Entry(Level level, String title, String message, long createdMs, long expiresMs) {
            this.level = level;
            this.title = title;
            this.message = message;
            this.createdMs = createdMs;
            this.expiresMs = expiresMs;
        }
    }

    private static final int MAX_ACTIVE = 5;
    private static final long DEDUP_MS = 2500L;
    private static final List<Entry> ACTIVE = new ArrayList<Entry>();
    private static volatile boolean dnd;

    private NotificationService() {}

    public static void setDoNotDisturb(boolean enabled) {
        dnd = enabled;
    }

    public static boolean isDoNotDisturb() {
        return dnd;
    }

    private static volatile long configuredMs;

    public static void setDurationSeconds(int seconds) {
        configuredMs = 1000L * Math.max(0, Math.min(10, seconds));
    }

    public static synchronized void push(Level level, String title, String message, long durationMs) {
        if (dnd || title == null || message == null) return;
        long now = System.currentTimeMillis();
        prune(now);
        for (Entry e : ACTIVE) {
            if (e.title.equals(title) && e.message.equals(message) && (now - e.createdMs) < DEDUP_MS) {
                return;
            }
        }
        if (ACTIVE.size() >= MAX_ACTIVE) {
            ACTIVE.remove(0);
        }
        ACTIVE.add(new Entry(level == null ? Level.INFO : level, title, message, now,
            now + (configuredMs > 0 ? configuredMs : Math.max(1000L, durationMs))));
    }

    public static synchronized List<Entry> active() {
        prune(System.currentTimeMillis());
        return ACTIVE.isEmpty() ? java.util.Collections.<Entry>emptyList() : new ArrayList<Entry>(ACTIVE);
    }

    public static synchronized void clear() {
        ACTIVE.clear();
    }

    private static void prune(long now) {
        Iterator<Entry> it = ACTIVE.iterator();
        while (it.hasNext()) {
            if (it.next().expiresMs <= now) it.remove();
        }
    }
}
