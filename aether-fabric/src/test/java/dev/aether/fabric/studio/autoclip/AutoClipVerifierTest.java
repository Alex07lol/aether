package dev.aether.fabric.studio.autoclip;

import dev.aether.fabric.studio.autoclip.AutoClipConfig.ServerDetectionMode;
import dev.aether.fabric.studio.autoclip.CombatTracker.DamageKind;
import dev.aether.fabric.studio.autoclip.HighlightVerifier.HighlightKind;
import dev.aether.fabric.studio.autoclip.HighlightVerifier.VerificationResult;

import java.util.UUID;

/** Deterministic tests for multi-signal kill, final kill, and bed destruction verification. */
public final class AutoClipVerifierTest {

    public static void main(String[] args) {
        testCustomAndNonEnglishKillMessagesWithCombat();
        testExactUsernameBoundariesAndVictimRejection();
        testPlayerChatAndFakeMessagesRejected();
        testUnrelatedMessagesAndStaleEvidence();
        testFinalKillAndNormalKillClassification();
        testBedDestructionRequiresLocalActivity();
        testFourHitPlusKillingHitAndDuplicateMsgDedup();
        System.out.println("AutoClipVerifierTest passed");
    }

    private static AutoClipConfig cfg() {
        AutoClipConfig c = new AutoClipConfig();
        c.enabled = true;
        c.normalKills = true;
        c.finalKills = true;
        c.bedDestruction = true;
        c.minConsecutiveHits = 4;
        c.preCombatSec = 10;
        c.postEventSec = 5;
        return c;
    }

    private static void buildFourHits(CombatTracker ct, int entityId, String opp, long t0, AutoClipConfig c) {
        UUID u = UUID.randomUUID();
        long t = t0;
        for (int i = 0; i < 4; i++) {
            ct.recordLocalAttackAttempt(entityId, u, opp, t, c);
            ct.recordEntityHurt(entityId, t + 30L, c);
            t += 300L;
        }
    }

    private static void testCustomAndNonEnglishKillMessagesWithCombat() {
        AutoClipConfig c = cfg();
        CombatTracker ct = new CombatTracker();
        HighlightVerifier hv = new HighlightVerifier();

        // Arbitrary cosmetic kill message without "killed"/"slain"
        buildFourHits(ct, 1, "Steve", 30_000L, c);
        ct.recordEntityDeath(1, 31_300L);
        VerificationResult res = hv.evaluateChatEvent(
            "\u00A7cSteve was sent to the moon by \u00A7bAlex!", 1,
            "Alex", null, "mc.hypixel.net", ct, c, 31_350L);
        assertTrue(res.qualified && res.kind == HighlightKind.NORMAL_KILL, "custom kill message accepted");
        assertTrue(res.clipStartMs == (30_030L - 10_000L), "clip anchored 10s before first confirmed hit");

        // Non-English server message
        buildFourHits(ct, 2, "Pierre", 50_000L, c);
        ct.recordEntityDeath(2, 51_300L);
        VerificationResult fr = hv.evaluateChatEvent(
            "Pierre a ete elimine par Alex.", 1,
            "Alex", null, "eu.example.net", ct, c, 51_350L);
        assertTrue(fr.qualified && fr.kind == HighlightKind.NORMAL_KILL, "non-English kill accepted");
    }

    private static void testExactUsernameBoundariesAndVictimRejection() {
        AutoClipConfig c = cfg();
        CombatTracker ct = new CombatTracker();
        HighlightVerifier hv = new HighlightVerifier();

        // "Alex" must NOT match "Alex123"
        buildFourHits(ct, 3, "Steve", 30_000L, c);
        VerificationResult sub = hv.evaluateChatEvent(
            "Steve was killed by Alex123.", 1, "Alex", null, "play.server.net", ct, c, 31_400L);
        assertTrue(!sub.qualified, "Alex must not match Alex123");

        // Victim rejection: if local player "Alex" appears as victim before " by Steve", reject!
        VerificationResult victim = hv.evaluateChatEvent(
            "Alex was killed by Steve.", 1, "Alex", null, "play.server.net", ct, c, 31_500L);
        assertTrue(!victim.qualified, "local player victim pattern rejected");

        // Disappearance alone (no chat or death + kill signal): nothing triggers unless verified
        assertTrue(!CombatTracker.containsExactUsername("Alex123 joined", "Alex"), "exact boundary helper");
        assertTrue(CombatTracker.containsExactUsername("[MVP+] Alex killed Steve!", "Alex"), "bounded match");
    }

    private static void testUnrelatedMessagesAndStaleEvidence() {
        AutoClipConfig c = cfg();
        CombatTracker combat = new CombatTracker();
        HighlightVerifier verifier = new HighlightVerifier();
        buildFourHits(combat, 1, "Steve", 30000L, c);
        assertTrue(!verifier.evaluateChatEvent("Alex and Steve are now teammates!", 0, "Alex", null,
                "test", combat, c, 31100L).qualified, "unrelated message");
        combat.recordEntityDeath(1, 31150L);
        assertTrue(!verifier.evaluateChatEvent("Steve was smashed by Bob (assist Alex)", 1, "Alex", null,
                "test", combat, c, 31200L).qualified, "assist is not a kill");
        assertTrue(!verifier.evaluateChatEvent("Steve was smashed by Bob near Alex", 1, "Alex", null,
                "test", combat, c, 31250L).qualified, "wrong killer");
        assertTrue(verifier.evaluateChatEvent("Steve was smashed by Alex!", 1, "Alex", null,
                "test", combat, c, 31300L).qualified, "custom wording");
        combat.recordLocalBedBreakAttempt(1, 2, 3, 32000L);
        assertTrue(!verifier.evaluateChatEvent("Alex earned 10 coins", 0, "Alex", null,
                "test", combat, c, 32100L).qualified, "unrelated coins");
        combat.clear();
        assertTrue(!combat.hadRecentBedBreakAttempt(32200L, 3000L), "clear bed evidence");
        assertTrue(!verifier.evaluateChatEvent("Alex joined the game", 0, "Alex", null,
                "test", combat, c, 32200L).qualified, "join");
    }

    private static void testPlayerChatAndFakeMessagesRejected() {
        AutoClipConfig c = cfg();
        CombatTracker ct = new CombatTracker();
        HighlightVerifier hv = new HighlightVerifier();
        buildFourHits(ct, 4, "Steve", 20_000L, c);
        ct.recordEntityDeath(4, 21_400L);

        // Fake chat formatted by another player
        VerificationResult fake1 = hv.evaluateChatEvent(
            "[VIP] Steve: Alex killed Steve", 0, "Alex", null, "mc.hypixel.net", ct, c, 21_450L);
        assertTrue(!fake1.qualified, "ranked player chat rejected");

        VerificationResult fake2 = hv.evaluateChatEvent(
            "<Bob> Alex final kill Steve", 0, "Alex", null, "mc.hypixel.net", ct, c, 21_500L);
        assertTrue(!fake2.qualified, "bracketed player chat rejected");
    }

    private static void testFinalKillAndNormalKillClassification() {
        AutoClipConfig c = cfg();
        c.serverDetectionMode = ServerDetectionMode.HYPIXEL;
        CombatTracker ct = new CombatTracker();
        HighlightVerifier hv = new HighlightVerifier();

        // Final kill via Hypixel message + combat + death
        buildFourHits(ct, 5, "BlueFour", 40_000L, c);
        ct.recordEntityDeath(5, 41_400L);
        VerificationResult fk = hv.evaluateChatEvent(
            "\u00A7bBlueFour \u00A77was knocked into the void by \u00A7cAlex\u00A77. \u00A7b\u00A7lFINAL KILL!",
            1, "Alex", null, "mc.hypixel.net", ct, c, 41_450L);
        assertTrue(fk.qualified && fk.kind == HighlightKind.FINAL_KILL, "Hypixel final kill recognized");

        // Final kill signal via personal Final Kills scoreboard increment without explicit keyword
        buildFourHits(ct, 6, "RedOne", 60_000L, c);
        hv.updateScoreboardLine("Final Kills: 2", 2, 59_000L);
        hv.updateScoreboardLine("Final Kills: 3", 3, 61_350L);
        VerificationResult sb = hv.evaluateChatEvent(
            "RedOne was finished off by Alex.", 1, "Alex", null, "custom.server.net", ct, c, 61_400L);
        assertTrue(sb.qualified && sb.kind == HighlightKind.FINAL_KILL, "scoreboard final kill counter confirmed");

        // If enemy hits us after 2 hits and we kill them cleanly on the next 2 hits -> combo was 2 (<4) -> rejected!
        UUID u = UUID.randomUUID();
        ct.recordLocalAttackAttempt(7, u, "Counter", 80_000L, c);
        ct.recordEntityHurt(7, 80_030L, c);
        ct.recordLocalAttackAttempt(7, u, "Counter", 80_300L, c);
        ct.recordEntityHurt(7, 80_330L, c);
        ct.recordIncomingDamage(DamageKind.PLAYER_ATTACK, 7, "Counter", 80_500L, c); // interrupted!
        ct.recordLocalAttackAttempt(7, u, "Counter", 80_800L, c);
        ct.recordEntityHurt(7, 80_830L, c);
        ct.recordLocalAttackAttempt(7, u, "Counter", 81_100L, c);
        ct.recordEntityHurt(7, 81_130L, c);
        ct.recordEntityDeath(7, 81_150L);
        VerificationResult interrupted = hv.evaluateChatEvent(
            "Counter was defeated by Alex.", 1, "Alex", null, "mc.hypixel.net", ct, c, 81_200L);
        assertTrue(!interrupted.qualified, "2 hits -> hit back -> 2 hits kill must not qualify for 4-hit threshold");
    }

    private static void testBedDestructionRequiresLocalActivity() {
        AutoClipConfig c = cfg();
        CombatTracker ct = new CombatTracker();
        HighlightVerifier hv = new HighlightVerifier();

        // Teammate destroys bed -> no local bed break attempt -> rejected
        VerificationResult teammateBed = hv.evaluateChatEvent(
            "BED DESTRUCTION > Blue Bed was destroyed by Teammate!", 1,
            "Alex", null, "mc.hypixel.net", ct, c, 20_000L);
        assertTrue(!teammateBed.qualified, "teammate bed destruction must not trigger");

        // Local player breaks bed + bed message attributes Alex -> accepted even with 0 combat hits!
        ct.recordLocalBedBreakAttempt(12, 65, -40, 30_000L);
        VerificationResult localBed = hv.evaluateChatEvent(
            "BED DESTRUCTION > Red Bed was smashed into pieces by Alex!", 1,
            "Alex", null, "mc.hypixel.net", ct, c, 30_300L);
        assertTrue(localBed.qualified && localBed.kind == HighlightKind.BED_DESTRUCTION, "local bed break qualifies");
    }

    private static void testFourHitPlusKillingHitAndDuplicateMsgDedup() {
        AutoClipConfig c = cfg();
        CombatTracker ct = new CombatTracker();
        HighlightVerifier hv = new HighlightVerifier();
        buildFourHits(ct, 8, "DupTarget", 25_000L, c);
        ct.recordEntityDeath(8, 26_300L);

        VerificationResult first = hv.evaluateChatEvent(
            "DupTarget was killed by Alex.", 1, "Alex", null, "mc.hypixel.net", ct, c, 26_350L);
        VerificationResult second = hv.evaluateChatEvent(
            "DupTarget was killed by Alex.", 1, "Alex", null, "mc.hypixel.net", ct, c, 26_450L);
        assertTrue(first.qualified, "first kill message accepted");
        assertTrue(!second.qualified, "duplicate kill message within 1500ms deduplicated");
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }
}
