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

        BlurJob(String id, File inputFile, String configName, BlurConfig configSnapshot) {
            this.id = id;
            this.inputFile = inputFile;
            this.configName = configName;
            this.configSnapshot = configSnapshot;
        }
    }

    private static final BlurRuntimeManager INSTANCE = new BlurRuntimeManager();
    private static final Pattern FRAME_PATTERN = Pattern.compile("frame\\s+(\\d+)\\s*/\\s*(\\d+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern PCT_PATTERN = Pattern.compile("(\\d+(?:\\.\\d+)?)%");
    private static final Pattern FPS_PATTERN = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*(?:fps|frames per second)", Pattern.CASE_INSENSITIVE);

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(INSTANCE::shutdown, "Aether-Blur-Shutdown"));
    }

    private final List<BlurJob> jobs = new CopyOnWriteArrayList<BlurJob>();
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
        return Collections.unmodifiableList(new ArrayList<BlurJob>(jobs));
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
                cachedStatus = "Installed (" + c.getParent() + ")";
                return cachedCliPath;
            }
        }
        String path = System.getenv("PATH");
        if (path != null) {
            for (String dir : path.split(File.pathSeparator)) {
                File f = new File(dir, exe);
                if (f.isFile() && f.canExecute()) {
                    cachedCliPath = f.getAbsolutePath();
                    cachedStatus = "Installed (PATH)";
                    return cachedCliPath;
                }
            }
        }
        cachedStatus = "Blur runtime missing (install f0e/blur v" + BlurConfig.UPSTREAM_VERSION + ")";
        return null;
    }

    public void probeAsync(File gameDir) {
        AetherExecutors.io().execute(() -> {
            String cli = findBlurCli(gameDir);
            if (cli == null) return;
            try {
                Process p = new ProcessBuilder(cli, "--help").redirectErrorStream(true).start();
                p.waitFor(4, TimeUnit.SECONDS);
                if (p.exitValue() == 0) {
                    cachedStatus = "Tekno's Blur v" + BlurConfig.UPSTREAM_VERSION + " ready";
                }
            } catch (Exception e) {
                cachedStatus = "Blur probe failed: " + e.getMessage();
            }
        });
    }

    public static boolean isHardwareEncodingAvailable(String ffmpegBin) {
        for (EncoderRegistry.EncoderInfo info : EncoderRegistry.probeAvailable(ffmpegBin)) {
            if (info.hardware) return true;
        }
        return false;
    }

    public void enqueueWithConfigName(File gameDir, File inputFile, String configName) {
        if (configName == null || configName.trim().isEmpty()) {
            NotificationService.push(NotificationService.Level.WARNING, "Tekno's Blur",
                "Select a user-created configuration first", 3000L);
            return;
        }
        try {
            BlurConfig cfg = BlurConfigStore.load(gameDir, configName);
            enqueue(gameDir, inputFile, configName, cfg);
        } catch (IOException e) {
            NotificationService.push(NotificationService.Level.ERROR, "Tekno's Blur",
                "Selected configuration '" + configName + "' is missing or invalid", 3500L);
        }
    }

    public BlurJob enqueue(File gameDir, File inputFile, String configName, BlurConfig config) {
        if (inputFile == null || !inputFile.isFile()) return null;
        List<String> errs = config.validate(false);
        if (!errs.isEmpty()) {
            NotificationService.push(NotificationService.Level.ERROR, "Blur Config Invalid", errs.get(0), 3500L);
            return null;
        }
        BlurJob job = new BlurJob("blur-" + jobSeq.incrementAndGet(), inputFile, configName, config.copy());
        boolean defer = AutoClipConfig.instance().deferProcessingUntilIdle && isPlayerInWorld();
        job.status = defer ? JobStatus.DEFERRED : JobStatus.QUEUED;
        job.statusDetail = defer ? "Deferred until gameplay ends" : "Queued";
        jobs.add(0, job);
        if (!defer) ensureWorker(gameDir);
        return job;
    }

    public void tickDeferred(File gameDir) {
        if (!isPlayerInWorld()) {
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

    public void cancel(BlurJob job) {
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

    public void retry(File gameDir, BlurJob job) {
        if (job == null) return;
        job.progress = 0F;
        job.status = JobStatus.QUEUED;
        job.statusDetail = "Queued";
        ensureWorker(gameDir);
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
                    executeJob(gameDir, next);
                } catch (RuntimeException ex) {
                    next.status = JobStatus.FAILED;
                    next.statusDetail = ex.toString();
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

        String ext = (job.configSnapshot.advanced.videoContainer == null
            || job.configSnapshot.advanced.videoContainer.trim().isEmpty())
            ? "mp4" : job.configSnapshot.advanced.videoContainer.trim();
        File outDir = new File(ReplaySession.replaysDir(gameDir), "blur-exports");
        if (!outDir.isDirectory()) outDir.mkdirs();

        String base = job.inputFile.getName().replaceFirst("\\.[^.]+$", "");
        File finalOut = uniqueOutputFile(outDir, base + "-blur", ext);
        File tmpOut = new File(outDir, ".tmp-" + job.id + "." + ext);
        File tmpCfg = new File(outDir, ".tmp-" + job.id + ".cfg");
        Process proc = null;
        try {
            Files.write(tmpCfg.toPath(), job.configSnapshot.generateConfigString(false).getBytes(StandardCharsets.UTF_8));
            List<String> cmd = new ArrayList<String>();
            cmd.add(cli);
            cmd.add("-i"); cmd.add(job.inputFile.getAbsolutePath());
            cmd.add("-o"); cmd.add(tmpOut.getAbsolutePath());
            cmd.add("-c"); cmd.add(tmpCfg.getAbsolutePath());
            cmd.add("-v");

            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.redirectErrorStream(true);
            proc = pb.start();
            job.process = proc;
            try (BufferedReader br = new BufferedReader(new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    if (job.status == JobStatus.CANCELLED) break;
                    parseProgressLine(job, line);
                }
            }
            int code = proc.waitFor();
            if (job.status == JobStatus.CANCELLED) {
                tmpOut.delete();
                return;
            }
            if (code == 0 && tmpOut.isFile() && tmpOut.length() > 0L) {
                Files.move(tmpOut.toPath(), finalOut.toPath(), StandardCopyOption.REPLACE_EXISTING);
                job.outputFile = finalOut;
                job.progress = 1.0F;
                job.status = JobStatus.COMPLETED;
                job.statusDetail = "Rendered " + finalOut.getName();
                NotificationService.push(NotificationService.Level.SUCCESS, "Tekno's Blur",
                    "Completed " + finalOut.getName(), 3500L);
            } else {
                job.status = JobStatus.FAILED;
                job.statusDetail = "Exited with code " + code;
                tmpOut.delete();
            }
        } catch (Exception e) {
            if (job.status != JobStatus.CANCELLED) {
                job.status = JobStatus.FAILED;
                job.statusDetail = e.getMessage() != null ? e.getMessage() : "Blur error";
            }
            tmpOut.delete();
        } finally {
            if (proc != null && proc.isAlive()) proc.destroyForcibly();
            job.process = null;
            tmpCfg.delete();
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
