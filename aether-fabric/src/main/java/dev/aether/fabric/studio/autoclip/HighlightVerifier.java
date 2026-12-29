package dev.aether.fabric.studio.autoclip;

import dev.aether.fabric.studio.autoclip.CombatTracker.CombatRecord;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Multi-signal gameplay event verifier for AutoClip.
 * <p>
 * Combines chat provenance filtering, exact username token boundaries, per-opponent
 * confirmed combat history, entity death observations, scoreboard counter deltas,
 * and local bed-break evidence to verify Normal Kills, Final Kills, and Bed Destruction
 * without relying solely on fixed English keywords.
 */
public final class HighlightVerifier {

    public enum HighlightKind {
        NORMAL_KILL("Kill"),
        FINAL_KILL("Final kill"),
        BED_DESTRUCTION("Bed broken"),
        LONG_COMBO("Long combo"),
        MULTI_KILL("Multi-kill"),
        MANUAL("Manual clip");

        public final String label;
        HighlightKind(String label) { this.label = label; }
    }

    static final VerificationResult WAITING = VerificationResult.reject("Awaiting independent evidence");

    public static final class VerificationResult {
        public final boolean qualified;
        public final HighlightKind kind;
        public final String opponentName;
        public final int comboHits;
        public final long clipStartMs;
        public final long eventMs;
        public final String rejectReason;

        private VerificationResult(boolean qualified, HighlightKind kind, String opponentName,
                                   int comboHits, long clipStartMs, long eventMs, String rejectReason) {
            this.qualified = qualified;
            this.kind = kind;
            this.opponentName = opponentName;
            this.comboHits = comboHits;
            this.clipStartMs = clipStartMs;
            this.eventMs = eventMs;
            this.rejectReason = rejectReason;
        }

        public static VerificationResult accept(HighlightKind kind, String opponent, int hits,
                                                  long clipStartMs, long eventMs) {
            return new VerificationResult(true, kind, opponent, hits, clipStartMs, eventMs, "");
        }

        public static VerificationResult reject(String reason) {
            return new VerificationResult(false, null, "", 0, 0L, 0L, reason);
        }
    }

    public static final class ScoreboardDelta {
        public int killDelta;
        public int finalKillDelta;
        public int bedDelta;
    }

    private final Map<String, Integer> lastCounters = new HashMap<String, Integer>();
    private final List<RecentMessage> recentMessages = new ArrayList<RecentMessage>();
    private long lastKillCounterBumpMs;
    private long lastFinalKillCounterBumpMs;
    private long lastBedCounterBumpMs;

    private static final class RecentMessage {
        final String text;
        final long timeMs;
        RecentMessage(String text, long timeMs) { this.text = text; this.timeMs = timeMs; }
    }

    public synchronized void reset() {
        lastCounters.clear();
        recentMessages.clear();
        lastKillCounterBumpMs = 0L;
        lastFinalKillCounterBumpMs = 0L;
        lastBedCounterBumpMs = 0L;
    }

    /** Tracks scoreboard objective/line counter increments (e.g. "Kills: 3", "Final Kills: 2", "Beds Broken: 1"). */
    public synchronized ScoreboardDelta updateScoreboardLine(String cleanLine, int scoreValue, long nowMs) {
        ScoreboardDelta delta = new ScoreboardDelta();
        if (cleanLine == null || cleanLine.isEmpty()) return delta;
        String lower = CombatTracker.stripFormatting(cleanLine).toLowerCase(Locale.ROOT);
        Integer parsed = extractTrailingNumber(lower);
        int val = parsed != null ? parsed : scoreValue;
        String key = normalizeCounterKey(lower);
        if (key == null) return delta;
        Integer prev = lastCounters.put(key, val);
        if (prev != null && val > prev && (val - prev) <= 5) {
            int diff = val - prev;
            if (key.equals("final_kills")) {
                delta.finalKillDelta = diff;
                lastFinalKillCounterBumpMs = nowMs;
            } else if (key.equals("kills")) {
                delta.killDelta = diff;
                lastKillCounterBumpMs = nowMs;
            } else if (key.equals("beds")) {
                delta.bedDelta = diff;
                lastBedCounterBumpMs = nowMs;
            }
        }
        return delta;
    }

    private static String normalizeCounterKey(String lower) {
        if (lower.contains("final") && lower.contains("kill")) return "final_kills";
        if (lower.contains("kill") && !lower.contains("streak") && !lower.contains("assist")) return "kills";
        if (lower.contains("bed") && (lower.contains("broken") || lower.contains("destroy"))) return "beds";
        return null;
    }

    private static Integer extractTrailingNumber(String lower) {
        int colon = lower.lastIndexOf(':');
        if (colon < 0) return null;
        String tail = lower.substring(colon + 1).trim();
        StringBuilder digits = new StringBuilder();
        for (int i = 0; i < tail.length(); i++) {
            char c = tail.charAt(i);
            if (c >= '0' && c <= '9') digits.append(c);
            else if (digits.length() > 0) break;
        }
        if (digits.length() == 0) return null;
        try {
            return Integer.parseInt(digits.toString());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    /** Filters out player chat messages (e.g. "<Player> msg" or "[VIP] Player: msg"). */
    public static boolean looksLikePlayerChat(String cleanMessage) {
        if (cleanMessage == null || cleanMessage.isEmpty()) return false;
        String trimmed = cleanMessage.trim();
        if (trimmed.startsWith("<") && trimmed.indexOf('>') > 1) return true;
        int colon = trimmed.indexOf(": ");
        if (colon > 0 && colon < 48) {
            String prefix = trimmed.substring(0, colon);
            // Server announcements rarely put ": " after a rank/username prefix without system tags,
            // whereas player chat almost always looks like "[Rank] Name: message" or "Name: message".
            if (!prefix.toLowerCase(Locale.ROOT).startsWith("bed ")
                    && !prefix.toLowerCase(Locale.ROOT).startsWith("team")) {
                return true;
            }
        }
        return false;
    }

    // A counter or death packet can arrive after chat. Only the bounded retry queue calls this.
    synchronized void allowEvidenceRetry(String raw) {
        String clean = CombatTracker.stripFormatting(raw);
        recentMessages.removeIf(m -> m.text.equals(clean));
    }

    private synchronized boolean isDuplicateMessage(String cleanMsg, long nowMs) {
        Iterator<RecentMessage> it = recentMessages.iterator();
        while (it.hasNext()) {
            RecentMessage rm = it.next();
            if ((nowMs - rm.timeMs) > 1500L) it.remove();
            else if (rm.text.equals(cleanMsg)) return true;
        }
        recentMessages.add(new RecentMessage(cleanMsg, nowMs));
        return false;
    }

    /**
     * Verifies a server message for kill / final kill / bed destruction attribution.
     * Supports arbitrary custom server phrasing and non-English formats without fragile keyword-only matching.
     */
    public VerificationResult evaluateChatEvent(
            String rawMessage,
            int chatType,
            String localPlayerName,
            String localNickname,
            String serverHost,
            CombatTracker combat,
            AutoClipConfig cfg,
            long nowMs) {
        if (!cfg.enabled) return VerificationResult.reject("AutoClip disabled");
        if (localPlayerName == null || localPlayerName.isEmpty()) {
            return VerificationResult.reject("No local identity");
        }
        String clean = CombatTracker.stripFormatting(rawMessage);
        if (chatType != 0 && chatType != 1) return VerificationResult.reject("Not chat");
        if (clean.isEmpty() || isDuplicateMessage(clean, nowMs)) {
            return VerificationResult.reject("Empty or duplicate message");
        }
        if (looksLikePlayerChat(clean)) {
            return VerificationResult.reject("Player chat ignored");
        }

        // Reject if local player just died (prevent self-death false positives)
        if (combat.lastLocalDeathMs() > 0L && (nowMs - combat.lastLocalDeathMs()) <= 1500L) {
            return VerificationResult.reject("Local player death");
        }

        boolean mentionsLocal = mentionsLocalIdentity(clean, localPlayerName, localNickname);
        if (!mentionsLocal) {
            return VerificationResult.reject("Local player not attributed");
        }

        String lower = clean.toLowerCase(Locale.ROOT);
        if (CombatTracker.containsExactUsername(clean, "assist") || lower.contains("assisted by ")
                || hasOtherPlayerAttribution(clean, localPlayerName, localNickname)) {
            return VerificationResult.reject("Other player credited");
        }
        // 1. Check Bed Destruction (requires recent local bed-breaking activity or bed counter bump)
        if (cfg.bedDestruction) {
            boolean recentBedBreak = combat.hadRecentBedBreakAttempt(nowMs, 3000L);
            boolean bedCounter = lastBedCounterBumpMs > 0L && (nowMs - lastBedCounterBumpMs) <= 2500L;
            if ((recentBedBreak || bedCounter) && CombatTracker.containsExactUsername(clean, "bed")
                    && (lower.contains("destroy") || lower.contains("broken") || lower.contains("broke")
                        || lower.contains("smash") || lower.contains("break"))
                    && (lower.contains(" by ") || firstTokenIndex(clean, localPlayerName, localNickname) == 0)) {
                lastBedCounterBumpMs = 0L;
                long startMs = Math.max(0L, nowMs - (long) cfg.preCombatSec * 1000L);
                return VerificationResult.accept(HighlightKind.BED_DESTRUCTION, "", 0, startMs, nowMs);
            }
        }

        // 2. Correlate against recent local combat opponents
        CombatRecord matched = null;
        for (CombatRecord rec : combat.activeCandidates()) {
            if (!rec.username.isEmpty()
                    && CombatTracker.containsExactUsername(clean, rec.username)
                    && (nowMs - rec.lastConfirmedHitMs) <= 5000L) {
                if (matched == null || rec.lastConfirmedHitMs > matched.lastConfirmedHitMs) {
                    matched = rec;
                }
            }
        }
        if (matched == null) {
            return VerificationResult.reject("No matching local combat record");
        }

        // Contradictory attribution check: reject if local player appears as the VICTIM (first token before opponent)
        if (isLocalVictimPattern(clean, localPlayerName, localNickname, matched.username)) {
            return VerificationResult.reject("Contradictory attribution (local player is victim)");
        }

        // Do not attach a later death to a team announcement or another unrelated mention.
        if (lower.contains("teammate") || lower.contains("joined") || lower.contains("invited")
                || lower.contains("party invite") || lower.contains("friend request")) {
            return VerificationResult.reject("Social message");
        }
        if (matched.consecutiveHits < cfg.minConsecutiveHits) {
            return VerificationResult.reject("Combo too short");
        }
        // Check independent death/kill confirmation signals (not solely chat)
        boolean deathConfirmed = matched.deathObserved && matched.deathObservedMs >= matched.firstConfirmedHitMs
            && (nowMs - matched.deathObservedMs) <= 5000L;
        long bump = Math.max(lastKillCounterBumpMs, lastFinalKillCounterBumpMs);
        boolean killCounterBumped = bump > 0L && bump >= matched.firstConfirmedHitMs && nowMs - bump <= 2500L;
        if (!deathConfirmed && !killCounterBumped) {
            return WAITING;
        }

        // Final kill classification (strictly requires independent final-kill evidence)
        boolean finalCounter = killCounterBumped && lastFinalKillCounterBumpMs == bump;
        boolean finalSignal = isFinalKillSignal(clean, serverHost, cfg.serverDetectionMode);
        boolean isFinal = finalCounter || finalSignal;

        long clipStartMs = matched.candidateStartMs > 0L
            ? matched.candidateStartMs
            : Math.max(0L, matched.firstConfirmedHitMs - (long) cfg.preCombatSec * 1000L);

        if (isFinal && cfg.finalKills) {
            int combo = matched.consecutiveHits;
            String opp = matched.username;
            lastKillCounterBumpMs = lastFinalKillCounterBumpMs = 0L;
            combat.removeRecord(matched.entityId);
            return VerificationResult.accept(HighlightKind.FINAL_KILL, opp, combo, clipStartMs, nowMs);
        }
        if (isFinal && !cfg.finalKills && cfg.normalKills) {
            // Final kill disabled; do not silently misclassify or accept if finalKills is off
            return VerificationResult.reject("Final kill trigger disabled");
        }
        if (!isFinal && cfg.normalKills) {
            int combo = matched.consecutiveHits;
            String opp = matched.username;
            lastKillCounterBumpMs = lastFinalKillCounterBumpMs = 0L;
            combat.removeRecord(matched.entityId);
            return VerificationResult.accept(HighlightKind.NORMAL_KILL, opp, combo, clipStartMs, nowMs);
        }
        return VerificationResult.reject("Kill trigger disabled");
    }

    private static boolean mentionsLocalIdentity(String clean, String name, String nick) {
        if (CombatTracker.containsExactUsername(clean, name)) return true;
        return nick != null && !nick.isEmpty() && CombatTracker.containsExactUsername(clean, nick);
    }

    private static boolean hasOtherPlayerAttribution(String clean, String localName, String localNick) {
        int by = clean.toLowerCase(Locale.ROOT).lastIndexOf(" by ");
        if (by < 0) return false;
        String tail = clean.substring(by + 4).trim();
        // Ignore server ranks but require the first credited name to be ours.
        while (tail.startsWith("[") && tail.indexOf(']') >= 0) {
            tail = tail.substring(tail.indexOf(']') + 1).trim();
        }
        return firstTokenIndex(tail, localName, localNick) != 0;
    }

    private static boolean isLocalVictimPattern(String clean, String localName, String localNick, String oppName) {
        if (oppName == null || oppName.isEmpty()) return false;
        int localIdx = firstTokenIndex(clean, localName, localNick);
        int oppIdx = firstTokenIndex(clean, oppName, null);
        if (localIdx < 0 || oppIdx < 0) return false;
        String lower = clean.toLowerCase(Locale.ROOT);
        // If local appears BEFORE " by " and opponent appears AFTER " by ", local player was the victim
        int byIdx = lower.lastIndexOf(" by ");
        if (byIdx >= 0 && localIdx < byIdx && oppIdx > byIdx) return true;
        // Void/death phrasing like "Alex was killed by Steve"
        return localIdx == 0 && oppIdx > localIdx && (lower.contains(" by ") || lower.contains("'s "));
    }

    private static int firstTokenIndex(String text, String primary, String secondary) {
        String lower = text.toLowerCase(Locale.ROOT);
        int p = indexExact(lower, primary);
        int s = secondary != null && !secondary.isEmpty() ? indexExact(lower, secondary) : -1;
        if (p < 0) return s;
        if (s < 0) return p;
        return Math.min(p, s);
    }

    private static int indexExact(String lowerText, String token) {
        if (token == null || token.isEmpty()) return -1;
        String lt = token.toLowerCase(Locale.ROOT);
        int idx = 0;
        while ((idx = lowerText.indexOf(lt, idx)) >= 0) {
            boolean left = idx == 0 || !CombatTracker.isIdentifierChar(lowerText.charAt(idx - 1));
            int end = idx + lt.length();
            boolean right = end >= lowerText.length() || !CombatTracker.isIdentifierChar(lowerText.charAt(end));
            if (left && right) return idx;
            idx = end;
        }
        return -1;
    }

    private static boolean isFinalKillSignal(String clean, String serverHost, AutoClipConfig.ServerDetectionMode mode) {
        String lower = clean.toLowerCase(Locale.ROOT);
        boolean hypixel = mode == AutoClipConfig.ServerDetectionMode.HYPIXEL
            || (mode == AutoClipConfig.ServerDetectionMode.AUTO && serverHost != null
                && serverHost.toLowerCase(Locale.ROOT).contains("hypixel"));
        if (hypixel && (lower.contains("final kill!") || lower.contains("final kill."))) {
            return true;
        }
        return lower.contains("final kill") || lower.contains("final victim") || lower.contains("eliminated!");
    }
}
