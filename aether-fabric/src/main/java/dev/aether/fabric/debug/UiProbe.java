package dev.aether.fabric.debug;

import dev.aether.fabric.ui.AetherModsScreen;
import dev.aether.fabric.ui.QuickMenu;
import dev.aether.fabric.ui.GuiAetherCosmetics;
import dev.aether.fabric.cosmetic.CapeManager;
import dev.aether.fabric.ui.AetherMainMenuScreen;
import dev.aether.fabric.account.AetherAccounts;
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
    // Native terrain validation shares this variable but owns no UI or shutdown timer.
    private static final boolean ON = MODE != null && !MODE.isEmpty() && !"terrain".equals(MODE);

    public static final boolean HOOKS = "hooks".equals(MODE);
    private static final java.util.Set<String> seen = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static int worldTicks;

    public static void hit(String hook) {
        if (seen.add(hook)) System.out.println("[Aether][hook] " + hook);
    }

    private static net.minecraft.client.network.OldServerPinger pinger;
    private static net.minecraft.client.multiplayer.ServerData server;
    private static int tick;
    private static boolean toggledOn;

    private UiProbe() {
    }

    private static net.minecraft.client.entity.EntityOtherPlayerMP capePeer;

    private static void runVideoVerify(Minecraft mc) {
        if (worldTicks == 20) {
            AbstractModule fpsOpt = AbstractModule.getModule("fps_optimizer");
            AbstractModule chunkBudget = AbstractModule.getModule("chunk_budget");
            AbstractModule anims = AbstractModule.getModule("texture_animations");
            AbstractModule particles = AbstractModule.getModule("particle_details");
            if (fpsOpt != null) {
                fpsOpt.enable();
                setBoolSetting(fpsOpt, "perfDiagnostics", true);
            }
            if (chunkBudget != null) {
                chunkBudget.enable();
                chunkBudget.setNumberValue("budgetMs", 4);
            }
            if (anims != null) {
                anims.enable();
                anims.setNumberValue("tickInterval", 2);
            }
            if (particles != null) {
                particles.enable();
                particles.setNumberValue("maxParticles", 500);
            }
            // Place a stationary water block in view on the integrated server
            if (mc.isIntegratedServerRunning() && mc.getIntegratedServer() != null) {
                net.minecraft.world.WorldServer ws = mc.getIntegratedServer().worldServerForDimension(0);
                if (ws != null) {
                    net.minecraft.util.BlockPos pos = mc.thePlayer.getPosition()
                        .offset(mc.thePlayer.getHorizontalFacing(), 3);
                    ws.setBlockState(pos, net.minecraft.init.Blocks.water.getDefaultState());
                }
            }
            System.out.println("[Aether][verify] enabled perfDiagnostics, chunk_budget(4ms), texture_animations(2x), maxParticles(500)");
        } else if (worldTicks == 60) {
            mc.displayGuiScreen(new net.minecraft.client.gui.GuiIngameMenu());
        } else if (worldTicks == 70 && mc.currentScreen instanceof net.minecraft.client.gui.GuiIngameMenu) {
            shoot(mc, "verify-pause");
            net.minecraft.client.gui.GuiIngameMenu pause = (net.minecraft.client.gui.GuiIngameMenu) mc.currentScreen;
            // Click the "Aether Mods" button at its center (width / 2, height / 4 + 66)
            try {
                java.lang.reflect.Method mcClick = net.minecraft.client.gui.GuiScreen.class
                    .getDeclaredMethod("mouseClicked", int.class, int.class, int.class);
                mcClick.setAccessible(true);
                mcClick.invoke(pause, pause.width / 2, pause.height / 4 + 66, 0);
            } catch (Exception ignored) {
            }
            System.out.println("[Aether][verify] pause click -> "
                + (mc.currentScreen == null ? "null" : mc.currentScreen.getClass().getSimpleName()));
            mc.displayGuiScreen(new dev.aether.fabric.ui.GuiAetherVideoSettings(pause));
        } else if (worldTicks == 80 && mc.currentScreen instanceof dev.aether.fabric.ui.GuiAetherVideoSettings) {
            shoot(mc, "verify-video-perf");
            // Resize to small 640x360 and re-verify pause menu placement
            try {
                org.lwjgl.opengl.Display.setDisplayMode(new org.lwjgl.opengl.DisplayMode(640, 360));
            } catch (org.lwjgl.LWJGLException ignored) {
            }
            mc.displayGuiScreen(new net.minecraft.client.gui.GuiIngameMenu());
        } else if (worldTicks == 90 && mc.currentScreen instanceof net.minecraft.client.gui.GuiIngameMenu) {
            shoot(mc, "verify-pause-small");
            try {
                org.lwjgl.opengl.Display.setDisplayMode(new org.lwjgl.opengl.DisplayMode(854, 480));
            } catch (org.lwjgl.LWJGLException ignored) {
            }
            mc.displayGuiScreen(null);
        } else if (worldTicks == 165) {
            shoot(mc, "verify-water-t1");
        } else if (worldTicks == 190) {
            shoot(mc, "verify-hud-diag");
            System.out.println("[Aether][verify] diag=" + dev.aether.fabric.performance.PerfDiagnostics.summaryLine());
            AbstractModule anims = AbstractModule.getModule("texture_animations");
            if (anims != null) anims.disable();
        } else if (worldTicks == 215) {
            System.out.println("[Aether][verify] after anims off diag=" + dev.aether.fabric.performance.PerfDiagnostics.summaryLine());
            AbstractModule fpsOpt = AbstractModule.getModule("fps_optimizer");
            if (fpsOpt != null) setBoolSetting(fpsOpt, "perfDiagnostics", false);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void setBoolSetting(AbstractModule module, String id, boolean value) {
        for (dev.aether.module.setting.Setting s : module.settings()) {
            if (id.equals(s.id()) && s.value() instanceof Boolean) {
                s.setValue(Boolean.valueOf(value));
                return;
            }
        }
    }

    private static void capeMenuTest(Minecraft mc) {
        if (worldTicks==10 && System.getenv("AETHER_TEST_PEER")!=null) {
            java.util.UUID uuid=java.util.UUID.fromString(System.getenv("AETHER_TEST_PEER"));
            capePeer=new net.minecraft.client.entity.EntityOtherPlayerMP(mc.theWorld,
                new com.mojang.authlib.GameProfile(uuid,"CapeProbe"));
        }
        if (capePeer!=null && capePeer.getLocationCape()!=null
                && capePeer.getLocationCape().toString().contains("aether-shared-cape")) {
            System.out.println("[Aether][probe] remote player cape resolved through player mixin");
            capePeer=null;
        }
        if (worldTicks==15) {
            mc.gameSettings.thirdPersonView=1;
            mc.theWorld.setWorldTime(6000L);
            mc.displayGuiScreen(new QuickMenu());
        }
        if (worldTicks<170) mc.theWorld.setWorldTime(6000L);
        if (worldTicks==22) shoot(mc,"quick");
        if (worldTicks==25 && mc.currentScreen instanceof QuickMenu) {
            QuickMenu q=(QuickMenu)mc.currentScreen;
            q.clickShortcut(1);
        }
        if (worldTicks==30 && mc.currentScreen instanceof AetherModsScreen) {
            System.out.println("[Aether][probe] mod menu opened");
            mc.displayGuiScreen(new QuickMenu());
        }
        if (worldTicks==34 && mc.currentScreen instanceof QuickMenu) {
            QuickMenu q=(QuickMenu)mc.currentScreen;
            q.clickShortcut(0);
        }
        if (worldTicks==52) shoot(mc,"capes");
        if (worldTicks==65) mc.displayGuiScreen(null);
    }

    public static void tick() {
        if (!ON) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        tick++;
        if ("join-check".equals(MODE)) {
            if(tick==15) {
                mc.gameSettings.pauseOnLostFocus=false;
                String name=System.getenv("AETHER_TEST_NAME");
                if(!AetherAccounts.switchOffline(mc,name) || !mc.getSession().getProfile().getName().equals(name)) throw new IllegalStateException("Offline switch failed");
                System.out.println("[Aether][probe] switched profile="+mc.getSession().getProfile().getName());
                net.minecraft.client.multiplayer.ServerList list=new net.minecraft.client.multiplayer.ServerList(mc);
                list.addServerData(new net.minecraft.client.multiplayer.ServerData("RankedBW",System.getenv("AETHER_TEST_HOST"),false));
                list.addServerData(new net.minecraft.client.multiplayer.ServerData("RankedBW Play","play.rankedbw.com",false));
                list.saveServerList();
                mc.displayGuiScreen(new net.minecraft.client.gui.GuiMultiplayer(mc.currentScreen));
            }
            if(tick==95) shoot(mc,"list");
            if(tick==100 && mc.currentScreen instanceof net.minecraft.client.gui.GuiMultiplayer) {
                net.minecraft.client.gui.GuiMultiplayer gui=(net.minecraft.client.gui.GuiMultiplayer)mc.currentScreen;
                server=gui.getServerList().getServerData(0);
                System.out.println("[Aether][probe] ping="+server.pingToServer+" protocol="+server.version+" motd="+server.serverMOTD);
                System.out.println("[Aether][probe] play ping="+gui.getServerList().getServerData(1).pingToServer);
                gui.selectServer(1);

            }
            if(tick==165 || tick==240) System.out.println("[Aether][probe] player="+(mc.thePlayer==null?"none":mc.thePlayer.getName()));
            if(tick==165 || tick==240) shoot(mc,"check"+tick);
            if(tick>=115) mc.shutdown();
            return;
        }
        if ("server-status".equals(MODE)) {
            if (tick==12) {
                String host=System.getenv("AETHER_TEST_HOST");
                net.minecraft.client.multiplayer.ServerAddress address=net.minecraft.client.multiplayer.ServerAddress.fromString(host);
                System.out.println("[Aether][probe] endpoint "+address.getIP()+":"+address.getPort());
                pinger=new net.minecraft.client.network.OldServerPinger();
                server=new net.minecraft.client.multiplayer.ServerData("Test",host,false);
                server.pingToServer=-1;
                try { pinger.ping(server); }
                catch (java.net.UnknownHostException e) { System.out.println("[Aether][probe] Unknown host"); }
            }
            if (pinger!=null) {
                pinger.pingPendingNetworks();
                if (server.pingToServer>=0 || tick>=155) {
                    System.out.println("[Aether][probe] status ping ms="+server.pingToServer+" protocol="+server.version);
                    pinger.clearPendingNetworks();
                    mc.shutdown();
                }
            }
            return;
        }
        if ("wardrobe".equals(MODE)) {
            if (tick == 25) mc.displayGuiScreen(new GuiAetherCosmetics(new AetherMainMenuScreen()));
            if (mc.currentScreen instanceof GuiAetherCosmetics) {
                GuiAetherCosmetics screen = (GuiAetherCosmetics) mc.currentScreen;
                float k = GuiAetherCosmetics.layoutScale(mc.displayWidth,mc.displayHeight) / new net.minecraft.client.gui.ScaledResolution(mc).getScaleFactor();
                int ox = Math.round((screen.width - 356*k)/2), oy = Math.round((screen.height - 194*k)/2);
                if (tick == 35) shoot(mc,"wardrobe");
                if (tick == 38 || tick == 67) screen.mouseClicked(ox+Math.round(226*k),oy+Math.round(45*k),0);
                if (tick == 46 && CapeManager.currentTexture(mc)!=null && "aurora".equals(CapeManager.selected()))
                    System.out.println("[Aether][probe] equipped aurora");
                if (tick == 48) shoot(mc,"aurora");
                if (tick == 50) screen.mouseClicked(ox+Math.round(226*k),oy+Math.round(45*k),1);
                if (tick == 57) shoot(mc,"details");
                if (tick == 60) screen.mouseClicked(ox+Math.round(304*k),oy+Math.round(150*k),0);
                if (tick == 71 && CapeManager.currentTexture(mc)==null)
                    System.out.println("[Aether][probe] unequipped");
            }
            if (tick == 75) mc.shutdown();
            return;
        }
        if ("session".equals(MODE)) {
            if (tick == 25 && mc.theWorld == null) mc.displayGuiScreen(new AetherMainMenuScreen() {
                @Override
                public void drawScreen(int x, int y, float delta) {
                    if (tick < 30) {
                        x = width / 2;
                        y = height / 2 + Math.round(17 * Math.min(width / 860f, height / 484f));
                    }
                    super.drawScreen(x, y, delta);
                }
            });
            if (mc.currentScreen instanceof AetherMainMenuScreen && tick >= 28) {
                AetherMainMenuScreen menu = (AetherMainMenuScreen) mc.currentScreen;
                float scale = Math.min(menu.width / 860f, menu.height / 484f);
                int x = menu.width - Math.round(100 * scale);
                if (tick == 29) shoot(mc, "hover");
                if (tick == 30) menu.mouseClicked(x, Math.round(23 * scale), 0);
                if (tick == 33) shoot(mc, "accounts");
                if (tick == 35) menu.mouseClicked(x, Math.round(131 * scale), 0);
                if (tick == 38) shoot(mc, "microsoft");
                if (tick == 41) menu.mouseClicked(x, Math.round(128 * scale), 0);
                if (tick == 44) shoot(mc, "remember");
                if (tick == 47) menu.mouseClicked(x, Math.round(154 * scale), 0);
                if (tick == 50) menu.mouseClicked(x, Math.round(154 * scale), 0);
            }
            if (tick == 40) {
                if (mc.theWorld == null && mc.currentScreen instanceof AetherMainMenuScreen
                    && "SessionTest".equals(mc.getSession().getUsername())
                    && "synthetic-pipe-test".equals(mc.getSession().getToken())
                    && !AetherAccounts.switchOffline(mc, "!")
                    && AetherAccounts.switchOffline(mc, "OfflineTest")
                    && "0".equals(mc.getSession().getToken())) {
                    System.out.println("[Aether][probe] offline switch passed");
                }
            }
            if (tick == 56) {
                if (AetherAccounts.isLauncherSession(mc) && "synthetic-pipe-test".equals(mc.getSession().getToken())) {
                    System.out.println("[Aether][probe] session handoff and restore passed");
                }
                mc.shutdown();
            }
            return;
        }
        if (HOOKS) {
            if (tick == 60 && mc.theWorld == null) {
                if (!new java.io.File(mc.mcDataDir, ".isolated-hook-test").isFile()) {
                    mc.shutdown();
                    return;
                }
                mc.gameSettings.pauseOnLostFocus = false;
                mc.launchIntegratedServer("aether-autoworld", "Aether probe", null);
            }
            if (mc.theWorld != null && mc.thePlayer != null) {
                worldTicks++;
                if (System.getenv("AETHER_CAPE_TEST")!=null && mc.isIntegratedServerRunning()
                    && new java.io.File(mc.mcDataDir,".isolated-hook-test").isFile()) capeMenuTest(mc);
                if (worldTicks == 40 && System.getenv("AETHER_MESH_TEST") != null
                    && mc.isIntegratedServerRunning()
                    && new java.io.File(mc.mcDataDir, ".isolated-hook-test").isFile()) {
                    exerciseMeshes(mc);
                }
                if (worldTicks == 80 && System.getenv("AETHER_EFFECTS_TEST") != null) {
                    mc.displayGuiScreen(new net.minecraft.client.gui.inventory.GuiInventory(mc.thePlayer));
                }
                if ("1".equals(System.getenv("AETHER_VIDEO_VERIFY"))) {
                    runVideoVerify(mc);
                }
            }
            if (worldTicks == 220) {
                System.out.println("[Aether][probe] world hooks complete");
                mc.shutdown();
            } else if (tick == 1200) mc.shutdown();
            return;
        }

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

    // Client-side fixture only. No server commands or inventory packets.
    private static void exerciseMeshes(Minecraft mc) {
        net.minecraft.item.ItemStack sword = new net.minecraft.item.ItemStack(net.minecraft.init.Items.diamond_sword);
        sword.addEnchantment(net.minecraft.enchantment.Enchantment.sharpness, 1);
        double yaw = Math.toRadians(mc.thePlayer.rotationYaw);
        double sin = Math.sin(yaw), cos = Math.cos(yaw);
        mc.thePlayer.rotationPitch = 0;
        for (int i = 0; i < 18; i++) {
            double side = (i % 6 - 2.5) * 1.25;
            double ahead = 5 + i / 6 * 2;
            net.minecraft.entity.item.EntityArmorStand stand = new net.minecraft.entity.item.EntityArmorStand(
                mc.theWorld, mc.thePlayer.posX - ahead * sin + side * cos, mc.thePlayer.posY,
                mc.thePlayer.posZ + ahead * cos + side * sin);
            stand.setCurrentItemOrArmor(3, new net.minecraft.item.ItemStack(net.minecraft.init.Items.diamond_chestplate));
            stand.setCustomNameTag("Aether " + i);
            stand.setAlwaysRenderNameTag(true);
            mc.theWorld.addEntityToWorld(-30000 - i, stand);
            mc.thePlayer.inventory.mainInventory[i] = sword.copy();
        }
        hit("mesh fixture ready");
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
