package dev.aether.fabric.studio.preview;

import dev.aether.fabric.studio.ReplaySession;
import dev.aether.fabric.studio.StudioExporter;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Asynchronous thumbnail generator and disk/memory cache for Studio library cards.
 * Never blocks the render thread.
 */
public final class StudioThumbs {

    private static final Map<String, BufferedImage> CACHE = new ConcurrentHashMap<String, BufferedImage>();
    private static final Set<String> IN_FLIGHT = Collections.synchronizedSet(new HashSet<String>());
    private static final AtomicInteger VERSION = new AtomicInteger();
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Aether-Studio-Thumbs");
        t.setDaemon(true);
        return t;
    });

    private StudioThumbs() {}

    public static int version() {
        return VERSION.get();
    }

    public static BufferedImage get(File gameDir, File replayFile) {
        if (replayFile == null) return null;
        String key = replayFile.getAbsolutePath();
        BufferedImage cached = CACHE.get(key);
        if (cached != null) return cached;
        if (!IN_FLIGHT.add(key)) return null;

        WORKER.submit(() -> {
            try {
                File thumb = BoundedPreviewCache.thumbnailFile(gameDir, replayFile);
                if (thumb.isFile() && thumb.length() > 0L) {
                    BufferedImage img = ImageIO.read(thumb);
                    if (img != null) {
                        CACHE.put(key, img);
                        VERSION.incrementAndGet();
                        return;
                    }
                }
                BufferedImage generated = extractThumbnail(gameDir, replayFile, thumb);
                if (generated != null) {
                    CACHE.put(key, generated);
                    VERSION.incrementAndGet();
                }
            } catch (Throwable ignored) {
            } finally {
                IN_FLIGHT.remove(key);
            }
        });
        return null;
    }

    private static BufferedImage extractThumbnail(File gameDir, File replayFile, File thumbOut) {
        File mp4 = ReplaySession.mp4FileFor(replayFile);
        if (mp4 != null && mp4.isFile() && mp4.length() > 1024L) {
            String ffmpeg = StudioExporter.findFfmpeg(gameDir);
            if (ffmpeg != null) {
                try {
                    Process p = new ProcessBuilder(
                        ffmpeg, "-y", "-v", "error",
                        "-ss", "0.5",
                        "-i", mp4.getAbsolutePath(),
                        "-frames:v", "1",
                        "-vf", "scale=320:-1",
                        thumbOut.getAbsolutePath()
                    ).start();
                    StudioExporter.drainAsync(p);
                    if (p.waitFor(4, TimeUnit.SECONDS) && thumbOut.isFile() && thumbOut.length() > 0L) {
                        return ImageIO.read(thumbOut);
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        File vid = ReplaySession.videoFileFor(replayFile);
        if (vid != null && vid.isFile() && vid.length() > 16L) {
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(vid)))) {
                if (in.readInt() == 0x41455456) {
                    in.readShort();
                    in.readLong();
                    int len = in.readInt();
                    if (len > 0 && len < 4 * 1024 * 1024) {
                        byte[] jpg = new byte[len];
                        in.readFully(jpg);
                        BufferedImage img = ImageIO.read(new ByteArrayInputStream(jpg));
                        if (img != null) {
                            ImageIO.write(img, "jpg", thumbOut);
                            return img;
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }
}
