package dev.aether.fabric.ui;

import dev.aether.fabric.service.NotificationService;

import dev.aether.fabric.studio.CameraPathMath;
import dev.aether.fabric.studio.ReplayPlayer;
import dev.aether.fabric.studio.ReplaySession;
import dev.aether.fabric.studio.StudioExporter;
import dev.aether.fabric.studio.camera.FreeCamController;
import dev.aether.fabric.studio.encode.EncoderRegistry;
import dev.aether.fabric.studio.encode.RenderPreset;
import dev.aether.fabric.studio.jobs.RenderQueueManager;
import dev.aether.fabric.studio.preview.BoundedPreviewCache;
import dev.aether.fabric.studio.preview.StudioThumbs;
import dev.aether.fabric.studio.preview.StudioMedia;
import dev.aether.fabric.studio.replay.CastProfile;
import dev.aether.fabric.studio.replay.DeterministicReplayEngine;
import dev.aether.fabric.studio.timeline.TimelineProject;
import dev.aether.fabric.studio.timeline.TimelineFile;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static dev.aether.fabric.ui.StudioArt.*;

/**
 * Aether Studio 2.0 UI: supersampled (2x) Java2D Graphite + Inter canvas matching
 * {@link AetherModsScreen}, resolution- and GUI-scale-independent, with a thumbnail
 * Recording Library, 4-pane Editing Workspace with real multitrack timeline, and Render Queue.
 */
public final class GuiAetherStudio extends GuiScreen implements WorldCover {

    public enum View { LIBRARY, EDITOR, AUTOCLIP, BLUR, QUEUE }
    private enum InspectorTab { CAMERA, CAST, AUDIO, EXPORT }

    private static final int W = 1040;
    private static final int H = 600;
    private static final int SS = 2;
    private static final int TOP_H = 46;
    private static final int TIMELINE_H = 126;

    private final GuiScreen parent;
    private View activeView = View.LIBRARY;
    private InspectorTab inspectorTab = InspectorTab.EXPORT;
    private RenderPreset selectedPreset = RenderPreset.INSTANT_CLIP;

    private boolean showLeftMedia = true;
    private boolean showRightInspector = true;
    private boolean listMode;
    private String searchQuery = "";
    private boolean searchFocused;
    private int sortMode; // 0 = Newest, 1 = Name, 2 = Size
    private final Set<String> favorites = new HashSet<String>();
    private final Map<String, String> customTitles = new HashMap<String, String>();
    private String renamingFileName;
    private String renameBuffer = "";

    private boolean hideChrome;

    @Override public boolean coversWorld() { return activeView == View.EDITOR && hideChrome; }
    private boolean scrubbing;
    private boolean dragFpsSlider;
    private boolean dragReplaySlider;
    private int sliderBarX;
    private int sliderBarW;
    private float timelineZoom = 1.0F;
    private long timelineScrollMs;
    private int libraryScroll;
    private boolean ffmpegChecked;
    private volatile String encoderSummary = "Probing...";

    private String editMessage;
    private String selectedClipId;
    private String trimmingClipId;
    private boolean trimLeftEdge;
    private boolean exportSelectedOnly = true;
    private TimelineProject timeline = new TimelineProject("Studio Project");
    private final FreeCamController freeCam = new FreeCamController();
    private final StudioAutoClipPanel autoClipPanel = new StudioAutoClipPanel();
    private final StudioBlurPanel blurPanel = new StudioBlurPanel();
    private int exportTracks = 1;
    private int blendFrames = 1;
    private String nextDesktop = dev.aether.fabric.studio.audio.RecordingAudio.defaultOutput(), nextMic;
    private volatile java.util.List<String> inputs;

    private void scanInputs() {
        java.util.concurrent.CompletableFuture.supplyAsync(
                dev.aether.fabric.studio.audio.AudioTrackManager::listCaptureDevices,
                dev.aether.fabric.util.AetherExecutors.io())
                .thenAccept(names -> inputs = names);
    }

    private String nextInput(String current, String other, boolean output) {
        if (output && current == null)
            return dev.aether.fabric.studio.audio.RecordingAudio.GAME;
        java.util.List<String> names = inputs;
        if (names == null) return null;
        int start = (current == null || dev.aether.fabric.studio.audio.RecordingAudio.GAME.equals(current))
            ? 0 : names.indexOf(current) + 1;
        for (int i = Math.max(0, start); i < names.size(); i++)
            if (!names.get(i).equals(other)) return names.get(i);
        return null;
    }

    private final CanvasTexture surface = new CanvasTexture();
    private BufferedImage canvasImage;
    private int chromeTex = -1;
    private int drawnHash = -1;
    private int drawnHeader;
    private final HoverZones headerZones = new HoverZones();
    private final HoverZones bodyZones = new HoverZones();
    private HoverZones zones = headerZones;
    private final java.util.Set<File> checked = new java.util.LinkedHashSet<>();
    private boolean confirmDelete;
    private int mediaFilter;
    private long hoverSince;
    private File hoveredRecording;
    private final RecordingIndex recordings = new RecordingIndex();
    private final java.util.Map<Long,String> events = new java.util.TreeMap<>();
    private String movingClip;
    private long dragOffset;
    private boolean dragging;

    private int thumbX,thumbY,thumbW,thumbH,thumbTexture,thumbIndex=-1;
    private BufferedImage thumbFrame;
    private File thumbSource;
    private final int[] lanes={0,1,2};
    private int movingLane=-1;

    private void hover(File file,int x,int y,int w,int h) {
        if(!file.equals(hoveredRecording)) {
            hoveredRecording=file;
            thumbSource=recordings.source(file);
            hoverSince=System.currentTimeMillis();
            thumbIndex=-1;
        }
        thumbX=x; thumbY=y; thumbW=w; thumbH=h;
    }

    private void drawHover() {
        long age=System.currentTimeMillis()-hoverSince;
        if(Appearance.current.duration==0 || hoveredRecording==null || age<350 || thumbY<TOP_H+58 || thumbY+thumbH>H-18
                || !inBox(hoverX,hoverY,thumbX,thumbY,thumbW,thumbH)) return;
        int index=(int)((age-350)/200);
        if(thumbIndex!=index) {
            thumbIndex=index;
            BufferedImage frame=StudioMedia.image(mc.mcDataDir,thumbSource,false,index);
            if(frame==null) {thumbFrame=null;return;}
            if(frame!=thumbFrame){
                if(thumbTexture==0) thumbTexture=MenuArt.upload(frame);
                else TextureUtil.uploadTextureImageSub(thumbTexture,frame,0,0,true,false);
                thumbFrame=frame;
            }
        }
        if(thumbFrame!=null) MenuArt.blit(thumbTexture,Math.round(left+thumbX*scale),Math.round(top+thumbY*scale),
            Math.round(thumbW*scale),Math.round(thumbH*scale));
    }

    private void choose(File file, boolean remove) {
        confirmDelete=false;
        if(remove) {
            checked.clear();
            checked.add(file);
            confirmDelete=true;
        } else if(isCtrlKeyDown() || !checked.isEmpty()) {
            if(!checked.add(file)) checked.remove(file);
        } else openClipInEditor(file);
        dirty();
    }

    private DynamicTexture videoTexture;
    private int videoTexW;
    private int videoTexH;
    private File uploadedFile;
    private int uploadedFrameIdx = -1;

    private float scale = 1.0F;
    private float left;
    private float top;
    private int hoverX = -1;
    private int hoverY = -1;

    // Viewport bounds in logical [0..W, 0..H] space (used to draw live video behind/inside cutout)
    private int vpX, vpY, vpW, vpH;

    public GuiAetherStudio(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        if (!ffmpegChecked) {
            ffmpegChecked = true;
            File gd = this.mc != null ? this.mc.mcDataDir : null;
            dev.aether.fabric.util.AetherExecutors.io().execute(() -> {
                try {
                    String ffmpeg = StudioExporter.findFfmpeg(gd);
                    encoderSummary = ffmpeg != null ? EncoderRegistry.preferredH264(ffmpeg).label : "PNG Sequence";
                } catch (RuntimeException e) {
                    encoderSummary = "Probe unavailable";
                }
            });
        }
        dirty();
    }

    @Override
    public void onGuiClosed() {
        ReplayPlayer.instance().stopAudioPreview();
        ReplayPlayer.instance().previewTimeline(null);
        Keyboard.enableRepeatEvents(false);
        if(thumbTexture!=0) TextureUtil.deleteTexture(thumbTexture);
        thumbTexture=0;
        hoveredRecording=null;
        thumbFrame=null;
        if (chromeTex >= 0) {
            TextureUtil.deleteTexture(chromeTex);
            chromeTex = -1;
            surface.reset();
        }
        if (videoTexture != null) {
            videoTexture.deleteGlTexture();
            videoTexture = null;
        }
        uploadedFile = null;
        uploadedFrameIdx = -1;
    }

    private void dirty() {
        drawnHash = -1;
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        ReplayPlayer.instance().tick();
        scale = Math.min(width * 0.80F / W, height * 0.80F / H);
        left = (width - W * scale) / 2F;
        top = (height - H * scale) / 2F;
        hoverX = (int) ((mouseX - left) / scale);
        hoverY = (int) ((mouseY - top) / scale);

        if (activeView == View.EDITOR && hideChrome) {
            Gui.drawRect(0, 0, width, height, 0xFF0A0C10);
            drawVideoAt(ReplayPlayer.instance(), 16, 16, width - 32, height - 32);
            return;
        }

        Gui.drawRect(0, 0, width, height, mc != null && mc.theWorld != null ? 0x55000000 : 0xFF0A0C10);

        int state = stateHash();
        boolean full = chromeTex < 0 || state != drawnHash || bodyZones.changed(hoverX, hoverY);
        int header = headerState();
        if (full || header != drawnHeader || headerZones.changed(hoverX, hoverY)) {
            drawChromeImage(!full);
            drawnHash = state;
            drawnHeader = header;
        }

        if (activeView == View.EDITOR && vpW > 0 && vpH > 0) {
            int sx = Math.round(left + vpX * scale);
            int sy = Math.round(top + vpY * scale);
            int sw = Math.round(vpW * scale);
            int sh = Math.round(vpH * scale);
            Gui.drawRect(sx, sy, sx + sw, sy + sh, 0xFF090B0E);
            drawVideoAt(ReplayPlayer.instance(), sx + 4, sy + 4, sw - 8, sh - 8);
        }

        GlStateManager.enableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
        GlStateManager.disableAlpha();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.bindTexture(chromeTex);
        Gui.drawModalRectWithCustomSizedTexture(Math.round(left), Math.round(top), 0, 0,
            Math.round(W * scale), Math.round(H * scale), W * scale, H * scale);

        if(activeView==View.LIBRARY) drawHover();
        // Dynamic overlay layer (playhead + live REC dot) so playback never re-uploads 9.5 MiB chromeTex!
        if (activeView == View.EDITOR) {
            ReplayPlayer p = ReplayPlayer.instance();
            long dur = Math.max(1000L, p.durationMs());
            int trackX = 14 + 72;
            int trackW = W - 28 - 72;
            int pxLogical = msToTrackX(p.playheadMs(), trackX, trackW, dur);
            if (pxLogical >= trackX && pxLogical <= trackX + trackW) {
                int px = Math.round(left + pxLogical * scale);
                int ry1 = Math.round(top + (H - TIMELINE_H + 36) * scale);
                int ry2 = Math.round(top + (H - TIMELINE_H + 36 + 16 + 3 * 23 - 3) * scale);
                Gui.drawRect(px, ry1, px + Math.max(1, Math.round(1.5F * scale)), ry2, AetherTheme.current().accent);
            }
        }

        GlStateManager.enableAlpha();
        GlStateManager.disableBlend();
    }

    private int stateHash() {
        int h = 17 + (activeView==View.EDITOR?StudioMedia.version():0) + Appearance.revision;
        if ((activeView == View.LIBRARY || activeView == View.EDITOR && showLeftMedia)
                && recordings.poll(mc.mcDataDir, checked)) {
            hoveredRecording = null;
            dirty();
        }
        h = 31 * h + activeView.ordinal();
        h = 31 * h + inspectorTab.ordinal();
        h = 31 * h + selectedPreset.ordinal();
        h = 31 * h + blendFrames;
        h = 31 * h + (showLeftMedia ? 1 : 0);
        h = 31 * h + (showRightInspector ? 1 : 0);
        h = 31 * h + (listMode ? 1 : 0);
        h = 31 * h + searchQuery.hashCode();
        h = 31 * h + (searchFocused ? 1 : 0);
        h = 31 * h + sortMode;
        h = 31 * h + libraryScroll;
        h = 31 * h + Float.floatToIntBits(timelineZoom);
        h = 31 * h + Long.hashCode(timelineScrollMs);
        h = 31 * h + (selectedClipId == null ? 0 : selectedClipId.hashCode());
        StudioArt.syncTheme();
        h = 31 * h + AetherTheme.current().ordinal();
        if (activeView == View.LIBRARY) h = 31 * h + StudioThumbs.version();
        ReplaySession capture = ReplaySession.instance();
        h = 31 * h + capture.state().ordinal();
        h = 31 * h + encoderSummary.hashCode();
        h = 31 * h + (manualReplayEnabled() ? 1 : 0);
        h = 31 * h + (inputs == null ? -1 : inputs.size());
        h = 31 * h + (ReplaySession.instance().isBuffering() ? 1 : 0);
        h = 31 * h + ReplaySession.instance().instantReplaySeconds();
        h = 31 * h + ReplaySession.instance().targetHeight();
        h = 31 * h + ReplaySession.instance().targetFps();
        h = 31 * h + (StudioExporter.instance().isExporting() ? 1 : 0);
        if (activeView == View.EDITOR) {
            h = 31 * h + (ReplayPlayer.instance().isPlaying() ? 1 : 0);
            h = 31 * h + ReplayPlayer.instance().keyframeCount();
            for (TimelineProject.Clip c : timeline.clips()) {
                h = 31 * h + c.id.hashCode() + (int) c.durationMs();
            }
        }
        if (activeView == View.QUEUE) {
            for (RenderQueueManager.Job j : RenderQueueManager.instance().jobs()) {
                h = 31 * h + j.status.ordinal() * 101 + Math.round(j.progress * 100);
            }
        }
        if (activeView == View.AUTOCLIP) {
            h = 31 * h + autoClipPanel.stateHash();
        } else if (activeView == View.BLUR) {
            h = 31 * h + blurPanel.stateHash(mc != null ? mc.mcDataDir : null);
        }
        h = 31 * h + (renamingFileName != null ? renamingFileName.hashCode() + renameBuffer.hashCode() : 0);
        // These two panels maintain their own hit regions.
        if ((activeView == View.AUTOCLIP || activeView == View.BLUR) && hoverY >= TOP_H)
            h = 31 * h + (hoverX / 16) * 31 + (hoverY / 16);
        return h;
    }

    private int headerState() {
        ReplaySession session = ReplaySession.instance();
        return session.isRecording() ? 31 * (int) session.elapsedSeconds() + session.audioStatus().hashCode() : 0;
    }

    private void drawChromeImage(boolean headerOnly) {
        if (canvasImage == null) {
            canvasImage = new BufferedImage(W * SS, H * SS, BufferedImage.TYPE_INT_ARGB);
        }
        Graphics2D g = canvasImage.createGraphics();
        if (headerOnly) g.setClip(0, 0, W * SS, TOP_H * SS);
        g.setComposite(AlphaComposite.Clear);
        g.fillRect(0, 0, W * SS, H * SS);
        g.setComposite(AlphaComposite.SrcOver);
        g.scale(SS, SS);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);

        // Main window body matching AetherModsScreen (#101216 @ 96%, 12px radius)
        fillRound(g, 0, 0, W - 1, H - 1, 12, C_BG);
        drawRound(g, 0.5F, 0.5F, W - 2, H - 2, 12, C_BORDER, 1.0F);

        // Header divider
        g.setColor(new Color(C_BORDER, true));
        g.drawLine(0, TOP_H, W - 1, TOP_H);

        zones = headerZones;
        zones.clear();
        drawTopNav(g);
        if (headerOnly) {
            g.dispose();
            chromeTex = surface.upload(chromeTex, canvasImage, TOP_H * SS);
            return;
        }
        zones = bodyZones;
        zones.clear();
        if (activeView == View.LIBRARY) {
            vpW = 0; vpH = 0;
            drawLibrary(g);
        } else if (activeView == View.EDITOR) {
            drawEditorChrome(g);
        } else if (activeView == View.AUTOCLIP) {
            vpW = 0; vpH = 0;
            autoClipPanel.draw(g, mc != null ? mc.mcDataDir : null, TOP_H, W, H, hoverX, hoverY);
        } else if (activeView == View.BLUR) {
            vpW = 0; vpH = 0;
            blurPanel.draw(g, mc != null ? mc.mcDataDir : null, TOP_H, W, H, hoverX, hoverY);
        } else {
            vpW = 0; vpH = 0;
            drawQueue(g);
        }

        g.dispose();
        chromeTex = surface.upload(chromeTex, canvasImage);
    }

    private void drawTopNav(Graphics2D g) {
        g.setFont(F_BRAND);
        g.setColor(new Color(C_TEXT, true));
        g.drawString("AETHER STUDIO", 20, 29);

        // View tabs (compact dynamic layout preventing any overlap)
        int tx = 166;
        drawNavTab(g, tx, 10, 58, 26, "Library", activeView == View.LIBRARY);
        drawNavTab(g, tx + 62, 10, 52, 26, "Editor", activeView == View.EDITOR);
        drawNavTab(g, tx + 118, 10, 68, 26, "AutoClip", activeView == View.AUTOCLIP);
        drawNavTab(g, tx + 190, 10, 48, 26, "Blur", activeView == View.BLUR);
        drawNavTab(g, tx + 242, 10, 94, 26, "Render Queue", activeView == View.QUEUE);

        // Right-aligned dynamic controls (never overlapping)
        int rx = W - 16;
        // Close icon
        rx -= 28;
        boolean closeHov = hitLogical(rx, 10, 26, 26);
        fillRound(g, rx, 10, 26, 26, 6, closeHov ? C_CARD_HOVER : C_CARD);
        drawRound(g, rx, 10, 26, 26, 6, closeHov ? C_ACCENT : C_BORDER, 1F);
        drawCloseIcon(g, rx + 13, 23, C_TEXT_SEC);

        rx -= 78;
        boolean expHov = hitLogical(rx, 10, 72, 26);
        pill(g, rx, 10, 72, 26, 6, "Exports", F_SMALL, expHov ? C_CARD_HOVER : C_CARD, C_BORDER, C_TEXT_SEC);

        ReplaySession session = ReplaySession.instance();
        rx -= 90;
        boolean rec = session.isRecording();
        pill(g, rx, 10, 84, 26, 6, session.state() == ReplaySession.LifecycleState.FINALIZING ? "Saving..." : rec ? "Stop Rec" : "Start Rec", F_TITLE,
            rec ? C_ERROR : C_ACCENT, rec ? C_ERROR : C_ACCENT, C_TEXT);

        boolean manualReplay = manualReplayEnabled();
        boolean buf = session.isBuffering();
        rx -= 86;
        boolean bufHov = hitLogical(rx, 10, 80, 26);
        pill(g, rx, 10, 80, 26, 6, manualReplay ? "Replay ON" : buf ? "AutoClip" : "Replay Off", F_SMALL,
            buf ? 0xFF1F3B2C : (bufHov ? C_CARD_HOVER : C_CARD),
            buf ? C_SUCCESS : C_BORDER,
            buf ? C_SUCCESS : C_TEXT_SEC);

        rx -= 74;
        boolean saveHov = hitLogical(rx, 10, 68, 26);
        boolean canSave = buf || rec;
        pill(g, rx, 10, 68, 26, 6, "Save " + session.instantReplaySeconds() + "s", F_SMALL,
            canSave ? (saveHov ? C_CARD_HOVER : C_CARD) : C_SIDEBAR,
            canSave ? (saveHov ? C_ACCENT : C_BORDER) : C_BORDER,
            canSave ? C_TEXT : C_TEXT_MUTED);

        // Status pill to the left of Save Clip
        String status = rec ? String.format("REC %ds", session.elapsedSeconds()) + session.audioStatus()
            : buf ? ("BUF " + session.instantReplaySeconds() + "s")
            : StudioExporter.instance().isExporting() ? "Exporting..." : encoderSummary;
        g.setFont(F_SMALL);
        FontMetrics fm = g.getFontMetrics();
        int sw = Math.min(136, fm.stringWidth(status) + 18);
        rx -= (sw + 8);
        if (rx > tx + 342) {
            pill(g, rx, 11, sw, 24, 12, ellipsize(fm, status, sw - 14), F_SMALL,
                C_SIDEBAR, C_BORDER, rec ? C_ERROR : (buf ? C_SUCCESS : C_TEXT_MUTED));
        }
    }

    private void drawNavTab(Graphics2D g, int x, int y, int w, int h, String label, boolean active) {
        boolean hov = hitLogical(x, y, w, h);
        int bg = active ? C_CARD_HOVER : (hov ? C_CARD : 0);
        int border = active ? C_ACCENT : (hov ? C_BORDER : 0);
        if (bg != 0) fillRound(g, x, y, w, h, 6, bg);
        if (border != 0) drawRound(g, x, y, w, h, 6, border, 1F);
        g.setFont(F_TITLE);
        FontMetrics fm = g.getFontMetrics();
        g.setColor(new Color(active ? C_TEXT : C_TEXT_SEC, true));
        g.drawString(label, x + (w - fm.stringWidth(label)) * 0.5F, y + (h + fm.getAscent() - fm.getDescent()) * 0.5F);
    }

    private void drawLibrary(Graphics2D g) {
        int barY = TOP_H + 14;
        // Search box
        int searchW = 240;
        fillRound(g, 20, barY, searchW, 30, 7, C_CARD);
        drawRound(g, 20, barY, searchW, 30, 7, searchFocused ? C_ACCENT : C_BORDER, 1F);
        g.setFont(F_BODY);
        g.setColor(new Color(searchQuery.isEmpty() ? C_TEXT_MUTED : C_TEXT, true));
        String sText = searchQuery.isEmpty() ? (searchFocused ? "|" : "Search recordings...") : searchQuery + (searchFocused ? "|" : "");
        g.drawString(sText, 30, barY + 19);

        String sortLabel = sortMode == 0 ? "Sort: Newest" : sortMode == 1 ? "Sort: Name" : "Sort: Size";
        boolean sortHov = hitLogical(270, barY, 96, 30);
        pill(g, 270, barY, 96, 30, 7, sortLabel, F_SMALL, sortHov ? C_CARD_HOVER : C_CARD, C_BORDER, C_TEXT_SEC);

        boolean viewHov = hitLogical(374, barY, 74, 30);
        pill(g, 374, barY, 74, 30, 7, listMode ? "View: List" : "View: Grid", F_SMALL,
            viewHov ? C_CARD_HOVER : C_CARD, C_BORDER, C_TEXT_SEC);

        List<File> files = filteredRecordings();
        g.setFont(F_SMALL);
        g.setColor(new Color(C_TEXT_MUTED, true));
        String filter=new String[]{"All media","Clips","100 MB+"}[mediaFilter];
        pill(g,456,barY,82,30,7,filter,F_SMALL,C_CARD,C_BORDER,C_TEXT);
        pill(g,546,barY,88,30,7,checked.isEmpty()?"Select all":"Clear",F_SMALL,C_CARD,C_BORDER,C_TEXT);
        if (!checked.isEmpty()) pill(g,642,barY,155,30,7,(confirmDelete?"Confirm delete ":"Delete ")+checked.size(),F_SMALL,C_CARD,C_ERROR,C_ERROR);
        long bytes = checked.isEmpty() ? recordings.totalBytes() : 0;
        for (File item : checked) bytes += recordings.bytes(item);
        String countText=String.format(Locale.ROOT,"%d %s   ·   %.1f MB",checked.isEmpty()?files.size():checked.size(),checked.isEmpty()?"files":"selected",bytes/1048576d);
        g.setFont(F_SMALL);
        g.setColor(new Color(C_TEXT_SEC,true));
        g.drawString(countText, W - 20 - g.getFontMetrics().stringWidth(countText), barY + 19);

        int gridY = barY + 44;
        int gridH = H - gridY - 18;
        libraryScroll=Math.min(libraryScroll,Math.max(0,(listMode?files.size()*56:((files.size()+3)/4)*188)-gridH));
        boolean overCard=false;
        int columns = listMode ? 1 : 4;
        int stride = listMode ? 56 : 188;
        int firstVisible = libraryScroll / stride * columns;
        int endVisible = Math.min(files.size(), ((libraryScroll + gridH + stride - 1) / stride) * columns);
        if (files.isEmpty()) {
            hoveredRecording=null;
            g.setFont(F_HEADING);
            g.setColor(new Color(C_TEXT_SEC, true));
            String msg = recordings.loading() ? "Loading recordings…" : "No recordings found";
            g.drawString(msg, (W - g.getFontMetrics().stringWidth(msg)) * 0.5F, gridY + gridH * 0.45F);
            g.setFont(F_BODY);
            g.setColor(new Color(C_TEXT_MUTED, true));
            String sub = "Press Start Rec in-world to capture 1080p/1440p/4K gameplay";
            g.drawString(sub, (W - g.getFontMetrics().stringWidth(sub)) * 0.5F, gridY + gridH * 0.45F + 22);
            return;
        }

        File gameDir = this.mc != null ? this.mc.mcDataDir : null;
        File loaded = ReplayPlayer.instance().loadedFile();

        g.setClip(16, gridY, W - 32, gridH);
        if (listMode) {
            int rowH = 48;
            for (int i = firstVisible; i < endVisible; i++) {
                int ry = gridY + i * (rowH + 8) - libraryScroll;
                if (ry + rowH < gridY || ry > gridY + gridH) continue;
                File f = files.get(i);
                boolean sel = checked.contains(f) || (checked.isEmpty() && f.equals(loaded));
                boolean hov = hitLogical(20, ry, W - 40, rowH);
                fillRound(g, 20, ry, W - 40, rowH, 8, (sel || hov) ? C_CARD_HOVER : C_CARD);
                drawRound(g, 20, ry, W - 40, rowH, 8, sel ? C_ACCENT : C_BORDER, 1F);
                hov &= hoverY>=gridY && hoverY<gridY+gridH;
                BufferedImage thumb = recordings.source(f) == null ? null : StudioThumbs.get(gameDir, f);
                overCard |= hov && thumb != null;
                if (thumb != null) {
                    if(hov) hover(f,28,ry+6,64,36);
                    g.setClip(new RoundRectangle2D.Float(28, ry + 6, 64, 36, 8, 8));
                    g.drawImage(thumb, 28, ry + 6, 64, 36, null);
                    g.setClip(16, gridY, W - 32, gridH);
                } else {
                    fillRound(g, 28, ry + 6, 64, 36, 4, C_SIDEBAR);
                }
                drawCardMeta(g, f, 104, ry + 18, W - 210, true);
                boolean delHov = hitLogical(W - 86, ry + 12, 56, 24);
                pill(g, W - 86, ry + 12, 56, 24, 5, "Delete", F_TINY,
                    delHov ? C_ERROR : C_SIDEBAR, delHov ? C_ERROR : C_BORDER, delHov ? C_TEXT : C_TEXT_SEC);
            }
        } else {
            int cols = 4;
            int gap = 12;
            int cardW = (W - 40 - gap * (cols - 1)) / cols;
            int cardH = 176;
            for (int i = firstVisible; i < endVisible; i++) {
                int col = i % cols;
                int row = i / cols;
                int cx = 20 + col * (cardW + gap);
                int cy = gridY + row * (cardH + gap) - libraryScroll;
                if (cy + cardH < gridY || cy > gridY + gridH) continue;

                File f = files.get(i);
                boolean sel = checked.contains(f) || (checked.isEmpty() && f.equals(loaded));
                boolean hov = hitLogical(cx, cy, cardW, cardH);
                fillRound(g, cx, cy, cardW, cardH, 10, (sel || hov) ? C_CARD_HOVER : C_CARD);
                drawRound(g, cx, cy, cardW, cardH, 10, sel ? C_ACCENT : C_BORDER, 1F);

                int thW = cardW - 16;
                int thH = Math.round(thW * 9.0F / 16.0F);
                int tx = cx + 8;
                int ty = cy + 8;
                hov &= hoverY>=gridY && hoverY<gridY+gridH;
                BufferedImage thumb = recordings.source(f) == null ? null : StudioThumbs.get(gameDir, f);
                overCard |= hov && thumb != null;
                if (thumb != null) {
                    if(hov) hover(f,tx,ty,thW,thH);
                    g.setClip(new RoundRectangle2D.Float(tx, ty, thW, thH, 10, 10));
                    g.drawImage(thumb, tx, ty, thW, thH, null);
                    g.setClip(16, gridY, W - 32, gridH);
                } else {
                    fillRound(g, tx, ty, thW, thH, 6, C_SIDEBAR);
                    g.setFont(F_TINY);
                    g.setColor(new Color(C_TEXT_MUTED, true));
                    g.drawString(recordings.source(f) == null ? "Camera path" : "Preview unavailable", tx + 10, ty + thH / 2 + 4);
                }
                drawCardMeta(g, f, cx + 10, ty + thH + 18, cardW - 42, false);
                int dx = cx + cardW - 26;
                int dy = ty + thH + 8;
                boolean delHov = hitLogical(dx, dy, 18, 18);
                fillRound(g, dx, dy, 18, 18, 4, delHov ? C_ERROR : C_SIDEBAR);
                drawRound(g, dx, dy, 18, 18, 4, delHov ? C_ERROR : C_BORDER, 1F);
                drawCloseIcon(g, dx + 9, dy + 9, delHov ? C_TEXT : C_TEXT_MUTED);
            }
        }
        if(!overCard) hoveredRecording=null;
        g.setClip(null);
    }

    private void drawCardMeta(Graphics2D g, File f, int x, int y, int maxW, boolean singleRow) {
        String rawTitle = customTitles.containsKey(f.getName()) ? customTitles.get(f.getName())
            : f.getName().replace("replay-", "").replace(".aetherrec", "");
        if (f.getName().equals(renamingFileName)) rawTitle = renameBuffer + "|";
        boolean fav = favorites.contains(f.getName());
        g.setFont(F_TITLE);
        g.setColor(new Color(C_TEXT, true));
        g.drawString(ellipsize(g.getFontMetrics(), (fav ? "\u2605 " : "") + rawTitle, maxW), x, y);

        File source = recordings.source(f);
        boolean hasVid = source != null;
        boolean hasMp4 = hasVid && source.getName().endsWith(".mp4");
        long kb = Math.max(1L, recordings.bytes(f) / 1024L);
        String sizeStr = kb >= 1024L ? String.format(Locale.ROOT, "%.1f MB", kb / 1024.0D) : (kb + " KB");
        String type = hasMp4 ? "MP4" : hasVid ? "VIDEO" : "PATH";
        g.setFont(F_TINY);
        g.setColor(new Color(hasVid ? C_SUCCESS : C_TEXT_MUTED, true));
        g.drawString(type + "  \u2022  " + sizeStr, x, singleRow ? y + 14 : y + 15);
    }

    private void drawEditorChrome(Graphics2D g) {
        int bodyT = TOP_H + 1;
        int bodyB = H - TIMELINE_H;
        int leftW = showLeftMedia ? 190 : 28;
        int rightW = showRightInspector ? 228 : 28;

        // Left media panel
        g.setColor(new Color(C_SIDEBAR, true));
        g.fillRect(1, bodyT, leftW, bodyB - bodyT);
        g.setColor(new Color(C_BORDER, true));
        g.drawLine(leftW, bodyT, leftW, bodyB);
        if (showLeftMedia) {
            g.setFont(F_TINY);
            g.setColor(new Color(C_TEXT_MUTED, true));
            g.drawString("MEDIA LIBRARY", 12, bodyT + 18);
            pill(g, leftW - 26, bodyT + 7, 18, 18, 4, "<", F_TINY, C_CARD, C_BORDER, C_TEXT_SEC);

            List<File> files = filteredRecordings();
            File loaded = ReplayPlayer.instance().loadedFile();
            for (int i = 0; i < Math.min(files.size(), 9); i++) {
                File f = files.get(i);
                int ry = bodyT + 30 + i * 42;
                boolean sel = f.equals(loaded);
                boolean hov = hitLogical(10, ry, leftW - 20, 36);
                fillRound(g, 10, ry, leftW - 20, 36, 6, (sel || hov) ? C_CARD_HOVER : C_CARD);
                drawRound(g, 10, ry, leftW - 20, 36, 6, sel ? C_ACCENT : C_BORDER, 1F);
                g.setFont(F_SMALL);
                g.setColor(new Color(sel ? C_TEXT : C_TEXT_SEC, true));
                String name = f.getName().replace("replay-", "").replace(".aetherrec", "");
                g.drawString(ellipsize(g.getFontMetrics(), name, leftW - 36), 18, ry + 15);
                File source = recordings.source(f);
                String meta = (source != null && source.getName().endsWith(".mp4")) ? "MP4" : "REPLAY";
                g.setFont(F_TINY);
                g.setColor(new Color(C_TEXT_MUTED, true));
                g.drawString(meta, 18, ry + 28);
            }
        } else {
            pill(g, 5, bodyT + 7, 18, 18, 4, ">", F_TINY, C_CARD, C_BORDER, C_TEXT_SEC);
        }

        // Right contextual inspector
        int inspX = W - rightW;
        g.setColor(new Color(C_SIDEBAR, true));
        g.fillRect(inspX, bodyT, rightW - 1, bodyB - bodyT);
        g.setColor(new Color(C_BORDER, true));
        g.drawLine(inspX, bodyT, inspX, bodyB);
        if (showRightInspector) {
            pill(g, inspX + 8, bodyT + 7, 18, 18, 4, ">", F_TINY, C_CARD, C_BORDER, C_TEXT_SEC);
            drawInspectorTabs(g, inspX + 32, bodyT + 7, rightW - 42);
            drawInspectorBody(g, inspX + 12, bodyT + 38, rightW - 24);
        } else {
            pill(g, inspX + 5, bodyT + 7, 18, 18, 4, "<", F_TINY, C_CARD, C_BORDER, C_TEXT_SEC);
        }

        // Transparent viewport cutout so live videoTexture renders crisply inside!
        vpX = leftW + 1;
        vpY = bodyT;
        vpW = inspX - vpX;
        vpH = bodyB - vpY;
        g.setComposite(AlphaComposite.Clear);
        g.fillRect(vpX, vpY, vpW, vpH);
        g.setComposite(AlphaComposite.SrcOver);

        // Bottom multitrack timeline
        g.setColor(new Color(C_SIDEBAR, true));
        g.fillRect(1, bodyB, W - 2, TIMELINE_H - 1);
        g.setColor(new Color(C_BORDER, true));
        g.drawLine(0, bodyB, W - 1, bodyB);
        drawRealTimeline(g, bodyB);
    }

    private void drawInspectorTabs(Graphics2D g, int x, int y, int w) {
        int tw = (w - 9) / 4;
        String[] labels = { "Cam", "Cast", "Audio", "Export" };
        InspectorTab[] tabs = InspectorTab.values();
        for (int i = 0; i < 4; i++) {
            boolean act = inspectorTab == tabs[i];
            pill(g, x + i * (tw + 3), y, tw, 20, 5, labels[i], F_TINY,
                act ? C_ACCENT : C_CARD, act ? C_ACCENT : C_BORDER, act ? C_TEXT : C_TEXT_SEC);
        }
    }

    private void drawInspectorBody(Graphics2D g, int x, int y, int w) {
        ReplayPlayer player = ReplayPlayer.instance();
        if (inspectorTab == InspectorTab.CAMERA) {
            inspectorRow(g, x, y, w, "Camera Mode", freeCam.mode().name().replace('_', ' '));
            inspectorRow(g, x, y + 34, w, "Curve", player.curve().name());
            pill(g, x, y + 72, w, 26, 6, "+ Add Keyframe", F_SMALL, C_CARD, C_BORDER, C_TEXT);
            pill(g, x, y + 104, w, 26, 6, "Clear Keyframes (" + player.keyframes().size() + ")", F_SMALL, C_CARD, C_BORDER, C_TEXT_SEC);
        } else if (inspectorTab == InspectorTab.CAST) {
            CastProfile cp = DeterministicReplayEngine.instance().castProfile();
            inspectorRow(g, x, y, w, "HUD Visibility", cp.hudPreset.name());
            inspectorRow(g, x, y + 34, w, "Weather", cp.weatherOverride.name());
            inspectorRow(g, x, y + 68, w, "Hide Mobs", cp.hideMobs ? "Enabled" : "Disabled");
            inspectorRow(g, x, y + 102, w, "9:16 Safe Zone", cp.verticalSafeArea9x16 ? "Shown" : "Hidden");
        } else if (inspectorTab == InspectorTab.AUDIO) {
            for (int track = 0; track < 3; track++) {
                inspectorRow(g, x, y + track * 34, w, "MP4 Track " + (track + 1),
                        (exportTracks & (1 << track)) != 0 ? "Export" : "Off");
            }
            g.setFont(F_TINY);
            g.setColor(new Color(C_TEXT_SEC, true));
            g.drawString("Only existing tracks are exported.", x + 4, y + 122);
            g.drawString("Next manual recording", x + 4, y + 150);
            inspectorRow(g, x, y + 160, w, "Output", nextDesktop == null ? "Off" : nextDesktop);
            inspectorRow(g, x, y + 194, w, "Microphone", nextMic == null ? "Off" : nextMic);
            g.setColor(new Color(C_TEXT_SEC, true));
            g.setFont(F_TINY);
            g.drawString(dev.aether.fabric.studio.audio.RecordingAudio.GAME.equals(nextDesktop)
                    ? (System.getProperty("os.name","").toLowerCase(Locale.ROOT).contains("win")
                        ? "Captures game audio via WASAPI." : "Captures game audio via Pulse.")
                    : inputs == null ? "Scanning inputs..." : inputs.isEmpty()
                    ? "No capture inputs found" : "Select output or monitor audio.", x + 4, y + 240);
            g.drawString("Right-click a row to turn it off.", x + 4, y + 256);
            String device = hitLogical(x,y+160,w,28) ? nextDesktop
                    : hitLogical(x,y+194,w,28) ? nextMic : null;
            if (device != null) {
                int cut = device.length();
                while (cut > 1 && g.getFontMetrics().stringWidth(device.substring(0,cut)) > w - 8) cut--;
                g.drawString(device.substring(0,cut), x + 4, y + 278);
                if (cut < device.length())
                    g.drawString(ellipsize(g.getFontMetrics(),device.substring(cut),w-8),x+4,y+292);
            }
        } else {
            ReplaySession session = ReplaySession.instance();
            inspectorRow(g, x, y, w, "Preset", selectedPreset.label);
            inspectorRow(g, x, y + 34, w, "Resolution", session.resolutionLabel());
            inspectorSliderRow(g, x, y + 68, w, "Frame Rate", session.targetFps() + " FPS",
                (session.targetFps() - 15.0F) / (240.0F - 15.0F));
            inspectorSliderRow(g, x, y + 108, w, "Replay Clip", session.instantReplaySeconds() + "s",
                (session.instantReplaySeconds() - 15.0F) / (300.0F - 15.0F));
            inspectorRow(g, x, y + 148, w, "Encoder", encoderSummary);
            inspectorRow(g, x, y + 184, w, "Frame Blend", blendFrames == 1 ? "Off" : blendFrames + " frames");
            TimelineProject.Clip sel = selectedVideoClip();
            boolean hasSplitSel = sel != null && timeline.clips().size() > 1;
            int btnY = y + 220;
            if (hasSplitSel) {
                String scopeLabel = exportSelectedOnly
                    ? String.format(Locale.ROOT, "Selected (%.1fs)", sel.durationMs() / 1000.0D)
                    : "Full Timeline";
                inspectorRow(g, x, y + 220, w, "Export Scope", scopeLabel);
                btnY = y + 256;
            }
            boolean exp = StudioExporter.instance().isExporting();
            String expLabel = exp ? "Stop Export"
                : (hasSplitSel && exportSelectedOnly
                    ? String.format(Locale.ROOT, "Export Clip (%.1fs)", sel.durationMs() / 1000.0D)
                    : "Export MP4");
            pill(g, x, btnY, w, 28, 7, expLabel, F_TITLE,
                exp ? C_ERROR : C_ACCENT, exp ? C_ERROR : C_ACCENT, C_TEXT);
            if (ReplayPlayer.instance().loadedFile() != null) {
                boolean bhov = hitLogical(x, btnY + 34, w, 26);
                pill(g, x, btnY + 34, w, 26, 7, "Open in Tekno's Blur", F_SMALL,
                    bhov ? C_CARD_HOVER : C_CARD, bhov ? C_ACCENT : C_BORDER, C_TEXT_SEC);
            }
        }
    }

    private void inspectorSliderRow(Graphics2D g, int x, int y, int w, String label, String value, float norm) {
        boolean hov = hitLogical(x, y, w, 34);
        fillRound(g, x, y, w, 34, 6, hov ? C_CARD_HOVER : C_CARD);
        drawRound(g, x, y, w, 34, 6, C_BORDER, 1F);
        g.setFont(F_TINY);
        g.setColor(new Color(C_TEXT_MUTED, true));
        g.drawString(label, x + 8, y + 15);
        g.setFont(F_SMALL);
        g.setColor(new Color(C_TEXT, true));
        String v = ellipsize(g.getFontMetrics(), value, w / 2);
        g.drawString(v, x + w - 8 - g.getFontMetrics().stringWidth(v), y + 15);
        int barX = x + 8;
        int barY = y + 23;
        int barW = w - 16;
        float clamped = Math.max(0F, Math.min(1F, norm));
        fillRound(g, barX, barY, barW, 4, 2, C_BORDER);
        int fillW = Math.max(4, Math.round(barW * clamped));
        fillRound(g, barX, barY, fillW, 4, 2, C_ACCENT);
        int knobX = barX + Math.round((barW - 8) * clamped);
        fillRound(g, knobX, barY - 2, 8, 8, 4, C_TEXT);
    }

    private void inspectorRow(Graphics2D g, int x, int y, int w, String label, String value) {
        boolean hov = hitLogical(x, y, w, 28);
        fillRound(g, x, y, w, 28, 6, hov ? C_CARD_HOVER : C_CARD);
        drawRound(g, x, y, w, 28, 6, C_BORDER, 1F);
        g.setFont(F_TINY);
        g.setColor(new Color(C_TEXT_MUTED, true));
        g.drawString(label, x + 8, y + 18);
        g.setFont(F_SMALL);
        g.setColor(new Color(C_TEXT, true));
        String v = ellipsize(g.getFontMetrics(), value, w / 2);
        g.drawString(v, x + w - 8 - g.getFontMetrics().stringWidth(v), y + 18);
    }

    private void drawRealTimeline(Graphics2D g, int topY) {
        ReplayPlayer player = ReplayPlayer.instance();
        long dur = Math.max(1000L, player.durationMs());

        // Transport bar
        int ty = topY + 8;
        int bx = 14;
        pill(g, bx, ty, 52, 22, 6, player.isPlaying() ? "Pause" : "Play", F_SMALL, C_ACCENT, C_ACCENT, C_TEXT); bx += 58;
        pill(g, bx, ty, 38, 22, 6, "-1 fr", F_TINY, C_CARD, C_BORDER, C_TEXT_SEC); bx += 44;
        pill(g, bx, ty, 38, 22, 6, "+1 fr", F_TINY, C_CARD, C_BORDER, C_TEXT_SEC); bx += 44;
        pill(g, bx, ty, 44, 22, 6, String.format(Locale.ROOT, "%.2gx", player.speed()), F_TINY, C_CARD, C_BORDER, C_TEXT_SEC); bx += 50;
        pill(g, bx, ty, 42, 22, 6, "Split", F_TINY, C_CARD, C_BORDER, C_TEXT_SEC); bx += 48;
        pill(g, bx, ty, 42, 22, 6, "Delete", F_TINY, C_CARD, C_BORDER, C_TEXT_SEC); bx += 48;
        pill(g, bx, ty, 40, 22, 6, "Undo", F_TINY, C_CARD, C_BORDER, C_TEXT_SEC); bx += 46;
        pill(g, bx, ty, 40, 22, 6, "Redo", F_TINY, C_CARD, C_BORDER, C_TEXT_SEC); bx += 46;
        pill(g, bx, ty, 48, 22, 6, timeline.isSnapEnabled() ? "Snap: On" : "Snap: Off", F_TINY, C_CARD, C_BORDER, C_TEXT_SEC); bx += 54;
        pill(g, bx, ty, 20, 22, 6, "-", F_TINY, C_CARD, C_BORDER, C_TEXT_SEC); bx += 23;
        pill(g, bx, ty, 32, 22, 6, String.format(Locale.ROOT, "%.1fx", timelineZoom), F_TINY, C_CARD, C_BORDER, C_TEXT_SEC); bx += 35;
        pill(g, bx, ty, 20, 22, 6, "+", F_TINY, C_CARD, C_BORDER, C_TEXT_SEC);

        String tc = String.format(Locale.ROOT, "%02d:%04.1f / %02d:%04.1f",
            (int) (player.playheadMs() / 60000L), (player.playheadMs() % 60000L) / 1000.0D,
            (int) (dur / 60000L), (dur % 60000L) / 1000.0D);
        g.setFont(F_SMALL);
        g.setColor(new Color(C_TEXT_SEC, true));
        int tcW = g.getFontMetrics().stringWidth(tc);
        g.drawString(tc, W - 18 - tcW, ty + 15);
        TimelineProject.Clip range=selectedVideoClip();
        long length=range!=null && exportSelectedOnly ? range.durationMs() : timeline.totalDurationMs();
        double bitrate=ReplaySession.instance().targetHeight()>=1440 ? 18 : 9;
        String estimate=String.format(Locale.ROOT,"~%.1f MB at %.0f Mbps",length*bitrate/8000d,bitrate);

        // Track labels + Ruler + Lanes
        long visDur = visibleDurationMs(dur);
        long scrollMs = clampedTimelineScroll(dur);
        int labelW = 72;
        int trackX = 14 + labelW;
        int trackW = W - 28 - labelW;
        int rulerY = topY + 36;
        g.setColor(new Color(C_CARD, true));
        g.fillRect(trackX, rulerY, trackW, 14);
        g.setFont(F_TINY);
        int ticks = 8;
        for (int i = 0; i <= ticks; i++) {
            int tx = trackX + (trackW * i) / ticks;
            g.setColor(new Color(C_BORDER, true));
            g.drawLine(tx, rulerY + 8, tx, rulerY + 14);
            g.setColor(new Color(C_TEXT_MUTED, true));
            long tickMs = scrollMs + Math.round((visDur * i) / (double) ticks);
            String lbl = String.format(Locale.ROOT, "%.1fs", tickMs / 1000.0D);
            if (i < ticks) g.drawString(lbl, tx + 3, rulerY + 10);
        }

        String[] trackNames = { "VIDEO", "CAMERA", "AUDIO" };
        int laneY = rulerY + 16;
        int laneH = 20;
        for (int t = 0; t < 3; t++) {
            int ly = laneY + lanes[t] * (laneH + 3);
            fillRound(g, 14, ly, labelW - 6, laneH, 4, C_CARD);
            g.setFont(F_TINY);
            g.setColor(new Color(C_TEXT_MUTED, true));
            g.drawString("⋮  "+trackNames[t], 18, ly + 14);
            fillRound(g, trackX, ly, trackW, laneH, 4, 0xFF121419);
        }

        java.awt.Shape prevClip = g.getClip();
        g.setClip(trackX, rulerY, trackW, 90);
        int firstLane=laneY;
        laneY+=lanes[0]*23;
        // Video clip blocks + draggable trim handles
        boolean multiClip = timeline.clips().size() > 1;
        for (TimelineProject.Clip c : timeline.clips()) {
            if (c.track != TimelineProject.TrackType.VIDEO) continue;
            int rawLeft = msToTrackX(c.inMs, trackX, trackW, dur);
            int rawRight = msToTrackX(c.outMs, trackX, trackW, dur);
            int cx = rawLeft + (multiClip ? 1 : 0);
            int cw = Math.max(10, (rawRight - rawLeft) - (multiClip ? 2 : 0));
            boolean isSel = c.id.equals(selectedClipId);
            fillRound(g, cx, laneY + 1, cw, laneH - 2, 4, isSel ? 0xFF2F4B75 : 0xFF24344D);
            drawRound(g, cx, laneY + 1, cw, laneH - 2, 4, isSel ? 0xFFFFFFFF : C_ACCENT, isSel ? 1.5F : 1F);
            if (cw >= 34) {
                g.setColor(new Color(C_TEXT, true));
                String clipLbl = (c.speed != 1.0F && cw >= 64)
                    ? String.format(Locale.ROOT, "%.1fs %.2gx", c.durationMs() / 1000.0D, c.speed)
                    : String.format(Locale.ROOT, "%.1fs", c.durationMs() / 1000.0D);
                g.drawString(clipLbl, cx + 6, laneY + 14);
            }
            // Left/Right draggable trim handles
            g.setColor(new Color(isSel ? 0xFFFFFFFF : C_TEXT, true));
            g.fillRect(cx + 2, laneY + 3, 3, laneH - 6);
            g.fillRect(cx + cw - 5, laneY + 3, 3, laneH - 6);
        }

        if(player.loadedFile()!=null) {
            BufferedImage wave=StudioMedia.image(mc.mcDataDir,ReplaySession.mp4FileFor(player.loadedFile()),true,0);
            if(wave!=null){
                int from=(int)(wave.getWidth()*scrollMs/dur);
                int to=(int)(wave.getWidth()*(scrollMs+visDur)/dur);
                int ay=firstLane+lanes[2]*23;
                g.drawImage(wave,trackX,ay,trackX+trackW,ay+laneH,from,0,Math.max(from+1,to),20,null);
            }
        }
        // Camera keyframes
        int camY = firstLane + lanes[1]*23;
        for (CameraPathMath.Keyframe k : player.keyframes()) {
            int kx = msToTrackX(k.timeMs, trackX, trackW, dur);
            g.setColor(new Color(C_SUCCESS, true));
            g.fillPolygon(new int[]{ kx, kx + 4, kx, kx - 4 }, new int[]{ camY + 5, camY + 10, camY + 15, camY + 10 }, 4);
        }

        // Markers
        g.setColor(new Color(C_SUCCESS, true));
        for (long marker : timeline.markers()) {
            int x = msToTrackX(marker, trackX, trackW, dur);
            g.fillRect(x - 1, rulerY, 3, 14);
            if(events.containsKey(marker)){
                g.setFont(F_TINY);
                g.drawString(events.get(marker),x+3,rulerY+11);
            }
        }
        g.setClip(prevClip);
        g.setFont(F_TINY);
        String hint = editMessage != null ? editMessage : estimate+"    ·    Drag labels to reorder";
        g.drawString(ellipsize(g.getFontMetrics(), hint, Math.max(80, W - 30 - tcW - 588)), 586, ty + 15);
    }

    private void drawQueue(Graphics2D g) {
        int y = TOP_H + 18;
        g.setFont(F_HEADING);
        g.setColor(new Color(C_TEXT, true));
        g.drawString("Render Queue", 22, y + 14);
        List<RenderQueueManager.Job> jobs = RenderQueueManager.instance().jobs();
        if (jobs.isEmpty()) {
            g.setFont(F_BODY);
            g.setColor(new Color(C_TEXT_MUTED, true));
            String msg = "No render jobs queued — open a clip in Editor and click Export MP4";
            g.drawString(msg, (W - g.getFontMetrics().stringWidth(msg)) * 0.5F, H * 0.5F);
            return;
        }
        int jy = y + 34;
        for (RenderQueueManager.Job j : jobs) {
            if (jy + 68 > H - 18) break;
            fillRound(g, 22, jy, W - 44, 60, 8, C_CARD);
            drawRound(g, 22, jy, W - 44, 60, 8, C_BORDER, 1F);
            g.setFont(F_TITLE);
            g.setColor(new Color(C_TEXT, true));
            g.drawString(j.title + "  \u2022  " + j.preset.label, 34, jy + 20);

            int pct = Math.round(j.progress * 100.0F);
            long eta = j.etaSeconds();
            String statusText = j.status.name();
            if (j.status == RenderQueueManager.Status.RUNNING) {
                statusText = "RENDERING  \u2022  " + pct + "%" + (eta >= 0L ? ("  \u2022  ETA " + eta + "s") : "");
            } else if (j.status == RenderQueueManager.Status.COMPLETED) {
                statusText = "COMPLETED  \u2022  100%";
            } else if (j.status == RenderQueueManager.Status.FAILED && j.errorMessage != null) {
                statusText = "FAILED  \u2022  " + j.errorMessage;
            }
            int stCol = j.status == RenderQueueManager.Status.COMPLETED ? C_SUCCESS
                : j.status == RenderQueueManager.Status.FAILED ? C_ERROR : C_ACCENT;
            g.setFont(F_SMALL);
            g.setColor(new Color(stCol, true));
            g.drawString(statusText, 34, jy + 36);

            // Progress bar
            int barX = 34, barY = jy + 44, barW = W - 160, barH = 6;
            fillRound(g, barX, barY, barW, barH, 3, C_SIDEBAR);
            int fillW = Math.max(0, Math.round(barW * Math.max(0.0F, Math.min(1.0F, j.progress))));
            if (fillW > 0) {
                fillRound(g, barX, barY, Math.max(6, fillW), barH, 3,
                    j.status == RenderQueueManager.Status.COMPLETED ? C_SUCCESS : C_ACCENT);
            }

            if (j.status == RenderQueueManager.Status.QUEUED || j.status == RenderQueueManager.Status.RUNNING) {
                boolean hov = hitLogical(W - 110, jy + 17, 74, 26);
                pill(g, W - 110, jy + 17, 74, 26, 6, "Cancel", F_SMALL,
                    hov ? C_ERROR : C_SIDEBAR, hov ? C_ERROR : C_BORDER, hov ? C_TEXT : C_TEXT_SEC);
            } else if (j.status == RenderQueueManager.Status.FAILED || j.status == RenderQueueManager.Status.CANCELLED) {
                boolean hov = hitLogical(W - 110, jy + 17, 74, 26);
                pill(g, W - 110, jy + 17, 74, 26, 6, "Retry", F_SMALL,
                    hov ? C_ACCENT : C_SIDEBAR, hov ? C_ACCENT : C_BORDER, C_TEXT);
            }
            jy += 68;
        }
    }

    private void drawVideoAt(ReplayPlayer player, int x, int y, int maxW, int maxH) {
        if (player.frames().isEmpty() || !player.hasVideo()) return;
        int idx = player.currentVideoFrameIndex();
        BufferedImage img = player.decodedPreviewImage(idx);
        if (img != null && (!player.loadedFile().equals(uploadedFile) || idx != uploadedFrameIdx || videoTexture == null)) {
            int w = img.getWidth(), h = img.getHeight();
            if (videoTexture == null || videoTexW != w || videoTexH != h) {
                if (videoTexture != null) videoTexture.deleteGlTexture();
                videoTexture = new DynamicTexture(w, h);
                videoTexW = w;
                videoTexH = h;
            }
            img.getRGB(0, 0, w, h, videoTexture.getTextureData(), 0, w);
            videoTexture.updateDynamicTexture();
            uploadedFile = player.loadedFile();
            uploadedFrameIdx = idx;
        }
        if (videoTexture == null || videoTexW <= 0 || videoTexH <= 0) return;
        float aspect = (float) videoTexW / videoTexH;
        int dw = maxW, dh = Math.round(dw / aspect);
        if (dh > maxH) { dh = maxH; dw = Math.round(dh * aspect); }
        int dx = x + (maxW - dw) / 2;
        int dy = y + (maxH - dh) / 2;
        GlStateManager.enableTexture2D();
        GlStateManager.disableBlend();
        GlStateManager.color(1F, 1F, 1F, 1F);
        GlStateManager.bindTexture(videoTexture.getGlTextureId());
        Tessellator tess = Tessellator.getInstance();
        WorldRenderer wr = tess.getWorldRenderer();
        wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
        wr.pos(dx, dy + dh, 0).tex(0, 1).endVertex();
        wr.pos(dx + dw, dy + dh, 0).tex(1, 1).endVertex();
        wr.pos(dx + dw, dy, 0).tex(1, 0).endVertex();
        wr.pos(dx, dy, 0).tex(0, 0).endVertex();
        tess.draw();
    }

    private List<File> filteredRecordings() {
        return recordings.filtered(searchQuery, mediaFilter, sortMode);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        if (mouseButton != 0 && mouseButton != 1) return;
        int px = (int) ((mouseX - left) / scale);
        int py = (int) ((mouseY - top) / scale);

        if (activeView == View.BLUR && blurPanel.pickerOpen()) {
            blurPanel.handleClick(px, py, mouseButton, mc != null ? mc.mcDataDir : null);
            dirty();
            return;
        }
        // Top nav
        if (py >= 0 && py <= TOP_H) {
            if (inBox(px, py, 166, 10, 58, 26)) { activeView = View.LIBRARY; dirty(); return; }
            if (inBox(px, py, 228, 10, 52, 26)) { activeView = View.EDITOR; dirty(); return; }
            if (inBox(px, py, 284, 10, 68, 26)) { activeView = View.AUTOCLIP; dirty(); return; }
            if (inBox(px, py, 356, 10, 48, 26)) { activeView = View.BLUR; dirty(); return; }
            if (inBox(px, py, 408, 10, 94, 26)) { activeView = View.QUEUE; dirty(); return; }
            int closeX = W - 44;
            int expX = closeX - 78;
            int recX = expX - 90;
            int bufX = recX - 86;
            int saveX = bufX - 74;
            if (inBox(px, py, closeX, 10, 26, 26)) { mc.displayGuiScreen(parent); return; }
            if (inBox(px, py, expX, 10, 72, 26)) { openFolder(StudioExporter.exportsDir(mc != null ? mc.mcDataDir : null)); return; }
            if (inBox(px, py, recX, 10, 84, 26)) {
                if (ReplaySession.instance().isRecording()) ReplaySession.instance().stop();
                else if (ReplaySession.instance().state() != ReplaySession.LifecycleState.FINALIZING) {
                    ReplaySession.instance().start(mc, nextDesktop, nextMic);
                    nextDesktop = nextMic = null;
                }
                dirty();
                return;
            }
            if (inBox(px, py, bufX, 10, 80, 26)) {
                if (ReplaySession.instance().state() == ReplaySession.LifecycleState.FINALIZING) return;
                // Only update manual demand. Studio reconciles both consumers next tick.
                dev.aether.module.AbstractModule mod = dev.aether.module.AbstractModule.getModule(
                    dev.aether.module.impl.interface_.AetherStudioModule.ID);
                if (mod != null) {
                    if (!mod.isEnabled()) {
                        NotificationService.push(NotificationService.Level.WARNING, "Aether Studio",
                            "Enable Aether Studio to use manual replay", 2500L);
                    } else {
                        mod.setBoolValue("replayBuffer", !mod.boolValue("replayBuffer", false));
                    }
                }
                dirty();
                return;
            }
            if (inBox(px, py, saveX, 10, 68, 26)) {
                ReplaySession.instance().saveInstantClip(mc);
                dirty();
                return;
            }
            return;
        }

        if (activeView == View.AUTOCLIP) {
            String nav = autoClipPanel.handleClick(px, py, mouseButton, mc != null ? mc.mcDataDir : null, TOP_H, W, H);
            if ("BLUR".equals(nav)) activeView = View.BLUR;
            dirty();
            return;
        }
        if (activeView == View.BLUR) {
            blurPanel.handleClick(px, py, mouseButton, mc != null ? mc.mcDataDir : null);
            dirty();
            return;
        }

        if (activeView == View.LIBRARY) {
            int barY = TOP_H + 14;
            searchFocused = inBox(px, py, 20, barY, 240, 30);
            if (inBox(px, py, 270, barY, 96, 30)) { sortMode = (sortMode + 1) % 3; dirty(); return; }
            if (inBox(px, py, 374, barY, 74, 30)) { listMode = !listMode; dirty(); return; }

            int gridY = barY + 44;
            List<File> files = filteredRecordings();
            if(inBox(px,py,642,barY,155,30) && !checked.isEmpty()){
                if(confirmDelete){
                    for(File file:new ArrayList<>(checked)) deleteRecording(file);
                    checked.clear();
                    recordings.invalidate();
                    confirmDelete=false;
                } else confirmDelete=true;
                dirty(); return;
            }
            confirmDelete=false;
            if(inBox(px,py,456,barY,82,30)){
                mediaFilter=(mediaFilter+1)%3; checked.clear(); libraryScroll=0; dirty(); return;
            }
            if(inBox(px,py,546,barY,88,30)){
                if(checked.isEmpty()) checked.addAll(files); else checked.clear();
                dirty(); return;
            }
            if(py<gridY || py>=H-18) return;
            int columns = listMode ? 1 : 4;
            int firstVisible = (py - gridY + libraryScroll) / (listMode ? 56 : 188) * columns;
            int endVisible = Math.min(files.size(), firstVisible + columns);
            if (listMode) {
                for (int i = firstVisible; i < endVisible; i++) {
                    int ry = gridY + i * 56 - libraryScroll;
                    if (inBox(px, py, W - 86, ry + 12, 56, 24)) {
                        choose(files.get(i),true);
                        return;
                    }
                    if (inBox(px, py, 20, ry, W - 40, 48)) {
                        choose(files.get(i),false);
                        return;
                    }
                }
            } else {
                int cols = 4, gap = 12, cardW = (W - 40 - gap * 3) / cols, cardH = 176;
                for (int i = firstVisible; i < endVisible; i++) {
                    int cx = 20 + (i % cols) * (cardW + gap);
                    int cy = gridY + (i / cols) * (cardH + gap) - libraryScroll;
                    int thH = Math.round((cardW - 16) * 9.0F / 16.0F);
                    if (inBox(px, py, cx + cardW - 26, cy + 8 + thH + 8, 18, 18)) {
                        choose(files.get(i),true);
                        return;
                    }
                    if (inBox(px, py, cx, cy, cardW, cardH)) {
                        if (mouseButton == 1) {
                            String name = files.get(i).getName();
                            if (favorites.contains(name)) favorites.remove(name); else favorites.add(name);
                            dirty();
                        } else {
                            choose(files.get(i),false);
                        }
                        return;
                    }
                }
            }
        } else if (activeView == View.QUEUE) {
            int jy = TOP_H + 18 + 34;
            File gd = mc != null ? mc.mcDataDir : null;
            for (RenderQueueManager.Job j : RenderQueueManager.instance().jobs()) {
                if (jy + 68 > H - 18) break;
                if (inBox(px, py, W - 110, jy + 17, 74, 26)) {
                    if (j.status == RenderQueueManager.Status.QUEUED || j.status == RenderQueueManager.Status.RUNNING) {
                        RenderQueueManager.instance().cancel(j.id);
                    } else if (j.status == RenderQueueManager.Status.FAILED || j.status == RenderQueueManager.Status.CANCELLED) {
                        if (StudioExporter.instance().isExporting()) return;
                        RenderQueueManager.Job retried = RenderQueueManager.instance().retry(j.id);
                        if (retried != null && retried.timeline != null) {
                            RenderQueueManager.Job.TimelineRequest request = retried.timeline;
                            StudioExporter.instance().exportTimelineAsync(gd, request.clips, request.height, request.fps, retried);
                        } else if (retried != null && retried.sourceReplay != null) {
                            StudioExporter.instance().exportClipAsync(gd, retried.sourceReplay,
                                ReplaySession.instance().targetHeight(), ReplaySession.instance().targetFps(),
                                retried, ReplayPlayer.instance().durationMs());
                        }
                    }
                    dirty();
                    return;
                }
                jy += 68;
            }
        } else if (activeView == View.EDITOR) {
            int bodyT = TOP_H + 1, bodyB = H - TIMELINE_H;
            int leftW = showLeftMedia ? 190 : 28;
            int rightW = showRightInspector ? 228 : 28;
            int inspX = W - rightW;

            if (showLeftMedia && inBox(px, py, leftW - 26, bodyT + 7, 18, 18)) { showLeftMedia = false; dirty(); return; }
            if (!showLeftMedia && inBox(px, py, 5, bodyT + 7, 18, 18)) { showLeftMedia = true; dirty(); return; }
            if (showRightInspector && inBox(px, py, inspX + 8, bodyT + 7, 18, 18)) { showRightInspector = false; dirty(); return; }
            if (!showRightInspector && inBox(px, py, inspX + 5, bodyT + 7, 18, 18)) { showRightInspector = true; dirty(); return; }

            if (showLeftMedia && px < leftW && py > bodyT + 30 && py < bodyB) {
                int idx = (py - (bodyT + 30)) / 42;
                List<File> files = filteredRecordings();
                if (idx >= 0 && idx < files.size()) openClipInEditor(files.get(idx));
                return;
            }
            if (showRightInspector && px > inspX && py < bodyB) {
                handleInspectorClick(px, py, inspX + 12, bodyT, rightW - 24, mouseButton);
                return;
            }
            if (inBox(px, py, vpX, vpY, vpW, vpH)) {
                ReplayPlayer.instance().setPlaying(!ReplayPlayer.instance().isPlaying());
                dirty();
                return;
            }
            if (py >= bodyB) handleTimelineClick(px, py, bodyB);
        }
    }

    private void deleteRecording(File f) {
        if (f == null || (f.equals(ReplaySession.instance().activeFile()) &&
            (ReplaySession.instance().isRecording() || ReplaySession.instance().state()==ReplaySession.LifecycleState.FINALIZING))) return;
        File gd = mc != null ? mc.mcDataDir : null;
        for (RenderQueueManager.Job job : RenderQueueManager.instance().jobs()) {
            if (f.equals(job.sourceReplay) && (job.status==RenderQueueManager.Status.QUEUED || job.status==RenderQueueManager.Status.RUNNING)) {
                NotificationService.push(NotificationService.Level.WARNING,"Studio","Skipped a recording in the render queue",3000);
                return;
            }
        }
        for (dev.aether.fabric.studio.blur.BlurRuntimeManager.BlurJob job :
                dev.aether.fabric.studio.blur.BlurRuntimeManager.instance().jobs()) {
            if (!job.inputFile.equals(ReplaySession.mp4FileFor(f)) && !job.inputFile.equals(ReplaySession.videoFileFor(f))) continue;
            switch(job.status) {
                case DEFERRED: case QUEUED: case RUNNING:
                    NotificationService.push(NotificationService.Level.WARNING,"Studio","Skipped a recording in the Blur queue",3000);
                    return;
                default: break;
            }
        }
        if (f.equals(ReplayPlayer.instance().loadedFile())) {
            ReplayPlayer.instance().stopAudioPreview();
            ReplayPlayer.instance().load(null);
        }
        File mp4 = ReplaySession.mp4FileFor(f);
        File vid = ReplaySession.videoFileFor(f);
        File thumb = BoundedPreviewCache.thumbnailFile(gd, f);
        if ((mp4!=null && mp4.isFile() && !mp4.delete()) || (vid!=null && vid.isFile() && !vid.delete())) {
            NotificationService.push(NotificationService.Level.ERROR,"Studio","Could not remove media for "+f.getName(),4000);
            return;
        }
        if (thumb != null && thumb.isFile()) thumb.delete();
        recordings.invalidate();
        if (f.delete()) {
            TimelineFile.sidecar(f).delete();
            new File(f.getPath()+".events").delete();
        } else NotificationService.push(NotificationService.Level.ERROR,"Studio","Could not remove "+f.getName(),4000);
        dirty();
    }

    private void openClipInEditor(File f) {
        ReplayPlayer replay = ReplayPlayer.instance();
        if (!f.equals(replay.loadedFile()) || timeline.clips().isEmpty()) {
            if (!replay.load(f)) { timeline = new TimelineProject("Studio Project"); dirty(); return; }
            editMessage = null;
            selectedClipId = null;
            trimmingClipId = null;
            events.clear();
            File sidecar=new File(f.getPath()+".events");
            if(sidecar.isFile() && sidecar.length()<131072) try(java.io.BufferedReader reader=new java.io.BufferedReader(new java.io.FileReader(sidecar))){
                for(String row;(row=reader.readLine())!=null;){
                    int space=row.indexOf(' ');
                    if(space>0) events.put(Long.parseLong(row.substring(0,space)),row.substring(space+1));
                }
            } catch(java.io.IOException | NumberFormatException ignored){}
            timelineZoom = 1.0F;
            timelineScrollMs = 0L;
            exportSelectedOnly = true;
            exportTracks = 1;
            try {
                timeline = TimelineFile.load(f, Math.max(100L, replay.durationMs()));
            } catch (java.io.IOException invalid) {
                timeline = null;
                editMessage = "Could not restore edits. Opened original recording.";
            }
            if (timeline == null) timeline = initialTimeline(f, replay);
        }
        for(long time:events.keySet()) if(!timeline.markers().contains(time)) timeline.addMarker(time);
        replay.previewTimeline(timeline);
        activeView = View.EDITOR;
        dirty();
    }

    private TimelineProject initialTimeline(File f, ReplayPlayer replay) {
            TimelineProject timeline = new TimelineProject(f.getName());
            timeline.addClip(TimelineProject.TrackType.VIDEO, f.getAbsolutePath(),
                0L, 0L, Math.max(100L, replay.durationMs()));
            ReplayPlayer.Frame prev = null;
            long last = -2000L;
            for (ReplayPlayer.Frame frame : replay.frames()) {
                if (prev != null && frame.timeMs - prev.timeMs <= 150 && frame.timeMs - last >= 2000L
                        && Math.abs(Math.IEEEremainder(frame.yaw - prev.yaw, 360.0)) >= 55) {
                    timeline.addMarker(frame.timeMs);
                    last = frame.timeMs;
                    if (timeline.markers().size() >= 128) break;
                }
                prev = frame;
            }
            timeline.clearHistory();
            return timeline;
    }

    private void handleInspectorClick(int px, int py, int x, int bodyT, int w, int mouseButton) {
        int tw = (w - 18) / 4;
        int tx = x + 20;
        InspectorTab[] tabs = InspectorTab.values();
        for (int i = 0; i < 4; i++) {
            if (inBox(px, py, tx + i * (tw + 3), bodyT + 7, tw, 20)) { inspectorTab = tabs[i];
                if (inspectorTab == InspectorTab.AUDIO) scanInputs();
                dirty(); return; }
        }
        int y = bodyT + 38;
        if (inspectorTab == InspectorTab.CAMERA) {
            if (inBox(px, py, x, y, w, 28)) {
                FreeCamController.Mode[] ms = FreeCamController.Mode.values();
                freeCam.setMode(ms[(freeCam.mode().ordinal() + 1) % ms.length]);
            } else if (inBox(px, py, x, y + 34, w, 28)) ReplayPlayer.instance().cycleCurve();
            else if (inBox(px, py, x, y + 72, w, 26)) ReplayPlayer.instance().addKeyframeAtPlayhead();
            else if (inBox(px, py, x, y + 104, w, 26)) ReplayPlayer.instance().clearKeyframes();
        } else if (inspectorTab == InspectorTab.CAST) {
            CastProfile cp = DeterministicReplayEngine.instance().castProfile();
            if (inBox(px, py, x, y, w, 28)) {
                CastProfile.HudVisibilityPreset[] ps = CastProfile.HudVisibilityPreset.values();
                cp.hudPreset = ps[(cp.hudPreset.ordinal() + 1) % ps.length];
            } else if (inBox(px, py, x, y + 34, w, 28)) {
                CastProfile.WeatherOverride[] ws = CastProfile.WeatherOverride.values();
                cp.weatherOverride = ws[(cp.weatherOverride.ordinal() + 1) % ws.length];
            } else if (inBox(px, py, x, y + 68, w, 28)) cp.hideMobs = !cp.hideMobs;
            else if (inBox(px, py, x, y + 102, w, 28)) cp.verticalSafeArea9x16 = !cp.verticalSafeArea9x16;
        } else if (inspectorTab == InspectorTab.AUDIO) {
            if (inBox(px, py, x, y + 160, w, 28))
                nextDesktop = mouseButton == 1 ? null : nextInput(nextDesktop, nextMic, true);
            if (inBox(px, py, x, y + 194, w, 28))
                nextMic = mouseButton == 1 ? null : nextInput(nextMic, nextDesktop, false);
            for (int track = 0; track < 3; track++) {
                if (inBox(px, py, x, y + track * 34, w, 28)) exportTracks ^= 1 << track;
            }
        } else {
            if (inBox(px, py, x, y, w, 28)) {
                RenderPreset[] ps = RenderPreset.values();
                selectedPreset = ps[(selectedPreset.ordinal() + 1) % ps.length];
            } else if (inBox(px, py, x, y + 34, w, 28)) {
                ReplaySession.instance().cycleResolution();
            } else if (inBox(px, py, x, y + 68, w, 34)) {
                if (mouseButton == 1) {
                    ReplaySession.instance().cycleFps();
                } else {
                    sliderBarX = x + 8;
                    sliderBarW = Math.max(20, w - 16);
                    dragFpsSlider = true;
                    updateFpsFromSlider(px);
                }
            } else if (inBox(px, py, x, y + 108, w, 34)) {
                if (mouseButton == 1) {
                    ReplaySession.instance().cycleInstantReplaySeconds();
                } else {
                    sliderBarX = x + 8;
                    sliderBarW = Math.max(20, w - 16);
                    dragReplaySlider = true;
                    updateReplayFromSlider(px);
                }
            } else if (inBox(px, py, x, y + 184, w, 28)) {
                blendFrames = mouseButton == 1 ? 1 : 1 + blendFrames % 4;
            } else {
                TimelineProject.Clip sel = selectedVideoClip();
                boolean hasSplitSel = sel != null && timeline.clips().size() > 1;
                int btnY = hasSplitSel ? y + 256 : y + 220;
                if (hasSplitSel && inBox(px, py, x, y + 220, w, 28)) {
                    exportSelectedOnly = !exportSelectedOnly;
                } else if (inBox(px, py, x, btnY, w, 28)) {
                    StudioExporter exporter = StudioExporter.instance();
                    File gd = mc != null ? mc.mcDataDir : null;
                    if (exporter.isExporting()) exporter.stop();
                    else if (!timeline.clips().isEmpty()) {
                        File src = ReplayPlayer.instance().loadedFile();
                        java.util.List<TimelineProject.Clip> exportClips = (hasSplitSel && exportSelectedOnly)
                            ? java.util.Collections.singletonList(sel.copy(sel.id))
                            : timeline.frozenClips();
                        String title = (src != null ? src.getName() : "Timeline")
                            + ((hasSplitSel && exportSelectedOnly)
                                ? String.format(Locale.ROOT, " (%.1fs)", sel.durationMs() / 1000.0D) : "");
                        RenderQueueManager.Job job = RenderQueueManager.instance().enqueue(
                            title, src, StudioExporter.exportsDir(gd), selectedPreset);
                        job.timeline = new RenderQueueManager.Job.TimelineRequest(exportClips,
                            ReplaySession.instance().targetHeight(), ReplaySession.instance().targetFps(),
                            exportTracks, ReplayPlayer.instance().durationMs(), blendFrames);
                        exporter.exportTimelineAsync(gd, job.timeline.clips, job.timeline.height, job.timeline.fps, job);
                        activeView = View.QUEUE;
                    } else if (ReplayPlayer.instance().loadedFile() != null) {
                        File src = ReplayPlayer.instance().loadedFile();
                        RenderQueueManager.Job job = RenderQueueManager.instance().enqueue(
                            src.getName(), src, StudioExporter.exportsDir(gd), selectedPreset);
                        exporter.exportClipAsync(gd, src,
                            ReplaySession.instance().targetHeight(), ReplaySession.instance().targetFps(),
                            job, ReplayPlayer.instance().durationMs());
                        activeView = View.QUEUE;
                    }
                } else if (inBox(px, py, x, btnY + 34, w, 26) && ReplayPlayer.instance().loadedFile() != null) {
                    File src = ReplayPlayer.instance().loadedFile();
                    File gd = mc != null ? mc.mcDataDir : null;
                    File mp4 = ReplaySession.mp4FileFor(src);
                    File target = (mp4 != null && mp4.isFile()) ? mp4 : ReplaySession.videoFileFor(src);
                    if (target != null && target.isFile()) {
                        String cfgName = dev.aether.fabric.studio.autoclip.AutoClipConfig.instance().blurConfigName;
                        if (cfgName != null && !cfgName.isEmpty()) {
                            dev.aether.fabric.studio.blur.BlurRuntimeManager.instance().enqueueWithConfigName(gd, target, cfgName);
                        }
                    }
                    activeView = View.BLUR;
                }
            }
        }
        dirty();
    }

    private TimelineProject.Clip selectedVideoClip() {
        if (selectedClipId == null) return null;
        for (TimelineProject.Clip c : timeline.clips()) {
            if (c.track == TimelineProject.TrackType.VIDEO && selectedClipId.equals(c.id)) return c;
        }
        return null;
    }

    private void handleTimelineClick(int px, int py, int topY) {
        int ty = topY + 8, bx = 14;
        ReplayPlayer player = ReplayPlayer.instance();
        if (inBox(px, py, bx, ty, 52, 22)) player.setPlaying(!player.isPlaying());
        else if (inBox(px, py, bx += 58, ty, 38, 22)) player.stepFrame(-1);
        else if (inBox(px, py, bx += 44, ty, 38, 22)) player.stepFrame(+1);
        else if (inBox(px, py, bx += 44, ty, 44, 22)) player.cycleSpeed();
        else if (inBox(px, py, bx += 50, ty, 42, 22) && !timeline.clips().isEmpty()) {
            if (timeline.splitSource(player.playheadMs())) {
                editMessage = String.format(Locale.ROOT, "Split at %.1fs - click a clip to select", player.playheadMs() / 1000.0D);
            } else {
                editMessage = "Move playhead inside a clip to split";
            }
        } else if (inBox(px, py, bx += 48, ty, 42, 22) && timeline.clips().size() > 1) {
            TimelineProject.Clip sel = selectedVideoClip();
            if (sel != null) {
                timeline.rippleDelete(sel.id);
                selectedClipId = null;
            } else {
                timeline.editAt(player.playheadMs(), 'D');
            }
        } else if (inBox(px, py, bx += 48, ty, 40, 22)) timeline.undo();
        else if (inBox(px, py, bx += 46, ty, 40, 22)) timeline.redo();
        else if (inBox(px, py, bx += 46, ty, 48, 22)) timeline.setSnapEnabled(!timeline.isSnapEnabled());
        else if (inBox(px, py, bx += 54, ty, 20, 22)) setTimelineZoom(timelineZoom / 1.5F, player.playheadMs(), Math.max(1000L, player.durationMs()));
        else if (inBox(px, py, bx += 23, ty, 32, 22)) setTimelineZoom(1.0F, player.playheadMs(), Math.max(1000L, player.durationMs()));
        else if (inBox(px, py, bx += 35, ty, 20, 22)) setTimelineZoom(timelineZoom * 1.5F, player.playheadMs(), Math.max(1000L, player.durationMs()));
        else {
            int trackX = 14 + 72, trackW = W - 28 - 72;
            int laneY = topY + 36 + 16, laneH = 20;
            if(px>=14 && px<trackX && py>=laneY && py<laneY+69){
                for(int i=0;i<lanes.length;i++) if(lanes[i]==(py-laneY)/23) movingLane=i;
                return;
            }
            laneY+=lanes[0]*23;
            long dur = Math.max(1000L, player.durationMs());
            if (px >= trackX && px <= trackX + trackW && py >= laneY && py <= laneY + laneH) {
                boolean multiClip = timeline.clips().size() > 1;
                for (TimelineProject.Clip c : timeline.clips()) {
                    if (c.track != TimelineProject.TrackType.VIDEO) continue;
                    int cx = msToTrackX(c.inMs, trackX, trackW, dur) + (multiClip ? 1 : 0);
                    int rawRight = msToTrackX(c.outMs, trackX, trackW, dur);
                    int cw = Math.max(10, (rawRight - (cx - (multiClip ? 1 : 0))) - (multiClip ? 2 : 0));
                    if (cw >= 20 && (Math.abs(px - cx) <= 6 || Math.abs(px - (cx + cw)) <= 6)) {
                        selectedClipId = c.id;
                        exportSelectedOnly = true;
                        trimmingClipId = c.id;
                        trimLeftEdge = Math.abs(px - cx) <= 6;
                        timeline.beginEditTransaction();
                        editMessage = String.format(Locale.ROOT, "Trimming %.1fs - %.1fs", c.inMs / 1000.0D, c.outMs / 1000.0D);
                        dirty();
                        return;
                    }
                    if (px >= cx && px <= cx + cw) {
                        selectedClipId = c.id;
                        exportSelectedOnly = true;
                        movingClip = c.id;
                        dragging = false;
                        dragOffset = trackXToMs(px,trackX,trackW,dur) - c.inMs;
                        editMessage = String.format(Locale.ROOT, "Selected clip %.1fs - %.1fs (%.1fs)",
                            c.inMs / 1000.0D, c.outMs / 1000.0D, c.durationMs() / 1000.0D);
                        break;
                    }
                }
            }
            if (px >= trackX && px <= trackX + trackW && py >= topY + 34) {
                scrubbing = true;
                scrubAt(px, trackX, trackW);
            }
        }
        dirty();
    }

    private long visibleDurationMs(long dur) {
        return Math.max(500L, Math.round(dur / Math.max(1.0F, timelineZoom)));
    }

    private long clampedTimelineScroll(long dur) {
        long maxScroll = Math.max(0L, dur - visibleDurationMs(dur));
        return Math.max(0L, Math.min(maxScroll, timelineScrollMs));
    }

    private int msToTrackX(long ms, int trackX, int trackW, long dur) {
        long vis = visibleDurationMs(dur);
        long scroll = clampedTimelineScroll(dur);
        return trackX + (int) Math.round(((ms - scroll) / (double) vis) * trackW);
    }

    private long trackXToMs(int px, int trackX, int trackW, long dur) {
        long vis = visibleDurationMs(dur);
        long scroll = clampedTimelineScroll(dur);
        float t = Math.max(0.0F, Math.min(1.0F, (float) (px - trackX) / Math.max(1, trackW)));
        return Math.max(0L, Math.min(dur, scroll + Math.round(t * vis)));
    }

    private void setTimelineZoom(float newZoom, long anchorMs, long dur) {
        float clamped = Math.max(1.0F, Math.min(8.0F, newZoom));
        timelineZoom = clamped;
        long vis = visibleDurationMs(dur);
        timelineScrollMs = anchorMs - vis / 2L;
        timelineScrollMs = clampedTimelineScroll(dur);
    }

    private void updateFpsFromSlider(int px) {
        float norm = Math.max(0F, Math.min(1F, (float) (px - sliderBarX) / Math.max(1, sliderBarW)));
        int fps = Math.round(15.0F + norm * (240.0F - 15.0F));
        ReplaySession.instance().setTargetFps(fps);
    }

    private void updateReplayFromSlider(int px) {
        float norm = Math.max(0F, Math.min(1F, (float) (px - sliderBarX) / Math.max(1, sliderBarW)));
        int sec = Math.round((15.0F + norm * (300.0F - 15.0F)) / 5.0F) * 5;
        ReplaySession.instance().setInstantReplaySeconds(sec);
    }

    @Override
    protected void mouseClickMove(int mouseX, int mouseY, int btn, long t) {
        if (btn == 0) {
            int px = (int) ((mouseX - left) / scale);
            if (dragFpsSlider) {
                updateFpsFromSlider(px);
                dirty();
                return;
            }
            if (dragReplaySlider) {
                updateReplayFromSlider(px);
                dirty();
                return;
            }
            if(movingLane>=0){
                int y=(int)((mouseY-top)/scale)-(H-TIMELINE_H+52);
                int slot=Math.max(0,Math.min(2,y/23));
                for(int i=0;i<lanes.length;i++) if(lanes[i]==slot && i!=movingLane){
                    lanes[i]=lanes[movingLane];
                    lanes[movingLane]=slot;
                    dirty();
                    break;
                }
                return;
            }
            if (movingClip != null) {
                TimelineProject.Clip c=selectedVideoClip();
                if(c==null) return;
                long duration=ReplayPlayer.instance().durationMs();
                long pos=trackXToMs(px,86,W-100,duration)-dragOffset;
                if(!dragging && Math.abs(pos-c.inMs)<Math.max(1,visibleDurationMs(duration)*3/(W-100))) return;
                if(!dragging) timeline.beginEditTransaction();
                dragging=true;
                scrubbing=false;
                long len=c.outMs-c.inMs;
                c.inMs=Math.max(0,Math.min(duration-len,timeline.snapSource(pos,visibleDurationMs(duration)*4/(W-100))));
                c.outMs=c.inMs+len;
                editMessage="Source range  ·  "+c.inMs+" – "+c.outMs+" ms";
                dirty(); return;
            }
            if (trimmingClipId != null) {
                long dur = Math.max(1000L, ReplayPlayer.instance().durationMs());
                int trackX = 14 + 72, trackW = W - 28 - 72;
                long ms = trackXToMs(px, trackX, trackW, dur);
                long snapped = timeline.snapSource(ms, Math.max(1L, 5L * visibleDurationMs(dur) / trackW));
                if (timeline.trimClip(trimmingClipId, trimLeftEdge, snapped, dur)) {
                    TimelineProject.Clip c = selectedVideoClip();
                    if (c != null) {
                        editMessage = String.format(Locale.ROOT, "Trimmed %.1fs - %.1fs (%.1fs)",
                            c.inMs / 1000.0D, c.outMs / 1000.0D, c.durationMs() / 1000.0D);
                    }
                    dirty();
                }
                return;
            }
            if (scrubbing) {
                scrubAt(px, 14 + 72, W - 28 - 72);
                dirty();
            }
        }
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int state) {
        scrubbing = false;
        movingLane=-1;
        movingClip=null;
        trimmingClipId = null;
        dragFpsSlider = false;
        dragReplaySlider = false;
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel == 0) return;
        if (activeView == View.LIBRARY) {
            libraryScroll = Math.max(0, libraryScroll + (wheel < 0 ? 48 : -48));
            dirty();
        } else if (activeView == View.BLUR) {
            blurPanel.handleWheel(wheel);
            dirty();
        } else if (activeView == View.EDITOR) {
            int py = (int) ((height - Mouse.getEventY() * height / Math.max(1, mc.displayHeight) - 1 - top) / scale);
            if (py >= H - TIMELINE_H) {
                long dur = Math.max(1000L, ReplayPlayer.instance().durationMs());
                if (isShiftKeyDown()) {
                    long step = Math.max(100L, visibleDurationMs(dur) / 6L);
                    timelineScrollMs += wheel < 0 ? step : -step;
                    timelineScrollMs = clampedTimelineScroll(dur);
                } else {
                    float factor = wheel > 0 ? 1.25F : 0.8F;
                    setTimelineZoom(timelineZoom * factor, ReplayPlayer.instance().playheadMs(), dur);
                }
                dirty();
            }
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (activeView == View.AUTOCLIP && autoClipPanel.handleKey(keyCode)) {
            dirty();
            return;
        }
        if (activeView == View.BLUR && blurPanel.handleKey(typedChar, keyCode, mc != null ? mc.mcDataDir : null)) {
            dirty();
            return;
        }
        if (keyCode == Keyboard.KEY_ESCAPE) {
            mc.displayGuiScreen(parent);
            return;
        }
        if (activeView == View.LIBRARY && searchFocused) {
            checked.clear(); confirmDelete=false; libraryScroll=0;
            if (keyCode == Keyboard.KEY_BACK && !searchQuery.isEmpty()) {
                searchQuery = searchQuery.substring(0, searchQuery.length() - 1);
            } else if (typedChar >= 32 && typedChar < 127 && searchQuery.length() < 40) {
                searchQuery += typedChar;
            }
            dirty();
            return;
        }
        if (activeView == View.EDITOR) {
            ReplayPlayer player = ReplayPlayer.instance();
            long at = player.playheadMs();
            editMessage = null;
            if (isCtrlKeyDown() && keyCode == Keyboard.KEY_S) {
                try {
                    TimelineFile.save(player.loadedFile(), timeline);
                    editMessage = "Edits saved";
                } catch (java.io.IOException error) {
                    editMessage = "Save failed. Edits remain in memory.";
                }
            } else if (isCtrlKeyDown() && keyCode == Keyboard.KEY_Y) timeline.redo();
            else if (keyCode == Keyboard.KEY_M) timeline.addMarker(at);
            else if (keyCode == Keyboard.KEY_I) timeline.editAt(at, 'I');
            else if (keyCode == Keyboard.KEY_O) timeline.editAt(at, 'O');
            else if (keyCode == Keyboard.KEY_V) timeline.editAt(at, 'V');
            else if (keyCode == Keyboard.KEY_LBRACKET || keyCode == Keyboard.KEY_RBRACKET) {
                long next = at;
                for (long mark : timeline.markers()) {
                    if (keyCode == Keyboard.KEY_LBRACKET && mark < at) next = mark;
                    if (keyCode == Keyboard.KEY_RBRACKET && mark > at) { next = mark; break; }
                }
                player.seekMs(next);
            }
            else if (keyCode == Keyboard.KEY_SPACE) ReplayPlayer.instance().setPlaying(!ReplayPlayer.instance().isPlaying());
            else if (keyCode == Keyboard.KEY_H) hideChrome = !hideChrome;
            else if (keyCode == Keyboard.KEY_S && !timeline.clips().isEmpty()) {
                if (timeline.splitSource(at)) {
                    editMessage = String.format(Locale.ROOT, "Split at %.1fs - click a clip to select", at / 1000.0D);
                } else {
                    editMessage = "Move playhead inside a clip to split";
                }
            } else if (keyCode == Keyboard.KEY_Z && isCtrlKeyDown()) timeline.undo();
            dirty();
        }
    }

    private void scrubAt(int px, int trackX, int trackW) {
        ReplayPlayer p = ReplayPlayer.instance();
        long dur = p.durationMs();
        if (dur <= 0L) return;
        long ms = trackXToMs(px, trackX, trackW, dur);
        p.seekMs(timeline.snapSource(ms, Math.max(1L, 5L * visibleDurationMs(dur) / trackW)));
    }

    private boolean hitLogical(int x, int y, int w, int h) {
        return zones.record(hoverX, hoverY, x, y, w, h);
    }

    private static boolean inBox(int px, int py, int x, int y, int w, int h) {
        return px >= x && px <= x + w && py >= y && py <= y + h;
    }

    private static void openFolder(File dir) {
        if (dir == null) return;
        try {
            if (!dir.isDirectory()) dir.mkdirs();
            if (java.awt.Desktop.isDesktopSupported()) java.awt.Desktop.getDesktop().open(dir);
        } catch (Throwable ignored) {
        }
    }

    private static boolean manualReplayEnabled() {
        dev.aether.module.AbstractModule mod = dev.aether.module.AbstractModule.getModule(
            dev.aether.module.impl.interface_.AetherStudioModule.ID);
        return mod != null && mod.isEnabled() && mod.boolValue("replayBuffer", false);
    }
}
