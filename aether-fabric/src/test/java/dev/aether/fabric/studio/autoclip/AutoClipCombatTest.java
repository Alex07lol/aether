package dev.aether.fabric.studio.autoclip;

import dev.aether.fabric.studio.autoclip.AutoClipConfig.AmbiguousDamagePolicy;
import dev.aether.fabric.studio.autoclip.AutoClipConfig.InterruptionPolicy;
import dev.aether.fabric.studio.autoclip.CombatTracker.CombatRecord;
import dev.aether.fabric.studio.autoclip.CombatTracker.DamageKind;

import java.util.UUID;

/** Deterministic tests for AutoClip consecutive-hit qualification and combat interruption rules. */
public final class AutoClipCombatTest {

    public static void main(String[] args) {
        testOneAndThreeHitKillsDoNotQualify();
        testFourAndFiveHitKillsQualifyWithPreCombatStart();
        testConfigurableMinComboThreshold();
        testMissedSwingsAndDuplicateHurtPackets();
        testIndependentOpponentsDoNotCombine();
        testInterruptionPoliciesAndAmbiguousDamage();
        testDelayedLatencyInactivityAndResets();
        System.out.println("AutoClipCombatTest passed");
    }

    private static AutoClipConfig defaultCfg() {
        AutoClipConfig cfg = new AutoClipConfig();
        cfg.enabled = true;
        cfg.minConsecutiveHits = 4;
        cfg.preCombatSec = 10;
        cfg.postEventSec = 5;
        cfg.comboInactivitySec = 8;
        return cfg;
    }

    private static long confirmHits(CombatTracker ct, int id, UUID uuid, String name, int hits, long t0, AutoClipConfig cfg) {
        long t = t0;
        for (int i = 0; i < hits; i++) {
            ct.recordLocalAttackAttempt(id, uuid, name, t, cfg);
            CombatRecord rec = ct.recordEntityHurt(id, t + 40L, cfg);
            assertTrue(rec != null, "hit #" + (i + 1) + " confirmed");
            t += 300L;
        }
        return t;
    }

    private static void testOneAndThreeHitKillsDoNotQualify() {
        AutoClipConfig cfg = defaultCfg();
        CombatTracker ct = new CombatTracker();
        UUID u1 = UUID.randomUUID();
        confirmHits(ct, 10, u1, "Enemy1", 1, 100_000L, cfg);
        CombatRecord r1 = ct.findRecord(10);
        assertTrue(r1 != null && r1.consecutiveHits == 1, "1-hit count exact");
        assertTrue(r1.consecutiveHits < cfg.minConsecutiveHits, "1-hit must not qualify for 4-hit threshold");

        ct.clear();
        confirmHits(ct, 11, UUID.randomUUID(), "Enemy3", 3, 100_000L, cfg);
        CombatRecord r3 = ct.findRecord(11);
        assertTrue(r3 != null && r3.consecutiveHits == 3, "3-hit count exact");
        assertTrue(r3.consecutiveHits < cfg.minConsecutiveHits, "3-hit must not qualify for 4-hit threshold");
    }

    private static void testFourAndFiveHitKillsQualifyWithPreCombatStart() {
        AutoClipConfig cfg = defaultCfg();
        CombatTracker ct = new CombatTracker();
        long t0 = 50_000L;
        confirmHits(ct, 20, UUID.randomUUID(), "Steve", 4, t0, cfg);
        CombatRecord r4 = ct.findRecord(20);
        assertTrue(r4 != null && r4.consecutiveHits == 4, "4-hit qualifies");
        assertTrue(r4.firstConfirmedHitMs == t0 + 40L, "first hit anchored");
        assertTrue(r4.candidateStartMs == (t0 + 40L) - 10_000L, "clip anchored 10s before first hit");

        ct.clear();
        confirmHits(ct, 21, UUID.randomUUID(), "Bob", 5, 80_000L, cfg);
        CombatRecord r5 = ct.findRecord(21);
        assertTrue(r5 != null && r5.consecutiveHits == 5, "5-hit qualifies cleanly");
    }

    private static void testConfigurableMinComboThreshold() {
        AutoClipConfig cfg = defaultCfg();
        cfg.minConsecutiveHits = 6;
        CombatTracker ct = new CombatTracker();
        confirmHits(ct, 30, UUID.randomUUID(), "Tank", 5, 40_000L, cfg);
        assertTrue(ct.findRecord(30).consecutiveHits < cfg.minConsecutiveHits, "5 hits < 6 threshold");
        ct.recordLocalAttackAttempt(30, null, "Tank", 42_000L, cfg);
        ct.recordEntityHurt(30, 42_030L, cfg);
        assertTrue(ct.findRecord(30).consecutiveHits == 6, "6th hit reaches configured threshold");
    }

    private static void testMissedSwingsAndDuplicateHurtPackets() {
        AutoClipConfig cfg = defaultCfg();
        CombatTracker ct = new CombatTracker();
        // Missed swings: no hurt packet received
        ct.recordLocalAttackAttempt(40, UUID.randomUUID(), "Dodger", 20_000L, cfg);
        ct.recordLocalAttackAttempt(40, null, "Dodger", 20_250L, cfg);
        ct.recordLocalAttackAttempt(40, null, "Dodger", 20_500L, cfg);
        // Unrelated hurt packet after correlation window (> 650ms)
        assertTrue(ct.recordEntityHurt(40, 21_300L, cfg) == null, "stale swing does not confirm");
        assertTrue(ct.findRecord(40).consecutiveHits == 0, "missed swings never increment combo");

        // Confirmed hit + duplicate hurt packet inside 220ms invuln window (must count once!)
        ct.recordLocalAttackAttempt(40, null, "Dodger", 22_000L, cfg);
        assertTrue(ct.recordEntityHurt(40, 22_030L, cfg) != null, "real hit counts once");
        assertTrue(ct.recordEntityHurt(40, 22_120L, cfg) == null, "duplicate packet ignored");
        assertTrue(ct.findRecord(40).consecutiveHits == 1, "combo remains 1 after duplicate hurt");
    }

    private static void testIndependentOpponentsDoNotCombine() {
        AutoClipConfig cfg = defaultCfg();
        CombatTracker ct = new CombatTracker();
        confirmHits(ct, 50, UUID.randomUUID(), "Alpha", 2, 30_000L, cfg);
        confirmHits(ct, 51, UUID.randomUUID(), "Beta", 2, 31_000L, cfg);
        assertTrue(ct.findRecord(50).consecutiveHits == 2, "Alpha has 2 hits");
        assertTrue(ct.findRecord(51).consecutiveHits == 2, "Beta has 2 hits (not 4 combined)");

        // Counterexample: Opponent Alpha hits us back -> resets Alpha's combo, Beta stays intact
        ct.recordIncomingDamage(DamageKind.PLAYER_ATTACK, 50, "Alpha", 32_000L, cfg);
        assertTrue(ct.findRecord(50).consecutiveHits == 0, "Alpha hit reset Alpha combo");
        assertTrue(ct.findRecord(51).consecutiveHits == 2, "Beta combo unaffected by Alpha damage");
    }

    private static void testInterruptionPoliciesAndAmbiguousDamage() {
        AutoClipConfig cfg = defaultCfg();
        CombatTracker ct = new CombatTracker();

        // TRACKED_OPPONENT_ONLY: damage from another player does NOT interrupt tracked combo
        cfg.interruptionPolicy = InterruptionPolicy.TRACKED_OPPONENT_ONLY;
        confirmHits(ct, 60, UUID.randomUUID(), "Duelist", 3, 20_000L, cfg);
        ct.recordIncomingDamage(DamageKind.PLAYER_ATTACK, 99, "ThirdParty", 21_200L, cfg);
        assertTrue(ct.findRecord(60).consecutiveHits == 3, "other player ignored in TRACKED_OPPONENT_ONLY");

        // ANY_PLAYER_DAMAGE: third-party damage DOES reset combo
        cfg.interruptionPolicy = InterruptionPolicy.ANY_PLAYER_DAMAGE;
        ct.recordIncomingDamage(DamageKind.PLAYER_ATTACK, 99, "ThirdParty", 21_500L, cfg);
        assertTrue(ct.findRecord(60).consecutiveHits == 0, "ANY_PLAYER_DAMAGE resets combo");

        // Environmental vs ANY_DAMAGE
        confirmHits(ct, 60, null, "Duelist", 2, 23_000L, cfg);
        ct.recordIncomingDamage(DamageKind.FALL, null, null, 24_000L, cfg);
        assertTrue(ct.findRecord(60).consecutiveHits == 2, "fall ignored under ANY_PLAYER_DAMAGE");
        cfg.interruptionPolicy = InterruptionPolicy.ANY_DAMAGE;
        ct.recordIncomingDamage(DamageKind.FIRE, null, null, 24_500L, cfg);
        assertTrue(ct.findRecord(60).consecutiveHits == 0, "fire resets under ANY_DAMAGE");

        // Ambiguous policy
        cfg.interruptionPolicy = InterruptionPolicy.TRACKED_OPPONENT_ONLY;
        cfg.ambiguousDamagePolicy = AmbiguousDamagePolicy.IGNORE_AMBIGUOUS;
        confirmHits(ct, 60, null, "Duelist", 3, 26_000L, cfg);
        ct.recordIncomingDamage(DamageKind.AMBIGUOUS, null, null, 27_200L, cfg);
        assertTrue(ct.findRecord(60).consecutiveHits == 3, "ambiguous ignored when configured");
        cfg.ambiguousDamagePolicy = AmbiguousDamagePolicy.CONSERVATIVE_RESET;
        ct.recordIncomingDamage(DamageKind.AMBIGUOUS, null, null, 27_500L, cfg);
        assertTrue(ct.findRecord(60).consecutiveHits == 0, "ambiguous conservatively resets when configured");
    }

    private static void testDelayedLatencyInactivityAndResets() {
        AutoClipConfig cfg = defaultCfg();
        CombatTracker ct = new CombatTracker();
        // 400ms network latency still correlates (< 650ms)
        ct.recordLocalAttackAttempt(70, UUID.randomUUID(), "LagPlayer", 40_000L, cfg);
        assertTrue(ct.recordEntityHurt(70, 40_400L, cfg) != null, "400ms delayed packet correlates");

        // Inactivity expiration (> comboInactivitySec * 1000)
        ct.recordLocalAttackAttempt(70, null, "LagPlayer", 55_000L, cfg);
        CombatRecord expired = ct.recordEntityHurt(70, 55_050L, cfg);
        assertTrue(expired != null && expired.consecutiveHits == 1, "expired combo restarted at 1");

        // Local death clears active combat records
        ct.recordLocalDeath(56_000L);
        assertTrue(ct.activeCandidates().isEmpty(), "local death clears active records");
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }
}
