package dev.aether.fabric.studio;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.interface_.AetherStudioModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.entity.player.EntityPlayer;
import java.util.TreeSet;
import java.util.Set;

/** Render-only masking. Never change original chat, player profiles or packet contents. */
public final class CapturePrivacy {
    private static final Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    private static Object world;
    private static boolean enabled;

    private CapturePrivacy() {}

    public static void tick(Minecraft mc) {
        AbstractModule studio = AbstractModule.getModule(AetherStudioModule.ID);
        enabled = mc.theWorld != null && studio != null && studio.boolValue("privacyMaskNames", false)
            && (ReplaySession.instance().isCapturingVideo() || StudioExporter.instance().isLiveCapture());
        if (!enabled || world != mc.theWorld) {
            if (!names.isEmpty()) names.clear();
            world = enabled ? mc.theWorld : null;
        }
        if (!enabled) return;
        // Keep departed players masked in chat history for the rest of this capture.
        if (mc.thePlayer != null) names.add(mc.thePlayer.getName());
        for (EntityPlayer player : mc.theWorld.playerEntities) names.add(player.getName());
        if (mc.getNetHandler() != null) {
            for (NetworkPlayerInfo info : mc.getNetHandler().getPlayerInfoMap()) {
                if (info.getGameProfile() != null && info.getGameProfile().getName() != null) {
                    names.add(info.getGameProfile().getName());
                }
            }
        }
    }

    public static String mask(String text) {
        return enabled ? NameMask.apply(text, names) : text;
    }
}
