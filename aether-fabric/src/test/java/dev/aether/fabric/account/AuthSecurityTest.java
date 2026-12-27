package dev.aether.fabric.account;

/** Automated verification of Aether AppID, account validation, and credential vault guards. */
public final class AuthSecurityTest {

    public static void main(String[] args) {
        assertTrue(AccountVault.validId("0123456789abcdef0123456789abcdef"), "valid 32-hex UUID accepted");
        assertTrue(!AccountVault.validId("invalid-uuid"), "invalid UUID rejected");
        assertTrue(!AccountVault.validId("../escape"), "path traversal rejected");

        assertTrue("Alex_07".equals(AetherAccounts.validateOfflineName("  Alex_07  ")), "valid offline name trimmed");
        assertTrue(AetherAccounts.validateOfflineName("ab") == null, "too-short offline name rejected");
        assertTrue(AetherAccounts.validateOfflineName("bad name!") == null, "invalid chars rejected");
        System.out.println("AuthSecurityTest passed");
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }
}
