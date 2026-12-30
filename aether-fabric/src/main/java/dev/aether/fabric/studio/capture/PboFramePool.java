package dev.aether.fabric.studio.capture;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL32;
import org.lwjgl.opengl.GLSync;
import org.lwjgl.opengl.GLContext;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Double/triple-buffered asynchronous PBO framebuffer readback with a byte-budgeted
 * frame pool and safe synchronous fallback when PBOs or fences are unsupported.
 */
public final class PboFramePool {

    private static final int PBO_COUNT = 4;
    private static final int GL_BGRA = 0x80E1;

    private final long maxPoolBytes;
    private final Deque<byte[]> freeBuffers = new ArrayDeque<byte[]>();
    private long pooledBytes;

    private boolean pboInitialized;
    private boolean vulkan;
    private boolean pboSupported;
    private final int[] pboIds = new int[PBO_COUNT];
    private final GLSync[] fences = new GLSync[PBO_COUNT];
    private final PboSlotRing slots = new PboSlotRing(PBO_COUNT);
    private int pboFrameBytes;
    private int captureWidth;
    private int captureHeight;
    private boolean captureDropped;
    private ByteBuffer directScratch;

    public PboFramePool(long maxPoolBytes) {
        this.maxPoolBytes = Math.max(16L * 1024L * 1024L, maxPoolBytes);
    }

    public synchronized byte[] acquire(int byteCount) {
        for (java.util.Iterator<byte[]> it = freeBuffers.iterator(); it.hasNext();) {
            byte[] buf = it.next();
            if (buf.length == byteCount) {
                it.remove();
                pooledBytes -= buf.length;
                return buf;
            }
        }
        // Reclaim obsolete dimensions instead of pinning the budget after a resize.
        freeBuffers.clear();
        pooledBytes = 0L;
        return new byte[byteCount];
    }

    public synchronized void release(byte[] buf) {
        if (buf == null) return;
        if (pooledBytes + buf.length <= maxPoolBytes) {
            freeBuffers.addLast(buf);
            pooledBytes += buf.length;
        }
    }

    public byte[] captureBoundFramebuffer(int width, int height) {
        return captureBoundFramebuffer(width, height, false);
    }

    /**
     * Reads pixels (BGRA 4-byte aligned when {@code bgra} is true, RGB24 otherwise) from the
     * currently bound framebuffer without stalling on a busy PBO.
     * Returns {@code null} on the first PBO warmup frames while the pipeline primes.
     */
    public byte[] captureBoundFramebuffer(int width, int height, boolean bgra) {
        captureDropped = false;
        int bpp = bgra ? 4 : 3;
        long bytes = (long) width * height * (long) bpp;
        if (width <= 0 || height <= 0 || bytes > Integer.MAX_VALUE) return null;
        int needed = (int) bytes;

        if (!pboInitialized) initPbo(needed);
        if (pboSupported && (pboFrameBytes != needed || captureWidth != width || captureHeight != height)) {
            if (captureWidth != 0) resizePbo(needed);
            captureWidth = width;
            captureHeight = height;
        }
        if (!pboSupported) return captureSync(width, height, needed, bgra);

        byte[] completed = null;
        int oldest = slots.oldest();
        if (oldest >= 0) {
            // Astatine finishes the previous frame's native ticket when mapped.
            // It has no OpenGL context or GL sync objects.
            int status = vulkan ? GL32.GL_ALREADY_SIGNALED : GL32.glClientWaitSync(fences[oldest], 0, 0L);
            if (status == GL32.GL_ALREADY_SIGNALED || status == GL32.GL_CONDITION_SATISFIED) {
                if (!vulkan) GL32.glDeleteSync(fences[oldest]);
                fences[oldest] = null;
                try {
                    completed = mapPbo(oldest, needed);
                } finally {
                    slots.complete(oldest);
                }
                if (completed == null) captureDropped = true;
            } else if (status == GL32.GL_WAIT_FAILED) {
                // The slot cannot be considered safe. Delete the objects (GL defers
                // their destruction while commands reference them) and use the
                // compatibility path on subsequent captures.
                disablePbo();
                captureDropped = true;
                return null;
            }
        }

        int cur = slots.freeSlot();
        if (cur < 0) {
            captureDropped = true;
            return completed;
        }
        int prevPack = GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT);
        int prevBuffer = GL11.glGetInteger(0x88ED /* GL_PIXEL_PACK_BUFFER_BINDING */);
        try {
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, bgra ? 4 : 1);
            GL15.glBindBuffer(0x88EB /* GL_PIXEL_PACK_BUFFER */, pboIds[cur]);
            GL11.glReadPixels(0, 0, width, height, bgra ? GL_BGRA : GL11.GL_RGB, GL11.GL_UNSIGNED_BYTE, 0L);
            if (!vulkan) {
                fences[cur] = GL32.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
                if (fences[cur] == null) throw new IllegalStateException("PBO fence unavailable");
            }
            slots.submit(cur);
        } catch (RuntimeException error) {
            disablePbo();
            captureDropped = true;
        } finally {
            GL15.glBindBuffer(0x88EB, prevBuffer);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, prevPack);
        }
        return completed;
    }

    public boolean captureDropped() {
        return captureDropped;
    }

    private byte[] mapPbo(int index, int needed) {
        int previous = GL11.glGetInteger(0x88ED);
        GL15.glBindBuffer(0x88EB, pboIds[index]);
        try {
            ByteBuffer mapped = GL15.glMapBuffer(0x88EB, GL15.GL_READ_ONLY, needed, null);
            if (mapped == null) return null;
            byte[] out = acquire(needed);
            boolean valid;
            try {
                mapped.get(out, 0, needed);
            } finally {
                valid = GL15.glUnmapBuffer(0x88EB);
            }
            if (!valid) {
                release(out);
                return null;
            }
            return out;
        } finally {
            GL15.glBindBuffer(0x88EB, previous);
        }
    }

    private byte[] captureSync(int width, int height, int needed, boolean bgra) {
        if (directScratch == null || directScratch.capacity() < needed) {
            directScratch = BufferUtils.createByteBuffer(needed);
        }
        directScratch.clear();
        int prevPack = GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT);
        boolean packBuffers = vulkan || GLContext.getCapabilities().OpenGL21;
        int previous = packBuffers ? GL11.glGetInteger(0x88ED) : 0;
        try {
            if (packBuffers) GL15.glBindBuffer(0x88EB, 0);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, bgra ? 4 : 1);
            GL11.glReadPixels(0, 0, width, height, bgra ? GL_BGRA : GL11.GL_RGB, GL11.GL_UNSIGNED_BYTE, directScratch);
        } finally {
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, prevPack);
            if (packBuffers) GL15.glBindBuffer(0x88EB, previous);
        }
        byte[] out = acquire(needed);
        directScratch.get(out, 0, needed);
        return out;
    }

    private void initPbo(int byteSize) {
        pboInitialized = true;
        try {
            vulkan = !dev.aether.fabric.AetherFabricClient.isGlRendering();
            if (!vulkan && !GLContext.getCapabilities().OpenGL32) return;
            for (int i = 0; i < PBO_COUNT; i++) {
                pboIds[i] = GL15.glGenBuffers();
            }
            pboSupported = true;
            resizePbo(byteSize);
        } catch (Throwable ignored) {
            disablePbo();
        }
    }

    private void resizePbo(int byteSize) {
        int previous = GL11.glGetInteger(0x88ED);
        try {
            pboFrameBytes = byteSize;
            slots.clear();
            for (int i = 0; i < PBO_COUNT; i++) {
                GL15.glBindBuffer(0x88EB, pboIds[i]);
                // Re-specify storage; GL retains the old allocation if it is still in use.
                GL15.glBufferData(0x88EB, byteSize, 0x88E9 /* GL_STREAM_READ */);
                if (fences[i] != null) {
                    GL32.glDeleteSync(fences[i]);
                    fences[i] = null;
                }
            }
        } catch (RuntimeException error) {
            disablePbo();
        } finally {
            GL15.glBindBuffer(0x88EB, previous);
        }
    }

    private void disablePbo() {
        for (int i = 0; i < PBO_COUNT; i++) {
            if (fences[i] != null) {
                try { GL32.glDeleteSync(fences[i]); } catch (Throwable ignored) {}
                fences[i] = null;
            }
            if (pboIds[i] != 0) {
                try { GL15.glDeleteBuffers(pboIds[i]); } catch (Throwable ignored) {}
                pboIds[i] = 0;
            }
        }
        slots.clear();
        pboSupported = false;
    }

    public void dispose() {
        disablePbo();
        pboInitialized = false;
        directScratch = null;
        captureWidth = captureHeight = 0;
        clearBuffers();
    }

    public synchronized void clearBuffers() {
        freeBuffers.clear();
        pooledBytes = 0L;
    }
}
