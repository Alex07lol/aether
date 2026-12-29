package dev.aether.fabric.ui;

import dev.aether.fabric.studio.ReplaySession;
import dev.aether.fabric.studio.autoclip.AutoClipConfig;
import dev.aether.fabric.studio.autoclip.PendingHighlightManager;
import dev.aether.fabric.studio.autoclip.PendingHighlightManager.HighlightEntry;
import dev.aether.fabric.studio.autoclip.ReplaySegmentBuffer;
import dev.aether.fabric.studio.blur.BlurConfigStore;
import dev.aether.fabric.studio.blur.BlurRuntimeManager;
import net.minecraft.client.Minecraft;
import org.lwjgl.input.Keyboard;

import java.awt.Color;
import java.awt.Desktop;
import java.awt.Graphics2D;
import java.io.File;
import java.util.List;
import java.util.Locale;

import static dev.aether.fabric.ui.StudioArt.*;

/**
 * Dedicated AutoClip section inside Aether Studio UI matching Aether's Graphite design system.
 */
final class StudioAutoClipPanel {

    enum Tab { GENERAL, COMBAT, RECORDING, CONFIRMATION, PROCESSING, PENDING, HISTORY }

    private static final Tab[] TABS = Tab.values();
    private static final String[] TAB_LABELS = {
        "General", "Combat", "Recording", "Confirmation", "Processing", "Pending Highlights", "Accepted History"
    };

    private Tab activeTab = Tab.GENERAL;
    private int waitingBind; // 0 = none, 1 = manual, 2 = accept, 3 = reject
    private int scrollOffset;

    int stateHash() {
        AutoClipConfig cfg = AutoClipConfig.instance();
        int h = activeTab.ordinal() * 31 + waitingBind * 17 + scrollOffset;
        h = 31 * h + (cfg.enabled ? 1 : 0);
        h = 31 * h + (cfg.normalKills ? 1 : 0) * 3 + (cfg.finalKills ? 1 : 0) * 5 + (cfg.bedDestruction ? 1 : 0) * 7;
        h = 31 * h + (cfg.longCombos ? 1 : 0) * 11 + (cfg.multiKills ? 1 : 0) * 13;
        h = 31 * h + cfg.minConsecutiveHits * 19 + cfg.comboInactivitySec * 23;
        h = 31 * h + cfg.interruptionPolicy.ordinal() * 29 + cfg.ambiguousDamagePolicy.ordinal() * 31;
        h = 31 * h + cfg.longComboThreshold * 37 + cfg.maxCandidateDurationSec * 41 + cfg.serverDetectionMode.ordinal() * 43;
        h = 31 * h + cfg.preCombatSec * 47 + cfg.postEventSec * 53 + cfg.replayBufferSec * 59 + cfg.maxRetainedSec * 61;
        h = 31 * h + cfg.memoryLimitMb * 67 + (cfg.tempDiskBuffer ? 1 : 0) * 71 + cfg.diskBufferLimitMb * 73;
        h = 31 * h + cfg.manualClipKey * 79 + cfg.acceptKey * 83 + cfg.rejectKey * 89;
        h = 31 * h + cfg.confirmationTimeoutSec * 97 + cfg.maxPendingHighlights * 101;
        h = 31 * h + cfg.notificationPosition.ordinal() * 103 + (cfg.overlapMerging ? 1 : 0) * 107 + cfg.mergeIntervalSec * 109;
        h = 31 * h + (cfg.autoProcessWithBlur ? 1 : 0) * 113 + (cfg.deferProcessingUntilIdle ? 1 : 0) * 127;
        h = 31 * h + (cfg.blurConfigName == null ? 0 : cfg.blurConfigName.hashCode());
        long now = System.currentTimeMillis();
        h = 31 * h + PendingHighlightManager.instance().pendingSnapshot(now).size();
        h = 31 * h + PendingHighlightManager.instance().acceptedHistory().size();
        h = 31 * h + PendingHighlightManager.instance().segmentBuffer().pinnedSegmentCount();
        return h;
    }

    void draw(Graphics2D g, File gameDir, int topY, int W, int H, int hoverX, int hoverY) {
        int leftW = 206;
        fillRound(g, 14, topY + 10, leftW, H - topY - 22, 10, C_SIDEBAR);
        drawRound(g, 14, topY + 10, leftW, H - topY - 22, 10, C_BORDER, 1F);

        g.setFont(F_TITLE);
        g.setColor(new Color(C_TEXT, true));
        g.drawString("AutoClip", 28, topY + 34);

        AutoClipConfig cfg = AutoClipConfig.instance();
        pill(g, 128, topY + 18, 76, 22, 6, cfg.enabled ? "Enabled" : "Disabled", F_SMALL,
            cfg.enabled ? C_ACCENT : C_CARD, cfg.enabled ? C_ACCENT : C_BORDER, C_TEXT);

        int y = topY + 52;
        long now = System.currentTimeMillis();
        int pendingCount = PendingHighlightManager.instance().pendingSnapshot(now).size();
        int historyCount = PendingHighlightManager.instance().acceptedHistory().size();
        for (int i = 0; i < TABS.length; i++) {
            boolean act = activeTab == TABS[i];
            boolean hov = hoverX >= 24 && hoverX <= 24 + leftW - 20 && hoverY >= y && hoverY <= y + 28;
            fillRound(g, 24, y, leftW - 20, 28, 6, act ? C_CARD_HOVER : (hov ? C_CARD : C_SIDEBAR));
            if (act) drawRound(g, 24, y, leftW - 20, 28, 6, C_ACCENT, 1F);
            g.setFont(F_SMALL);
            g.setColor(new Color(act ? C_TEXT : C_TEXT_SEC, true));
            String lbl = TAB_LABELS[i];
            if (TABS[i] == Tab.PENDING && pendingCount > 0) lbl += " (" + pendingCount + ")";
            if (TABS[i] == Tab.HISTORY && historyCount > 0) lbl += " (" + historyCount + ")";
            g.drawString(lbl, 34, y + 18);
            y += 33;
        }

        // Retained buffer status card at bottom of left sidebar
        long retMb = PendingHighlightManager.instance().segmentBuffer().retainedBytes() / (1024L * 1024L);
        int cardY = H - 84;
        fillRound(g, 24, cardY, leftW - 20, 58, 7, C_CARD);
        drawRound(g, 24, cardY, leftW - 20, 58, 7, C_BORDER, 1F);
        g.setFont(F_TINY);
        g.setColor(new Color(C_TEXT_MUTED, true));
        g.drawString("Retained Buffer: " + retMb + " / " + cfg.diskBufferLimitMb + " MB", 34, cardY + 20);
        g.drawString("Idle Overhead: " + (cfg.enabled ? "Event-driven" : "Zero (Disabled)"), 34, cardY + 36);
        g.drawString("Queue: " + pendingCount + " pending / " + historyCount + " saved", 34, cardY + 50);

        // Main right content pane
        int cx = 14 + leftW + 14;
        int cw = W - cx - 16;
        int cy = topY + 10;
        int ch = H - topY - 22;
        fillRound(g, cx, cy, cw, ch, 10, C_SIDEBAR);
        drawRound(g, cx, cy, cw, ch, 10, C_BORDER, 1F);

        g.setFont(F_HEADING);
        g.setColor(new Color(C_TEXT, true));
        g.drawString(TAB_LABELS[activeTab.ordinal()], cx + 18, cy + 30);

        int rx = cx + 18;
        int rw = cw - 36;
        int ry = cy + 48;

        if (activeTab == Tab.GENERAL) {
            drawBoolRow(g, rx, ry, rw, "Enable AutoClip", "Track combat hits & detect highlights for confirmation", cfg.enabled, hoverX, hoverY); ry += 42;
            drawBoolRow(g, rx, ry, rw, "Normal Kills", "Require uninterrupted consecutive hits + server attribution", cfg.normalKills, hoverX, hoverY); ry += 42;
            drawBoolRow(g, rx, ry, rw, "Final Kills", "Verify final kill counters/messages alongside combo rules", cfg.finalKills, hoverX, hoverY); ry += 42;
            drawBoolRow(g, rx, ry, rw, "Personal Bed Destruction", "Verify local bed break + confirmation (no combo required)", cfg.bedDestruction, hoverX, hoverY); ry += 42;
            drawBoolRow(g, rx, ry, rw, "Long Uninterrupted Combos", "Optional combo highlight without requiring kill", cfg.longCombos, hoverX, hoverY); ry += 42;
            drawBoolRow(g, rx, ry, rw, "Multi-Kills", "Optional trigger on rapid consecutive attributed kills", cfg.multiKills, hoverX, hoverY); ry += 42;
            drawChoiceRow(g, rx, ry, rw, "Manual Clip Keybind", "Immediately saves the rolling replay buffer",
                waitingBind == 1 ? "Press key..." : Keyboard.getKeyName(cfg.manualClipKey), hoverX, hoverY);
        } else if (activeTab == Tab.COMBAT) {
            drawStepRow(g, rx, ry, rw, "Minimum Consecutive Hits", "Confirmed hits without opponent interruption", cfg.minConsecutiveHits + " hits", hoverX, hoverY); ry += 42;
            drawStepRow(g, rx, ry, rw, "Combo Inactivity Timeout", "Seconds before combo expires between hits", cfg.comboInactivitySec + "s", hoverX, hoverY); ry += 42;
            drawChoiceRow(g, rx, ry, rw, "Interruption Policy", "When incoming damage resets the active combo", cfg.interruptionPolicy.label, hoverX, hoverY); ry += 42;
            drawChoiceRow(g, rx, ry, rw, "Ambiguous Damage Policy", "How unattributed damage affects active combos", cfg.ambiguousDamagePolicy.label, hoverX, hoverY); ry += 42;
            drawStepRow(g, rx, ry, rw, "Long Combo Threshold", "Confirmed hits needed for Long Combo trigger", cfg.longComboThreshold + " hits", hoverX, hoverY); ry += 42;
            drawStepRow(g, rx, ry, rw, "Max Candidate Duration", "Upper bound for long-encounter retention", cfg.maxCandidateDurationSec + "s", hoverX, hoverY); ry += 42;
            drawChoiceRow(g, rx, ry, rw, "Server Detection Mode", "Event adapter priority (Hypixel / Generic)", cfg.serverDetectionMode.label, hoverX, hoverY);
        } else if (activeTab == Tab.RECORDING) {
            drawStepRow(g, rx, ry, rw, "Pre-Combat Duration", "Footage retained before the first confirmed hit", cfg.preCombatSec + "s", hoverX, hoverY); ry += 42;
            drawStepRow(g, rx, ry, rw, "Post-Event Duration", "Footage captured after kill / bed destruction", cfg.postEventSec + "s", hoverX, hoverY); ry += 42;
            drawStepRow(g, rx, ry, rw, "Replay Buffer Duration", "Rolling encoded buffer length (shared with Studio)", cfg.replayBufferSec + "s", hoverX, hoverY); ry += 42;
            drawStepRow(g, rx, ry, rw, "Max Retained Footage", "Maximum total footage held by pending highlights", cfg.maxRetainedSec + "s", hoverX, hoverY); ry += 42;
            drawStepRow(g, rx, ry, rw, "Memory Limit", "Maximum RAM pool for capture buffers", cfg.memoryLimitMb + " MB", hoverX, hoverY); ry += 42;
            drawBoolRow(g, rx, ry, rw, "Temporary Disk Buffer", "Auto-start Studio rolling .ts segments in gameplay", cfg.tempDiskBuffer, hoverX, hoverY); ry += 42;
            drawStepRow(g, rx, ry, rw, "Disk Buffer Limit", "Max temporary disk space for retained segments", cfg.diskBufferLimitMb + " MB", hoverX, hoverY);
        } else if (activeTab == Tab.CONFIRMATION) {
            drawChoiceRow(g, rx, ry, rw, "Accept Highlight Keybind", "Saves the active pending highlight permanently",
                waitingBind == 2 ? "Press key..." : Keyboard.getKeyName(cfg.acceptKey), hoverX, hoverY); ry += 42;
            drawChoiceRow(g, rx, ry, rw, "Reject Highlight Keybind", "Discards the active pending highlight",
                waitingBind == 3 ? "Press key..." : Keyboard.getKeyName(cfg.rejectKey), hoverX, hoverY); ry += 42;
            drawStepRow(g, rx, ry, rw, "Confirmation Timeout", "Auto-discards unconfirmed highlights after timeout", cfg.confirmationTimeoutSec + "s", hoverX, hoverY); ry += 42;
            drawStepRow(g, rx, ry, rw, "Max Pending Highlights", "Bounded notification queue capacity", String.valueOf(cfg.maxPendingHighlights), hoverX, hoverY); ry += 42;
            drawChoiceRow(g, rx, ry, rw, "Notification Position", "Screen corner for highlight confirmation toast", cfg.notificationPosition.label, hoverX, hoverY); ry += 42;
            drawBoolRow(g, rx, ry, rw, "Overlap Merging", "Merge consecutive highlights within the interval", cfg.overlapMerging, hoverX, hoverY); ry += 42;
            drawStepRow(g, rx, ry, rw, "Merge Interval", "Max gap between overlapping encounter events", cfg.mergeIntervalSec + "s", hoverX, hoverY);
            if (cfg.acceptKey == cfg.rejectKey || cfg.acceptKey == cfg.manualClipKey || cfg.rejectKey == cfg.manualClipKey) {
                g.setFont(F_SMALL);
                g.setColor(new Color(C_ERROR, true));
                g.drawString("Warning: Duplicate AutoClip keybinds detected.", rx, ry + 54);
            }
        } else if (activeTab == Tab.PROCESSING) {
            drawBoolRow(g, rx, ry, rw, "Auto-Process Accepted Clips With Blur", "Disabled by default; requires a user Blur config", cfg.autoProcessWithBlur, hoverX, hoverY); ry += 42;
            List<String> userCfgs = BlurConfigStore.listNames(gameDir);
            String cfgVal = (cfg.blurConfigName == null || cfg.blurConfigName.isEmpty())
                ? (userCfgs.isEmpty() ? "None (create in Blur)" : "Select user config...")
                : cfg.blurConfigName + (userCfgs.contains(cfg.blurConfigName) ? "" : " (missing)");
            drawChoiceRow(g, rx, ry, rw, "User Blur Configuration", "Only user-created configurations are selectable", cfgVal, hoverX, hoverY); ry += 42;
            drawBoolRow(g, rx, ry, rw, "Defer Processing Until Gameplay Ends", "Waits until you leave the world before running Blur", cfg.deferProcessingUntilIdle, hoverX, hoverY); ry += 50;
            pill(g, rx, ry, 180, 28, 7, "Open Tekno's Blur", F_SMALL, C_CARD, C_ACCENT, C_TEXT);
            pill(g, rx + 192, ry, 170, 28, 7, "Open Highlights Folder", F_SMALL, C_CARD, C_BORDER, C_TEXT_SEC);
        } else if (activeTab == Tab.PENDING) {
            List<HighlightEntry> list = PendingHighlightManager.instance().pendingSnapshot(now);
            if (list.isEmpty()) {
                g.setFont(F_BODY);
                g.setColor(new Color(C_TEXT_MUTED, true));
                g.drawString("No pending highlights awaiting confirmation.", rx, ry + 30);
            } else {
                for (int i = scrollOffset; i < list.size() && ry + 58 < cy + ch - 12; i++) {
                    HighlightEntry e = list.get(i);
                    fillRound(g, rx, ry, rw, 52, 7, C_CARD);
                    drawRound(g, rx, ry, rw, 52, 7, C_BORDER, 1F);
                    g.setFont(F_TITLE);
                    g.setColor(new Color(C_TEXT, true));
                    g.drawString(e.primaryLabel(), rx + 12, ry + 20);
                    g.setFont(F_TINY);
                    g.setColor(new Color(C_TEXT_SEC, true));
                    long rem = Math.max(0L, (e.expiresEpochMs - now + 999L) / 1000L);
                    String opp = e.opponents.isEmpty() ? e.serverHost : String.join(", ", e.opponents) + " · " + e.serverHost;
                    g.drawString(opp + " · expires in " + rem + "s", rx + 12, ry + 38);
                    pill(g, rx + rw - 168, ry + 13, 74, 26, 6, "Save", F_SMALL, C_ACCENT, C_ACCENT, C_TEXT);
                    pill(g, rx + rw - 86, ry + 13, 74, 26, 6, "Discard", F_SMALL, C_SIDEBAR, C_ERROR, C_ERROR);
                    ry += 60;
                }
            }
        } else {
            List<HighlightEntry> hist = PendingHighlightManager.instance().acceptedHistory();
            if (hist.isEmpty()) {
                g.setFont(F_BODY);
                g.setColor(new Color(C_TEXT_MUTED, true));
                g.drawString("No accepted highlights yet in this session.", rx, ry + 30);
            } else {
                for (int i = scrollOffset; i < hist.size() && ry + 58 < cy + ch - 12; i++) {
                    HighlightEntry e = hist.get(i);
                    fillRound(g, rx, ry, rw, 52, 7, C_CARD);
                    drawRound(g, rx, ry, rw, 52, 7, C_BORDER, 1F);
                    g.setFont(F_TITLE);
                    g.setColor(new Color(C_TEXT, true));
                    String fname = e.savedFile != null ? e.savedFile.getName() : e.primaryLabel();
                    g.drawString(fname, rx + 12, ry + 20);
                    g.setFont(F_TINY);
                    g.setColor(new Color(C_TEXT_SEC, true));
                    long durSec = Math.max(1L, (e.clipEndEpochMs - e.clipStartEpochMs) / 1000L);
                    g.drawString(e.primaryLabel() + " · " + durSec + "s · " + e.processingStatus, rx + 12, ry + 38);
                    boolean ready = e.savedFile != null && e.savedFile.isFile();
                    pill(g, rx + rw - 122, ry + 13, 110, 26, 6, ready ? "Send to Blur" : e.processingStatus,
                        F_SMALL, ready ? C_CARD_HOVER : C_SIDEBAR, ready ? C_ACCENT : C_BORDER, ready ? C_TEXT : C_TEXT_MUTED);
                    ry += 60;
                }
            }
        }
    }

    /** Returns a Studio View name to switch to ("BLUR" or null). */
    String handleClick(int px, int py, int btn, File gameDir, int topY, int W, int H) {
        int leftW = 206;
        AutoClipConfig cfg = AutoClipConfig.instance();
        if (px >= 128 && px <= 204 && py >= topY + 18 && py <= topY + 40) {
            cfg.enabled = !cfg.enabled;
            cfg.save();
            return null;
        }
        int y = topY + 52;
        for (int i = 0; i < TABS.length; i++) {
            if (px >= 24 && px <= 24 + leftW - 20 && py >= y && py <= y + 28) {
                activeTab = TABS[i];
                scrollOffset = 0;
                waitingBind = 0;
                return null;
            }
            y += 33;
        }

        int cx = 14 + leftW + 14;
        int cw = W - cx - 16;
        int rx = cx + 18;
        int rw = cw - 36;
        int ry = topY + 10 + 48;
        if (px < rx || px > rx + rw) return null;

        int row = (py - ry) / 42;
        if (activeTab == Tab.GENERAL && py >= ry && (py - ry) % 42 <= 34) {
            switch (row) {
                case 0: cfg.enabled = !cfg.enabled; break;
                case 1: cfg.normalKills = !cfg.normalKills; break;
                case 2: cfg.finalKills = !cfg.finalKills; break;
                case 3: cfg.bedDestruction = !cfg.bedDestruction; break;
                case 4: cfg.longCombos = !cfg.longCombos; break;
                case 5: cfg.multiKills = !cfg.multiKills; break;
                case 6: waitingBind = waitingBind == 1 ? 0 : 1; return null;
                default: return null;
            }
            cfg.save();
        } else if (activeTab == Tab.COMBAT && py >= ry && (py - ry) % 42 <= 34) {
            int delta = btn == 1 ? -1 : 1;
            switch (row) {
                case 0: cfg.minConsecutiveHits = clamp(cfg.minConsecutiveHits + delta, 1, 20); break;
                case 1: cfg.comboInactivitySec = clamp(cfg.comboInactivitySec + delta, 2, 30); break;
                case 2: cfg.interruptionPolicy = cfg.interruptionPolicy.next(); break;
                case 3: cfg.ambiguousDamagePolicy = cfg.ambiguousDamagePolicy.next(); break;
                case 4: cfg.longComboThreshold = clamp(cfg.longComboThreshold + delta, 4, 30); break;
                case 5: cfg.maxCandidateDurationSec = clamp(cfg.maxCandidateDurationSec + delta * 15, 15, 180); break;
                case 6: cfg.serverDetectionMode = cfg.serverDetectionMode.next(); break;
                default: return null;
            }
            cfg.save();
        } else if (activeTab == Tab.RECORDING && py >= ry && (py - ry) % 42 <= 34) {
            int delta = btn == 1 ? -1 : 1;
            switch (row) {
                case 0: cfg.preCombatSec = clamp(cfg.preCombatSec + delta * 5, 0, 30); break;
                case 1: cfg.postEventSec = clamp(cfg.postEventSec + delta, 1, 20); break;
                case 2: cfg.replayBufferSec = clamp(cfg.replayBufferSec + delta * 15, 15, 300); break;
                case 3: cfg.maxRetainedSec = clamp(cfg.maxRetainedSec + delta * 30, 30, 600); break;
                case 4: cfg.memoryLimitMb = clamp(cfg.memoryLimitMb + delta * 32, 32, 512); break;
                case 5: cfg.tempDiskBuffer = !cfg.tempDiskBuffer; break;
                case 6: cfg.diskBufferLimitMb = clamp(cfg.diskBufferLimitMb + delta * 128, 128, 4096); break;
                default: return null;
            }
            cfg.save();
        } else if (activeTab == Tab.CONFIRMATION && py >= ry && (py - ry) % 42 <= 34) {
            int delta = btn == 1 ? -1 : 1;
            switch (row) {
                case 0: waitingBind = waitingBind == 2 ? 0 : 2; return null;
                case 1: waitingBind = waitingBind == 3 ? 0 : 3; return null;
                case 2: cfg.confirmationTimeoutSec = clamp(cfg.confirmationTimeoutSec + delta * 5, 5, 60); break;
                case 3: cfg.maxPendingHighlights = clamp(cfg.maxPendingHighlights + delta, 1, 10); break;
                case 4: cfg.notificationPosition = cfg.notificationPosition.next(); break;
                case 5: cfg.overlapMerging = !cfg.overlapMerging; break;
                case 6: cfg.mergeIntervalSec = clamp(cfg.mergeIntervalSec + delta, 3, 30); break;
                default: return null;
            }
            cfg.save();
        } else if (activeTab == Tab.PROCESSING) {
            if (py >= ry && (py - ry) % 42 <= 34) {
                if (row == 0) { cfg.autoProcessWithBlur = !cfg.autoProcessWithBlur; cfg.save(); }
                else if (row == 1) {
                    List<String> cfgs = BlurConfigStore.listNames(gameDir);
                    if (!cfgs.isEmpty()) {
                        int idx = cfgs.indexOf(cfg.blurConfigName);
                        cfg.blurConfigName = cfgs.get((idx + 1) % cfgs.size());
                        cfg.save();
                    }
                } else if (row == 2) { cfg.deferProcessingUntilIdle = !cfg.deferProcessingUntilIdle; cfg.save(); }
            }
            int btnY = ry + 42 * 2 + 50;
            if (py >= btnY && py <= btnY + 28) {
                if (px >= rx && px <= rx + 180) return "BLUR";
                if (px >= rx + 192 && px <= rx + 362) openFolder(ReplaySegmentBuffer.highlightsDir(gameDir));
            }
        } else if (activeTab == Tab.PENDING) {
            long now = System.currentTimeMillis();
            List<HighlightEntry> list = PendingHighlightManager.instance().pendingSnapshot(now);
            for (int i = scrollOffset; i < list.size() && ry + 58 < topY + 10 + (H - topY - 22) - 12; i++) {
                HighlightEntry e = list.get(i);
                if (py >= ry + 13 && py <= ry + 39) {
                    if (px >= rx + rw - 168 && px <= rx + rw - 94) {
                        PendingHighlightManager.instance().acceptById(e.id, gameDir, ReplaySession.instance().bufferDirectory(), cfg,
                            saved -> dev.aether.fabric.studio.autoclip.AutoClipService.maybeQueueBlur(gameDir, saved, e.blurConfigName));
                        return null;
                    }
                    if (px >= rx + rw - 86 && px <= rx + rw - 12) {
                        PendingHighlightManager.instance().rejectById(e.id);
                        return null;
                    }
                }
                ry += 60;
            }
        } else if (activeTab == Tab.HISTORY) {
            List<HighlightEntry> hist = PendingHighlightManager.instance().acceptedHistory();
            for (int i = scrollOffset; i < hist.size() && ry + 58 < topY + 10 + (H - topY - 22) - 12; i++) {
                HighlightEntry e = hist.get(i);
                if (e.savedFile != null && e.savedFile.isFile() && py >= ry + 13 && py <= ry + 39
                        && px >= rx + rw - 122 && px <= rx + rw - 12) {
                    BlurRuntimeManager.instance().enqueueWithConfigName(gameDir, e.savedFile, cfg.blurConfigName);
                    return "BLUR";
                }
                ry += 60;
            }
        }
        return null;
    }

    boolean handleKey(int keyCode) {
        if (waitingBind == 0) return false;
        AutoClipConfig cfg = AutoClipConfig.instance();
        int assigned = keyCode == Keyboard.KEY_ESCAPE ? 0 : keyCode;
        if (assigned > 0) {
            if (waitingBind == 1) cfg.manualClipKey = assigned;
            else if (waitingBind == 2) cfg.acceptKey = assigned;
            else if (waitingBind == 3) cfg.rejectKey = assigned;
            cfg.save();
        }
        waitingBind = 0;
        return true;
    }

    private static void drawBoolRow(Graphics2D g, int x, int y, int w, String label, String desc, boolean val, int hx, int hy) {
        boolean hov = hx >= x && hx <= x + w && hy >= y && hy <= y + 34;
        fillRound(g, x, y, w, 34, 7, hov ? C_CARD_HOVER : C_CARD);
        drawRound(g, x, y, w, 34, 7, C_BORDER, 1F);
        g.setFont(F_SMALL); g.setColor(new Color(C_TEXT, true)); g.drawString(label, x + 12, y + 15);
        g.setFont(F_TINY); g.setColor(new Color(C_TEXT_MUTED, true)); g.drawString(desc, x + 12, y + 28);
        pill(g, x + w - 58, y + 6, 48, 22, 6, val ? "ON" : "OFF", F_TINY,
            val ? C_ACCENT : C_SIDEBAR, val ? C_ACCENT : C_BORDER, val ? C_TEXT : C_TEXT_SEC);
    }

    private static void drawChoiceRow(Graphics2D g, int x, int y, int w, String label, String desc, String val, int hx, int hy) {
        boolean hov = hx >= x && hx <= x + w && hy >= y && hy <= y + 34;
        fillRound(g, x, y, w, 34, 7, hov ? C_CARD_HOVER : C_CARD);
        drawRound(g, x, y, w, 34, 7, C_BORDER, 1F);
        g.setFont(F_SMALL); g.setColor(new Color(C_TEXT, true)); g.drawString(label, x + 12, y + 15);
        g.setFont(F_TINY); g.setColor(new Color(C_TEXT_MUTED, true)); g.drawString(desc, x + 12, y + 28);
        g.setFont(F_SMALL); g.setColor(new Color(C_ACCENT, true));
        g.drawString(val, x + w - 12 - g.getFontMetrics().stringWidth(val), y + 21);
    }

    private static void drawStepRow(Graphics2D g, int x, int y, int w, String label, String desc, String val, int hx, int hy) {
        drawChoiceRow(g, x, y, w, label, desc + " (Left + / Right -)", val, hx, hy);
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    private static void openFolder(File dir) {
        try {
            if (dir != null && Desktop.isDesktopSupported()) Desktop.getDesktop().open(dir);
        } catch (Throwable ignored) {}
    }
}
