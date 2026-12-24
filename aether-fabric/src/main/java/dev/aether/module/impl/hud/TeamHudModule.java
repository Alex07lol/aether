package dev.aether.module.impl.hud;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;

/**
 * Displays visible scoreboard teammates within loaded world range.
 * Never exposes hidden players, enemies, or unavailable server data.
 */
public final class TeamHudModule extends AbstractModule {

    public static final String ID = "hud_team";

    public TeamHudModule() {
        super(ModuleMetadata.builder(ID, "Team HUD")
            .category(ModuleCategory.HUD)
            .description("Show nearby teammates from your vanilla scoreboard team")
            .build());
        addNumber("xPercent", "Horizontal Position", 1, 0, 100, 1);
        addNumber("yPercent", "Vertical Position", 30, 0, 100, 1);
        addNumber("maxMembers", "Max Teammates", 4, 1, 8, 1);
        addBool("showHealth", "Show Health", true);
        addBool("showDistance", "Show Distance", true);
        addColor("color", "Text Color", 0xFFF0F2F5);
        addBool("background", "Background", true);
    }

    public List<String> lines(Minecraft mc, boolean editorPreview) {
        List<String> out = new ArrayList<String>();
        if (mc != null && mc.theWorld != null && mc.thePlayer != null && mc.thePlayer.getTeam() != null) {
            int max = intValue("maxMembers", 4);
            boolean hp = boolValue("showHealth", true);
            boolean dist = boolValue("showDistance", true);
            for (Object raw : mc.theWorld.playerEntities) {
                if (!(raw instanceof EntityPlayer)) continue;
                EntityPlayer p = (EntityPlayer) raw;
                if (p == mc.thePlayer || p.isInvisibleToPlayer(mc.thePlayer) || !p.isOnSameTeam(mc.thePlayer)) {
                    continue;
                }
                StringBuilder line = new StringBuilder(p.getName());
                if (hp) line.append(String.format(Locale.ROOT, "  %.0f❤", p.getHealth()));
                if (dist) line.append(String.format(Locale.ROOT, "  %.0fm", p.getDistanceToEntity(mc.thePlayer)));
                out.add(line.toString());
                if (out.size() >= max) break;
            }
        }
        if (out.isEmpty() && editorPreview) {
            out.add("Teammate1  20❤  14m");
            out.add("Teammate2  16❤  28m");
        }
        return out;
    }
}
