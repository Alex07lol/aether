package dev.aether.config;

import java.util.HashSet;
import java.util.Set;

/**
 * The module browser's star list: it has to survive a save/load cycle, ignore malformed keys and keep
 * one module's star from leaking into another's.
 */
public final class ModuleFavoriteTest {

    public static void main(String[] args) {
        ClientPreferences preferences = new ClientPreferences();
        check(!preferences.isFavorite("aether:fps"), "starts empty");
        check(preferences.toggleFavorite("aether:fps"), "first toggle stars");
        check(preferences.toggleFavorite("aether:keystrokes"), "second module stars");
        check(preferences.isFavorite("aether:fps"), "star round-trips in memory");
        check(!preferences.isFavorite("aether:ping"), "unknown module is not starred");
        check(!preferences.toggleFavorite("aether:fps"), "second toggle un-stars");
        check(!preferences.isFavorite("aether:fps"), "un-star sticks");
        check(preferences.favorites().size() == 1, "only one star remains");

        ConfigDocument.Builder builder = ConfigDocument.builder();
        preferences.writeConfig(builder);
        ConfigDocument saved = builder.build();
        check(saved.getBoolean(ClientPreferences.KEY_FAVORITE_PREFIX + "aether:keystrokes", false),
            "star persists under its own key");

        ClientPreferences reloaded = new ClientPreferences();
        reloaded.applyConfig(saved);
        check(reloaded.isFavorite("aether:keystrokes"), "star survives a reload");
        check(!reloaded.isFavorite("aether:fps"), "un-star survives a reload");
        check(reloaded.favorites().size() == 1, "no duplicate stars after reload");

        // A config written by another build, or hand-edited, must not create phantom stars.
        ConfigDocument odd = ConfigDocument.builder()
            .putBoolean(ClientPreferences.KEY_FAVORITE_PREFIX + "aether:cps", true)
            .putBoolean(ClientPreferences.KEY_FAVORITE_PREFIX + "aether:ping", false)
            .put(ClientPreferences.KEY_FAVORITE_PREFIX, "true")
            .put("preference.favorite.aether:keystrokes", "not-a-boolean")
            .build();
        reloaded.applyConfig(odd);
        Set<String> expected = new HashSet<String>();
        expected.add("aether:cps");
        check(reloaded.favorites().equals(expected), "only true stars with an id load");
        check(!reloaded.isFavorite("aether:ping"), "an explicit false is not a star");
        check(!reloaded.isFavorite("aether:keystrokes"), "a non-boolean value is not a star");

        // Writing an empty list must not resurrect stars from an earlier pass.
        ClientPreferences cleared = new ClientPreferences();
        cleared.applyConfig(odd);
        cleared.toggleFavorite("aether:cps");
        ConfigDocument.Builder empty = ConfigDocument.builder();
        cleared.writeConfig(empty);
        ClientPreferences after = new ClientPreferences();
        after.applyConfig(empty.build());
        check(after.favorites().isEmpty(), "clearing the last star persists as no stars");

        // Module ids that contain dots or colons must not confuse the prefix parsing.
        ClientPreferences awkward = new ClientPreferences();
        awkward.toggleFavorite("aether:hud.fps.counter");
        ConfigDocument.Builder tricky = ConfigDocument.builder();
        awkward.writeConfig(tricky);
        ClientPreferences again = new ClientPreferences();
        again.applyConfig(tricky.build());
        check(again.isFavorite("aether:hud.fps.counter"), "dotted ids survive the round trip");

        System.out.println("ModuleFavoriteTest passed (persistence, malformed keys, dotted ids)");
    }

    private static void check(boolean condition, String what) {
        if (!condition) {
            throw new AssertionError("FAILED: " + what);
        }
    }
}
