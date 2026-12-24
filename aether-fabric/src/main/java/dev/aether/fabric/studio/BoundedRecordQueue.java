package dev.aether.fabric.studio;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Byte-budgeted recording queue for Aether Studio.
 * Enforces a strict memory ceiling, drops OPTIONAL records first under backpressure,
 * and marks the recording incomplete rather than stalling gameplay if ESSENTIAL data exceeds budget.
 */
public final class BoundedRecordQueue {

    public enum Priority { ESSENTIAL, OPTIONAL }

    public static final class Record {
        public final Priority priority;
        public final long timestampMs;
        public final byte[] payload;

        public Record(Priority priority, long timestampMs, byte[] payload) {
            this.priority = priority == null ? Priority.OPTIONAL : priority;
            this.timestampMs = timestampMs;
            this.payload = payload == null ? new byte[0] : payload;
        }
    }

    private final long maxBytes;
    private final Deque<Record> queue = new ArrayDeque<Record>();
    private long currentBytes;
    private long highWaterBytes;
    private long droppedOptionalCount;
    private boolean incomplete;

    public BoundedRecordQueue(long maxBytes) {
        this.maxBytes = Math.max(4096L, maxBytes);
    }

    public synchronized boolean offer(Record record) {
        if (record == null) return false;
        long size = record.payload.length;
        if (size > maxBytes) {
            if (record.priority == Priority.ESSENTIAL) incomplete = true;
            else droppedOptionalCount++;
            return false;
        }
        if (currentBytes + size > maxBytes) {
            if (record.priority == Priority.OPTIONAL) {
                droppedOptionalCount++;
                return false;
            }
            // Evict optional records to make room for essential gameplay state.
            evictOptional(size);
            if (currentBytes + size > maxBytes) {
                incomplete = true;
                return false;
            }
        }
        queue.addLast(record);
        currentBytes += size;
        if (currentBytes > highWaterBytes) highWaterBytes = currentBytes;
        return true;
    }

    private void evictOptional(long neededBytes) {
        Deque<Record> kept = new ArrayDeque<Record>(queue.size());
        while (!queue.isEmpty() && currentBytes + neededBytes > maxBytes) {
            Record r = queue.removeFirst();
            if (r.priority == Priority.OPTIONAL) {
                currentBytes -= r.payload.length;
                droppedOptionalCount++;
            } else {
                kept.addLast(r);
            }
        }
        while (!queue.isEmpty()) kept.addLast(queue.removeFirst());
        queue.addAll(kept);
    }

    public synchronized Record poll() {
        Record r = queue.pollFirst();
        if (r != null) currentBytes -= r.payload.length;
        return r;
    }

    public synchronized int size() { return queue.size(); }
    public synchronized long currentBytes() { return currentBytes; }
    public synchronized long highWaterBytes() { return highWaterBytes; }
    public synchronized long droppedOptionalCount() { return droppedOptionalCount; }
    public synchronized boolean isIncomplete() { return incomplete; }

    public synchronized void clear() {
        queue.clear();
        currentBytes = 0L;
    }
}
