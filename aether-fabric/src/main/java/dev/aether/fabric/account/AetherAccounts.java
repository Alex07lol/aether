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

/** Session changes run on the Minecraft thread and never during a world. */
public final class AetherAccounts {
    private static Session launcherSession;
    private static final java.util.Map<Session,Long> expiry = new java.util.WeakHashMap<>();

    public static String dueForRefresh(Minecraft mc) {
        Long expires = expiry.get(mc.getSession());
        if (expires == null || expires > System.currentTimeMillis() / 1000 + 300) return null;
        return mc.getSession().getPlayerID().replace("-", "");
    }

    public static boolean isExpired(Minecraft mc) {
        Long expires = expiry.get(mc.getSession());
        return expires != null && expires <= System.currentTimeMillis() / 1000;
    }

    private AetherAccounts() {}

    public static void receiveLauncherSession(Minecraft mc) {
        if (!Boolean.getBoolean("aether.sessionPipe")) return;
        Session initial = mc.getSession();
        try {
            String token = new java.io.BufferedReader(new java.io.InputStreamReader(
                System.in, StandardCharsets.UTF_8)).readLine();
            if (token == null || token.isEmpty() || token.equals("0")) throw new IOException();
            ((MinecraftSessionAccessor) mc).aether$setSession(new Session(initial.getUsername(),
                initial.getPlayerID(), token, "mojang"));
            if (Boolean.getBoolean("aether.remembered"))
                expiry.put(mc.getSession(), Long.getLong("aether.sessionExpiry", 0L));
        } catch (IOException failure) {
            throw new IllegalStateException("Missing Microsoft launcher session");
        }
    }

    public static void useMicrosoft(Minecraft mc, MicrosoftLogin.Profile profile, boolean remembered) {
        if (mc.theWorld != null) return;
        captureLauncherSession(mc);
        boolean replacingLauncher = mc.getSession() == launcherSession && launcherSession != null
            && profile.id.equalsIgnoreCase(launcherSession.getPlayerID().replace("-", ""));
        ((MinecraftSessionAccessor) mc).aether$setSession(
            new Session(profile.name, profile.id, profile.token, "mojang"));
        if (remembered) expiry.put(mc.getSession(), profile.expires);
        if (replacingLauncher) launcherSession = mc.getSession();
    }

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

    public static boolean forgetRecent(Minecraft mc, String name) {
        List<String> current = recent(mc);
        if (!current.remove(name)) return false;
        File file = file(mc);
        File directory = file.getParentFile();
        if (!directory.isDirectory() && !directory.mkdirs()) return false;
        try {
            Files.write(file.toPath(), current, StandardCharsets.UTF_8);
            return true;
        } catch (IOException ignored) {
            return false;
        }
    }

    private static File file(Minecraft mc) {
        return new File(mc.mcDataDir, "config/aether-offline-accounts.txt");
    }
}
