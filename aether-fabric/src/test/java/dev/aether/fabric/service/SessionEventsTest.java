package dev.aether.fabric.service;

import static dev.aether.fabric.service.CombatSessionTracker.*;

public final class SessionEventsTest {
    public static void main(String[] args) {
        resetSession();
        attack(12, "Enemy", 1000);
        hurt(99, "Other", 1100, 2000);
        hurt(12, "Enemy", 1900, 2000);
        check(confirmedHits() == 0);
        attack(12, "Enemy", 2000);
        hurt(12, "Enemy", 2050, 2000);
        hurt(12, "Enemy", 2051, 2000);
        check(confirmedHits() == 1 && comboCount(2000) == 1);
        killMessage("Enemy was killed by Alex2", "Alex", 2200);
        killMessage("<Enemy> Alex killed Enemy", "Alex", 2200);
        check(kills() == 0);
        killMessage("Enemy was smashed by Alex! FINAL KILL!", "Alex", 2300);
        killMessage("Enemy was smashed by Alex! FINAL KILL!", "Alex", 2301);
        check(kills() == 1 && currentStreak() == 1);
        recordDeath();
        check(currentStreak() == 0 && kdr() == 1);
        attack(1, "Target", 3000);
        recordSelfDamaged();
        hurt(1, "Target", 3050, 2000);
        check(comboCount(2000) == 0);
        System.out.println("SessionEventsTest passed");
    }

    private static void check(boolean value) {
        if (!value) throw new AssertionError();
    }
}
