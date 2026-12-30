package dev.aether.fabric.effect;

import dev.aether.fabric.input.RawMouseInput;
import dev.aether.fabric.net.AutoReconnectState;
import dev.aether.fabric.service.CombatSessionTracker;
import dev.aether.fabric.service.NotificationService;
import dev.aether.fabric.studio.CapturePolicy;
import dev.aether.fabric.studio.autoclip.AutoClipConfig;
import dev.aether.fabric.studio.ReplayPlayer;
import dev.aether.fabric.studio.ReplaySession;
import dev.aether.fabric.studio.autoclip.AutoClipService;
import dev.aether.fabric.studio.autoclip.CombatTracker;
import dev.aether.fabric.studio.blur.BlurRuntimeManager;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.FullbrightModule;
import dev.aether.module.impl.hud.HealthDurabilityAlertsModule;
import dev.aether.module.impl.hud.TelemetryHudModule;
import dev.aether.module.impl.interface_.AetherStudioModule;
import dev.aether.module.impl.movement.RawInputModule;
import dev.aether.module.impl.movement.ToggleSneakModule;
import dev.aether.module.impl.movement.ToggleSprintModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.item.ItemStack;
import org.lwjgl.input.Keyboard;

/** Applies simple module effects to the live game, preserving the player's original options. */
public final class AetherModuleEffects {
    private static Float originalGamma;
    private static int forcedSneakKey = Keyboard.KEY_NONE;
    private static int forcedSprintKey = Keyboard.KEY_NONE;
    private static int lastHurtTime;
    private static boolean wasDead;
    private static boolean hasLastPos;
    private static double lastPosX;
    private static double lastPosZ;
    private static int pingSampleTicks;
    private static long lastLowHealthAlertMs;
    private static long lastLowArmorAlertMs;

    private static final CapturePolicy CAPTURE = new CapturePolicy();

    private AetherModuleEffects() {}

    public static void tick(Minecraft mc, boolean allowMovement) {
        if (mc == null || mc.gameSettings == null) return;
        applyFullbright(mc);
        applySneak(mc, allowMovement);
        applySprint(mc, allowMovement);
        applyRawInput(mc, allowMovement);
        HitEffects.tick(mc);
        AutoClipService.instance().onClientTick(mc, allowMovement);
        BlurRuntimeManager.instance().tickDeferred(mc.mcDataDir);
        FreelookState.sync(mc, allowMovement);
        SnaplookState.sync(mc, allowMovement);
        trackPlayerTelemetry(mc);
        syncStudioReplay(mc, allowMovement);
        ReplaySession.instance().tick(mc);
        dev.aether.fabric.studio.CapturePrivacy.tick(mc);
        ReplayPlayer.instance().tick();
        dev.aether.fabric.service.DiscordIpcClient.instance().tick(mc);
        dev.aether.fabric.performance.WindowsPriorityBoost.sync(
            enabled(dev.aether.module.impl.performance.PriorityBoostModule.ID));
    }

    private static void syncStudioReplay(Minecraft mc, boolean allowMovement) {
        if (mc.thePlayer == null || mc.theWorld == null) {
            CAPTURE.reset();
            return; // ReplaySession.tick handles disconnect cleanup.
        }
        AbstractModule studio = setting(AetherStudioModule.ID);
        ReplaySession session = ReplaySession.instance();
        if (studio != null) {
            int modFps = studio.intValue("recordingFps", 60);
            if (modFps != session.targetFps()) session.setTargetFps(modFps);
            int modWin = studio.intValue("instantReplaySeconds", 60);
            if (modWin != session.instantReplaySeconds()) session.setInstantReplaySeconds(modWin);
        }
        AutoClipConfig cfg = AutoClipConfig.instance();
        boolean replay = studio != null && studio.boolValue("replayBuffer", false);
        session.setManualReplay(replay);
        ReplaySession.LifecycleState state = session.state();
        switch (CAPTURE.next(studio != null && mc.getCurrentServerData() != null && studio.boolValue("autoRecord", false),
                replay, cfg.enabled && cfg.tempDiskBuffer && !session.isJpegBuffer(),
                state == ReplaySession.LifecycleState.FINALIZING || state == ReplaySession.LifecycleState.STARTING,
                session.isRecording(), session.isBuffering(), state == ReplaySession.LifecycleState.FAILED)) {
            case RECORD: session.start(mc); break;
            case BUFFER: session.startBuffer(mc, !replay); break;
            case STOP_BUFFER: session.stopBuffer(); break;
            default: break;
        }
        if (studio != null && allowMovement && mc.currentScreen == null) {
            if (dev.aether.fabric.ui.KeyState.pressed(studio.intValue("recordKey", Keyboard.KEY_F10))) {
                if (session.isRecording()) session.stop();
                else if (state != ReplaySession.LifecycleState.STARTING && state != ReplaySession.LifecycleState.FINALIZING) session.start(mc);
            }
            int saveKey = studio.intValue("saveClipKey", Keyboard.KEY_F9);
            if (saveKey != Keyboard.KEY_NONE && dev.aether.fabric.ui.KeyState.pressed(saveKey)) {
                session.saveInstantClip(mc);
            }
        }
    }

    private static void trackPlayerTelemetry(Minecraft mc) {
        if (mc.thePlayer == null || mc.theWorld == null) {
            hasLastPos = false;
            lastHurtTime = 0;
            wasDead = false;
            return;
        }
        if (mc.getCurrentServerData() != null) {
            AutoReconnectState.recordServer(mc.getCurrentServerData());
            AutoReconnectState.resetAttempts();
        }
        int hurt = mc.thePlayer.hurtTime;
        if (hurt > lastHurtTime) {
            CombatSessionTracker.recordSelfDamaged();
            DamageOverlayState.trigger();
            net.minecraft.entity.EntityLivingBase lastAttacker = mc.thePlayer.getLastAttacker();
            if (lastAttacker instanceof net.minecraft.entity.player.EntityPlayer) {
                AutoClipService.instance().onSelfDamaged(
                    CombatTracker.DamageKind.PLAYER_ATTACK, lastAttacker.getEntityId(), lastAttacker.getName());
            } else if (mc.thePlayer.isBurning()) {
                AutoClipService.instance().onSelfDamaged(CombatTracker.DamageKind.FIRE, null, null);
            } else if (mc.thePlayer.fallDistance > 3.0F) {
                AutoClipService.instance().onSelfDamaged(CombatTracker.DamageKind.FALL, null, null);
            } else {
                AutoClipService.instance().onSelfDamaged(CombatTracker.DamageKind.AMBIGUOUS, null, null);
            }
        }
        lastHurtTime = hurt;

        boolean dead = mc.thePlayer.getHealth() <= 0.0F;
        if (dead && !wasDead) {
            CombatSessionTracker.recordDeath();
            AutoClipService.instance().onLocalDeath();
            wasDead = true;
        } else if (!dead) {
            wasDead = false;
        }

        if (hasLastPos) {
            double dx = mc.thePlayer.posX - lastPosX;
            double dz = mc.thePlayer.posZ - lastPosZ;
            CombatSessionTracker.addDistance(Math.hypot(dx, dz));
        }
        lastPosX = mc.thePlayer.posX;
        lastPosZ = mc.thePlayer.posZ;
        hasLastPos = true;

        if (++pingSampleTicks >= 10) {
            pingSampleTicks = 0;
            if (enabled(TelemetryHudModule.Mode.PING_GRAPH.id)
                    && mc.getNetHandler() != null && mc.thePlayer.getUniqueID() != null) {
                NetworkPlayerInfo info = mc.getNetHandler().getPlayerInfo(mc.thePlayer.getUniqueID());
                if (info != null) {
                    TelemetryHudModule.recordPingSample(info.getResponseTime());
                }
            }
        }

        AbstractModule alertMod = setting(HealthDurabilityAlertsModule.ID);
        if (alertMod != null) {
            long now = System.currentTimeMillis();
            long cdMs = alertMod.intValue("cooldownSeconds", 10) * 1000L;
            float lowHp = alertMod.intValue("lowHealthHalfHearts", 6);
            if (mc.thePlayer.getHealth() > 0.0F && mc.thePlayer.getHealth() <= lowHp && now - lastLowHealthAlertMs >= cdMs) {
                lastLowHealthAlertMs = now;
                NotificationService.push(NotificationService.Level.WARNING, "Low Health",
                    String.format("%.1f HP remaining", mc.thePlayer.getHealth()), 3000L);
            }
            int lowArmorPct = alertMod.intValue("lowArmorPercent", 15);
            if (mc.thePlayer.inventory != null && mc.thePlayer.inventory.armorInventory != null
                && now - lastLowArmorAlertMs >= cdMs) {
                for (ItemStack armor : mc.thePlayer.inventory.armorInventory) {
                    if (armor != null && armor.isItemStackDamageable() && armor.getMaxDamage() > 0) {
                        int remPct = (armor.getMaxDamage() - armor.getItemDamage()) * 100 / armor.getMaxDamage();
                        if (remPct <= lowArmorPct) {
                            lastLowArmorAlertMs = now;
                            NotificationService.push(NotificationService.Level.WARNING, "Low Armor",
                                armor.getDisplayName() + " at " + remPct + "%", 3000L);
                            break;
                        }
                    }
                }
            }
        }
    }

    /** Raw Input keeps the vanilla helper whenever a screen is open or the game is not focused. */
    private static void applyRawInput(Minecraft mc, boolean allowMovement) {
        AbstractModule raw = setting(RawInputModule.ID);
        boolean on = allowMovement && mc.inGameHasFocus && mc.currentScreen == null && raw != null && raw.isEnabled() && !RawMouseInput.isUnavailable();
        if (on) {
            RawMouseInput.enable(mc);
        } else {
            RawMouseInput.disable(mc);
        }
    }

    private static void applyFullbright(Minecraft mc) {
        AbstractModule module = setting(FullbrightModule.ID);
        if (module != null && module.isEnabled()) {
            if (originalGamma == null) originalGamma = mc.gameSettings.gammaSetting;
            int brightness = Math.max(0, Math.min(100, module.intValue("brightness", 100)));
            mc.gameSettings.gammaSetting = brightness <= 0 ? originalGamma
                : 1.0F + (brightness / 100.0F) * 15.0F;
        } else if (originalGamma != null) {
            mc.gameSettings.gammaSetting = originalGamma;
            originalGamma = null;
        }
    }

    private static boolean physicallyDown(int key) {
        if (key < 0) {
            int button = key + 100;
            return org.lwjgl.input.Mouse.isCreated() && button >= 0
                && button < org.lwjgl.input.Mouse.getButtonCount() && org.lwjgl.input.Mouse.isButtonDown(button);
        }
        return key > 0 && key < 256 && Keyboard.isCreated() && Keyboard.isKeyDown(key);
    }

    private static void applySneak(Minecraft mc, boolean allowMovement) {
        int sneakKey = mc.gameSettings.keyBindSneak.getKeyCode();
        boolean force = allowMovement && mc.thePlayer != null && enabled(ToggleSneakModule.ID)
            && sneakKey != Keyboard.KEY_NONE;
        if (forcedSneakKey != Keyboard.KEY_NONE && (!force || forcedSneakKey != sneakKey)) {
            KeyBinding.setKeyBindState(forcedSneakKey,
                physicallyDown(forcedSneakKey));
            forcedSneakKey = Keyboard.KEY_NONE;
        }
        if (force) {
            KeyBinding.setKeyBindState(sneakKey, true);
            forcedSneakKey = sneakKey;
        }
    }

    private static void applySprint(Minecraft mc, boolean allowMovement) {
        AbstractModule module = setting(ToggleSprintModule.ID);
        boolean on = allowMovement && module != null && module.isEnabled()
            && mc.thePlayer != null;
        int sprintKey = mc.gameSettings.keyBindSprint.getKeyCode();
        if (forcedSprintKey != Keyboard.KEY_NONE && (!on || forcedSprintKey != sprintKey)) {
            KeyBinding.setKeyBindState(forcedSprintKey,
                physicallyDown(forcedSprintKey));
            forcedSprintKey = Keyboard.KEY_NONE;
        }
        if (on && sprintKey != Keyboard.KEY_NONE) {
            KeyBinding.setKeyBindState(sprintKey, true);
            forcedSprintKey = sprintKey;
        }
    }

    public static AbstractModule setting(String id) {
        AbstractModule module = AbstractModule.getModule(id);
        return module != null && module.isEnabled() ? module : null;
    }

    private static boolean enabled(String id) {
        return setting(id) != null;
    }
}
