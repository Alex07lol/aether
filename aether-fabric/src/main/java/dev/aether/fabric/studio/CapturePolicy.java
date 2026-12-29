package dev.aether.fabric.studio;

/** One decision per client tick. Replay and AutoClip share one rolling encoder. */
public final class CapturePolicy {
    public enum Action { NONE, RECORD, BUFFER, STOP_BUFFER }

    private boolean autoRecordHandled;
    private int attempted;

    public void reset() {
        autoRecordHandled = false;
        attempted = 0;
    }

    public Action next(boolean autoRecord, boolean replay, boolean autoClip,
                       boolean busy, boolean recording, boolean buffering, boolean failed) {
        if (!autoRecord) autoRecordHandled = false;
        int demand = (replay ? 1 : 0) | (autoClip ? 2 : 0);
        if (demand == 0) attempted = 0;
        if (busy) return Action.NONE;
        // Auto-record once on join/enable. Respect a subsequent manual stop.
        if (autoRecord && !autoRecordHandled) {
            autoRecordHandled = true;
            if (!recording) return Action.RECORD;
        }
        if (recording) {
            attempted = 0;
            return Action.NONE;
        }
        if (buffering) {
            attempted = demand;
            return demand == 0 ? Action.STOP_BUFFER : Action.NONE;
        }
        // Don't respawn a broken encoder every tick. Toggle or reconnect to retry.
        if (demand == 0 || (failed && attempted == demand)) return Action.NONE;
        attempted = demand;
        return Action.BUFFER;
    }
}
