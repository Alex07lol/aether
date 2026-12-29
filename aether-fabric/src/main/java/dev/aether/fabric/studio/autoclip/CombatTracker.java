package dev.aether.fabric.studio.autoclip;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Event-driven per-opponent confirmed-hit combat tracker for AutoClip.
 * <p>
 * Distinguishes attack attempts from confirmed hits (via hurt/health signals within a
 * latency-tolerant correlation window), tracks opponents independently by entity ID/UUID,
 * deduplicates duplicate hurt packets, and enforces configurable interruption rules.
 */
public final class CombatTracker {

    public enum DamageKind {
        PLAYER_ATTACK,
        PROJECTILE,
        FALL,
        FIRE,
        ENVIRONMENTAL,
        AMBIGUOUS
    }

    public static final class CombatRecord {
        public final int entityId;
        public final UUID uuid;
        public final String username;
        public long firstAttackAttemptMs;
        public long lastAttackAttemptMs;
        public boolean awaitingHurtConfirmation;
        public long firstConfirmedHitMs;
        public long lastConfirmedHitMs;
        public int consecutiveHits;
        public int highestCombo;
        public long lastInterruptionMs;
        public long candidateStartMs;
        public boolean deathObserved;
        public long deathObservedMs;
        public boolean longComboTriggered;

        CombatRecord(int entityId, UUID uuid, String username) {
            this.entityId = entityId;
            this.uuid = uuid;
            this.username = username != null ? username : "";
        }
    }

    /** Minimum delay between distinct confirmed hits to ignore MC invulnerability-frame duplicates. */
    private static final long INVULN_DEDUP_MS = 220L;
    /** Max window after a local swing/attack within which a hurt event attributes to us. */
    private static final long HIT_CORRELATION_WINDOW_MS = 650L;

    private final Map<Integer, CombatRecord> records = new LinkedHashMap<Integer, CombatRecord>();
    private final List<Long> recentKillTimestamps = new ArrayList<Long>();
    private long lastLocalDeathMs;
    private long lastBedBreakAttemptMs;
    private String lastBedPosKey;

    public synchronized void clear() {
        lastLocalDeathMs = lastBedBreakAttemptMs = 0L;
        lastBedPosKey = null;
        records.clear();
        recentKillTimestamps.clear();
    }

    public synchronized void recordLocalAttackAttempt(int entityId, UUID uuid, String username, long nowMs,
                                                        AutoClipConfig cfg) {
        if (entityId < 0) return;
        pruneExpired(nowMs, cfg);
        CombatRecord rec = records.get(entityId);
        if (rec != null && uuid != null && rec.uuid != null && !uuid.equals(rec.uuid)) rec = null;
        if (rec == null) {
            if (records.size() >= 24) {
                Iterator<Integer> it = records.keySet().iterator();
                if (it.hasNext()) { it.next(); it.remove(); }
            }
            rec = new CombatRecord(entityId, uuid, username);
            records.put(entityId, rec);
        } else if ((rec.username.isEmpty() && username != null) || !rec.username.equals(username)) {
            if (username != null && !username.isEmpty()) {
                records.put(entityId, rec = copyWithIdentity(rec, uuid, username));
            }
        }
        if (rec.firstAttackAttemptMs == 0L) rec.firstAttackAttemptMs = nowMs;
        rec.lastAttackAttemptMs = nowMs;
        rec.awaitingHurtConfirmation = true;
    }

    private static CombatRecord copyWithIdentity(CombatRecord old, UUID uuid, String username) {
        CombatRecord next = new CombatRecord(old.entityId, uuid != null ? uuid : old.uuid, username);
        next.firstAttackAttemptMs = old.firstAttackAttemptMs;
        next.lastAttackAttemptMs = old.lastAttackAttemptMs;
        next.awaitingHurtConfirmation = old.awaitingHurtConfirmation;
        next.firstConfirmedHitMs = old.firstConfirmedHitMs;
        next.lastConfirmedHitMs = old.lastConfirmedHitMs;
        next.consecutiveHits = old.consecutiveHits;
        next.highestCombo = old.highestCombo;
        next.lastInterruptionMs = old.lastInterruptionMs;
        next.candidateStartMs = old.candidateStartMs;
        next.deathObserved = old.deathObserved;
        next.deathObservedMs = old.deathObservedMs;
        next.longComboTriggered = old.longComboTriggered;
        return next;
    }

    /**
     * Confirms a hit when entity status 2 (hurt) or a verified hurt update arrives for an
     * opponent we attacked within {@link #HIT_CORRELATION_WINDOW_MS}.
     *
     * @return updated CombatRecord if confirmed, null if unattributed or duplicate.
     */
    public synchronized CombatRecord recordEntityHurt(int entityId, long nowMs, AutoClipConfig cfg) {
        CombatRecord rec = records.get(entityId);
        if (rec == null || !rec.awaitingHurtConfirmation) return null;
        if ((nowMs - rec.lastAttackAttemptMs) > HIT_CORRELATION_WINDOW_MS) {
            rec.awaitingHurtConfirmation = false;
            return null;
        }
        // Prevent duplicate hurt events for the same swing or invulnerability window
        if (rec.lastConfirmedHitMs > 0L && (nowMs - rec.lastConfirmedHitMs) < INVULN_DEDUP_MS) {
            return null;
        }
        long timeoutMs = Math.max(2000L, cfg.comboInactivitySec * 1000L);
        if (rec.consecutiveHits > 0 && (nowMs - rec.lastConfirmedHitMs) > timeoutMs) {
            rec.consecutiveHits = 0;
            rec.firstConfirmedHitMs = 0L;
            rec.candidateStartMs = 0L;
            rec.longComboTriggered = false;
        }
        rec.awaitingHurtConfirmation = false;
        if (rec.consecutiveHits == 0) {
            rec.firstConfirmedHitMs = nowMs;
            rec.candidateStartMs = Math.max(0L, nowMs - (long) cfg.preCombatSec * 1000L);
            rec.longComboTriggered = false;
        }
        rec.consecutiveHits++;
        rec.lastConfirmedHitMs = nowMs;
        if (rec.consecutiveHits > rec.highestCombo) {
            rec.highestCombo = rec.consecutiveHits;
        }
        return rec;
    }

    public synchronized void recordEntityDeath(int entityId, long nowMs) {
        CombatRecord rec = records.get(entityId);
        if (rec != null) {
            rec.deathObserved = true;
            rec.deathObservedMs = nowMs;
        }
    }

    public synchronized void recordIncomingDamage(DamageKind kind, Integer attackerEntityId,
                                                  String attackerName, long nowMs, AutoClipConfig cfg) {
        if (kind == DamageKind.FALL || kind == DamageKind.FIRE || kind == DamageKind.ENVIRONMENTAL) {
            if (cfg.interruptionPolicy != AutoClipConfig.InterruptionPolicy.ANY_DAMAGE) {
                return;
            }
        }
        if (kind == DamageKind.AMBIGUOUS
                && cfg.ambiguousDamagePolicy == AutoClipConfig.AmbiguousDamagePolicy.IGNORE_AMBIGUOUS) {
            return;
        }
        if (cfg.interruptionPolicy == AutoClipConfig.InterruptionPolicy.TRACKED_OPPONENT_ONLY
                && (kind == DamageKind.PLAYER_ATTACK || kind == DamageKind.PROJECTILE || kind == DamageKind.AMBIGUOUS)) {
            if (attackerEntityId != null && attackerEntityId >= 0) {
                CombatRecord rec = records.get(attackerEntityId);
                if (rec != null) resetRecordCombo(rec, nowMs);
                return;
            }
            if (attackerName != null && !attackerName.isEmpty()) {
                for (CombatRecord rec : records.values()) {
                    if (rec.username.equalsIgnoreCase(attackerName)) {
                        resetRecordCombo(rec, nowMs);
                    }
                }
                return;
            }
            // Ambiguous attacker with conservative policy resets active combos
            if (cfg.ambiguousDamagePolicy == AutoClipConfig.AmbiguousDamagePolicy.CONSERVATIVE_RESET) {
                for (CombatRecord rec : records.values()) {
                    if ((nowMs - rec.lastConfirmedHitMs) <= (long) cfg.comboInactivitySec * 1000L) {
                        resetRecordCombo(rec, nowMs);
                    }
                }
            }
            return;
        }
        // ANY_PLAYER_DAMAGE or ANY_DAMAGE
        for (CombatRecord rec : records.values()) {
            resetRecordCombo(rec, nowMs);
        }
    }

    private static void resetRecordCombo(CombatRecord rec, long nowMs) {
        rec.consecutiveHits = 0;
        rec.firstConfirmedHitMs = 0L;
        rec.candidateStartMs = 0L;
        rec.lastInterruptionMs = nowMs;
        rec.longComboTriggered = false;
    }

    public synchronized void recordLocalDeath(long nowMs) {
        clear();
        lastLocalDeathMs = nowMs;
    }

    public synchronized long lastLocalDeathMs() {
        return lastLocalDeathMs;
    }

    public synchronized void recordLocalBedBreakAttempt(int x, int y, int z, long nowMs) {
        lastBedBreakAttemptMs = nowMs;
        lastBedPosKey = x + ":" + y + ":" + z;
    }

    public synchronized boolean hadRecentBedBreakAttempt(long nowMs, long windowMs) {
        return lastBedBreakAttemptMs > 0L && (nowMs - lastBedBreakAttemptMs) <= windowMs;
    }

    public synchronized String lastBedPosKey() {
        return lastBedPosKey;
    }

    public synchronized int recordMultiKillWindow(long nowMs, long windowMs) {
        recentKillTimestamps.add(nowMs);
        Iterator<Long> it = recentKillTimestamps.iterator();
        while (it.hasNext()) {
            if ((nowMs - it.next()) > windowMs) it.remove();
        }
        return recentKillTimestamps.size();
    }

    public synchronized CombatRecord findRecord(int entityId) {
        return records.get(entityId);
    }

    public synchronized CombatRecord findByUsername(String name) {
        if (name == null || name.isEmpty()) return null;
        for (CombatRecord rec : records.values()) {
            if (rec.username.equalsIgnoreCase(name)) return rec;
        }
        return null;
    }

    public synchronized CombatRecord mostRecentCombatant(long nowMs, long maxAgeMs) {
        CombatRecord best = null;
        for (CombatRecord rec : records.values()) {
            if (rec.lastConfirmedHitMs > 0L && (nowMs - rec.lastConfirmedHitMs) <= maxAgeMs) {
                if (best == null || rec.lastConfirmedHitMs > best.lastConfirmedHitMs) {
                    best = rec;
                }
            }
        }
        return best;
    }

    public synchronized List<CombatRecord> activeCandidates() {
        return new ArrayList<CombatRecord>(records.values());
    }

    public synchronized void removeRecord(int entityId) {
        records.remove(entityId);
    }

    public synchronized void pruneExpired(long nowMs, AutoClipConfig cfg) {
        long maxAge = Math.max((long) cfg.maxCandidateDurationSec * 1000L, (long) cfg.comboInactivitySec * 1000L * 2L);
        Iterator<Map.Entry<Integer, CombatRecord>> it = records.entrySet().iterator();
        while (it.hasNext()) {
            CombatRecord rec = it.next().getValue();
            long refTime = Math.max(rec.lastAttackAttemptMs, rec.lastConfirmedHitMs);
            if (refTime > 0L && (nowMs - refTime) > maxAge) {
                it.remove();
            }
        }
    }

    /** Strips Minecraft section formatting codes cleanly without regex overhead. */
    public static String stripFormatting(String input) {
        if (input == null || input.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c == '\u00a7' && i + 1 < input.length()) {
                i++;
                continue;
            }
            sb.append(c);
        }
        return sb.toString().trim();
    }

    public static boolean isIdentifierChar(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_';
    }

    /** Exact username boundary matching: "Alex" never matches "Alex123" or "NotAlex". */
    public static boolean containsExactUsername(String text, String username) {
        if (text == null || username == null || username.isEmpty()) return false;
        String lowerText = text.toLowerCase(Locale.ROOT);
        String lowerUser = username.toLowerCase(Locale.ROOT);
        int idx = 0;
        while ((idx = lowerText.indexOf(lowerUser, idx)) >= 0) {
            boolean leftOk = idx == 0 || !isIdentifierChar(lowerText.charAt(idx - 1));
            int end = idx + lowerUser.length();
            boolean rightOk = end >= lowerText.length() || !isIdentifierChar(lowerText.charAt(end));
            if (leftOk && rightOk) return true;
            idx = end;
        }
        return false;
    }
}
