package dev.aether.fabric.studio.autoclip;

import dev.aether.fabric.service.NotificationService;
import dev.aether.fabric.studio.ReplaySession;
import dev.aether.fabric.studio.autoclip.CombatTracker.CombatRecord;
import dev.aether.fabric.studio.autoclip.HighlightVerifier.HighlightKind;
import dev.aether.fabric.studio.autoclip.HighlightVerifier.VerificationResult;
import dev.aether.fabric.studio.blur.BlurRuntimeManager;
import dev.aether.fabric.ui.KeyState;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.scoreboard.Score;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.scoreboard.Scoreboard;

import java.io.File;
import java.util.UUID;

/**
 * Central coordinator for AutoClip. Performs zero tracking, zero buffer capture,
 * and zero per-frame allocations when {@link AutoClipConfig#enabled} is false.
 */
public final class AutoClipService {

    private static final AutoClipService INSTANCE = new AutoClipService();

    private final CombatTracker combat = new CombatTracker();
    private final HighlightVerifier verifier = new HighlightVerifier();
    private long lastTickCheckMs;
    private int lastWorldHash;
    private String lastServerHost = "";
    private boolean initialized;
    private boolean wasEnabled;
    private final java.util.ArrayDeque<DelayedChat> delayed = new java.util.ArrayDeque<>();

    private static final class DelayedChat {
        final String text;
        final int type;
        final long time;
        DelayedChat(String text, int type, long time) {
            this.text = text;
            this.type = type;
            this.time = time;
        }
    }

    private AutoClipService() {}

    public static AutoClipService instance() {
        return INSTANCE;
    }

    public CombatTracker combat() {
        return combat;
    }

    public HighlightVerifier verifier() {
        return verifier;
    }

    public void init(File gameDir) {
        if (initialized) return;
        initialized = true;
        AutoClipConfig.instance().load(gameDir);
    }

    public void onAttackEntity(Entity target) {
        AutoClipConfig cfg = AutoClipConfig.instance();
        if (!cfg.enabled || target == null) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.thePlayer == null || mc.theWorld == null) return;
        if (!(target instanceof EntityPlayer) || target == mc.thePlayer) return;
        UUID uuid = target.getUniqueID();
        String name = target.getName();
        combat.recordLocalAttackAttempt(target.getEntityId(), uuid, name, System.currentTimeMillis(), cfg);
    }

    public void onEntityStatus(int entityId, byte status) {
        AutoClipConfig cfg = AutoClipConfig.instance();
        if (!cfg.enabled) return;
        long now = System.currentTimeMillis();
        if (status == 2) {
            CombatRecord rec = combat.recordEntityHurt(entityId, now, cfg);
            if (rec != null && cfg.longCombos && !rec.longComboTriggered
                    && rec.consecutiveHits >= cfg.longComboThreshold) {
                rec.longComboTriggered = true;
                long startMs = rec.candidateStartMs > 0L
                    ? rec.candidateStartMs
                    : Math.max(0L, rec.firstConfirmedHitMs - (long) cfg.preCombatSec * 1000L);
                triggerHighlight(HighlightKind.LONG_COMBO, rec.username, rec.consecutiveHits, startMs, now);
            }
        } else if (status == 3) {
            combat.recordEntityDeath(entityId, now);
        }
    }

    public void onLocalBedBroken(int x, int y, int z) {
        if (!AutoClipConfig.instance().enabled) return;
        combat.recordLocalBedBreakAttempt(x, y, z, System.currentTimeMillis());
    }

    public void onSelfDamaged(CombatTracker.DamageKind kind, Integer attackerEntityId, String attackerName) {
        AutoClipConfig cfg = AutoClipConfig.instance();
        if (!cfg.enabled) return;
        combat.recordIncomingDamage(kind, attackerEntityId, attackerName, System.currentTimeMillis(), cfg);
    }

    public void onLocalDeath() {
        if (!AutoClipConfig.instance().enabled) return;
        delayed.clear();
        combat.recordLocalDeath(System.currentTimeMillis());
    }

    public void onWorldOrConnectionChange() {
        delayed.clear();
        PendingHighlightManager.instance().clearPending();
        combat.clear();
        verifier.reset();
    }

    public void onChatMessage(String formattedText, int chatType) {
        AutoClipConfig cfg = AutoClipConfig.instance();
        if (!cfg.enabled || formattedText == null || formattedText.isEmpty()
                || ReplaySession.instance().bufferDirectory() == null) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.thePlayer == null || mc.theWorld == null) return;
        verify(mc, formattedText, chatType, System.currentTimeMillis(), cfg);
    }

    private void verify(Minecraft mc, String formattedText, int chatType, long sent, AutoClipConfig cfg) {
        String name = mc.thePlayer.getName();
        String nick = dev.aether.module.impl.interface_.NickHiderModule.mask(name);
        if (name != null && name.equals(nick)) nick = null;
        String serverHost = mc.getCurrentServerData() != null ? mc.getCurrentServerData().serverIP : "Singleplayer";

        long now = System.currentTimeMillis();
        VerificationResult res = verifier.evaluateChatEvent(
            formattedText, chatType, name, nick, serverHost, combat, cfg, now);
        if (res == HighlightVerifier.WAITING && now - sent < 1250L) {
            if (delayed.size() >= 8) delayed.removeFirst();
            delayed.addLast(new DelayedChat(formattedText, chatType, sent));
        }
        if (res.qualified) {
            triggerHighlight(res.kind, res.opponentName, res.comboHits, res.clipStartMs, sent);
            if (cfg.multiKills && (res.kind == HighlightKind.NORMAL_KILL || res.kind == HighlightKind.FINAL_KILL)) {
                int multi = combat.recordMultiKillWindow(now, 8000L);
                if (multi >= 2) {
                    long startMs = Math.max(0L, now - (long) (cfg.preCombatSec + 4) * 1000L);
                    triggerHighlight(HighlightKind.MULTI_KILL, res.opponentName, multi, startMs, now);
                }
            }
        }
    }

    public void triggerManualHighlight() {
        AutoClipConfig cfg = AutoClipConfig.instance();
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) return;
        File gd = mc.mcDataDir;
        ReplaySession session = ReplaySession.instance();
        if (session.bufferDirectory() == null) {
            NotificationService.push(NotificationService.Level.WARNING, "AutoClip",
                "Replay buffer is not active", 2500L);
            return;
        }
        long now = System.currentTimeMillis();
        String host = mc.getCurrentServerData() != null ? mc.getCurrentServerData().serverIP : "Singleplayer";
        long start = Math.max(0L, now - (long) cfg.replayBufferSec * 1000L);
        PendingHighlightManager.HighlightEntry entry = PendingHighlightManager.instance().offerHighlight(
            gd, ReplaySession.instance().bufferDirectory(),
            HighlightKind.MANUAL, "", 0, start, now, host, cfg, now);
        PendingHighlightManager.instance().acceptById(entry.id, gd, ReplaySession.instance().bufferDirectory(),
            cfg, savedFile -> maybeQueueBlur(gd, savedFile, entry.blurConfigName));
    }

    private void triggerHighlight(HighlightKind kind, String opponent, int combo, long clipStartMs, long eventMs) {
        if (ReplaySession.instance().bufferDirectory() == null) return;
        Minecraft mc = Minecraft.getMinecraft();
        File gd = mc != null ? mc.mcDataDir : null;
        String host = (mc != null && mc.getCurrentServerData() != null)
            ? mc.getCurrentServerData().serverIP : "Singleplayer";
        ReplaySession.instance().markHighlight(kind.label,eventMs);
        PendingHighlightManager.instance().offerHighlight(
            gd, ReplaySession.instance().bufferDirectory(),
            kind, opponent, combo, clipStartMs, eventMs, host,
            AutoClipConfig.instance(), System.currentTimeMillis());
    }

    public void onClientTick(Minecraft mc, boolean inGameplay) {
        AutoClipConfig cfg = AutoClipConfig.instance();
        if (!cfg.enabled) {
            if (wasEnabled) onWorldOrConnectionChange();
            wasEnabled = false;
            return;
        }
        wasEnabled = true;
        if (mc == null) return;

        int wh = mc.theWorld != null ? System.identityHashCode(mc.theWorld) : 0;
        String host = mc.getCurrentServerData() != null ? mc.getCurrentServerData().serverIP : "";
        if (wh != lastWorldHash || !host.equals(lastServerHost)) {
            lastWorldHash = wh;
            lastServerHost = host;
            onWorldOrConnectionChange();
        }

        ReplaySession session = ReplaySession.instance();
        long now = System.currentTimeMillis();
        if (now - lastTickCheckMs >= 250L) {
            lastTickCheckMs = now;
            PendingHighlightManager.instance().pruneExpired(now);
            combat.pruneExpired(now, cfg);
            if (mc.theWorld != null && mc.thePlayer != null && session.bufferDirectory() != null) {
                pollSidebarScoreboard(mc);
                for (int n = delayed.size(); n > 0; n--) {
                    DelayedChat msg = delayed.removeFirst();
                    if (now - msg.time > 1500L) continue;
                    verifier.allowEvidenceRetry(msg.text);
                    verify(mc, msg.text, msg.type, msg.time, cfg);
                }
            }
        }

        // Non-intrusive keybind handling without stealing focus
        if (inGameplay) {
            boolean pending = PendingHighlightManager.instance().activePending(now) != null;
            if (pending && cfg.acceptKey > 0 && KeyState.pressed(cfg.acceptKey)) {
                PendingHighlightManager.instance().acceptActive(mc.mcDataDir, session.bufferDirectory(),
                    cfg, now, saved -> maybeQueueBlur(mc.mcDataDir, saved, cfg.blurConfigName));
            } else if (pending && cfg.rejectKey > 0 && KeyState.pressed(cfg.rejectKey)) {
                PendingHighlightManager.instance().rejectActive(now);
            } else if (cfg.manualClipKey > 0 && KeyState.pressed(cfg.manualClipKey)) {
                triggerManualHighlight();
            }
        }
    }

    private void pollSidebarScoreboard(Minecraft mc) {
        if (mc.theWorld == null) return;
        Scoreboard sb = mc.theWorld.getScoreboard();
        if (sb == null) return;
        ScoreObjective obj = sb.getObjectiveInDisplaySlot(1);
        if (obj == null) return;
        long now = System.currentTimeMillis();
        for (Score s : sb.getSortedScores(obj)) {
            String player = s.getPlayerName();
            if (player == null || player.startsWith("#")) continue;
            ScorePlayerTeam team = sb.getPlayersTeam(player);
            String line = ScorePlayerTeam.formatPlayerName(team, player);
            verifier.updateScoreboardLine(line, s.getScorePoints(), now);
        }
    }

    public static void maybeQueueBlur(File gameDir, File savedClip, String blurConfigName) {
        AutoClipConfig cfg = AutoClipConfig.instance();
        if (!cfg.autoProcessWithBlur || savedClip == null || !savedClip.isFile()) return;
        if (blurConfigName == null || blurConfigName.trim().isEmpty()) {
            NotificationService.push(NotificationService.Level.WARNING, "AutoClip Blur",
                "No user Blur configuration selected", 3500L);
            return;
        }
        BlurRuntimeManager.instance().enqueueWithConfigName(gameDir, savedClip, blurConfigName, true);
    }
}
