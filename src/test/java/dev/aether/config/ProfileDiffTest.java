package dev.aether.config;

import dev.aether.TestSupport;

import java.util.LinkedHashMap;
import java.util.Map;

/** Guards ProfileStore.diff: which keys a profile would change relative to live state. */
public final class ProfileDiffTest {

    public static void main(String[] args) {
        testUnknownProfile();
        testNoChanges();
        testChangedKeys();
        testAddedKeys();
        System.out.println("ProfileDiffTest passed");
    }

    private static void testUnknownProfile() {
        ProfileStore store = new ProfileStore();
        Map<String, String> current = new LinkedHashMap<String, String>();
        current.put("module.hud.fps.enabled", "false");
        TestSupport.assertTrue(store.diff("missing", current) == null,
            "diff of an unknown profile is null");
    }

    private static void testNoChanges() {
        ProfileStore store = new ProfileStore();
        Map<String, String> snap = new LinkedHashMap<String, String>();
        snap.put("module.hud.fps.enabled", "true");
        store.saveSnapshot("HUD", snap);

        Map<String, String> current = new LinkedHashMap<String, String>();
        current.put("module.hud.fps.enabled", "true");
        Map<String, String[]> diff = store.diff("HUD", current);
        TestSupport.assertTrue(diff != null, "diff of a known profile is non-null");
        TestSupport.assertTrue(diff.isEmpty(), "no changes when values match");
    }

    private static void testChangedKeys() {
        ProfileStore store = new ProfileStore();
        Map<String, String> snap = new LinkedHashMap<String, String>();
        snap.put("module.hud.fps.enabled", "true");
        snap.put("module.graphics.fullbright.enabled", "false");
        store.saveSnapshot("PvP", snap);

        Map<String, String> current = new LinkedHashMap<String, String>();
        current.put("module.hud.fps.enabled", "false");
        current.put("module.graphics.fullbright.enabled", "false");

        Map<String, String[]> diff = store.diff("PvP", current);
        TestSupport.assertTrue(diff.size() == 1, "only the changed key is reported");
        TestSupport.assertTrue(diff.containsKey("module.hud.fps.enabled"),
            "the changed key is in the diff");
        TestSupport.assertEquals("true", diff.get("module.hud.fps.enabled")[0],
            "profile value is first");
        TestSupport.assertEquals("false", diff.get("module.hud.fps.enabled")[1],
            "current value is second");
    }

    private static void testAddedKeys() {
        ProfileStore store = new ProfileStore();
        Map<String, String> snap = new LinkedHashMap<String, String>();
        snap.put("module.hud.fps.enabled", "true");
        store.saveSnapshot("HUD", snap);

        Map<String, String> current = new LinkedHashMap<String, String>();
        // key absent from current
        Map<String, String[]> diff = store.diff("HUD", current);
        TestSupport.assertTrue(diff.size() == 1, "a key absent from current counts as a change");
        TestSupport.assertTrue(diff.containsKey("module.hud.fps.enabled"),
            "the added key is in the diff");
    }
}
