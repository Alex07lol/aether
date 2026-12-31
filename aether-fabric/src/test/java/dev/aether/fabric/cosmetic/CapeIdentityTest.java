package dev.aether.fabric.cosmetic;

import java.util.UUID;

public final class CapeIdentityTest {
    private static void check(boolean result) {
        if (!result) throw new AssertionError();
    }

    public static void main(String[] args) {
        UUID custom = UUID.fromString("f0000000-0000-4000-8000-000000000000");
        UUID steve = UUID.fromString("5627dd98-e6be-3c21-b8a8-e92344183641");
        check(CapeIdentity.offlineId("Steve").equals(steve));
        check(!CapeIdentity.offlineId("steve").equals(steve));
        CapeIdentity offline = new CapeIdentity(custom, "Steve", true);
        check(offline.primary.equals(offline.resolve(key -> true)));
        check(offline.alias.equals(offline.resolve(offline.alias::equals)));
        check(offline.resolve(key -> false) == null);
        check(new CapeIdentity(steve, "Steve", true).alias == null);
        check(new CapeIdentity(custom, "Steve", false).resolve(offline.alias::equals) == null);
        check(new CapeIdentity(custom, "§aSteve", true).alias == null);
        check(new CapeIdentity(custom, null, true).alias == null);
        System.out.println("Cape identity checks passed");
    }
}
