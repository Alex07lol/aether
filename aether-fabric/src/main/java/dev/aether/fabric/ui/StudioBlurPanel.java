package dev.aether.fabric.ui;

import dev.aether.fabric.service.NotificationService;
import dev.aether.fabric.studio.ReplaySession;
import dev.aether.fabric.studio.blur.BlurConfig;
import dev.aether.fabric.studio.blur.BlurConfigStore;
import dev.aether.fabric.studio.blur.BlurRuntimeManager;
import dev.aether.fabric.studio.blur.BlurRuntimeManager.BlurJob;
import dev.aether.fabric.studio.blur.BlurRuntimeManager.JobStatus;
import dev.aether.fabric.studio.blur.BlurWeightingMath;
import org.lwjgl.input.Keyboard;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Desktop;
import java.awt.FileDialog;
import java.awt.FontMetrics;
import java.awt.Frame;
import java.awt.Graphics2D;
import java.awt.geom.Path2D;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static dev.aether.fabric.ui.StudioArt.F_BODY;
import static dev.aether.fabric.ui.StudioArt.F_SMALL;
import static dev.aether.fabric.ui.StudioArt.F_TINY;
import static dev.aether.fabric.ui.StudioArt.F_TITLE;
import static dev.aether.fabric.ui.StudioArt.drawRound;
import static dev.aether.fabric.ui.StudioArt.ellipsize;
import static dev.aether.fabric.ui.StudioArt.fillRound;

/**
 * Dedicated Tekno's Blur section inside Aether Studio faithfully reproducing the upstream
 * {@code f0e/blur} v2.45 GUI dark monochrome layout, all options, weighting graph,
 * option explanations, render queue progress, and user-created config management.
 * No Aether-curated presets are shipped.
 */
final class StudioBlurPanel {

    // Exact upstream blur-gui palette (src/gui/renderer.cpp & components)
    private static final int B_BG = 0xFF0C0C0C;
    private static final int B_SURFACE = 0xFF141414;
    private static final int B_ELEVATED = 0xFF1C1C1C;
    private static final int B_HOVER = 0xFF242424;
    private static final int B_BORDER = 0xFF2A2A2A;
    private static final int B_BORDER_STRONG = 0xFF424242;
    private static final int B_TEXT = 0xFFF2F2F2;
    private static final int B_MUTED = 0xFF9B9B9B; // MUTED_SHADE = 155
    private static final int B_DIM = 0xFF666666;
    private static final int B_WHITE = 0xFFFFFFFF;
    private static final int B_ERR = 0xFFE06C75;
    private static final int B_OK = 0xFF8FD19E;

    enum SubPage { RENDER, CONFIG }

    private static final class OptionRow {
        final String key;
        final String label;
        final String kind; // SECTION, BOOL, CHOICE, INT, FLOAT, STRING
        final List<String> choices;
        final float step;
        final float min;
        final float max;

        OptionRow(String key, String label, String kind, List<String> choices, float step, float min, float max) {
            this.key = key;
            this.label = label;
            this.kind = kind;
            this.choices = choices;
            this.step = step;
            this.min = min;
            this.max = max;
        }
    }

    private static final class ClickRect {
        final int x, y, w, h;
        final Runnable action;
        final String optionKey;

        ClickRect(int x, int y, int w, int h, String optionKey, Runnable action) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.optionKey = optionKey;
            this.action = action;
        }
    }

    private static final Map<String, String> OPTION_INFO = new LinkedHashMap<String, String>();
    static {
        OPTION_INFO.put("blur", "Enables frame-blended motion blur on interpolated frames.");
        OPTION_INFO.put("blurAmount", "Shutter length (0.0 to 2.0+). Higher values smear motion over more frames.");
        OPTION_INFO.put("blurOutputFps", "Final exported video framerate (e.g. 60).");
        OPTION_INFO.put("blurWeighting", "Frame blend curve (equal, gaussian_sym, vegas, pyramid, gaussian, ascending, descending, gaussian_reverse, or comma weights).");
        OPTION_INFO.put("blurGamma", "Gamma curve applied before blending (1.0 = linear off, >1 brightens highlights).");
        OPTION_INFO.put("interpolate", "Generates intermediate frames using SVPFlow or RIFE before blurring.");
        OPTION_INFO.put("interpolatedFps", "Intermediate target FPS or multiplier (e.g. '1200' or '5x').");
        OPTION_INFO.put("interpolationMethod", "Engine used for motion interpolation: 'svp' (fast GPU/CPU) or 'rife' (AI optical flow).");
        OPTION_INFO.put("preInterpolate", "Runs a RIFE pass before main interpolation on lower-FPS footage.");
        OPTION_INFO.put("preInterpolatedFps", "Target FPS or multiplier for the pre-interpolation stage.");
        OPTION_INFO.put("deduplicate", "Detects duplicate static frames so interpolation avoids stuttering.");
        OPTION_INFO.put("deduplicateMethod", "Optical flow comparison backend for duplicate detection (svp, rife, old).");
        OPTION_INFO.put("encodePreset", "Video codec preset passed to FFmpeg (h264, h265, av1, prores, lossless).");
        OPTION_INFO.put("quality", "Constant rate factor / quality level (lower = higher quality, e.g. 14-18).");
        OPTION_INFO.put("preview", "Shows live rendered preview frames during blur-cli encoding.");
        OPTION_INFO.put("detailedFilenames", "Appends blur FPS, interpolation FPS, and config settings to output filenames.");
        OPTION_INFO.put("copyDates", "Copies file modification timestamp from source clip to blurred output.");
        OPTION_INFO.put("gpuDecoding", "Uses hardware video decoding when supported by FFmpeg.");
        OPTION_INFO.put("gpuInterpolation", "Accelerates SVP / RIFE frame synthesis on the selected GPU.");
        OPTION_INFO.put("gpuEncoding", "Uses hardware encoder (NVENC / AMF / QSV) according to gpu type.");
        OPTION_INFO.put("gpuType", "GPU vendor hint for hardware acceleration (nvidia, amd, intel).");
        OPTION_INFO.put("rifeGpuIndex", "GPU adapter index for RIFE Vulkan inference (-1 = auto).");
        OPTION_INFO.put("timescale", "Enables input/output clip speed remapping.");
        OPTION_INFO.put("inputTimescale", "Speed divisor applied to input footage (e.g. 0.5 or 1.0).");
        OPTION_INFO.put("outputTimescale", "Playback speed multiplier for the final rendered clip.");
        OPTION_INFO.put("outputTimescaleAudioPitch", "Scales audio pitch along with output timescale speed.");
        OPTION_INFO.put("filters", "Enables colour adjustment filters during processing.");
        OPTION_INFO.put("brightness", "Luminance multiplier (default 1.0).");
        OPTION_INFO.put("saturation", "Colour intensity multiplier (default 1.0).");
        OPTION_INFO.put("contrast", "Contrast curve multiplier (default 1.0).");
        OPTION_INFO.put("overrideAdvanced", "Unlocks SVP tuning, gaussian weighting bounds, deduplication threshold, and custom FFmpeg arguments.");
        OPTION_INFO.put("videoContainer", "Output container extension (mp4, mkv, mov, webm).");
        OPTION_INFO.put("deduplicateRange", "Frame window searched for duplicate frames.");
        OPTION_INFO.put("deduplicateThreshold", "Pixel-motion threshold below which frames are considered duplicates.");
        OPTION_INFO.put("ffmpegOverride", "Extra raw FFmpeg flags appended during output encoding.");
        OPTION_INFO.put("debug", "Prints verbose VapourSynth / FFmpeg diagnostic logs from blur-cli.");
        OPTION_INFO.put("blurWeightingGaussianStdDev", "Standard deviation controlling Gaussian bell width.");
        OPTION_INFO.put("blurWeightingGaussianMean", "Mean offset of Gaussian weighting distribution.");
        OPTION_INFO.put("blurWeightingGaussianBound", "Sampling domain bounds, e.g. [0,2].");
        OPTION_INFO.put("svpInterpolationPreset", "SVP preset profile (weak, film, smooth, animation, default, test).");
        OPTION_INFO.put("svpInterpolationAlgorithm", "SVP motion vector search algorithm ID (1, 2, 11, 13, 21, 23).");
        OPTION_INFO.put("interpolationBlockSize", "SVP block grid size in pixels (4, 8, 16, 32).");
        OPTION_INFO.put("interpolationMaskArea", "SVP motion mask smoothness threshold (0 = default).");
        OPTION_INFO.put("rifeModel", "Upstream RIFE model identifier (e.g. rife-v4.26_ensembleFalse).");
        OPTION_INFO.put("manualSvp", "Enables raw SVP super/vectors/smooth override strings.");
        OPTION_INFO.put("superString", "Custom SVPAnalyse Super string when manual svp is enabled.");
        OPTION_INFO.put("vectorsString", "Custom SVPAnalyse Vectors string when manual svp is enabled.");
        OPTION_INFO.put("smoothString", "Custom SVPSmoothFps string when manual svp is enabled.");
    }

    private SubPage subPage = SubPage.RENDER;
    private String selectedConfigName;
    private BlurConfig savedConfig = new BlurConfig();
    private BlurConfig draftConfig = new BlurConfig();
    private final BlurConfig.AppSettings appSettings = new BlurConfig.AppSettings();
    private boolean dirtyConfig;
    private BlurJob compare;
    private BlurJob previewJob;
    private final java.awt.image.BufferedImage[] comparison = new java.awt.image.BufferedImage[2];
    private long previewTick = -1;
    private int previewVersion;

    private int comparisonState(File dir) {
        long tick = System.currentTimeMillis() / 200;
        int version = dev.aether.fabric.studio.preview.StudioMedia.version();
        if (previewJob != compare || tick != previewTick || version != previewVersion) {
            int frame = Appearance.current.duration == 0 ? 0 : (int) tick;
            previewJob = compare;
            previewTick = tick;
            previewVersion = version;
            for (int i = 0; i < 2; i++) {
                File source = i == 0 ? compare.inputFile : compare.outputFile;
                comparison[i] = dev.aether.fabric.studio.preview.StudioMedia.image(dir, source, false, frame);
            }
        }
        return 31 * (31 * compare.id.hashCode() + System.identityHashCode(comparison[0]))
                + System.identityHashCode(comparison[1]);
    }
    private boolean showClipPicker;
    private volatile List<File> pickerResult;
    private boolean pickerLoading;
    private boolean showRawPreview;
    private boolean renamingMode;
    private String renameText = "";
    private int configScroll;
    private int queueScroll;
    private int pickerOffset;
    private static final int PICKER_ROWS = 9;
    private String activeTextKey;
    private String textBuffer = "";
    private String hoveredOptionKey = "blur";
    private String feedbackMessage;
    private long feedbackUntilMs;
    private boolean probed;
    private final List<ClickRect> rects = new ArrayList<ClickRect>();

    private int editRevision;
    private int rawRevision = -1;
    private String rawText;
    private long refreshNamesAt;
    private List<String> cachedNames = java.util.Collections.emptyList();
    private List<File> pickerFiles = java.util.Collections.emptyList();

    private List<String> configNames(File gameDir) {
        long now = System.currentTimeMillis();
        if (now >= refreshNamesAt) {
            cachedNames = BlurConfigStore.listNames(gameDir);
            refreshNamesAt = now + 2000L;
        }
        return cachedNames;
    }

    int stateHash(File gameDir) {
        if (pickerLoading && pickerResult != null) {
            pickerFiles = pickerResult;
            pickerResult = null;
            pickerLoading = false;
        }
        if (compare != null) return comparisonState(gameDir);
        if (previewJob != null) {
            previewJob = null;
            comparison[0] = comparison[1] = null;
        }
        int h = subPage.ordinal() * 31 + configScroll * 13 + queueScroll * 17 + pickerOffset * 19;
        h = 31 * h + (pickerLoading ? 1 : 0);
        h = 31 * h + (selectedConfigName == null ? 0 : selectedConfigName.hashCode());
        h = 31 * h + (dirtyConfig ? 1 : 0) + (showClipPicker ? 3 : 0) + (showRawPreview ? 5 : 0) + (renamingMode ? 7 : 0);
        h = 31 * h + (activeTextKey == null ? 0 : activeTextKey.hashCode() * 19 + textBuffer.hashCode());
        h = 31 * h + renameText.hashCode() + (hoveredOptionKey == null ? 0 : hoveredOptionKey.hashCode());
        h = 31 * h + editRevision;
        h = 31 * h + BlurRuntimeManager.instance().runtimeStatus().hashCode();
        h = 31 * h + configNames(gameDir).hashCode();
        for (BlurJob j : BlurRuntimeManager.instance().jobs()) {
            h = 31 * h + System.identityHashCode(j.previewImage);
            h = 31 * h + j.id.hashCode() + Math.round(j.renderFps * 10);
            if (j.status == JobStatus.FAILED) h = 31 * h + java.util.Objects.hashCode(j.statusDetail);
            h = 31 * h + j.status.ordinal() * 53 + Math.round(j.progress * 100) + j.currentFrame + j.totalFrames;
        }
        if (feedbackMessage != null && System.currentTimeMillis() < feedbackUntilMs) {
            h = 31 * h + feedbackMessage.hashCode();
        }
        return h;
    }

    private void ensureLoaded(File gameDir) {
        if (!probed) {
            probed = true;
            BlurRuntimeManager.instance().probeAsync(gameDir);
        }
        List<String> names = configNames(gameDir);
        if (selectedConfigName == null && !names.isEmpty()) {
            selectConfig(gameDir, names.get(0));
        } else if (selectedConfigName != null && !names.contains(selectedConfigName)) {
            selectedConfigName = names.isEmpty() ? null : names.get(0);
            if (selectedConfigName != null) selectConfig(gameDir, selectedConfigName);
        }
    }

    private void selectConfig(File gameDir, String name) {
        refreshNamesAt = 0;
        editRevision++;
        selectedConfigName = name;
        activeTextKey = null;
        renamingMode = false;
        try {
            savedConfig = BlurConfigStore.load(gameDir, name);
            draftConfig = savedConfig.copy();
            dirtyConfig = false;
        } catch (IOException e) {
            toast("failed to load config: " + e.getMessage());
        }
    }

    void draw(Graphics2D g, File gameDir, int topY, int W, int H, int hoverX, int hoverY) {
        ensureLoaded(gameDir);
        rects.clear();

        // Dark monochrome Tekno's Blur canvas inset inside Studio frame
        int px = 12, py = topY + 8, pw = W - 24, ph = H - topY - 18;
        fillRound(g, px, py, pw, ph, 8, B_BG);
        drawRound(g, px, py, pw, ph, 8, B_BORDER, 1F);

        if(compare!=null) {
            drawMonoBtn(g,W-112,py+12,82,24,"close",false,true,hoverX,hoverY,null,()->compare=null);
            for(int i=0;i<2;i++){
                int x=32+i*(W/2-8);
                java.awt.image.BufferedImage image = comparison[i];
                g.setColor(new Color(B_WHITE,true));
                g.setFont(F_TITLE);
                g.drawString(i==0?"Before   /   Original":"After   /   "+compare.configName,x,py+87);
                if(image!=null) g.drawImage(image,x,py+104,W/2-56,(W/2-56)*9/16,null);
                else g.drawString("Waiting for a decodable video preview…",x,py+144);
            }
            return;
        }
        drawHeaderBar(g, gameDir, px, py, pw, hoverX, hoverY);

        int bodyY = py + 44;
        int bodyH = ph - 44;
        if (subPage == SubPage.RENDER) {
            drawRenderView(g, gameDir, px, bodyY, pw, bodyH, hoverX, hoverY);
        } else {
            drawConfigView(g, gameDir, px, bodyY, pw, bodyH, hoverX, hoverY);
        }

        if (showClipPicker) {
            rects.clear();
            drawClipPickerOverlay(g, gameDir, px, bodyY, pw, bodyH, hoverX, hoverY);
        }
    }

    private void drawHeaderBar(Graphics2D g, File gameDir, int px, int py, int pw, int hx, int hy) {
        fillRound(g, px + 8, py + 6, pw - 16, 32, 6, B_SURFACE);
        drawRound(g, px + 8, py + 6, pw - 16, 32, 6, B_BORDER, 1F);

        g.setFont(F_TITLE);
        g.setColor(new Color(B_WHITE, true));
        g.drawString("blur", px + 18, py + 26);
        g.setFont(F_TINY);
        g.setColor(new Color(B_MUTED, true));
        g.drawString("v" + BlurConfig.UPSTREAM_VERSION, px + 50, py + 26);

        // Upstream-style tabs: render queue | config
        drawMonoBtn(g, px + 92, py + 10, 92, 24, "render queue", subPage == SubPage.RENDER, true, hx, hy, null,
            () -> { showClipPicker = false; subPage = SubPage.RENDER; });
        drawMonoBtn(g, px + 190, py + 10, 70, 24, "config", subPage == SubPage.CONFIG, true, hx, hy, null,
            () -> { showClipPicker = false; subPage = SubPage.CONFIG; });

        // Runtime status pill
        String rt = BlurRuntimeManager.instance().runtimeStatus().toLowerCase(Locale.ROOT);
        boolean ready = rt.contains("tools detected");
        g.setFont(F_TINY);
        g.setColor(new Color(ready ? B_OK : B_ERR, true));
        String shortRt = ellipsize(g.getFontMetrics(), rt, 225);
        g.drawString(shortRt, px + 272, py + 26);

        // Config selector on header right
        List<String> names = configNames(gameDir);
        String cfgText = selectedConfigName == null ? "config: none (create in config tab)" : "config: " + selectedConfigName;
        int cfgBtnW = 190;
        drawMonoBtn(g, px + pw - cfgBtnW - 96, py + 10, cfgBtnW, 24, cfgText, false, true, hx, hy, null, () -> {
            if (names.isEmpty()) {
                subPage = SubPage.CONFIG;
                toast("create your own blur config first");
            } else {
                int idx = names.indexOf(selectedConfigName);
                selectConfig(gameDir, names.get((idx + 1) % names.size()));
            }
        });

        drawMonoBtn(g, px + pw - 90, py + 10, 76, 24, "exports", false, true, hx, hy, null, () -> {
            File out = new File(ReplaySession.replaysDir(gameDir), "blur-exports");
            if (!out.isDirectory()) out.mkdirs();
            try { if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(out); } catch (Throwable ignored) {}
        });
    }

    private void drawRenderView(Graphics2D g, File gameDir, int px, int py, int pw, int ph, int hx, int hy) {
        // Action strip matching upstream main screen ("open file", "add studio clip", etc.)
        int barX = px + 14, barY = py + 8, barW = pw - 28;
        fillRound(g, barX, barY, barW, 44, 6, B_SURFACE);
        drawRound(g, barX, barY, barW, 44, 6, B_BORDER, 1F);

        drawMonoBtn(g, barX + 10, barY + 10, 128, 24, "add studio clip", showClipPicker, true, hx, hy, null,
            () -> {
                showClipPicker = !showClipPicker;
                if (showClipPicker && !pickerLoading) {
                    pickerOffset = 0;
                    pickerFiles = java.util.Collections.emptyList();
                    pickerLoading = true;
                    dev.aether.fabric.util.AetherExecutors.io().execute(() -> {
                        try { pickerResult = collectAvailableClips(gameDir); }
                        catch (RuntimeException e) { pickerResult = java.util.Collections.emptyList(); }
                    });
                }
            });

        drawMonoBtn(g, barX + 144, barY + 10, 96, 24, "open file...", false, true, hx, hy, null,
            () -> pickExternalVideoAndQueue(gameDir));

        drawMonoBtn(g, barX + 246, barY + 10, 102, 24, "open config", false, true, hx, hy, null,
            () -> subPage = SubPage.CONFIG);

        if (feedbackMessage != null && System.currentTimeMillis() < feedbackUntilMs) {
            g.setFont(F_TINY);
            g.setColor(new Color(B_WHITE, true));
            g.drawString(ellipsize(g.getFontMetrics(), feedbackMessage, 320), barX + 360, barY + 26);
        } else {
            g.setFont(F_TINY);
            g.setColor(new Color(B_MUTED, true));
            g.drawString("user configs only · upstream CLI execution · originals preserved", barX + 360, barY + 26);
        }

        // Queue box
        int qy = barY + 54, qh = ph - 64;
        fillRound(g, barX, qy, barW, qh, 6, B_SURFACE);
        drawRound(g, barX, qy, barW, qh, 6, B_BORDER, 1F);

        List<BlurJob> jobs = BlurRuntimeManager.instance().jobs();
        if (jobs.isEmpty()) {
            g.setFont(F_BODY);
            g.setColor(new Color(B_MUTED, true));
            String msg = selectedConfigName == null
                ? "no user configs found — open 'config' tab to create one before queueing videos"
                : "render queue empty — click 'add studio clip' or 'open file...' to render with '" + selectedConfigName + "'";
            FontMetrics fm = g.getFontMetrics();
            g.drawString(msg, barX + (barW - fm.stringWidth(msg)) / 2, qy + qh / 2 - 4);
            return;
        }

        int visibleTop = qy + 10;
        g.setClip(barX + 4, visibleTop, barW - 8, qh - 20);
        int rowY = visibleTop - queueScroll;
        for (BlurJob job : jobs) {
            if (rowY + 68 >= visibleTop && rowY <= qy + qh) {
                drawJobCard(g, gameDir, barX + 10, rowY, barW - 20, job, hx, hy);
            }
            rowY += 74;
        }
        g.setClip(null);
    }

    private void drawJobCard(Graphics2D g, File gameDir, int x, int y, int w, BlurJob job, int hx, int hy) {
        fillRound(g, x, y, w, 66, 6, B_ELEVATED);
        drawRound(g, x, y, w, 66, 6, B_BORDER, 1F);

        g.setFont(F_TITLE);
        g.setColor(new Color(B_WHITE, true));
        java.awt.image.BufferedImage preview = job.previewImage;
        if (preview != null) {
            double scale = Math.min(88.0 / preview.getWidth(), 52.0 / preview.getHeight());
            int pw = Math.max(1, (int) (preview.getWidth() * scale));
            int ph = Math.max(1, (int) (preview.getHeight() * scale));
            g.drawImage(preview, x + 52 - pw / 2, y + 33 - ph / 2, pw, ph, null);
            x += 96;
            w -= 96;
        }
        g.drawString(ellipsize(g.getFontMetrics(), job.inputFile.getName(), w - 318), x + 12, y + 22);

        g.setFont(F_TINY);
        g.setColor(new Color(B_MUTED, true));
        String meta = "config: " + job.configName + "  ·  " + job.status.name().toLowerCase(Locale.ROOT);
        if (job.status == JobStatus.FAILED && job.statusDetail != null) meta = job.statusDetail;
        if (job.totalFrames > 0 && job.status != JobStatus.FAILED) {
            meta += String.format(Locale.ROOT, "  ·  frame %d/%d", job.currentFrame, job.totalFrames);
        }
        if (job.renderFps > 0.1F && job.status == JobStatus.RUNNING) {
            meta += String.format(Locale.ROOT, "  ·  %.1f fps", job.renderFps);
            if (job.totalFrames > job.currentFrame) {
                int remSec = Math.round((job.totalFrames - job.currentFrame) / job.renderFps);
                meta += "  ·  ~" + fmtSec(remSec) + " left";
            }
        }
        g.drawString(ellipsize(g.getFontMetrics(), meta, w - 230), x + 12, y + 38);

        // Progress bar
        int barX = x + 12, barY = y + 48, barW = w - 230, barH = 6;
        fillRound(g, barX, barY, barW, barH, 3, B_BG);
        float p = job.status == JobStatus.COMPLETED ? 1F : Math.max(0F, Math.min(1F, job.progress));
        if (p > 0F) {
            int fillCol = job.status == JobStatus.FAILED ? B_ERR : (job.status == JobStatus.COMPLETED ? B_OK : B_WHITE);
            fillRound(g, barX, barY, Math.max(6, Math.round(barW * p)), barH, 3, fillCol);
        }

        // Action buttons
        int bx = x + w - 208;
        if (job.status == JobStatus.RUNNING || job.status == JobStatus.QUEUED || job.status == JobStatus.DEFERRED) {
            drawMonoBtn(g, bx + 64, y + 20, 68, 26, "cancel", false, true, hx, hy, null,
                () -> BlurRuntimeManager.instance().cancel(job));
        } else {
            if (job.status == JobStatus.FAILED || job.status == JobStatus.CANCELLED) {
                drawMonoBtn(g, bx, y + 20, 62, 26, "retry", false, true, hx, hy, null,
                    () -> BlurRuntimeManager.instance().retry(gameDir, job));
            } else if (job.status == JobStatus.COMPLETED && job.outputFile != null) {
                drawMonoBtn(g,bx-88,y+20,80,26,"compare",false,true,hx,hy,null,()->compare=job);
                drawMonoBtn(g, bx, y + 20, 62, 26, "open", false, true, hx, hy, null, () -> {
                    try {
                        if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(job.outputFile.getParentFile());
                    } catch (Throwable ignored) {}
                });
            }
            drawMonoBtn(g, bx + 68, y + 20, 68, 26, "remove", false, true, hx, hy, null,
                () -> BlurRuntimeManager.instance().removeJob(job));
        }
        drawMonoBtn(g, bx + 142, y + 20, 56, 26, Math.round(p * 100) + "%", false, false, hx, hy, null, () -> {});
    }

    private void drawConfigView(Graphics2D g, File gameDir, int px, int py, int pw, int ph, int hx, int hy) {
        // Left sidebar: user-created config list (strictly NO Aether presets)
        int sideX = px + 10, sideY = py + 8, sideW = 196, sideH = ph - 16;
        fillRound(g, sideX, sideY, sideW, sideH, 6, B_SURFACE);
        drawRound(g, sideX, sideY, sideW, sideH, 6, B_BORDER, 1F);

        g.setFont(F_SMALL);
        g.setColor(new Color(B_MUTED, true));
        g.drawString("configs (user)", sideX + 12, sideY + 20);

        drawMonoBtn(g, sideX + 10, sideY + 28, 86, 22, "+ new", false, true, hx, hy, null, () -> {
            try {
                String created = BlurConfigStore.createBlank(gameDir, "config");
                selectConfig(gameDir, created);
                toast("created " + created + ".cfg from upstream defaults");
            } catch (IOException e) { toast("error: " + e.getMessage()); }
        });
        drawMonoBtn(g, sideX + 100, sideY + 28, 86, 22, "import", false, true, hx, hy, null,
            () -> importExternalConfig(gameDir));

        boolean hasSel = selectedConfigName != null;
        drawMonoBtn(g, sideX + 10, sideY + 54, 56, 22, "dup", false, hasSel, hx, hy, null, () -> {
            if (!hasSel) return;
            try {
                String dup = BlurConfigStore.duplicate(gameDir, selectedConfigName);
                selectConfig(gameDir, dup);
            } catch (IOException e) { toast("dup failed"); }
        });
        drawMonoBtn(g, sideX + 70, sideY + 54, 56, 22, renamingMode ? "apply" : "rename", renamingMode, hasSel, hx, hy, null, () -> {
            if (!hasSel) return;
            if (!renamingMode) {
                renamingMode = true;
                renameText = selectedConfigName;
                activeTextKey = "__rename";
                textBuffer = selectedConfigName;
            } else {
                commitRename(gameDir);
            }
        });
        drawMonoBtn(g, sideX + 130, sideY + 54, 56, 22, "del", false, hasSel, hx, hy, null, () -> {
            if (!hasSel) return;
            String old = selectedConfigName;
            if (BlurConfigStore.delete(gameDir, old)) {
                selectedConfigName = null;
                refreshNamesAt = 0;
                ensureLoaded(gameDir);
                toast("deleted " + old);
            }
        });

        int listY = sideY + 86;
        if (renamingMode) {
            fillRound(g, sideX + 10, listY, sideW - 20, 22, 4, B_ELEVATED);
            drawRound(g, sideX + 10, listY, sideW - 20, 22, 4, B_WHITE, 1F);
            g.setFont(F_TINY);
            g.setColor(new Color(B_WHITE, true));
            g.drawString(textBuffer + "_", sideX + 16, listY + 15);
            listY += 28;
        }

        List<String> names = configNames(gameDir);
        if (names.isEmpty()) {
            g.setFont(F_TINY);
            g.setColor(new Color(B_DIM, true));
            g.drawString("click '+ new' to create a", sideX + 14, listY + 16);
            g.drawString("user configuration.", sideX + 14, listY + 30);
        } else {
            for (String n : names) {
                if (listY + 26 > sideY + sideH - 8) break;
                boolean act = n.equals(selectedConfigName);
                drawMonoBtn(g, sideX + 10, listY, sideW - 20, 24, n, act, true, hx, hy, null,
                    () -> selectConfig(gameDir, n));
                listY += 28;
            }
        }

        // Center options column + Right weighting graph & option info (matching upstream configs.cpp)
        int midX = sideX + sideW + 10;
        int rightW = 328;
        int midW = pw - (midX - px) - rightW - 20;
        int midH = sideH - 42;

        fillRound(g, midX, sideY, midW, midH, 6, B_SURFACE);
        drawRound(g, midX, sideY, midW, midH, 6, B_BORDER, 1F);

        if (selectedConfigName == null) {
            g.setFont(F_BODY);
            g.setColor(new Color(B_MUTED, true));
            g.drawString("create or import a .cfg file on the left to configure blur settings.", midX + 18, sideY + 34);
        } else {
            drawOptionsList(g, midX, sideY, midW, midH, hx, hy);
        }

        // Bottom config nav bar: Save | Reset changes | Restore defaults | Export
        int botY = sideY + midH + 6;
        fillRound(g, midX, botY, midW + rightW + 10, 36, 6, B_SURFACE);
        drawRound(g, midX, botY, midW + rightW + 10, 36, 6, B_BORDER, 1F);

        drawMonoBtn(g, midX + 8, botY + 6, 86, 24, dirtyConfig ? "save *" : "save", dirtyConfig, hasSel, hx, hy, null, () -> {
            if (!hasSel) return;
            commitActiveText();
            try {
                BlurConfigStore.save(gameDir, selectedConfigName, draftConfig);
                savedConfig = draftConfig.copy();
                dirtyConfig = false;
                toast("saved " + selectedConfigName + ".cfg");
            } catch (IOException e) { toast("save failed: " + e.getMessage()); }
        });
        drawMonoBtn(g, midX + 100, botY + 6, 114, 24, "reset changes", false, hasSel && dirtyConfig, hx, hy, null, () -> {
            draftConfig = savedConfig.copy();
            dirtyConfig = false;
            activeTextKey = null;
            toast("changes reset");
        });
        drawMonoBtn(g, midX + 220, botY + 6, 126, 24, "restore defaults", false, hasSel, hx, hy, null, () -> {
            draftConfig = new BlurConfig();
            dirtyConfig = true;
            activeTextKey = null;
            toast("restored upstream v" + BlurConfig.UPSTREAM_VERSION + " defaults (unsaved)");
        });
        drawMonoBtn(g, midX + 352, botY + 6, 102, 24, "open folder", false, true, hx, hy, null, () -> {
            try { if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(BlurConfigStore.configsDir(gameDir)); }
            catch (Throwable ignored) {}
        });

        List<String> errs = draftConfig.validate(false);
        g.setFont(F_TINY);
        g.setColor(new Color(errs.isEmpty() ? B_OK : B_ERR, true));
        String vMsg = errs.isEmpty() ? "valid [blur v" + BlurConfig.UPSTREAM_VERSION + "]" : ellipsize(g.getFontMetrics(), errs.get(0), 270);
        g.drawString(vMsg, midX + 464, botY + 22);

        // Right column: weightings graph / raw cfg + option information
        int rightX = midX + midW + 10;
        int graphH = Math.max(210, midH - 134);
        fillRound(g, rightX, sideY, rightW, graphH, 6, B_SURFACE);
        drawRound(g, rightX, sideY, rightW, graphH, 6, B_BORDER, 1F);
        drawRightTopCard(g, rightX, sideY, rightW, graphH, hx, hy);

        int infoY = sideY + graphH + 8;
        int infoH = midH - graphH - 8;
        fillRound(g, rightX, infoY, rightW, infoH, 6, B_SURFACE);
        drawRound(g, rightX, infoY, rightW, infoH, 6, B_BORDER, 1F);
        drawOptionInfoCard(g, rightX, infoY, rightW, infoH);
    }

    private void drawOptionsList(Graphics2D g, int x, int y, int w, int h, int hx, int hy) {
        List<OptionRow> rows = buildVisibleRows();
        g.setClip(x + 2, y + 6, w - 4, h - 12);
        int ry = y + 10 - configScroll;
        for (OptionRow r : rows) {
            if ("SECTION".equals(r.kind)) {
                if (ry + 24 >= y && ry <= y + h) {
                    g.setFont(F_SMALL);
                    g.setColor(new Color(B_WHITE, true));
                    g.drawString("- " + r.label, x + 14, ry + 16);
                    g.setColor(new Color(B_BORDER, true));
                    g.drawLine(x + 14, ry + 22, x + w - 16, ry + 22);
                }
                ry += 28;
                continue;
            }
            if (ry + 28 >= y && ry <= y + h) {
                boolean hov = hx >= x + 8 && hx <= x + w - 14 && hy >= ry && hy <= ry + 24;
                if (hov) hoveredOptionKey = r.key;
                fillRound(g, x + 10, ry, w - 20, 24, 4, hov ? B_ELEVATED : B_BG);
                g.setFont(F_TINY);
                g.setColor(new Color(B_MUTED, true));
                g.drawString(r.label, x + 18, ry + 15);

                int ctrlX = x + w - 178, ctrlW = 158;
                if ("BOOL".equals(r.kind)) {
                    boolean val = getBool(r.key);
                    int boxX = x + w - 34;
                    fillRound(g, boxX, ry + 4, 16, 16, 3, val ? B_WHITE : B_ELEVATED);
                    drawRound(g, boxX, ry + 4, 16, 16, 3, val ? B_WHITE : B_BORDER_STRONG, 1F);
                    if (val) {
                        g.setColor(new Color(B_BG, true));
                        g.setStroke(new BasicStroke(1.8F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                        g.drawLine(boxX + 4, ry + 12, boxX + 7, ry + 15);
                        g.drawLine(boxX + 7, ry + 15, boxX + 12, ry + 8);
                    }
                    rects.add(new ClickRect(x + 10, ry, w - 20, 24, r.key, () -> {
                        setBool(r.key, !val);
                        dirtyConfig = true;
                    }));
                } else if ("CHOICE".equals(r.kind)) {
                    String cur = getString(r.key);
                    drawMonoBtn(g, ctrlX, ry + 2, ctrlW, 20, cur, false, true, hx, hy, r.key, () -> {
                        int idx = r.choices.indexOf(cur);
                        setString(r.key, r.choices.get((idx + 1) % r.choices.size()));
                        dirtyConfig = true;
                    });
                } else if ("INT".equals(r.kind) || "FLOAT".equals(r.kind)) {
                    String valStr = r.key.equals(activeTextKey) ? textBuffer + "_" : getString(r.key);
                    drawMonoBtn(g, ctrlX, ry + 2, 22, 20, "-", false, true, hx, hy, r.key,
                        () -> nudgeNumeric(r.key, -r.step, r.min, r.max, "INT".equals(r.kind)));
                    drawMonoBtn(g, ctrlX + 24, ry + 2, ctrlW - 48, 20, valStr, r.key.equals(activeTextKey), true, hx, hy, r.key, () -> {
                        commitActiveText();
                        activeTextKey = r.key;
                        textBuffer = getString(r.key);
                    });
                    drawMonoBtn(g, ctrlX + ctrlW - 22, ry + 2, 22, 20, "+", false, true, hx, hy, r.key,
                        () -> nudgeNumeric(r.key, r.step, r.min, r.max, "INT".equals(r.kind)));
                } else {
                    String valStr = r.key.equals(activeTextKey) ? textBuffer + "_" : getString(r.key);
                    drawMonoBtn(g, ctrlX, ry + 2, ctrlW, 20, valStr.isEmpty() ? "(empty)" : valStr, r.key.equals(activeTextKey), true, hx, hy, r.key, () -> {
                        commitActiveText();
                        activeTextKey = r.key;
                        textBuffer = getString(r.key);
                    });
                }
            }
            ry += 27;
        }
        g.setClip(null);
    }

    private void drawRightTopCard(Graphics2D g, int x, int y, int w, int h, int hx, int hy) {
        g.setFont(F_SMALL);
        g.setColor(new Color(B_WHITE, true));
        g.drawString(showRawPreview ? "raw config" : "weightings", x + 14, y + 20);
        drawMonoBtn(g, x + w - 96, y + 6, 84, 20, showRawPreview ? "graph" : "raw cfg", false, true, hx, hy, null,
            () -> showRawPreview = !showRawPreview);

        if (showRawPreview) {
            if (rawRevision != editRevision) {
                rawText = draftConfig.generateConfigString(false);
                rawRevision = editRevision;
            }
            String raw = rawText;
            String[] lines = raw.split("\n");
            g.setFont(F_TINY);
            g.setColor(new Color(B_MUTED, true));
            int ly = y + 40;
            g.setClip(x + 8, y + 30, w - 16, h - 38);
            for (String line : lines) {
                if (ly > y + h - 8) break;
                g.drawString(ellipsize(g.getFontMetrics(), line, w - 24), x + 12, ly);
                ly += 13;
            }
            g.setClip(null);
            return;
        }

        // Weightings live plot matching upstream components/configs/preview.cpp
        int gx = x + 18, gy = y + 38, gw = w - 36, gh = h - 68;
        fillRound(g, gx, gy, gw, gh, 4, B_BG);
        drawRound(g, gx, gy, gw, gh, 4, B_BORDER, 1F);

        g.setColor(new Color(0x20FFFFFF, true));
        for (int i = 1; i <= 3; i++) {
            int lineY = gy + gh * i / 4;
            g.drawLine(gx, lineY, gx + gw, lineY);
        }

        double[] weights = BlurWeightingMath.computeWeights(draftConfig, 24);
        Path2D.Float line = new Path2D.Float();
        Path2D.Float area = new Path2D.Float();
        for (int i = 0; i < weights.length; i++) {
            float px = gx + 10 + (gw - 20) * (i / (float) (weights.length - 1));
            float py = gy + gh - 12 - (float) (weights[i] * (gh - 24));
            if (i == 0) {
                line.moveTo(px, py);
                area.moveTo(px, gy + gh - 12);
                area.lineTo(px, py);
            } else {
                line.lineTo(px, py);
                area.lineTo(px, py);
            }
            if (i == weights.length - 1) {
                area.lineTo(px, gy + gh - 12);
                area.closePath();
            }
        }
        g.setColor(new Color(0x28FFFFFF, true));
        g.fill(area);
        g.setColor(new Color(B_WHITE, true));
        g.setStroke(new BasicStroke(1.8F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(line);

        g.setFont(F_TINY);
        g.setColor(new Color(B_MUTED, true));
        g.drawString("mode: " + draftConfig.blurWeighting + "   amount: " + draftConfig.blurAmount, gx, y + h - 10);
    }

    private void drawOptionInfoCard(Graphics2D g, int x, int y, int w, int h) {
        g.setFont(F_SMALL);
        g.setColor(new Color(B_WHITE, true));
        g.drawString("option information", x + 14, y + 20);

        String desc = OPTION_INFO.getOrDefault(hoveredOptionKey, "hover over an option to view upstream Blur documentation.");
        g.setFont(F_TINY);
        g.setColor(new Color(B_MUTED, true));
        drawWrapped(g, desc, x + 14, y + 40, w - 28, 14);
    }

    private void drawClipPickerOverlay(Graphics2D g, File gameDir, int px, int py, int pw, int ph, int hx, int hy) {
        int mw = 540, mh = 340;
        int mx = px + (pw - mw) / 2, my = py + (ph - mh) / 2;
        fillRound(g, mx, my, mw, mh, 8, B_ELEVATED);
        drawRound(g, mx, my, mw, mh, 8, B_BORDER_STRONG, 1F);

        g.setFont(F_TITLE);
        g.setColor(new Color(B_WHITE, true));
        g.drawString("select studio recording or highlight", mx + 16, my + 26);
        drawMonoBtn(g, mx + mw - 78, my + 10, 64, 22, "close", false, true, hx, hy, null, () -> showClipPicker = false);

        List<File> sources = pickerFiles;
        if (sources.isEmpty()) {
            g.setFont(F_BODY);
            g.setColor(new Color(B_MUTED, true));
            g.drawString(pickerLoading ? "Loading recordings…" : "No recordings or highlights found.", mx + 18, my + 74);
            return;
        }
        if (sources.size() > PICKER_ROWS) {
            g.setFont(F_TINY);
            g.setColor(new Color(B_MUTED, true));
            g.drawString((pickerOffset + 1) + "–" + Math.min(sources.size(), pickerOffset + PICKER_ROWS)
                + " / " + sources.size(), mx + mw - 164, my + 24);
        }
        int ry = my + 46;
        for (int i = pickerOffset; i < sources.size(); i++) {
            File f = sources.get(i);
            if (ry + 28 > my + mh - 12) break;
            String tag = f.getParentFile() != null && "highlights".equalsIgnoreCase(f.getParentFile().getName()) ? "[autoclip] " : "[studio] ";
            drawMonoBtn(g, mx + 14, ry, mw - 28, 26, tag + f.getName(), false, true, hx, hy, null, () -> {
                showClipPicker = false;
                BlurRuntimeManager.instance().enqueueWithConfigName(gameDir, f, selectedConfigName);
                if (selectedConfigName == null) subPage = SubPage.CONFIG;
            });
            ry += 30;
        }
    }

    private List<File> collectAvailableClips(File gameDir) {
        List<File> out = new ArrayList<File>();
        File hlDir = new File(ReplaySession.replaysDir(gameDir), "highlights");
        File[] hl = hlDir.listFiles((d, n) -> n.endsWith(".mp4") || n.endsWith(".mkv"));
        if (hl != null) for (File f : hl) out.add(f);
        for (File rec : ReplaySession.listRecordings(gameDir)) {
            File mp4 = ReplaySession.mp4FileFor(rec);
            if (mp4 != null && mp4.isFile()) out.add(mp4);
            else {
                File vid = ReplaySession.videoFileFor(rec);
                if (vid.isFile()) out.add(vid);
            }
        }
        return out;
    }

    private void pickExternalVideoAndQueue(File gameDir) {
        if (selectedConfigName == null) {
            toast("create a config first in the config tab");
            subPage = SubPage.CONFIG;
            return;
        }
        try {
            FileDialog fd = new FileDialog((Frame) null, "Select video for Tekno's Blur", FileDialog.LOAD);
            fd.setVisible(true);
            String file = fd.getFile();
            String dir = fd.getDirectory();
            fd.dispose();
            if (file != null && dir != null) {
                BlurRuntimeManager.instance().enqueueWithConfigName(gameDir, new File(dir, file), selectedConfigName);
            }
        } catch (Throwable t) {
            toast("file picker unavailable in headless mode");
        }
    }

    private void importExternalConfig(File gameDir) {
        try {
            FileDialog fd = new FileDialog((Frame) null, "Import upstream Blur .cfg", FileDialog.LOAD);
            fd.setFile("*.cfg");
            fd.setVisible(true);
            String file = fd.getFile();
            String dir = fd.getDirectory();
            fd.dispose();
            if (file != null && dir != null) {
                String name = BlurConfigStore.importFile(gameDir, new File(dir, file));
                selectConfig(gameDir, name);
                toast("imported " + name + ".cfg");
            }
        } catch (Throwable t) {
            toast("import failed: " + t.getMessage());
        }
    }

    boolean pickerOpen() {
        return showClipPicker || compare!=null;
    }

    boolean handleClick(int px, int py, int btn, File gameDir) {
        for (int i = rects.size() - 1; i >= 0; i--) {
            ClickRect r = rects.get(i);
            if (px >= r.x && px <= r.x + r.w && py >= r.y && py <= r.y + r.h) {
                if (r.optionKey != null) hoveredOptionKey = r.optionKey;
                editRevision++;
                boolean modal = pickerOpen();
                r.action.run();
                if (modal != pickerOpen()) rects.clear();
                return true;
            }
        }
        return showClipPicker || compare!=null;
    }

    boolean handleWheel(int wheel) {
        if(compare!=null) return true;
        if (showClipPicker) {
            pickerOffset = Math.max(0, Math.min(pickerFiles.size() - PICKER_ROWS,
                pickerOffset - Integer.signum(wheel)));
            return true;
        }
        int delta = wheel < 0 ? 40 : -40;
        if (subPage == SubPage.CONFIG) {
            configScroll = Math.max(0, configScroll + delta);
        } else {
            queueScroll = Math.max(0, queueScroll + delta);
        }
        return true;
    }

    boolean handleKey(char typedChar, int keyCode, File gameDir) {
        if(compare!=null) {
            if(keyCode==Keyboard.KEY_ESCAPE) {compare=null;rects.clear();}
            return true;
        }
        if (showClipPicker) {
            if (keyCode == Keyboard.KEY_ESCAPE) { showClipPicker = false; rects.clear(); }
            return true;
        }
        if (activeTextKey == null) return false;
        if (keyCode == Keyboard.KEY_ESCAPE) {
            activeTextKey = null;
            renamingMode = false;
            return true;
        }
        if (keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER) {
            if ("__rename".equals(activeTextKey)) commitRename(gameDir);
            else commitActiveText();
            return true;
        }
        if (keyCode == Keyboard.KEY_BACK && !textBuffer.isEmpty()) {
            textBuffer = textBuffer.substring(0, textBuffer.length() - 1);
            return true;
        }
        if (typedChar >= 32 && typedChar < 127 && textBuffer.length() < 96) {
            textBuffer += typedChar;
            return true;
        }
        return true;
    }

    private void commitRename(File gameDir) {
        renamingMode = false;
        String target = BlurConfigStore.sanitizeName(textBuffer);
        if (selectedConfigName != null && !target.equals(selectedConfigName)) {
            if (BlurConfigStore.rename(gameDir, selectedConfigName, target)) {
                refreshNamesAt = 0;
                selectedConfigName = target;
                toast("renamed to " + target);
            } else {
                toast("rename failed (already exists?)");
            }
        }
        activeTextKey = null;
    }

    private void commitActiveText() {
        if (activeTextKey == null || "__rename".equals(activeTextKey)) return;
        editRevision++;
        setString(activeTextKey, textBuffer);
        dirtyConfig = true;
        activeTextKey = null;
    }

    private List<OptionRow> buildVisibleRows() {
        List<OptionRow> list = new ArrayList<OptionRow>();
        list.add(sec("blur"));
        list.add(bool("blur", "blur"));
        if (draftConfig.blur) {
            list.add(flt("blurAmount", "blur amount", 0.1F, 0F, 5F));
            list.add(itg("blurOutputFps", "blur output fps", 10, 1, 240));
            if ("custom_weights".equals(draftConfig.blurWeighting)) {
                list.add(str("blurWeighting", "blur weighting"));
            } else {
                list.add(choice("blurWeighting", "blur weighting", BlurConfig.WEIGHTING_MODES));
            }
            list.add(flt("blurGamma", "blur gamma", 0.1F, 0.1F, 4F));
        }

        list.add(sec("interpolation"));
        list.add(bool("interpolate", "interpolate"));
        if (draftConfig.interpolate) {
            list.add(str("interpolatedFps", "interpolated fps"));
            list.add(choice("interpolationMethod", "interpolation method", BlurConfig.INTERP_METHODS));
            list.add(bool("preInterpolate", "pre-interpolate"));
            if (draftConfig.preInterpolate) {
                list.add(str("preInterpolatedFps", "pre-interpolated fps"));
            }
        }

        list.add(sec("deduplication"));
        list.add(bool("deduplicate", "deduplicate"));
        if (draftConfig.deduplicate) {
            list.add(choice("deduplicateMethod", "deduplicate method", BlurConfig.DEDUP_METHODS));
        }

        list.add(sec("rendering"));
        list.add(choice("encodePreset", "encode preset", BlurConfig.ENCODE_PRESETS));
        list.add(itg("quality", "quality", 1, 0, 51));
        list.add(bool("preview", "preview"));
        list.add(bool("detailedFilenames", "detailed filenames"));
        list.add(bool("copyDates", "copy dates"));

        list.add(sec("gpu acceleration"));
        list.add(bool("gpuDecoding", "gpu decoding"));
        list.add(bool("gpuInterpolation", "gpu interpolation"));
        list.add(bool("gpuEncoding", "gpu encoding"));
        list.add(choice("gpuType", "gpu type", BlurConfig.GPU_TYPES));
        list.add(itg("rifeGpuIndex", "rife gpu index", 1, -1, 7));

        list.add(sec("timescale"));
        list.add(bool("timescale", "timescale"));
        if (draftConfig.timescale) {
            list.add(flt("inputTimescale", "input timescale", 0.1F, 0.05F, 10F));
            list.add(flt("outputTimescale", "output timescale", 0.1F, 0.05F, 10F));
            list.add(bool("outputTimescaleAudioPitch", "adjust audio pitch"));
        }

        list.add(sec("filters"));
        list.add(bool("filters", "filters"));
        if (draftConfig.filters) {
            list.add(flt("brightness", "brightness", 0.05F, 0F, 3F));
            list.add(flt("saturation", "saturation", 0.05F, 0F, 3F));
            list.add(flt("contrast", "contrast", 0.05F, 0F, 3F));
        }

        list.add(sec("advanced"));
        list.add(bool("overrideAdvanced", "advanced"));
        if (draftConfig.overrideAdvanced) {
            list.add(str("videoContainer", "video container"));
            list.add(itg("deduplicateRange", "deduplicate range", 1, 1, 20));
            list.add(str("deduplicateThreshold", "deduplicate threshold"));
            list.add(str("ffmpegOverride", "custom ffmpeg filters"));
            list.add(bool("debug", "debug"));
            list.add(flt("blurWeightingGaussianStdDev", "gaussian std dev", 0.1F, 0.05F, 10F));
            list.add(flt("blurWeightingGaussianMean", "gaussian mean", 0.1F, -5F, 5F));
            list.add(str("blurWeightingGaussianBound", "gaussian bound"));
            list.add(choice("svpInterpolationPreset", "svp preset", BlurConfig.SVP_PRESETS));
            list.add(choice("svpInterpolationAlgorithm", "svp algorithm", BlurConfig.SVP_ALGORITHMS));
            list.add(choice("interpolationBlockSize", "interp block size", BlurConfig.INTERP_BLOCK_SIZES));
            list.add(itg("interpolationMaskArea", "interp mask area", 1, 0, 500));
            list.add(str("rifeModel", "rife model"));
            list.add(bool("manualSvp", "manual svp"));
            if (draftConfig.advanced.manualSvp) {
                list.add(str("superString", "super string"));
                list.add(str("vectorsString", "vectors string"));
                list.add(str("smoothString", "smooth string"));
            }
        }
        return list;
    }

    private static OptionRow sec(String label) { return new OptionRow(label, label, "SECTION", null, 0, 0, 0); }
    private static OptionRow bool(String key, String label) { return new OptionRow(key, label, "BOOL", null, 0, 0, 0); }
    private static OptionRow choice(String key, String label, List<String> ch) { return new OptionRow(key, label, "CHOICE", ch, 0, 0, 0); }
    private static OptionRow itg(String key, String label, int step, int min, int max) { return new OptionRow(key, label, "INT", null, step, min, max); }
    private static OptionRow flt(String key, String label, float step, float min, float max) { return new OptionRow(key, label, "FLOAT", null, step, min, max); }
    private static OptionRow str(String key, String label) { return new OptionRow(key, label, "STRING", null, 0, 0, 0); }

    private void nudgeNumeric(String key, float delta, float min, float max, boolean isInt) {
        try {
            float cur = Float.parseFloat(getString(key));
            float next = Math.max(min, Math.min(max, cur + delta));
            if (isInt) setString(key, String.valueOf(Math.round(next)));
            else setString(key, String.format(Locale.ROOT, "%.2f", next).replaceAll("0+$", "").replaceAll("\\.$", ""));
            dirtyConfig = true;
        } catch (NumberFormatException ignored) {}
    }

    private boolean getBool(String k) {
        switch (k) {
            case "blur": return draftConfig.blur;
            case "interpolate": return draftConfig.interpolate;
            case "preInterpolate": return draftConfig.preInterpolate;
            case "deduplicate": return draftConfig.deduplicate;
            case "preview": return draftConfig.preview;
            case "detailedFilenames": return draftConfig.detailedFilenames;
            case "copyDates": return draftConfig.copyDates;
            case "gpuDecoding": return draftConfig.gpuDecoding;
            case "gpuInterpolation": return draftConfig.gpuInterpolation;
            case "gpuEncoding": return draftConfig.gpuEncoding;
            case "timescale": return draftConfig.timescale;
            case "outputTimescaleAudioPitch": return draftConfig.outputTimescaleAudioPitch;
            case "filters": return draftConfig.filters;
            case "overrideAdvanced": return draftConfig.overrideAdvanced;
            case "debug": return draftConfig.advanced.debug;
            case "manualSvp": return draftConfig.advanced.manualSvp;
            default: return false;
        }
    }

    private void setBool(String k, boolean v) {
        switch (k) {
            case "blur": draftConfig.blur = v; break;
            case "interpolate": draftConfig.interpolate = v; break;
            case "preInterpolate": draftConfig.preInterpolate = v; break;
            case "deduplicate": draftConfig.deduplicate = v; break;
            case "preview": draftConfig.preview = v; break;
            case "detailedFilenames": draftConfig.detailedFilenames = v; break;
            case "copyDates": draftConfig.copyDates = v; break;
            case "gpuDecoding": draftConfig.gpuDecoding = v; break;
            case "gpuInterpolation": draftConfig.gpuInterpolation = v; break;
            case "gpuEncoding": draftConfig.gpuEncoding = v; break;
            case "timescale": draftConfig.timescale = v; break;
            case "outputTimescaleAudioPitch": draftConfig.outputTimescaleAudioPitch = v; break;
            case "filters": draftConfig.filters = v; break;
            case "overrideAdvanced": draftConfig.overrideAdvanced = v; break;
            case "debug": draftConfig.advanced.debug = v; break;
            case "manualSvp": draftConfig.advanced.manualSvp = v; break;
            default: break;
        }
    }

    private String getString(String k) {
        switch (k) {
            case "blurAmount": return fmtF(draftConfig.blurAmount);
            case "blurOutputFps": return String.valueOf(draftConfig.blurOutputFps);
            case "blurWeighting": return draftConfig.blurWeighting;
            case "blurGamma": return fmtF(draftConfig.blurGamma);
            case "interpolatedFps": return draftConfig.interpolatedFps;
            case "interpolationMethod": return draftConfig.interpolationMethod;
            case "preInterpolatedFps": return draftConfig.preInterpolatedFps;
            case "deduplicateMethod": return draftConfig.deduplicateMethod;
            case "encodePreset": return draftConfig.encodePreset;
            case "quality": return String.valueOf(draftConfig.quality);
            case "gpuType": return appSettings.gpuType;
            case "rifeGpuIndex": return String.valueOf(appSettings.rifeGpuIndex);
            case "inputTimescale": return fmtF(draftConfig.inputTimescale);
            case "outputTimescale": return fmtF(draftConfig.outputTimescale);
            case "brightness": return fmtF(draftConfig.brightness);
            case "saturation": return fmtF(draftConfig.saturation);
            case "contrast": return fmtF(draftConfig.contrast);
            case "videoContainer": return draftConfig.advanced.videoContainer;
            case "deduplicateRange": return String.valueOf(draftConfig.advanced.deduplicateRange);
            case "deduplicateThreshold": return draftConfig.advanced.deduplicateThreshold;
            case "ffmpegOverride": return draftConfig.advanced.ffmpegOverride;
            case "blurWeightingGaussianStdDev": return fmtF(draftConfig.advanced.blurWeightingGaussianStdDev);
            case "blurWeightingGaussianMean": return fmtF(draftConfig.advanced.blurWeightingGaussianMean);
            case "blurWeightingGaussianBound": return draftConfig.advanced.blurWeightingGaussianBound;
            case "svpInterpolationPreset": return draftConfig.advanced.svpInterpolationPreset;
            case "svpInterpolationAlgorithm": return draftConfig.advanced.svpInterpolationAlgorithm;
            case "interpolationBlockSize": return draftConfig.advanced.interpolationBlockSize;
            case "interpolationMaskArea": return String.valueOf(draftConfig.advanced.interpolationMaskArea);
            case "rifeModel": return draftConfig.advanced.rifeModel;
            case "superString": return draftConfig.advanced.superString;
            case "vectorsString": return draftConfig.advanced.vectorsString;
            case "smoothString": return draftConfig.advanced.smoothString;
            default: return "";
        }
    }

    private void setString(String k, String v) {
        if (v == null) return;
        String t = v.trim();
        try {
            switch (k) {
                case "blurAmount": draftConfig.blurAmount = Float.parseFloat(t); break;
                case "blurOutputFps": draftConfig.blurOutputFps = Math.max(1, Integer.parseInt(t)); break;
                case "blurWeighting": draftConfig.blurWeighting = t; break;
                case "blurGamma": draftConfig.blurGamma = Float.parseFloat(t); break;
                case "interpolatedFps": draftConfig.interpolatedFps = t; break;
                case "interpolationMethod": draftConfig.interpolationMethod = t; break;
                case "preInterpolatedFps": draftConfig.preInterpolatedFps = t; break;
                case "deduplicateMethod": draftConfig.deduplicateMethod = t; break;
                case "encodePreset": draftConfig.encodePreset = t; break;
                case "quality": draftConfig.quality = Math.max(0, Math.min(51, Integer.parseInt(t))); break;
                case "gpuType": appSettings.gpuType = t; break;
                case "rifeGpuIndex": appSettings.rifeGpuIndex = Integer.parseInt(t); break;
                case "inputTimescale": draftConfig.inputTimescale = Float.parseFloat(t); break;
                case "outputTimescale": draftConfig.outputTimescale = Float.parseFloat(t); break;
                case "brightness": draftConfig.brightness = Float.parseFloat(t); break;
                case "saturation": draftConfig.saturation = Float.parseFloat(t); break;
                case "contrast": draftConfig.contrast = Float.parseFloat(t); break;
                case "videoContainer": draftConfig.advanced.videoContainer = t; break;
                case "deduplicateRange": draftConfig.advanced.deduplicateRange = Math.max(1, Integer.parseInt(t)); break;
                case "deduplicateThreshold": draftConfig.advanced.deduplicateThreshold = t; break;
                case "ffmpegOverride": draftConfig.advanced.ffmpegOverride = v; break;
                case "blurWeightingGaussianStdDev": draftConfig.advanced.blurWeightingGaussianStdDev = Float.parseFloat(t); break;
                case "blurWeightingGaussianMean": draftConfig.advanced.blurWeightingGaussianMean = Float.parseFloat(t); break;
                case "blurWeightingGaussianBound": draftConfig.advanced.blurWeightingGaussianBound = t; break;
                case "svpInterpolationPreset": draftConfig.advanced.svpInterpolationPreset = t; break;
                case "svpInterpolationAlgorithm": draftConfig.advanced.svpInterpolationAlgorithm = t; break;
                case "interpolationBlockSize": draftConfig.advanced.interpolationBlockSize = t; break;
                case "interpolationMaskArea": draftConfig.advanced.interpolationMaskArea = Integer.parseInt(t); break;
                case "rifeModel": draftConfig.advanced.rifeModel = t; break;
                case "superString": draftConfig.advanced.superString = v; break;
                case "vectorsString": draftConfig.advanced.vectorsString = v; break;
                case "smoothString": draftConfig.advanced.smoothString = v; break;
                default: break;
            }
        } catch (NumberFormatException ignored) {}
    }

    private void drawMonoBtn(Graphics2D g, int x, int y, int w, int h, String label,
                             boolean active, boolean enabled, int hx, int hy,
                             String optionKey, Runnable action) {
        boolean hov = enabled && hx >= x && hx <= x + w && hy >= y && hy <= y + h;
        int bg = active ? B_WHITE : (hov ? B_HOVER : B_ELEVATED);
        int border = active ? B_WHITE : (hov ? B_BORDER_STRONG : B_BORDER);
        int fg = !enabled ? B_DIM : (active ? B_BG : B_TEXT);
        fillRound(g, x, y, w, h, 4, bg);
        drawRound(g, x, y, w, h, 4, border, 1F);
        g.setFont(F_TINY);
        FontMetrics fm = g.getFontMetrics();
        String txt = ellipsize(fm, label, Math.max(8, w - 10));
        g.setColor(new Color(fg, true));
        g.drawString(txt, x + (w - fm.stringWidth(txt)) * 0.5F, y + (h + fm.getAscent() - fm.getDescent()) * 0.5F);
        if (enabled) rects.add(new ClickRect(x, y, w, h, optionKey, action));
    }

    private void drawWrapped(Graphics2D g, String text, int x, int y, int maxW, int lineH) {
        FontMetrics fm = g.getFontMetrics();
        StringBuilder line = new StringBuilder();
        int cy = y;
        for (String word : text.split(" ")) {
            if (fm.stringWidth(line + " " + word) > maxW && line.length() > 0) {
                g.drawString(line.toString(), x, cy);
                cy += lineH;
                line = new StringBuilder(word);
            } else {
                if (line.length() > 0) line.append(' ');
                line.append(word);
            }
        }
        if (line.length() > 0) g.drawString(line.toString(), x, cy);
    }

    private void toast(String msg) {
        feedbackMessage = msg;
        feedbackUntilMs = System.currentTimeMillis() + 3500L;
        NotificationService.push(NotificationService.Level.INFO, "Tekno's Blur", msg, 2500L);
    }

    private static String fmtF(float f) {
        if (Math.abs(f - Math.round(f)) < 1e-4F) return String.valueOf(Math.round(f));
        return String.format(Locale.ROOT, "%.3f", f).replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    private static String fmtSec(int sec) {
        if (sec < 60) return sec + "s";
        return (sec / 60) + "m" + String.format(Locale.ROOT, "%02ds", sec % 60);
    }
}
