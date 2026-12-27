package dev.aether.fabric.studio.preview;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Bounded LRU preview frame cache with generation-ID seek cancellation so scrubbing
 * long recordings never triggers unbounded heap growth or synchronous render-thread JPEG decode.
 */
public final class BoundedPreviewCache {

    private static final int MAX_CACHED_FRAMES = 48;

    private final Map<Integer, BufferedImage> cache =
        new LinkedHashMap<Integer, BufferedImage>(64, 0.75F, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Integer, BufferedImage> eldest) {
                return size() > MAX_CACHED_FRAMES;
            }
        };

    private final AtomicLong generation = new AtomicLong();
    private final ExecutorService decoder = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Aether-Studio-Preview-Decode");
        t.setDaemon(true);
        return t;
    });

    public synchronized BufferedImage getIfDecoded(int frameIndex) {
        return cache.get(frameIndex);
    }

    public void requestDecode(final int frameIndex, final byte[] jpegBytes) {
        if (frameIndex < 0 || jpegBytes == null || jpegBytes.length == 0) return;
        synchronized (this) {
            if (cache.containsKey(frameIndex)) return;
        }
        final long gen = generation.get();
        decoder.submit(() -> {
            if (generation.get() != gen) return;
            try {
                BufferedImage img = ImageIO.read(new ByteArrayInputStream(jpegBytes));
                if (img != null && generation.get() == gen) {
                    synchronized (BoundedPreviewCache.this) {
                        cache.put(frameIndex, img);
                    }
                }
            } catch (Throwable ignored) {
            }
        });
    }

    public synchronized void resetForNewRecording() {
        generation.incrementAndGet();
        cache.clear();
    }

    public void cancelPendingSeeks() {
        generation.incrementAndGet();
    }

    public static File thumbnailFile(File gameDir, File replayFile) {
        File thumbs = new File(new File(gameDir != null ? gameDir : new File("."), "aether"), "replays/.thumbs");
        if (!thumbs.isDirectory()) thumbs.mkdirs();
        return new File(thumbs, replayFile.getName() + ".jpg");
    }
}
