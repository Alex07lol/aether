package dev.aether.fabric.ui;

import dev.aether.fabric.studio.CameraPathMath;
import dev.aether.fabric.studio.ReplayPlayer;
import dev.aether.fabric.studio.ReplaySession;
import dev.aether.fabric.studio.StudioExporter;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.lwjgl.opengl.GL11;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.util.List;
import java.util.Locale;

/**
 * Clean 2-column Aether Studio workspace with full-width gameplay video player,
 * timeline scrubber, camera keyframes, and FFmpeg MP4 export.
 */
public final class GuiAetherStudio extends GuiScreen {

    private static final int BG_MAIN = 0xF4101216;
    private static final int BG_PANEL = 0xFF15171C;
    private static final int BG_CARD = 0xFF1C1F26;
    private static final int BG_HOVER = 0xFF252932;
    private static final int BORDER = 0xFF2C3039;
    private static final int TEXT_PRIMARY = 0xFFF0F2F5;
    private static final int TEXT_SECONDARY = 0xFF9298A5;
    private static final int TEXT_MUTED = 0xFF656B76;
    private static final int ACCENT = 0xFF6495ED;
    private static final int SUCCESS = 0xFF76DC91;
    private static final int RECORD_RED = 0xFFEF6464;

    private final GuiScreen parent;
    private boolean ffmpegChecked;
    private boolean ffmpegAvailable;
    private boolean scrubbing;

    private DynamicTexture videoTexture;
    private int videoTexW;
    private int videoTexH;
    private File uploadedFile;
    private int uploadedFrameIdx = -1;

    public GuiAetherStudio(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        if (!ffmpegChecked) {
            ffmpegChecked = true;
            ffmpegAvailable = StudioExporter.findFfmpeg(this.mc != null ? this.mc.mcDataDir : null) != null;
        }
    }

    @Override
    public void onGuiClosed() {
        if (videoTexture != null) {
            videoTexture.deleteGlTexture();
            videoTexture = null;
        }
        uploadedFile = null;
        uploadedFrameIdx = -1;
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        ReplayPlayer.instance().tick();

        int m = 10;
        int winL = m, winT = m, winR = this.width - m, winB = this.height - m;
        Gui.drawRect(winL, winT, winR, winB, BG_MAIN);
        drawBorder(winL, winT, winR, winB, BORDER);

        int headerH = 28;
        int headerB = winT + headerH;
        Gui.drawRect(winL + 1, headerB, winR - 1, headerB + 1, BORDER);

        ReplaySession session = ReplaySession.instance();
        ReplayPlayer player = ReplayPlayer.instance();
        StudioExporter exporter = StudioExporter.instance();

        this.fontRendererObj.drawStringWithShadow("AETHER STUDIO", winL + 10, winT + 10, TEXT_PRIMARY);

        // Header buttons (right-aligned, compact & never overlapping)
        int btnY = winT + 5;
        int closeL = winR - 46;
        drawPillButton(closeL, btnY, 38, 18, "Close", BG_CARD, mouseX, mouseY, false);

        int expDirL = closeL - 56;
        drawPillButton(expDirL, btnY, 50, 18, "Folder", BG_CARD, mouseX, mouseY, false);

        int expL = expDirL - 76;
        drawPillButton(expL, btnY, 70, 18,
            exporter.isExporting() ? "Stop MP4" : (ffmpegAvailable ? "Export MP4" : "Export PNG"),
            exporter.isExporting() ? RECORD_RED : BG_CARD, mouseX, mouseY, exporter.isExporting());

        int recL = expL - 68;
        drawPillButton(recL, btnY, 62, 18,
            session.isRecording() ? "Stop Rec" : "Start Rec",
            session.isRecording() ? RECORD_RED : ACCENT, mouseX, mouseY, true);

        // Status indicator between title and buttons if space permits
        int titleEnd = winL + 10 + this.fontRendererObj.getStringWidth("AETHER STUDIO") + 10;
        if (recL - titleEnd > 70) {
            String status = session.isRecording()
                ? String.format("REC %ds", session.elapsedSeconds())
                : exporter.isExporting()
                    ? String.format("EXP %d", exporter.framesExported())
                    : (ffmpegAvailable ? "MP4 Ready" : "PNG Mode");
            int col = session.isRecording() ? RECORD_RED : exporter.isExporting() ? SUCCESS : TEXT_MUTED;
            this.fontRendererObj.drawStringWithShadow(status, titleEnd, winT + 10, col);
        }

        // 2-column body + slim bottom timeline
        int timelineH = 48;
        int bodyT = headerB + 1;
        int bodyB = winB - timelineH;
        int sidebarW = Math.min(156, Math.max(106, (winR - winL) / 4));
        int sideL = winL + 1;
        int sideR = sideL + sidebarW;
        int viewL = sideR + 1;
        int viewR = winR - 1;

        // Left Sidebar: Recordings
        Gui.drawRect(sideL, bodyT, sideR, bodyB, BG_PANEL);
        Gui.drawRect(sideR, bodyT, sideR + 1, bodyB, BORDER);
        this.fontRendererObj.drawStringWithShadow("RECORDINGS", sideL + 8, bodyT + 7, TEXT_MUTED);

        List<File> files = ReplaySession.listRecordings(this.mc != null ? this.mc.mcDataDir : null);
        File loaded = player.loadedFile();
        if (files.isEmpty()) {
            this.fontRendererObj.drawStringWithShadow("No clips yet", sideL + 8, bodyT + 22, TEXT_MUTED);
        } else {
            int rowH = 24;
            int maxRows = Math.max(1, (bodyB - bodyT - 22) / (rowH + 3));
            for (int i = 0; i < Math.min(files.size(), maxRows); i++) {
                File f = files.get(i);
                int ry = bodyT + 20 + i * (rowH + 3);
                boolean sel = loaded != null && loaded.equals(f);
                boolean hov = hit(mouseX, mouseY, sideL + 6, ry, sidebarW - 12, rowH);
                Gui.drawRect(sideL + 6, ry, sideR - 6, ry + rowH, (sel || hov) ? BG_HOVER : BG_CARD);
                drawBorder(sideL + 6, ry, sideR - 6, ry + rowH, sel ? ACCENT : BORDER);

                String shortName = f.getName().replace("replay-", "").replace(".aetherrec", "");
                if (shortName.length() > 13) shortName = shortName.substring(shortName.length() - 13);
                this.fontRendererObj.drawStringWithShadow(shortName, sideL + 11, ry + 4, sel ? TEXT_PRIMARY : TEXT_SECONDARY);
                File mp4 = ReplaySession.mp4FileFor(f);
                boolean hasMp4 = mp4 != null && mp4.isFile();
                boolean hasVid = hasMp4 || ReplaySession.videoFileFor(f).isFile();
                long kb = Math.max(1L, (hasMp4 ? mp4.length() : f.length()) / 1024L);
                String sizeStr = kb >= 1024L ? String.format(Locale.ROOT, "%.1fM", kb / 1024.0D) : (kb + "K");
                String meta = sizeStr + (hasMp4 ? " \u2022 MP4" : hasVid ? " \u2022 VID" : " \u2022 PATH");
                this.fontRendererObj.drawStringWithShadow(meta, sideL + 11, ry + 14, hasVid ? SUCCESS : TEXT_MUTED);
            }
        }

        // Center Video Player (uncluttered, full width!)
        Gui.drawRect(viewL, bodyT, viewR, bodyB, 0xFF0B0D10);
        drawVideoViewport(player, viewL, bodyT, viewR, bodyB, mouseX, mouseY);

        // Bottom Timeline & Transport Bar
        Gui.drawRect(winL + 1, bodyB, winR - 1, bodyB + 1, BORDER);
        Gui.drawRect(winL + 1, bodyB + 1, winR - 1, winB - 1, BG_PANEL);
        drawTimeline(player, winL + 10, bodyB + 7, winR - 10, mouseX, mouseY);
    }

    private void drawVideoViewport(ReplayPlayer player, int left, int top, int right, int bottom, int mouseX, int mouseY) {
        if (player.frames().isEmpty()) {
            drawCenteredString(this.fontRendererObj, "Select a clip on the left, or click Start Rec",
                (left + right) / 2, (top + bottom) / 2 - 4, TEXT_MUTED);
            return;
        }

        int pad = 8;
        int infoBarH = 14;
        int availW = Math.max(20, right - left - pad * 2);
        int availH = Math.max(20, bottom - top - pad * 2 - infoBarH);

        if (player.hasVideo()) {
            int idx = player.currentVideoFrameIndex();
            uploadVideoFrameIfNeeded(player, idx);
            if (videoTexture != null && videoTexW > 0 && videoTexH > 0) {
                float aspect = (float) videoTexW / videoTexH;
                int drawW = availW;
                int drawH = Math.round(drawW / aspect);
                if (drawH > availH) {
                    drawH = availH;
                    drawW = Math.round(drawH * aspect);
                }
                int dx = left + (right - left - drawW) / 2;
                int dy = top + pad + (availH - drawH) / 2;
                drawBorder(dx - 1, dy - 1, dx + drawW + 1, dy + drawH + 1, BORDER);
                drawTextureRect(videoTexture.getGlTextureId(), dx, dy, drawW, drawH);

                if (!player.isPlaying()) {
                    int cx = dx + drawW / 2;
                    int cy = dy + drawH / 2;
                    boolean hov = hit(mouseX, mouseY, cx - 16, cy - 11, 32, 22);
                    Gui.drawRect(cx - 16, cy - 11, cx + 16, cy + 11, hov ? 0xCC6495ED : 0x9915171C);
                    drawBorder(cx - 16, cy - 11, cx + 16, cy + 11, ACCENT);
                    drawCenteredString(this.fontRendererObj, "\u25B6", cx + 1, cy - 4, TEXT_PRIMARY);
                }
            }
        } else {
            drawPathFallback(player, left + pad, top + pad, right - pad, bottom - pad - infoBarH);
        }

        // Clean single-line info strip below video (never overlaps footage!)
        ReplayPlayer.Frame cur = player.currentFrame();
        if (cur != null) {
            String info = String.format(Locale.ROOT, "XYZ %.0f, %.0f, %.0f   \u2022   Keys: %d (%s)",
                cur.x, cur.y, cur.z, player.keyframes().size(), player.curve().name());
            this.fontRendererObj.drawStringWithShadow(info, left + pad, bottom - 13, TEXT_SECONDARY);
        }
    }

    private void uploadVideoFrameIfNeeded(ReplayPlayer player, int idx) {
        if (idx < 0) return;
        File f = player.loadedFile();
        if (f != null && f.equals(uploadedFile) && idx == uploadedFrameIdx && videoTexture != null) {
            return;
        }
        ReplayPlayer.VideoFrame vf = player.videoFrame(idx);
        if (vf == null) return;
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(vf.jpegBytes));
            if (img == null) return;
            int w = img.getWidth();
            int h = img.getHeight();
            if (videoTexture == null || videoTexW != w || videoTexH != h) {
                if (videoTexture != null) videoTexture.deleteGlTexture();
                videoTexture = new DynamicTexture(w, h);
                videoTexW = w;
                videoTexH = h;
            }
            img.getRGB(0, 0, w, h, videoTexture.getTextureData(), 0, w);
            videoTexture.updateDynamicTexture();
            uploadedFile = f;
            uploadedFrameIdx = idx;
        } catch (Throwable ignored) {
        }
    }

    private void drawPathFallback(ReplayPlayer player, int left, int top, int right, int bottom) {
        List<ReplayPlayer.Frame> frames = player.frames();
        double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE;
        double minZ = Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        for (ReplayPlayer.Frame f : frames) {
            if (f.x < minX) minX = f.x;
            if (f.x > maxX) maxX = f.x;
            if (f.z < minZ) minZ = f.z;
            if (f.z > maxZ) maxZ = f.z;
        }
        double spanX = Math.max(8.0D, maxX - minX);
        double spanZ = Math.max(8.0D, maxZ - minZ);
        int pad = 14;
        int w = Math.max(10, right - left - pad * 2);
        int h = Math.max(10, bottom - top - pad * 2);
        int step = Math.max(1, frames.size() / 220);
        for (int i = 0; i < frames.size(); i += step) {
            ReplayPlayer.Frame f = frames.get(i);
            int px = left + pad + (int) Math.round(((f.x - minX) / spanX) * w);
            int pz = top + pad + (int) Math.round(((f.z - minZ) / spanZ) * h);
            Gui.drawRect(px, pz, px + 2, pz + 2, 0x806495ED);
        }
        ReplayPlayer.Frame cur = player.currentFrame();
        if (cur != null) {
            int cx = left + pad + (int) Math.round(((cur.x - minX) / spanX) * w);
            int cz = top + pad + (int) Math.round(((cur.z - minZ) / spanZ) * h);
            Gui.drawRect(cx - 3, cz - 3, cx + 3, cz + 3, SUCCESS);
        }
    }

    private void drawTimeline(ReplayPlayer player, int left, int top, int right, int mouseX, int mouseY) {
        Gui.drawRect(left, top, right, top + 6, BG_CARD);
        drawBorder(left, top, right, top + 6, BORDER);
        long dur = player.durationMs();
        if (dur > 0L) {
            float prog = (float) player.playheadMs() / dur;
            int fillX = left + Math.round(prog * (right - left));
            Gui.drawRect(left + 1, top + 1, Math.max(left + 1, fillX), top + 5, ACCENT);
            for (CameraPathMath.Keyframe k : player.keyframes()) {
                int kx = left + Math.round(((float) k.timeMs / dur) * (right - left));
                Gui.drawRect(kx - 1, top - 2, kx + 2, top + 8, SUCCESS);
            }
        }

        int by = top + 13;
        int x = left;
        drawPillButton(x, by, 44, 18, player.isPlaying() ? "Pause" : "Play", ACCENT, mouseX, mouseY, true);
        x += 48;
        drawPillButton(x, by, 34, 18, "-0.5", BG_CARD, mouseX, mouseY, false);
        x += 38;
        drawPillButton(x, by, 34, 18, "+0.5", BG_CARD, mouseX, mouseY, false);
        x += 38;
        drawPillButton(x, by, 40, 18, String.format(Locale.ROOT, "%.2gx", player.speed()), BG_CARD, mouseX, mouseY, false);
        x += 44;
        drawPillButton(x, by, 44, 18, "+ Key", BG_CARD, mouseX, mouseY, false);
        x += 48;
        drawPillButton(x, by, 42, 18, "Clear", BG_CARD, mouseX, mouseY, false);
        x += 46;
        drawPillButton(x, by, 46, 18, ReplaySession.instance().resolutionLabel(), BG_CARD, mouseX, mouseY, false);
        x += 50;
        drawPillButton(x, by, 44, 18, ReplaySession.instance().targetFps() + " FPS", BG_CARD, mouseX, mouseY, false);

        String timeLabel = String.format(Locale.ROOT, "%.1fs / %.1fs",
            player.playheadMs() / 1000.0D, dur / 1000.0D);
        int tw = this.fontRendererObj.getStringWidth(timeLabel);
        if (right - tw > x + 48) {
            this.fontRendererObj.drawStringWithShadow(timeLabel, right - tw, by + 5, TEXT_SECONDARY);
        }
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        if (mouseButton != 0) return;

        int m = 10;
        int winL = m, winT = m, winR = this.width - m, winB = this.height - m;
        int btnY = winT + 5;
        int closeL = winR - 46;
        int expDirL = closeL - 56;
        int expL = expDirL - 76;
        int recL = expL - 68;

        File gameDir = this.mc != null ? this.mc.mcDataDir : null;
        if (hit(mouseX, mouseY, closeL, btnY, 38, 18)) {
            this.mc.displayGuiScreen(parent);
            return;
        }
        if (hit(mouseX, mouseY, expDirL, btnY, 50, 18)) {
            openFolder(StudioExporter.exportsDir(gameDir));
            return;
        }
        if (hit(mouseX, mouseY, expL, btnY, 70, 18)) {
            StudioExporter exporter = StudioExporter.instance();
            if (exporter.isExporting()) {
                exporter.stop();
            } else if (ReplayPlayer.instance().loadedFile() != null) {
                exporter.exportClipAsync(gameDir, ReplayPlayer.instance().loadedFile(),
                    ReplaySession.instance().targetHeight(), ReplaySession.instance().targetFps());
            } else if (this.mc != null) {
                exporter.startLiveCapture(gameDir, this.mc.displayWidth, this.mc.displayHeight,
                    ReplaySession.instance().targetFps());
            }
            return;
        }
        if (hit(mouseX, mouseY, recL, btnY, 62, 18)) {
            if (ReplaySession.instance().isRecording()) ReplaySession.instance().stop();
            else ReplaySession.instance().start(this.mc);
            return;
        }

        int timelineH = 48;
        int bodyT = winT + 28 + 1;
        int bodyB = winB - timelineH;
        int sidebarW = Math.min(156, Math.max(106, (winR - winL) / 4));
        int sideL = winL + 1;
        int sideR = sideL + sidebarW;
        int viewL = sideR + 1;
        int viewR = winR - 1;

        List<File> files = ReplaySession.listRecordings(gameDir);
        int rowH = 24;
        for (int i = 0; i < files.size(); i++) {
            int ry = bodyT + 20 + i * (rowH + 3);
            if (ry + rowH > bodyB) break;
            if (hit(mouseX, mouseY, sideL + 6, ry, sidebarW - 12, rowH)) {
                ReplayPlayer.instance().load(files.get(i));
                return;
            }
        }

        if (hit(mouseX, mouseY, viewL, bodyT, viewR - viewL, bodyB - bodyT) && !ReplayPlayer.instance().frames().isEmpty()) {
            ReplayPlayer.instance().setPlaying(!ReplayPlayer.instance().isPlaying());
            return;
        }

        int trackL = winL + 10;
        int trackR = winR - 10;
        int trackT = bodyB + 7;
        if (mouseX >= trackL && mouseX <= trackR && mouseY >= trackT - 4 && mouseY <= trackT + 10) {
            scrubbing = true;
            scrubTo(mouseX, trackL, trackR);
            return;
        }

        int by = trackT + 13;
        int x = trackL;
        if (hit(mouseX, mouseY, x, by, 44, 18)) {
            ReplayPlayer.instance().setPlaying(!ReplayPlayer.instance().isPlaying());
        } else if (hit(mouseX, mouseY, x + 48, by, 34, 18)) {
            ReplayPlayer.instance().seekMs(ReplayPlayer.instance().playheadMs() - 500L);
        } else if (hit(mouseX, mouseY, x + 86, by, 34, 18)) {
            ReplayPlayer.instance().seekMs(ReplayPlayer.instance().playheadMs() + 500L);
        } else if (hit(mouseX, mouseY, x + 124, by, 40, 18)) {
            ReplayPlayer.instance().cycleSpeed();
        } else if (hit(mouseX, mouseY, x + 168, by, 44, 18)) {
            ReplayPlayer.instance().addKeyframeAtPlayhead();
        } else if (hit(mouseX, mouseY, x + 216, by, 42, 18)) {
            ReplayPlayer.instance().clearKeyframes();
        } else if (hit(mouseX, mouseY, x + 262, by, 46, 18)) {
            ReplaySession.instance().cycleResolution();
        } else if (hit(mouseX, mouseY, x + 312, by, 44, 18)) {
            ReplaySession.instance().cycleFps();
        }
    }

    @Override
    protected void mouseClickMove(int mouseX, int mouseY, int clickedMouseButton, long timeSinceLastClick) {
        if (scrubbing && clickedMouseButton == 0) {
            scrubTo(mouseX, 20, this.width - 20);
        }
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int state) {
        scrubbing = false;
    }

    private static void scrubTo(int mouseX, int left, int right) {
        ReplayPlayer player = ReplayPlayer.instance();
        long dur = player.durationMs();
        if (dur <= 0L) return;
        float t = Math.max(0.0F, Math.min(1.0F, (float) (mouseX - left) / Math.max(1, right - left)));
        player.seekMs(Math.round(t * dur));
    }

    private void drawPillButton(int x, int y, int w, int h, String text, int fill,
                                int mouseX, int mouseY, boolean filledAccent) {
        boolean hov = hit(mouseX, mouseY, x, y, w, h);
        int bg = filledAccent ? fill : (hov ? BG_HOVER : fill);
        Gui.drawRect(x, y, x + w, y + h, bg);
        drawBorder(x, y, x + w, y + h, filledAccent ? fill : (hov ? ACCENT : BORDER));
        int tw = this.fontRendererObj.getStringWidth(text);
        this.fontRendererObj.drawStringWithShadow(text, x + (w - tw) / 2, y + (h - 8) / 2, TEXT_PRIMARY);
    }

    private static void drawBorder(int l, int t, int r, int b, int color) {
        Gui.drawRect(l, t, r, t + 1, color);
        Gui.drawRect(l, b - 1, r, b, color);
        Gui.drawRect(l, t, l + 1, b, color);
        Gui.drawRect(r - 1, t, r, b, color);
    }

    private static boolean hit(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private static void drawTextureRect(int texId, int x, int y, int w, int h) {
        GlStateManager.enableTexture2D();
        GlStateManager.disableBlend();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.bindTexture(texId);
        Tessellator tess = Tessellator.getInstance();
        WorldRenderer wr = tess.getWorldRenderer();
        wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
        wr.pos(x, y + h, 0.0D).tex(0.0D, 1.0D).endVertex();
        wr.pos(x + w, y + h, 0.0D).tex(1.0D, 1.0D).endVertex();
        wr.pos(x + w, y, 0.0D).tex(1.0D, 0.0D).endVertex();
        wr.pos(x, y, 0.0D).tex(0.0D, 0.0D).endVertex();
        tess.draw();
    }

    private static void openFolder(File dir) {
        if (dir == null) return;
        try {
            if (!dir.isDirectory()) dir.mkdirs();
            if (java.awt.Desktop.isDesktopSupported()) {
                java.awt.Desktop.getDesktop().open(dir);
            }
        } catch (Throwable ignored) {
        }
    }
}
