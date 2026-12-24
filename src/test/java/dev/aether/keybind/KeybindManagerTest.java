package dev.aether.keybind;

import dev.aether.TestSupport;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Guards the central keybind model: capture arms exactly one action, a capture replaces the old
 * binding without firing it, conflicts are reported rather than silently resolved, and the wire form
 * survives a round trip including mouse buttons and modifier combinations.
 */
public final class KeybindManagerTest {

    public static void main(String[] args) {
        bindingForms();
        captureFlow();
        conflicts();
        persistence();
        System.out.println("KeybindManagerTest passed");
    }

    private static void bindingForms() {
        KeybindBinding plain = KeybindBinding.keyboard(30);
        TestSupport.assertEquals("keyboard:30:", plain.encode(), "a plain key encodes with an empty modifier list");
        TestSupport.assertTrue(!plain.isUnbound(), "a real key is bound");
        TestSupport.assertEquals("Unbound", KeybindBinding.UNBOUND.toString(), "the unbound form reads as a word");
        TestSupport.assertTrue(KeybindBinding.UNBOUND.isUnbound(), "and reports itself");

        KeybindBinding modified = KeybindBinding.of(KeybindBinding.Device.KEYBOARD, 44, true, false, true);
        TestSupport.assertEquals("keyboard:44:ctrl+alt", modified.encode(),
            "modifiers are written in a fixed order");
        KeybindBinding decoded = KeybindBinding.decode(modified.encode());
        TestSupport.assertEquals(modified, decoded, "the wire form round-trips");
        TestSupport.assertTrue(decoded.matches(KeybindBinding.Device.KEYBOARD, 44, true, false, true),
            "and matches the same press");
        TestSupport.assertTrue(!decoded.matches(KeybindBinding.Device.KEYBOARD, 44, true, true, true),
            "but not a press with an extra modifier");

        KeybindBinding mouse = KeybindBinding.mouse(1);
        TestSupport.assertEquals(KeybindBinding.Device.MOUSE, KeybindBinding.decode(mouse.encode()).device(),
            "a mouse binding keeps its device");
        TestSupport.assertTrue(!mouse.matches(KeybindBinding.Device.KEYBOARD, 1, false, false, false),
            "and never matches a keyboard key of the same number");

        TestSupport.assertEquals(KeybindBinding.keyboard(30), KeybindBinding.decode("30"),
            "the older bare-int form still loads");
        TestSupport.assertEquals(KeybindBinding.UNBOUND, KeybindBinding.decode("unbound"),
            "the unbound word loads");
        boolean refused = false;
        try {
            KeybindBinding.decode("nonsense:value");
        } catch (IllegalArgumentException expected) {
            refused = true;
        }
        TestSupport.assertTrue(refused, "a malformed binding is refused, not guessed");
        TestSupport.assertTrue(KeybindBinding.UNBOUND.withModifiers(true, true, true).isPlain(),
            "modifiers cannot be attached to an unbound binding");
    }

    private static void captureFlow() {
        KeybindRegistry registry = new KeybindRegistry();
        KeybindManager manager = new KeybindManager(registry);
        registry.register("pvp.zoom", "Zoom", "PvP", KeybindBinding.keyboard(29));
        registry.register("hud.cps", "CPS", "HUD", KeybindBinding.keyboard(45));

        TestSupport.assertTrue(!manager.beginCapture("nope"), "an unknown action cannot be armed");
        TestSupport.assertTrue(manager.beginCapture("pvp.zoom"), "a known action can be armed");
        TestSupport.assertTrue(manager.isCapturing(), "and the capture is live");
        TestSupport.assertEquals("pvp.zoom", manager.captureTarget(), "the target is reported");

        String rebound = manager.capture(KeybindBinding.keyboard(44));
        TestSupport.assertEquals("pvp.zoom", rebound, "the capture reports the action it bound");
        TestSupport.assertTrue(!manager.isCapturing(), "and disarms itself");
        TestSupport.assertEquals(KeybindBinding.keyboard(44), registry.get("pvp.zoom").binding(),
            "the new binding is stored");
        TestSupport.assertTrue(!registry.get("pvp.zoom").isDefault(), "and is a modification");

        TestSupport.assertEquals("pvp.zoom", manager.actionFor(KeybindBinding.keyboard(44)),
            "dispatch finds the action of a press");
        TestSupport.assertEquals(null, manager.actionFor(KeybindBinding.keyboard(2)),
            "a press that matches nothing dispatches nothing");
        TestSupport.assertEquals(null, manager.actionFor(KeybindBinding.UNBOUND),
            "an unbound press dispatches nothing");

        TestSupport.assertTrue(manager.beginCapture("hud.cps"), "a second capture can be armed");
        TestSupport.assertTrue(manager.cancelCapture(), "Escape cancels it");
        TestSupport.assertEquals(KeybindBinding.keyboard(45), registry.get("hud.cps").binding(),
            "and cancelling leaves the old binding alone");
        TestSupport.assertTrue(!manager.cancelCapture(), "cancelling twice reports nothing to do");

        manager.unbind("hud.cps");
        TestSupport.assertTrue(registry.get("hud.cps").binding().isUnbound(), "unbind clears the key");
        manager.reset("hud.cps");
        TestSupport.assertTrue(registry.get("hud.cps").isDefault(), "reset restores the default");
    }

    private static void conflicts() {
        KeybindRegistry registry = new KeybindRegistry();
        KeybindManager manager = new KeybindManager(registry);
        registry.register("a", "Alpha", "Test", KeybindBinding.keyboard(30));
        registry.register("b", "Beta", "Test", KeybindBinding.keyboard(31));
        registry.register("c", "Gamma", "Test", KeybindBinding.keyboard(32));

        TestSupport.assertTrue(!manager.hasConflicts(), "distinct keys do not conflict");
        registry.bind("b", KeybindBinding.keyboard(30));
        List<KeybindManager.Conflict> conflicts = manager.conflicts();
        TestSupport.assertEquals(1, conflicts.size(), "sharing a key reports exactly one conflict");
        TestSupport.assertEquals("a", conflicts.get(0).firstId(), "the earlier action is listed first");
        TestSupport.assertEquals("b", conflicts.get(0).secondId(), "and the later one second");
        TestSupport.assertTrue(manager.conflictedIds().contains("a"), "both ids are marked");
        TestSupport.assertTrue(manager.conflictedIds().contains("b"), "for the row marker");

        manager.unbind("b");
        TestSupport.assertTrue(!manager.hasConflicts(), "unbinding resolves the conflict");
    }

    private static void persistence() {
        KeybindRegistry registry = new KeybindRegistry();
        registry.register("one", "One", "Cat", KeybindBinding.keyboard(30));
        registry.register("two", "Two", "Cat", KeybindBinding.keyboard(31));
        registry.bind("two", KeybindBinding.mouse(4));

        Map<String, String> changed = registry.changedBindings();
        TestSupport.assertEquals(1, changed.size(), "only changed bindings are written");
        TestSupport.assertEquals("mouse:4:", changed.get("two"), "and in their wire form");

        KeybindRegistry restored = new KeybindRegistry();
        restored.register("one", "One", "Cat", KeybindBinding.keyboard(30));
        restored.register("two", "Two", "Cat", KeybindBinding.keyboard(31));
        Map<String, String> stored = new LinkedHashMap<String, String>(changed);
        stored.put("deleted.action", "keyboard:44:");
        stored.put("one", "not a binding");
        int applied = restored.applyBindings(stored);
        TestSupport.assertEquals(1, applied,
            "unknown and malformed entries are skipped, the valid one is applied");
        TestSupport.assertEquals(KeybindBinding.mouse(4), restored.get("two").binding(),
            "the stored binding came back");
        TestSupport.assertEquals(KeybindBinding.keyboard(30), restored.get("one").binding(),
            "and the malformed entry kept its default");

        restored.resetAll();
        TestSupport.assertTrue(restored.changedBindings().isEmpty(),
            "resetAll leaves nothing changed");
        TestSupport.assertTrue(restored.get("two").isDefault(), "every action is back on its default");
    }
}
