package dev.aether.fabric.debug;

import dev.aether.fabric.ui.AetherModsScreen;
import dev.aether.module.AbstractModule;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.util.ScreenShotHelper;

/**
 * Diagnostics only. With AETHER_PROBE set to {@code modules} or {@code both},
 * a running client opens that screen a few seconds after start, toggles modules, and writes
 * screenshots into {@code screenshots/} so the UI can be inspected without a human at the
 * keyboard. Inert (one null check per tick) unless the variable is set.
 */
public final class UiProbe {

    private static final String MODE = System.getenv("AETHER_PROBE");
    private static final boolean ON = MODE != null && !MODE.isEmpty();

    private static int tick;
    private static boolean toggledOn;

    private UiProbe() {
    }

    public static void tick() {
        if (!ON) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        tick++;

        // "menu" grabs the title screen, leaves it and opens it again, then quits. The second
        // shot proves the chrome textures were freed on close and rebuilt on the new screen.
        if ("menu".equals(MODE)) {
            if (tick == 40) {
                shoot(mc, "mainmenu");
            } else if (tick == 50) {
                mc.displayGuiScreen(new net.minecraft.client.gui.GuiOptions(mc.currentScreen,
                    mc.gameSettings));
            } else if (tick == 56) {
                mc.displayGuiScreen(new dev.aether.fabric.ui.AetherMainMenuScreen());
            } else if (tick == 70) {
                shoot(mc, "mainmenu-reopen");
            } else if (tick == 80) {
                System.out.println("[Aether][probe] menu probe done");
                mc.shutdown();
            }
            return;
        }

        if (tick == 80) {
            if ("settings".equals(MODE) || "controls".equals(MODE)) {
                mc.displayGuiScreen(new AetherModsScreen(mc.currentScreen,
                    AbstractModule.getModule("controls".equals(MODE)
                        ? "custom_crosshair" : "fps_optimizer")));
                System.out.println("[Aether][probe] settings screen open");
            } else openModules(mc);
        } else if (tick == 100) {
            shoot(mc, "modules-1");
        } else if (tick == 115) {
            if ("settings".equals(MODE)) clickFirstSetting(mc);
            else if ("controls".equals(MODE)) {
                ((AetherModsScreen) mc.currentScreen).probeClick(750, 170);
                System.out.println("[Aether][probe] choice dropdown opened");
            }
            else { toggle(0, 3); toggledOn = true; }
        } else if (tick == 125 && "controls".equals(MODE)) {
            ((AetherModsScreen) mc.currentScreen).probeClick(750, 239);
            System.out.println("[Aether][probe] shape now: "
                + AbstractModule.getModule("custom_crosshair").stringValue("shape", "?"));
        } else if (tick == 135) {
            shoot(mc, "modules-2");
        } else if (tick == 150) {
            if ("settings".equals(MODE)) clickFirstSetting(mc);
            else if ("controls".equals(MODE)) {
                ((AetherModsScreen) mc.currentScreen).probeClick(800, 227);
                System.out.println("[Aether][probe] size now: "
                    + AbstractModule.getModule("custom_crosshair").intValue("size", -1));
            }
            else if (toggledOn) toggle(0, 3);
        } else if (tick == 170) {
            shoot(mc, "modules-3");
        } else if (tick == 200 && !"modules".equals(MODE)) {
            mc.displayGuiScreen(null);
            openModules(mc);
        } else if (tick == 280 && !"modules".equals(MODE)) {
            shoot(mc, "modules-reopen");
        } else if (tick == 300) {
            System.out.println("[Aether][probe] done");
            mc.shutdown();
        }
    }

    private static void openModules(Minecraft mc) {
        List<AbstractModule> modules = AbstractModule.modules();
        System.out.println("[Aether][probe] modules registered: " + modules.size());
        mc.displayGuiScreen(new AetherModsScreen(mc.currentScreen));
        System.out.println("[Aether][probe] module screen open: "
            + (mc.currentScreen == null ? "null" : mc.currentScreen.getClass().getName()));
    }

    private static void clickFirstSetting(Minecraft mc) {
        if (!(mc.currentScreen instanceof AetherModsScreen)) return;
        ((AetherModsScreen) mc.currentScreen).probeClick(924, 170);
        AbstractModule module = AbstractModule.getModule("fps_optimizer");
        System.out.println("[Aether][probe] first setting now: " + module.settings().get(0).value());
    }

    /** Toggles a run of modules and prints their state so the log and the frame can be compared. */
    private static void toggle(int from, int to) {
        List<AbstractModule> modules = AbstractModule.modules();
        int end = Math.min(to, modules.size());
        for (int i = from; i < end; i++) {
            AbstractModule module = modules.get(i);
            module.toggle();
            System.out.println("[Aether][probe] toggled " + module.metadata().name()
                + " -> " + (module.isEnabled() ? "on" : "off"));
        }
    }

    private static void shoot(Minecraft mc, String name) {
        ScreenShotHelper.saveScreenshot(mc.mcDataDir, name + ".png",
            mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
        net.minecraft.client.gui.ScaledResolution scaled =
            new net.minecraft.client.gui.ScaledResolution(mc);
        System.out.println("[Aether][probe] saved " + name + ".png at "
            + mc.displayWidth + "x" + mc.displayHeight
            + ", gui=" + scaled.getScaledWidth() + "x" + scaled.getScaledHeight()
            + " scale=" + scaled.getScaleFactor()
            + ", screen=" + (mc.currentScreen == null ? "none" : mc.currentScreen.getClass().getSimpleName()));
    }
}
