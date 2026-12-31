package dev.aether.fabric.studio.blur;

import dev.aether.fabric.service.NotificationService;
import dev.aether.fabric.studio.ReplaySession;
import dev.aether.fabric.studio.autoclip.AutoClipConfig;
import dev.aether.fabric.studio.encode.EncoderRegistry;
import dev.aether.fabric.util.AetherExecutors;
import net.minecraft.client.Minecraft;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Discovers upstream Tekno's Blur CLI ({@code blur-cli.exe} / {@code blur-cli}) and executes
 * isolated background rendering jobs with safe non-overwriting temporary outputs, progress parsing,
 * gameplay deferral, and clean cancellation/shutdown cleanup.
 */
public final class BlurRuntimeManager {

    public enum JobStatus { DEFERRED, QUEUED, RUNNING, COMPLETED, FAILED, CANCELLED }

    public static final class BlurJob {
        public final String id;
        public final File inputFile;
        public final String configName;
        public final BlurConfig configSnapshot;
        public File outputFile;
        public volatile JobStatus status = JobStatus.QUEUED;
        public volatile float progress;
        public volatile int currentFrame;
        public volatile int totalFrames;
        public volatile float renderFps;
        public volatile String statusDetail = "Queued";
        volatile Process process;
        public volatile java.awt.image.BufferedImage previewImage;
        volatile boolean executing;
        private boolean automatic;

        BlurJob(String id, File inputFile, String configName, BlurConfig configSnapshot) {
            this.id = id;
            this.inputFile = inputFile;
            this.configName = configName;
            this.configSnapshot = configSnapshot;
        }
    }

    private static final BlurRuntimeManager INSTANCE = new BlurRuntimeManager();
    private static final Pattern FRAME_PATTERN = Pattern.compile("(?:frame\\s+|complete\\s*\\(\\s*)(\\d+)\\s*/\\s*(\\d+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern PCT_PATTERN = Pattern.compile("(\\d+(?:\\.\\d+)?)%");
    private static final Pattern FPS_PATTERN = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*(?:fps|frames per second)", Pattern.CASE_INSENSITIVE);

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(INSTANCE::shutdown, "Aether-Blur-Shutdown"));
    }

    private final List<BlurJob> jobs = new CopyOnWriteArrayList<BlurJob>();
    private final List<BlurJob> visibleJobs = Collections.unmodifiableList(jobs);
    private final java.util.concurrent.atomic.AtomicBoolean probing = new java.util.concurrent.atomic.AtomicBoolean();
    private final Object workerLock = new Object();
    private volatile boolean workerRunning;
    private volatile String cachedCliPath;
    private volatile String cachedStatus = "Not checked";
    private final java.util.concurrent.atomic.AtomicInteger jobSeq = new java.util.concurrent.atomic.AtomicInteger();

    private BlurRuntimeManager() {}

    public static BlurRuntimeManager instance() {
        return INSTANCE;
    }

    public List<BlurJob> jobs() {
        return visibleJobs;
    }

    public String runtimeStatus() {
        return cachedStatus;
    }

    public String findBlurCli(File gameDir) {
        if (cachedCliPath != null && new File(cachedCliPath).isFile()) {
            return cachedCliPath;
        }
        boolean win = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        String exe = win ? "blur-cli.exe" : "blur-cli";
        List<File> candidates = new ArrayList<File>();
        if (gameDir != null) {
            candidates.add(new File(new File(new File(gameDir, "aether"), "blur"), exe));
            candidates.add(new File(new File(new File(new File(gameDir, "aether"), "blur"), "runtime"), exe));
        }
        if (win) {
            candidates.add(new File("C:\\Program Files (x86)\\blur\\" + exe));
            candidates.add(new File("C:\\Program Files\\blur\\" + exe));
            String localApp = System.getenv("LOCALAPPDATA");
            if (localApp != null) candidates.add(new File(localApp + "\\Programs\\blur\\" + exe));
        } else {
            candidates.add(new File("/usr/local/bin/" + exe));
            candidates.add(new File("/usr/bin/" + exe));
        }
        for (File c : candidates) {
            if (c.isFile() && c.canExecute()) {
                cachedCliPath = c.getAbsolutePath();
                return cachedCliPath;
            }
        }
        String path = System.getenv("PATH");
        if (path != null) {
            for (String dir : path.split(File.pathSeparator)) {
                File f = new File(dir, exe);
                if (f.isFile() && f.canExecute()) {
                    cachedCliPath = f.getAbsolutePath();
                    return cachedCliPath;
                }
            }
        }
        cachedStatus = "Blur runtime missing (install f0e/blur v" + BlurConfig.UPSTREAM_VERSION + ")";
        return null;
    }

    public void probeAsync(File gameDir) {
        if (!probing.compareAndSet(false, true)) return;
        cachedStatus = "Checking Blur tools...";
        AetherExecutors.io().execute(() -> {
            try {
                String cli = findBlurCli(gameDir);
                if (cli != null) cachedStatus = BlurMedia.probe(cli);
            } catch (Exception e) {
                cachedStatus = "Probe failed: " + e.getMessage();
            } finally {
                probing.set(false);
            }
        });
    }

    public static boolean isHardwareEncodingAvailable(String ffmpegBin) {
        for (EncoderRegistry.EncoderInfo info : EncoderRegistry.probeAvailable(ffmpegBin)) {
            if (info.hardware) return true;
        }
        return false;
    }

    private volatile boolean hasDeferred;

    public void enqueueWithConfigName(File gameDir, File inputFile, String configName) {
        enqueueWithConfigName(gameDir, inputFile, configName, false);
    }

    public void enqueueWithConfigName(File gameDir, File inputFile, String configName, boolean automatic) {
        if (configName == null || configName.trim().isEmpty()) {
            NotificationService.push(NotificationService.Level.WARNING, "Tekno's Blur",
                "Select a user-created configuration first", 3000L);
            return;
        }
        try {
            BlurConfig cfg = BlurConfigStore.load(gameDir, configName);
            enqueue(gameDir, inputFile, configName, cfg, automatic);
        } catch (IOException e) {
            NotificationService.push(NotificationService.Level.ERROR, "Tekno's Blur",
                "Selected configuration '" + configName + "' is missing or invalid", 3500L);
        }
    }

    public BlurJob enqueue(File gameDir, File inputFile, String configName, BlurConfig config) {
        return enqueue(gameDir, inputFile, configName, config, false);
    }

    private BlurJob enqueue(File gameDir, File inputFile, String configName, BlurConfig config, boolean automatic) {
        if (inputFile == null || !inputFile.isFile()) return null;
        List<String> errs = config.validate(false);
        if (!errs.isEmpty()) {
            NotificationService.push(NotificationService.Level.ERROR, "Blur Config Invalid", errs.get(0), 3500L);
            return null;
        }
        BlurJob job = new BlurJob("blur-" + jobSeq.incrementAndGet(), inputFile, configName, config.copy());
        job.automatic = automatic;
        schedule(gameDir, job, true);
        return job;
    }

    private synchronized void schedule(File gameDir, BlurJob job, boolean add) {
        boolean defer = job.automatic && AutoClipConfig.instance().deferProcessingUntilIdle && isPlayerInWorld();
        job.status = defer ? JobStatus.DEFERRED : JobStatus.QUEUED;
        job.statusDetail = defer ? "Deferred until gameplay ends" : "Queued";
        if (add) jobs.add(0, job);
        if (defer) hasDeferred = true;
        else ensureWorker(gameDir);
    }

    public void tickDeferred(File gameDir) {
        if (!hasDeferred || (AutoClipConfig.instance().deferProcessingUntilIdle && isPlayerInWorld())) return;
        synchronized (this) {
            hasDeferred = false;
            boolean woke = false;
            for (BlurJob j : jobs) {
                if (j.status == JobStatus.DEFERRED) {
                    j.status = JobStatus.QUEUED;
                    j.statusDetail = "Queued";
                    woke = true;
                }
            }
            if (woke) ensureWorker(gameDir);
        }
    }

    public synchronized void cancel(BlurJob job) {
        if (job == null) return;
        job.status = JobStatus.CANCELLED;
        job.statusDetail = "Cancelled";
        Process p = job.process;
        if (p != null) p.destroyForcibly();
    }

    public void removeJob(BlurJob job) {
        if (job == null) return;
        if (job.status == JobStatus.RUNNING) cancel(job);
        jobs.remove(job);
    }

    public synchronized void retry(File gameDir, BlurJob job) {
        if (job == null || job.executing || (job.status != JobStatus.CANCELLED && job.status != JobStatus.FAILED)) return;
        job.currentFrame = job.totalFrames = 0;
        job.renderFps = 0;
        job.progress = 0F;
        schedule(gameDir, job, false);
    }

    private static boolean isPlayerInWorld() {
        try {
            Minecraft mc = Minecraft.getMinecraft();
            return mc != null && mc.theWorld != null && mc.thePlayer != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void ensureWorker(File gameDir) {
        synchronized (workerLock) {
            if (workerRunning) return;
            workerRunning = true;
        }
        AetherExecutors.io().execute(() -> runWorkerLoop(gameDir));
    }

    private void runWorkerLoop(File gameDir) {
        try {
            while (true) {
                BlurJob next = null;
                // Iterate a stable snapshot even while the UI removes jobs.
                for (BlurJob candidate : jobs) {
                    if (candidate.status == JobStatus.QUEUED) next = candidate;
                }
                if (next == null) break;
                try {
                    next.executing = true;
                    executeJob(gameDir, next);
                } catch (RuntimeException ex) {
                    next.status = JobStatus.FAILED;
                    next.statusDetail = ex.toString();
                } finally {
                    next.executing = false;
                }
            }
        } finally {
            synchronized (workerLock) {
                workerRunning = false;
                // An enqueue between the empty scan and this lock saw a running worker.
                for (BlurJob job : jobs) {
                    if (job.status == JobStatus.QUEUED) {
                        ensureWorker(gameDir);
                        break;
                    }
                }
            }
        }
    }

    private void executeJob(File gameDir, BlurJob job) {
        String cli = findBlurCli(gameDir);
        if (cli == null) {
            job.status = JobStatus.FAILED;
            job.statusDetail = "blur-cli not installed";
            return;
        }
        if (job.status == JobStatus.CANCELLED) return;
        job.status = JobStatus.RUNNING;
        job.statusDetail = "Initialising render...";

        String ext = job.configSnapshot.overrideAdvanced ? job.configSnapshot.advanced.videoContainer.trim() : "mp4";
        if (!ext.matches("[a-zA-Z0-9]{1,12}")) throw new IllegalArgumentException("Invalid video container");
        File outDir = new File(ReplaySession.replaysDir(gameDir), "blur-exports");
        if (!outDir.isDirectory()) outDir.mkdirs();

        String base = job.inputFile.getName().replaceFirst("\\.[^.]+$", "");
        File finalOut = uniqueOutputFile(outDir, base + "-blur", ext);
        java.nio.file.Path work = null;
        Process proc = null;
        try {
            BlurMedia.checkModel(cli, job.configSnapshot);
            work = Files.createTempDirectory(outDir.toPath(), ".blur-").toAbsolutePath();
            File tmpOut = work.resolve("output." + ext).toFile();
            File tmpCfg = work.resolve("options.cfg").toFile();
            File input = BlurMedia.convert(cli, job, work);
            if (job.status == JobStatus.CANCELLED) return;
            job.statusDetail = "Rendering";
            Files.write(tmpCfg.toPath(), job.configSnapshot.generateConfigString(false).getBytes(StandardCharsets.UTF_8));
            List<String> cmd = new ArrayList<String>();
            cmd.add(cli);
            cmd.add("-i"); cmd.add(input.getAbsolutePath());
            cmd.add("-o"); cmd.add(tmpOut.getAbsolutePath());
            cmd.add("-c"); cmd.add(tmpCfg.getAbsolutePath());
            if (job.configSnapshot.preview) cmd.add("-p");
            cmd.add("-v");

            ProcessBuilder pb = new ProcessBuilder(cmd);
            for (String key : new String[]{"TEMP", "TMP", "TMPDIR"}) pb.environment().put(key, work.toString());
            pb.redirectErrorStream(true);
            proc = pb.start();
            job.process = proc;
            if (job.status == JobStatus.CANCELLED) return;
            long nextPreview = 0;
            boolean failed = false;
            try (BufferedReader br = new BufferedReader(new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    if (job.status == JobStatus.CANCELLED) break;
                    if (line.contains("Failed to render '")) failed = true;
                    parseProgressLine(job, line);
                    if (job.configSnapshot.preview && System.currentTimeMillis() >= nextPreview) {
                        nextPreview = System.currentTimeMillis() + 500L;
                        java.awt.image.BufferedImage frame = BlurMedia.preview(work);
                        if (frame != null) job.previewImage = frame;
                    }
                }
            }
            int code = proc.waitFor();
            if (job.status == JobStatus.CANCELLED) return;
            if (code == 0 && !failed) {
                try {
                    BlurMedia.verify(cli, tmpOut);
                } catch (IOException e) {
                    throw new IOException("Output verification failed: " + e.getMessage(), e);
                }
                if (job.status == JobStatus.CANCELLED) return;
                Files.move(tmpOut.toPath(), finalOut.toPath(), StandardCopyOption.REPLACE_EXISTING);
                job.outputFile = finalOut;
                job.progress = 1.0F;
                job.status = JobStatus.COMPLETED;
                job.statusDetail = "Rendered " + finalOut.getName();
                NotificationService.push(NotificationService.Level.SUCCESS, "Tekno's Blur",
                    "Completed " + finalOut.getName(), 3500L);
            } else {
                job.status = JobStatus.FAILED;
                job.statusDetail = failed ? "Blur reported a render failure" : "Exited with code " + code;
            }
        } catch (Exception e) {
            if (job.status != JobStatus.CANCELLED) {
                job.status = JobStatus.FAILED;
                job.statusDetail = e.getMessage() != null ? e.getMessage() : "Blur error";
            }
        } finally {
            if (proc != null && proc.isAlive()) {
                proc.destroyForcibly();
                try { proc.waitFor(2, TimeUnit.SECONDS); }
                catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
            }
            job.process = null;
            job.previewImage = null;
            BlurMedia.cleanup(work);
        }
    }

    static void parseProgressLine(BlurJob job, String line) {
        if (line == null || line.isEmpty()) return;
        Matcher mf = FRAME_PATTERN.matcher(line);
        if (mf.find()) {
            try {
                job.currentFrame = Integer.parseInt(mf.group(1));
                job.totalFrames = Math.max(1, Integer.parseInt(mf.group(2)));
                job.progress = Math.max(job.progress, Math.min(0.99F, job.currentFrame / (float) job.totalFrames));
            } catch (NumberFormatException ignored) {}
        }
        Matcher mp = PCT_PATTERN.matcher(line);
        if (mp.find()) {
            try {
                job.progress = Math.max(job.progress, Math.min(0.99F, Float.parseFloat(mp.group(1)) / 100.0F));
            } catch (NumberFormatException ignored) {}
        }
        Matcher mfps = FPS_PATTERN.matcher(line);
        if (mfps.find()) {
            try {
                job.renderFps = Float.parseFloat(mfps.group(1));
            } catch (NumberFormatException ignored) {}
        }
        String trimmed = line.trim();
        if (!trimmed.isEmpty()) {
            job.statusDetail = trimmed.length() > 64 ? trimmed.substring(0, 64) : trimmed;
        }
    }

    private static File uniqueOutputFile(File dir, String stem, String ext) {
        File candidate = new File(dir, stem + "." + ext);
        int i = 2;
        while (candidate.exists()) {
            candidate = new File(dir, stem + "-" + (i++) + "." + ext);
        }
        return candidate;
    }

    private void shutdown() {
        for (BlurJob j : jobs) {
            Process p = j.process;
            if (p != null && p.isAlive()) p.destroyForcibly();
        }
    }
}
