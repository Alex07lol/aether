package dev.aether.keybind;

import dev.aether.input.ModuleInputRouter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Binding capture, conflict detection and the keyboard gate for the Keybinds page.
 * <p>
 * The capture flow is deliberately explicit: {@link #beginCapture(String)} arms one action, the
 * screen forwards the next physical press to {@link #capture(KeybindBinding)}, and Escape cancels
 * through {@link #cancelCapture()}. While a capture is armed, {@link #isCapturing()} is true and the
 * screen must also tell {@link ModuleInputRouter#capturingKey(boolean)} - that is what stops the
 * press that assigns Ctrl+Shift+R from firing the module it is being assigned to, and it is the
 * single suppression path the rest of the client already uses.
 * <p>
 * Conflicts are reported, never auto-resolved: silently rebinding a second module off a key the
 * player just chose would be a worse surprise than a warning.
 */
public final class KeybindManager {

    /** Two actions bound to the same physical combination. */
    public static final class Conflict {
        private final KeybindRegistry.Entry first;
        private final KeybindRegistry.Entry second;
        private final KeybindBinding binding;

        Conflict(KeybindRegistry.Entry first, KeybindRegistry.Entry second, KeybindBinding binding) {
            this.first = first;
            this.second = second;
            this.binding = binding;
        }

        public String firstId() {
            return first.id();
        }

        public String secondId() {
            return second.id();
        }

        public String firstLabel() {
            return first.label();
        }

        public String secondLabel() {
            return second.label();
        }

        public KeybindBinding binding() {
            return binding;
        }

        @Override
        public String toString() {
            return binding + " is bound to both " + first.label() + " and " + second.label();
        }
    }

    private final KeybindRegistry registry;
    private String captureTargetId;

    public KeybindManager(KeybindRegistry registry) {
        if (registry == null) {
            throw new IllegalArgumentException("A keybind manager needs a registry.");
        }
        this.registry = registry;
    }

    public KeybindRegistry registry() {
        return registry;
    }

    /* ── capture ────────────────────────────────────────────────────────── */

    /** Arms a capture for one action; an unknown id is refused rather than armed. */
    public boolean beginCapture(String id) {
        if (!registry.contains(id)) {
            return false;
        }
        this.captureTargetId = id;
        return true;
    }

    public boolean isCapturing() {
        return captureTargetId != null;
    }

    /** @return the action waiting for a key, or null. */
    public String captureTarget() {
        return captureTargetId;
    }

    /**
     * Completes the armed capture.
     *
     * @return the action that was rebound, or null when no capture was armed. An unbound result
     *     clears the binding, which is how "press Escape then Delete" unbinds without a second
     *     control.
     */
    public String capture(KeybindBinding binding) {
        String target = captureTargetId;
        if (target == null) {
            return null;
        }
        registry.bind(target, binding);
        captureTargetId = null;
        return target;
    }

    /** @return true when a capture was armed and has now been dropped. */
    public boolean cancelCapture() {
        if (captureTargetId == null) {
            return false;
        }
        captureTargetId = null;
        return true;
    }

    /** Clears the binding outright; the default is kept for {@link #reset(String)}. */
    public void unbind(String id) {
        registry.bind(id, KeybindBinding.UNBOUND);
    }

    public void reset(String id) {
        registry.reset(id);
    }

    public void resetAll() {
        registry.resetAll();
    }

    /* ── conflicts ──────────────────────────────────────────────────────── */

    /** @return every pair of actions sharing a bound combination, in registration order. */
    public List<Conflict> conflicts() {
        List<KeybindRegistry.Entry> entries = registry.all();
        List<Conflict> found = new ArrayList<Conflict>();
        for (int i = 0; i < entries.size(); i++) {
            KeybindRegistry.Entry left = entries.get(i);
            if (left.binding().isUnbound()) {
                continue;
            }
            for (int j = i + 1; j < entries.size(); j++) {
                KeybindRegistry.Entry right = entries.get(j);
                if (right.binding().isUnbound()) {
                    continue;
                }
                if (left.binding().equals(right.binding())) {
                    found.add(new Conflict(left, right, left.binding()));
                }
            }
        }
        return Collections.unmodifiableList(found);
    }

    /** @return the ids of every action that collides with anyone, for a row marker. */
    public List<String> conflictedIds() {
        List<String> ids = new ArrayList<String>();
        for (Conflict conflict : conflicts()) {
            if (!ids.contains(conflict.firstId())) {
                ids.add(conflict.firstId());
            }
            if (!ids.contains(conflict.secondId())) {
                ids.add(conflict.secondId());
            }
        }
        return Collections.unmodifiableList(ids);
    }

    public boolean hasConflicts() {
        return !conflicts().isEmpty();
    }

    /* ── dispatch ───────────────────────────────────────────────────────── */

    /**
     * @return the action that should run for a physical press, or null. Unbound actions and a press
     *     matching nothing never dispatch; the caller still applies its own screen/modal gating
     *     through {@link ModuleInputRouter}.
     */
    public String actionFor(KeybindBinding pressed) {
        if (pressed == null || pressed.isUnbound()) {
            return null;
        }
        for (KeybindRegistry.Entry entry : registry.all()) {
            if (entry.binding().equals(pressed)) {
                return entry.id();
            }
        }
        return null;
    }
}
