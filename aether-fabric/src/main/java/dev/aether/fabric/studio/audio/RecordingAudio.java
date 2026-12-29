package dev.aether.fabric.studio.audio;

import dev.aether.fabric.service.NotificationService;
import dev.aether.fabric.studio.StudioExporter;
import javax.sound.sampled.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** One manual recording. Device I/O and final muxing never run on the render thread. */
public final class RecordingAudio {
    public static final String GAME = GameStream.isWindows() ? "Game audio (WASAPI)" : "Game only (Pulse)";
    public static final String DESKTOP_WIN = "Desktop (WASAPI)";
    private final List<Track> tracks = new ArrayList<>(2);
    private final String ffmpeg;
    private final Path video;
    private final long origin;
    interface Devices {
        TargetDataLine open(String name, boolean stereo) throws LineUnavailableException;
    }
    private final Devices devices;
    private volatile boolean stopping;

    public static String defaultOutput() {
        return GAME;
    }

    public RecordingAudio(String ffmpeg, File video, String desktop, String microphone) {
        this(ffmpeg, video, desktop, microphone, RecordingAudio::open);
    }

    RecordingAudio(String ffmpeg, File video, String desktop, String microphone, Devices devices) {
        this.devices = devices;
        this.ffmpeg = ffmpeg;
        this.video = video.toPath().toAbsolutePath();
        origin = System.nanoTime();
        if (desktop != null) {
            String trackLabel = GAME.equals(desktop) ? "Game" : "Desktop";
            tracks.add(new Track(trackLabel, desktop));
        }
        if (microphone != null && !microphone.equals(desktop)) tracks.add(new Track("Microphone", microphone));
        for (Track track : tracks) track.start();
    }

    public void stop() {
        stopping = true;
        // Let an in-flight PCM write finish. Interrupting a file channel can close it.
    }

    public String status() {
        int mask = 0;
        for (int i = 0; i < tracks.size(); i++) {
            Track t = tracks.get(i);
            if (t.live) mask |= t.label.equals("Game") ? 4 : t.label.equals("Desktop") ? 1 : 2;
        }
        if (mask >= 4) return mask == 6 ? " GAME MIC" : " GAME";
        return mask == 3 ? " SYS MIC" : mask == 2 ? " MIC" : mask == 1 ? " SYS" : "";
    }

    private static void warn(String message) {
        NotificationService.push(NotificationService.Level.WARNING, "Studio Audio", message, 5000L);
    }

    static TargetDataLine open(String name, boolean stereo) throws LineUnavailableException {
        for (Mixer.Info info : AudioSystem.getMixerInfo()) {
            if (!info.getName().equals(name)) continue;
            Mixer mixer = AudioSystem.getMixer(info);
            for (int channels : stereo ? new int[]{2,1} : new int[]{1,2}) {
                for (int rate : new int[]{48000,44100}) {
                    AudioFormat fmt = new AudioFormat(rate,16,channels,true,false);
                    DataLine.Info spec = new DataLine.Info(TargetDataLine.class,fmt);
                    if (!mixer.isLineSupported(spec)) continue;
                    TargetDataLine line = (TargetDataLine)mixer.getLine(spec);
                    try {
                        line.open(fmt);
                        return line;
                    } catch (IllegalArgumentException | LineUnavailableException unavailable) {
                        line.close();
                    }
                }
            }
        }
        throw new LineUnavailableException("Selected input unavailable");
    }

    private final class Track extends Thread {
        final String label, device;
        volatile boolean live;
        Path pcm;
        AudioFormat format;
        long offset;
        boolean usable;
        private boolean abandoned, closed;

        synchronized void abandon() {
            abandoned = true;
            if (closed) remove(pcm);
        }

        Track(String label, String device) {
            super("Aether-Studio-" + label);
            this.label = label;
            this.device = device;
            setDaemon(true);
        }

        private void captureLoopback(boolean processOnly) throws IOException, InterruptedException {
            format = new AudioFormat(48000,16,2,true,false);
            pcm = Files.createTempFile(video.getParent(), ".aether-audio-", ".pcm");
            Process source = GameStream.start(processOnly);
            try (InputStream in = source.getInputStream();
                    OutputStream out = new BufferedOutputStream(Files.newOutputStream(pcm),65536)) {
                byte[] bytes = new byte[8192];
                long deadline = System.nanoTime() + 4000000000L;
                while (!stopping) {
                    int n = Math.min(bytes.length, in.available());
                    if (n == 0) {
                        if (!source.isAlive() || (!live && System.nanoTime() > deadline))
                            throw new IOException("No audio samples");
                        Thread.sleep(5);
                        continue;
                    }
                    n = in.read(bytes,0,n);
                    if (n <= 0) throw new IOException("Audio input closed");
                    if (!live) {
                        offset = Math.max(0, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - origin) - n / 192);
                        live = true;
                    }
                    out.write(bytes,0,n);
                }
            } finally {
                source.destroy();
                if (!source.waitFor(200,TimeUnit.MILLISECONDS)) source.destroyForcibly();
            }
        }

        @Override public void run() {
            try {
                if (stopping) return;
                if (label.equals("Game")) {
                    captureLoopback(true);
                } else if (DESKTOP_WIN.equals(device)) {
                    captureLoopback(false);
                } else try (TargetDataLine line = devices.open(device, label.equals("Desktop"))) {
                    if (stopping) return;
                    format = line.getFormat();
                    int frame = format.getFrameSize();
                    byte[] bytes = new byte[frame * 2048];
                    pcm = Files.createTempFile(video.getParent(), ".aether-audio-", ".pcm");
                    try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(pcm), 65536)) {
                        if (stopping) return;
                        line.start();
                        offset = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - origin);
                        live = true;
                        while (!stopping) {
                            int available = Math.min(bytes.length, line.available());
                            available -= available % frame;
                            if (available == 0) {
                                try { Thread.sleep(8); } catch (InterruptedException ignored) { break; }
                                continue;
                            }
                            int n = line.read(bytes,0,available);
                            if (n <= 0) throw new IOException("Input stopped");
                            out.write(bytes,0,n);
                        }
                    }
                }
                usable = pcm != null && Files.size(pcm) > 0;
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } catch (IOException | RuntimeException | LineUnavailableException error) {
                if (!stopping) warn(label + " unavailable. Video continues.");
                System.err.println("[Aether] " + label + " input: " + error);
            } finally {
                live = false;
                synchronized (this) {
                    closed = true;
                    if (abandoned) remove(pcm);
                }
            }
        }
    }

    static void input(List<String> cmd, Path path, AudioFormat format) {
        Collections.addAll(cmd, "-f","s16le","-ar",Integer.toString((int)format.getSampleRate()),
                "-ac",Integer.toString(format.getChannels()),"-i",path.toString());
    }

    static void output(List<String> cmd, int index, String label, long offset) {
        Collections.addAll(cmd, "-map", (index+1) + ":a:0", "-filter:a:" + index,
                "adelay=" + offset + ":all=1,apad", "-metadata:s:a:" + index, "handler_name=" + label);
    }

    /** Keep the original video until FFmpeg has successfully written a complete replacement. */
    public void finish(boolean valid, long frames, int fps) {
        stop();
        Path result = null;
        Process mux = null;
        try {
            List<Track> good = new ArrayList<>();
            for (Track t : tracks) {
                t.join(2500);
                if (t.isAlive()) { warn(t.label + " took too long to stop."); continue; }
                if (t.usable) good.add(t);
            }
            if (!valid || frames <= 0 || fps <= 0 || good.isEmpty()) return;
            result = Files.createTempFile(video.getParent(), ".aether-mux-", ".mp4");
            List<String> cmd = new ArrayList<>();
            Collections.addAll(cmd, ffmpeg, "-nostdin","-loglevel","error","-y","-i",video.toString());
            for (Track t : good) input(cmd,t.pcm,t.format);
            Collections.addAll(cmd,"-map","0:v:0","-c:v","copy");
            for (int i=0; i<good.size(); i++) output(cmd,i,good.get(i).label,good.get(i).offset);
            Collections.addAll(cmd,"-c:a","aac","-b:a","160k","-t",
                    String.format(Locale.ROOT,"%.6f",frames/(double)fps),"-movflags","+faststart",result.toString());
            mux = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            StudioExporter.drainAsync(mux);
            if (!mux.waitFor(Math.max(20,frames/fps/2),TimeUnit.SECONDS) || mux.exitValue()!=0 || Files.size(result)==0)
                throw new IOException("Audio mux failed");
            Files.move(result, video, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException | InterruptedException error) {
            if (error instanceof InterruptedException) Thread.currentThread().interrupt();
            warn("Could not attach audio. Original video retained.");
            System.err.println("[Aether] Audio finalization: " + error);
        } finally {
            if (mux != null && mux.isAlive()) mux.destroyForcibly();
            remove(result);
            for (Track t : tracks) t.abandon();
        }
    }

    private static void remove(Path file) {
        if (file == null) return;
        try { Files.deleteIfExists(file); }
        catch (IOException error) { warn("Unable to delete temporary audio. Check the replay folder."); }
    }
}
