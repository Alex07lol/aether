package dev.aether.fabric.studio.jobs;

import dev.aether.fabric.studio.encode.RenderPreset;
import dev.aether.fabric.studio.timeline.TimelineProject;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Persistent Studio render queue tracking pending, active, completed, failed, and cancelled jobs
 * with live progress and ETA calculation.
 */
public final class RenderQueueManager {

    public enum Status { QUEUED, RUNNING, COMPLETED, FAILED, CANCELLED }

    public static final class Job {
        public final String id;
        public final String title;
        public final File sourceReplay;
        public final File outputFile;
        public final RenderPreset preset;
        public volatile Status status = Status.QUEUED;
        public volatile float progress;
        public volatile long startedAtMs;
        public volatile String errorMessage;
        public volatile Process activeProcess;
        public volatile TimelineRequest timeline;

        public static final class TimelineRequest {
            public final List<TimelineProject.Clip> clips;
            public final int height, fps, tracks, blend;
            public final long sourceDuration;
            public TimelineRequest(List<TimelineProject.Clip> frozen, int height, int fps, int tracks, long duration) {
                this(frozen,height,fps,tracks,duration,1);
            }
            public TimelineRequest(List<TimelineProject.Clip> frozen, int height, int fps, int tracks, long duration, int blend) {
                this.blend = Math.max(1,Math.min(4,blend));
                this.clips = Collections.unmodifiableList(frozen);
                this.height = height;
                this.fps = fps;
                this.tracks = tracks & 7;
                this.sourceDuration = duration;
            }
        }
        public final long createdAtMs = System.currentTimeMillis();

        public Job(String id, String title, File sourceReplay, File outputFile, RenderPreset preset) {
            this.id = id;
            this.title = title;
            this.sourceReplay = sourceReplay;
            this.outputFile = outputFile;
            this.preset = preset == null ? RenderPreset.INSTANT_CLIP : preset;
        }

        public boolean attach(Process process) {
            activeProcess = process;
            if (status != Status.CANCELLED) return true;
            process.destroyForcibly();
            return false;
        }

        public long etaSeconds() {
            float p = progress;
            if (status != Status.RUNNING || startedAtMs <= 0L || p <= 0.02F || p >= 1.0F) {
                return -1L;
            }
            long elapsedMs = Math.max(1L, System.currentTimeMillis() - startedAtMs);
            long totalEstMs = Math.round(elapsedMs / p);
            return Math.max(0L, (totalEstMs - elapsedMs) / 1000L);
        }
    }

    private static final RenderQueueManager INSTANCE = new RenderQueueManager();
    private final List<Job> jobs = new ArrayList<Job>();
    private int seq;

    private RenderQueueManager() {}

    public static RenderQueueManager instance() {
        return INSTANCE;
    }

    public synchronized Job enqueue(String title, File source, File output, RenderPreset preset) {
        Job job = new Job("job-" + (++seq), title, source, output, preset);
        jobs.add(0, job);
        return job;
    }

    public synchronized void cancel(String jobId) {
        for (Job j : jobs) {
            if (j.id.equals(jobId) && (j.status == Status.QUEUED || j.status == Status.RUNNING)) {
                j.status = Status.CANCELLED;
                Process p = j.activeProcess;
                if (p != null && p.isAlive()) {
                    p.destroyForcibly();
                }
            }
        }
    }

    public synchronized Job retry(String jobId) {
        for (Job j : jobs) {
            if (j.id.equals(jobId) && (j.status == Status.FAILED || j.status == Status.CANCELLED)) {
                j.status = Status.QUEUED;
                j.progress = 0.0F;
                j.startedAtMs = 0L;
                j.errorMessage = null;
                return j;
            }
        }
        return null;
    }

    public synchronized List<Job> jobs() {
        return Collections.unmodifiableList(new ArrayList<Job>(jobs));
    }
}
