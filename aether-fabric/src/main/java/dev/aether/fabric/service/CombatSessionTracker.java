package dev.aether.fabric.service;

/**
 * Tracks combat & session statistics cleanly, distinguishing attack attempts from
 * confirmed consecutive hits (when the target entity enters hurt state).
 */
public final class CombatSessionTracker {

    private static long sessionStartMs = System.currentTimeMillis();
    private static int kills;
    private static int deaths;
    private static int currentStreak;
    private static int bestStreak;
    private static int comboCount;
    private static int lastComboTargetId = -1;
    private static long lastComboHitMs;
    private static int attackAttempts;
    private static int confirmedHits;
    private static double distanceTravelled;

    private CombatSessionTracker() {}

    public static synchronized void resetSession() {
        sessionStartMs = System.currentTimeMillis();
        kills = 0;
        deaths = 0;
        currentStreak = 0;
        bestStreak = 0;
        comboCount = 0;
        lastComboTargetId = -1;
        lastComboHitMs = 0L;
        attackAttempts = 0;
        confirmedHits = 0;
        distanceTravelled = 0.0D;
    }

    public static synchronized void recordAttackAttempt(int targetEntityId) {
        attackAttempts++;
        if (lastComboTargetId != targetEntityId) {
            comboCount = 0;
            lastComboTargetId = targetEntityId;
        }
    }

    /** Called when an attacked target actually registers hurtTime > 0 or damage. */
    public static synchronized void recordConfirmedHit(int targetEntityId, long resetMillis) {
        long now = System.currentTimeMillis();
        if (targetEntityId == lastComboTargetId && (now - lastComboHitMs) <= resetMillis) {
            comboCount++;
        } else {
            comboCount = 1;
            lastComboTargetId = targetEntityId;
        }
        lastComboHitMs = now;
        confirmedHits++;
    }

    public static synchronized void recordSelfDamaged() {
        comboCount = 0;
    }

    public static synchronized void recordKill() {
        kills++;
        currentStreak++;
        if (currentStreak > bestStreak) bestStreak = currentStreak;
    }

    public static synchronized void recordDeath() {
        deaths++;
        currentStreak = 0;
        comboCount = 0;
    }

    public static synchronized void addDistance(double delta) {
        if (Double.isFinite(delta) && delta > 0.0D && delta < 20.0D) {
            distanceTravelled += delta;
        }
    }

    public static synchronized int comboCount(long resetMillis) {
        if (comboCount > 0 && System.currentTimeMillis() - lastComboHitMs > resetMillis) {
            comboCount = 0;
        }
        return comboCount;
    }

    public static synchronized long sessionDurationSeconds() {
        return Math.max(0L, (System.currentTimeMillis() - sessionStartMs) / 1000L);
    }

    public static synchronized int kills() { return kills; }
    public static synchronized int deaths() { return deaths; }
    public static synchronized int currentStreak() { return currentStreak; }
    public static synchronized int bestStreak() { return bestStreak; }
    public static synchronized int attackAttempts() { return attackAttempts; }
    public static synchronized int confirmedHits() { return confirmedHits; }
    public static synchronized double distanceTravelled() { return distanceTravelled; }

    public static synchronized double kdr() {
        return deaths == 0 ? kills : (double) kills / deaths;
    }
}
