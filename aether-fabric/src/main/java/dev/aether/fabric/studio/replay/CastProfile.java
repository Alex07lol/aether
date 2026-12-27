package dev.aether.fabric.studio.replay;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Non-destructive replay appearance & HUD visibility overrides.
 * Applied strictly during isolated replay sessions and never modifies live accounts or servers.
 */
public final class CastProfile {

    public enum HudVisibilityPreset { FULL_RECORDED, AETHER_HUD, CLEAN_CINEMATIC, CUSTOM }
    public enum WeatherOverride { RECORDED, CLEAR, RAIN, THUNDER }

    public HudVisibilityPreset hudPreset = HudVisibilityPreset.AETHER_HUD;
    public WeatherOverride weatherOverride = WeatherOverride.RECORDED;
    public long timeOverride = -1L; // -1 = use recorded time
    public float fovOverride = 0.0F; // 0 = use camera/recorded FOV
    public boolean showHands = true;
    public boolean showNametags = true;
    public boolean hideMobs;
    public boolean hideDroppedItems;
    public boolean verticalSafeArea9x16;

    private final Map<String, String> nameOverrides = new LinkedHashMap<String, String>();
    private final Set<String> hiddenPlayers = new HashSet<String>();

    public void setNameOverride(String realName, String alias) {
        if (realName != null && alias != null && !alias.trim().isEmpty()) {
            nameOverrides.put(realName, alias.trim());
        }
    }

    public String displayName(String realName) {
        String alias = nameOverrides.get(realName);
        return alias != null ? alias : realName;
    }

    public void setPlayerHidden(String name, boolean hidden) {
        if (name == null) return;
        if (hidden) hiddenPlayers.add(name);
        else hiddenPlayers.remove(name);
    }

    public boolean isPlayerHidden(String name) {
        return name != null && hiddenPlayers.contains(name);
    }

    public Map<String, String> nameOverrides() { return Collections.unmodifiableMap(nameOverrides); }
    public Set<String> hiddenPlayers() { return Collections.unmodifiableSet(hiddenPlayers); }

    public void resetAll() {
        hudPreset = HudVisibilityPreset.AETHER_HUD;
        weatherOverride = WeatherOverride.RECORDED;
        timeOverride = -1L;
        fovOverride = 0.0F;
        showHands = true;
        showNametags = true;
        hideMobs = false;
        hideDroppedItems = false;
        verticalSafeArea9x16 = false;
        nameOverrides.clear();
        hiddenPlayers.clear();
    }
}
