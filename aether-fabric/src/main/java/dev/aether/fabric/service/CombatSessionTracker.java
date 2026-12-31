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

    private static final java.util.Map<Integer, Contact> contacts = new java.util.HashMap<>();
    private static final class Contact {
        final String name;
        long attack, hurt;
        Contact(String name) { this.name = name; }
    }

    public static synchronized void clearContacts() {
        contacts.clear();
        lastComboTargetId = -1;
        comboCount = 0;
    }

    public static synchronized void attack(int id, String name, long now) {
        contacts.values().removeIf(c -> now - Math.max(c.attack, c.hurt) > 10000);
        Contact c = contacts.get(id);
        if (c == null || !c.name.equals(name)) contacts.put(id, c = new Contact(name));
        c.attack = now;
        recordAttackAttempt(id);
    }

    // A hurt packet has no attacker field. Require a recent local swing on this
    // exact target, consume it once, and never infer a kill from hurt/death alone.
    public static synchronized void hurt(int id, String name, long now, long resetMs) {
        Contact c = contacts.get(id);
        if (c == null || !c.name.equals(name) || c.attack == 0 || now < c.attack || now - c.attack > 800) return;
        c.attack = 0;
        c.hurt = now;
        recordConfirmedHit(id, resetMs);
    }

    private static final String VERB =
        "(?:killed|slain|slew|smashed|eliminated|destroyed|knocked|thrown|shot|defeated|voided|pushed)";
    private static final String PREFIX = "^(?:\\[[^\\]]{1,32}\\]\\s*)*";
    private static final String USER = "([a-zA-Z0-9_]{1,16})(?![a-zA-Z0-9_])";
    private static final java.util.regex.Pattern PASSIVE = java.util.regex.Pattern.compile(
        PREFIX + USER + "\\s+(?:was |got )?" + VERB + "(?: .{1,60})? by " + USER,
        java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern ACTIVE = java.util.regex.Pattern.compile(
        PREFIX + USER + "\\s+" + VERB + "\\s+" + USER, java.util.regex.Pattern.CASE_INSENSITIVE);

    public static synchronized void killMessage(String line, String local, long now) {
        if (contacts.isEmpty() || line == null || local == null || local.isEmpty()
                || line.contains(":") || line.contains("<") || line.contains(">")) return;
        line = line.trim();
        java.util.regex.Matcher match = PASSIVE.matcher(line);
        boolean passive = match.find();
        if (!passive) {
            match = ACTIVE.matcher(line);
            if (!match.find()) return;
        }
        if (!local.equalsIgnoreCase(match.group(passive ? 2 : 1))) return;
        String victim = match.group(passive ? 1 : 2);
        java.util.Iterator<Contact> it = contacts.values().iterator();
        while (it.hasNext()) {
            Contact c = it.next();
            if (c.hurt != 0 && now >= c.hurt && now - c.hurt <= 10000 && victim.equalsIgnoreCase(c.name)) {
                it.remove();
                recordKill();
                return;
            }
        }
    }

    private CombatSessionTracker() {}

    public static synchronized void resetSession() {
        clearContacts();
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
        for (Contact c : contacts.values()) c.attack = 0;
    }

    public static synchronized void recordKill() {
        kills++;
        currentStreak++;
        if (currentStreak > bestStreak) bestStreak = currentStreak;
    }

    public static synchronized void recordDeath() {
        clearContacts();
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
