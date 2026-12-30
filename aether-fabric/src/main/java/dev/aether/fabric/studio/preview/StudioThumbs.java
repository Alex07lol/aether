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
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Asynchronous thumbnail generator and disk/memory cache for Studio library cards.
 * Never blocks the render thread.
 */
public final class StudioThumbs {

    // Bounded even on virtual-thread runtimes. A null entry caches a failed decode.
    private static final Map<String, BufferedImage> CACHE = new LinkedHashMap<String, BufferedImage>(64, .75F, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, BufferedImage> entry) {
            return size() > 48;
        }
    };
    private static final Set<String> IN_FLIGHT = new HashSet<>();
    private static final AtomicInteger VERSION = new AtomicInteger();
    private static final ExecutorService WORKER = dev.aether.fabric.util.AetherExecutors.io();

    private StudioThumbs() {}

    public static int version() {
        return VERSION.get();
    }

    public static synchronized BufferedImage get(File gameDir, File replayFile) {
        if (replayFile == null) return null;
        String key = replayFile.getAbsolutePath();
        if (CACHE.containsKey(key)) return CACHE.get(key);
        if (IN_FLIGHT.size() >= 2 || !IN_FLIGHT.add(key)) return null;
        WORKER.execute(() -> {
            BufferedImage result = null;
            try {
                File thumb = BoundedPreviewCache.thumbnailFile(gameDir, replayFile);
                BufferedImage image = thumb.isFile() ? ImageIO.read(thumb) : null;
                if (image == null) image = extractThumbnail(gameDir, replayFile, thumb);
                if (image != null) result = reduced(image);
            } catch (java.io.IOException | RuntimeException ignored) {
                // Treat missing codecs or corrupt images as unavailable.
            } finally {
                synchronized (StudioThumbs.class) {
                    CACHE.put(key, result);
                    IN_FLIGHT.remove(key);
                    VERSION.incrementAndGet();
                }
            }
        });
        return null;
    }

    private static BufferedImage reduced(BufferedImage image) {
        double scale = Math.min(320d / image.getWidth(), 180d / image.getHeight());
        if (scale >= 1) return image;
        BufferedImage out = new BufferedImage(Math.max(1, (int)(image.getWidth()*scale)),
                Math.max(1, (int)(image.getHeight()*scale)), BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = out.createGraphics();
        try {
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,
                    java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(image, 0, 0, out.getWidth(), out.getHeight(), null);
        } finally { g.dispose(); }
        return out;
    }

    private static BufferedImage extractThumbnail(File gameDir, File replayFile, File thumbOut) {
        File mp4 = ReplaySession.mp4FileFor(replayFile);
        if (mp4 != null && mp4.isFile() && mp4.length() > 1024L) {
            String ffmpeg = StudioExporter.findFfmpeg(gameDir);
            if (ffmpeg != null) {
                Process p = null;
                try {
                    p = new ProcessBuilder(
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
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return null;
                } catch (java.io.IOException ignored) {
                } finally {
                    if (p != null && p.isAlive()) p.destroyForcibly();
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
                            img = reduced(img);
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
