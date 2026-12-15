package dev.aether.fabric.account;

import dev.aether.fabric.mixin.MinecraftSessionAccessor;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Session;

/** Local, token-free offline accounts for the title-screen switcher. */
public final class AetherAccounts {
    private static Session launcherSession;

    private AetherAccounts() {}

    public static void captureLauncherSession(Minecraft mc) {
        if (launcherSession == null) launcherSession = mc.getSession();
    }

    public static String launcherName(Minecraft mc) {
        captureLauncherSession(mc);
        return launcherSession == null ? "Player" : launcherSession.getUsername();
    }

    public static boolean isLauncherSession(Minecraft mc) {
        captureLauncherSession(mc);
        return mc.getSession() == launcherSession;
    }

    public static boolean restoreLauncherSession(Minecraft mc) {
        if (mc.theWorld != null || launcherSession == null) return false;
        ((MinecraftSessionAccessor) mc).aether$setSession(launcherSession);
        return true;
    }

    public static String currentName(Minecraft mc) {
        Session session = mc.getSession();
        return session == null ? "Player" : session.getUsername();
    }

    public static String validateOfflineName(String name) {
        String trimmed = name == null ? "" : name.trim();
        return trimmed.matches("[A-Za-z0-9_]{3,16}") ? trimmed : null;
    }

    public static boolean switchOffline(Minecraft mc, String name) {
        String valid = validateOfflineName(name);
        if (valid == null || mc.theWorld != null) return false;
        captureLauncherSession(mc);
        UUID id = UUID.nameUUIDFromBytes(("OfflinePlayer:" + valid).getBytes(StandardCharsets.UTF_8));
        ((MinecraftSessionAccessor) mc).aether$setSession(
            new Session(valid, id.toString(), "0", "legacy"));
        remember(mc, valid);
        return true;
    }

    public static List<String> recent(Minecraft mc) {
        File file = file(mc);
        if (!file.isFile()) return new ArrayList<String>();
        try {
            LinkedHashSet<String> names = new LinkedHashSet<String>();
            for (String name : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
                String valid = validateOfflineName(name);
                if (valid != null) names.add(valid);
                if (names.size() >= 4) break;
            }
            return new ArrayList<String>(names);
        } catch (IOException ignored) {
            return new ArrayList<String>();
        }
    }

    private static void remember(Minecraft mc, String name) {
        LinkedHashSet<String> names = new LinkedHashSet<String>();
        names.add(name);
        names.addAll(recent(mc));
        List<String> saved = new ArrayList<String>();
        for (String candidate : names) {
            if (saved.size() >= 4) break;
            saved.add(candidate);
        }
        File file = file(mc);
        File directory = file.getParentFile();
        if (!directory.isDirectory() && !directory.mkdirs()) return;
        try {
            Files.write(file.toPath(), saved, StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            // Switching the active session still works if recent names cannot be saved.
        }
    }

    private static File file(Minecraft mc) {
        return new File(mc.mcDataDir, "config/aether-offline-accounts.txt");
    }
}
