package dev.aether.fabric.studio.capture;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL32;
import org.lwjgl.opengl.GLSync;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Double/triple-buffered asynchronous PBO framebuffer readback with a byte-budgeted
 * frame pool and safe synchronous fallback when PBOs or fences are unsupported.
 */
public final class PboFramePool {

    private static final int PBO_COUNT = 3;

    private final long maxPoolBytes;
    private final Deque<byte[]> freeBuffers = new ArrayDeque<byte[]>();
    private long pooledBytes;

    private boolean pboInitialized;
    private boolean pboSupported;
    private final int[] pboIds = new int[PBO_COUNT];
    private final GLSync[] fences = new GLSync[PBO_COUNT];
    private final boolean[] slotPending = new boolean[PBO_COUNT];
    private int pboFrameBytes;
    private int writeIndex;
    private ByteBuffer directScratch;

    public PboFramePool(long maxPoolBytes) {
        this.maxPoolBytes = Math.max(16L * 1024L * 1024L, maxPoolBytes);
    }

    public synchronized byte[] acquire(int byteCount) {
        byte[] buf = freeBuffers.pollFirst();
        if (buf != null && buf.length == byteCount) {
            pooledBytes -= buf.length;
            return buf;
        }
        return new byte[byteCount];
    }

    public synchronized void release(byte[] buf) {
        if (buf == null) return;
        if (pooledBytes + buf.length <= maxPoolBytes) {
            freeBuffers.addLast(buf);
            pooledBytes += buf.length;
        }
    }

    /**
     * Reads RGB24 pixels from the currently bound framebuffer without stalling on a busy PBO.
     * Returns {@code null} on the first PBO warmup frames while the pipeline primes.
     */
    public byte[] captureBoundFramebuffer(int width, int height) {
        int needed = width * height * 3;
        if (needed <= 0) return null;

        if (!pboInitialized) {
            initPbo(needed);
        }
        if (!pboSupported || pboFrameBytes != needed) {
            if (pboSupported && pboFrameBytes != needed) {
                resizePbo(needed);
            }
            if (!pboSupported) {
                return captureSync(width, height, needed);
            }
        }

        int cur = writeIndex;
        int prev = (writeIndex + PBO_COUNT - 1) % PBO_COUNT;
        writeIndex = (writeIndex + 1) % PBO_COUNT;

        byte[] completed = null;
        if (slotPending[prev]) {
            if (fences[prev] != null) {
                int status = GL32.glClientWaitSync(fences[prev], 0, 0L);
                if (status == GL32.GL_ALREADY_SIGNALED || status == GL32.GL_CONDITION_SATISFIED) {
                    GL32.glDeleteSync(fences[prev]);
                    fences[prev] = null;
                    completed = mapPbo(prev, needed);
                    slotPending[prev] = false;
                }
            } else {
                completed = mapPbo(prev, needed);
                slotPending[prev] = false;
            }
        }

        int prevPack = GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT);
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
        GL15.glBindBuffer(0x88EB /* GL_PIXEL_PACK_BUFFER */, pboIds[cur]);
        GL11.glReadPixels(0, 0, width, height, GL11.GL_RGB, GL11.GL_UNSIGNED_BYTE, 0L);
        GL15.glBindBuffer(0x88EB /* GL_PIXEL_PACK_BUFFER */, 0);
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, prevPack);

        try {
            if (fences[cur] != null) GL32.glDeleteSync(fences[cur]);
            fences[cur] = GL32.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
        } catch (Throwable ignored) {
            fences[cur] = null;
        }
        slotPending[cur] = true;
        return completed;
    }

    private byte[] mapPbo(int index, int needed) {
        GL15.glBindBuffer(0x88EB /* GL_PIXEL_PACK_BUFFER */, pboIds[index]);
        ByteBuffer mapped = GL15.glMapBuffer(0x88EB /* GL_PIXEL_PACK_BUFFER */, GL15.GL_READ_ONLY, needed, null);
        byte[] out = null;
        if (mapped != null) {
            out = acquire(needed);
            mapped.get(out, 0, needed);
            GL15.glUnmapBuffer(0x88EB /* GL_PIXEL_PACK_BUFFER */);
        }
        GL15.glBindBuffer(0x88EB /* GL_PIXEL_PACK_BUFFER */, 0);
        return out;
    }

    private byte[] captureSync(int width, int height, int needed) {
        if (directScratch == null || directScratch.capacity() < needed) {
            directScratch = BufferUtils.createByteBuffer(needed);
        }
        directScratch.clear();
        int prevPack = GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT);
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
        GL11.glReadPixels(0, 0, width, height, GL11.GL_RGB, GL11.GL_UNSIGNED_BYTE, directScratch);
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, prevPack);
        byte[] out = acquire(needed);
        directScratch.get(out, 0, needed);
        return out;
    }

    private void initPbo(int byteSize) {
        pboInitialized = true;
        try {
            for (int i = 0; i < PBO_COUNT; i++) {
                pboIds[i] = GL15.glGenBuffers();
            }
            resizePbo(byteSize);
            pboSupported = true;
        } catch (Throwable ignored) {
            pboSupported = false;
        }
    }

    private void resizePbo(int byteSize) {
        pboFrameBytes = byteSize;
        for (int i = 0; i < PBO_COUNT; i++) {
            GL15.glBindBuffer(0x88EB /* GL_PIXEL_PACK_BUFFER */, pboIds[i]);
            GL15.glBufferData(0x88EB /* GL_PIXEL_PACK_BUFFER */, byteSize, 0x88E9 /* GL_STREAM_READ */);
            slotPending[i] = false;
            if (fences[i] != null) {
                try { GL32.glDeleteSync(fences[i]); } catch (Throwable ignored) {}
                fences[i] = null;
            }
        }
        GL15.glBindBuffer(0x88EB /* GL_PIXEL_PACK_BUFFER */, 0);
    }

    public void dispose() {
        for (int i = 0; i < PBO_COUNT; i++) {
            if (fences[i] != null) {
                try { GL32.glDeleteSync(fences[i]); } catch (Throwable ignored) {}
                fences[i] = null;
            }
            if (pboIds[i] != 0) {
                try { GL15.glDeleteBuffers(pboIds[i]); } catch (Throwable ignored) {}
                pboIds[i] = 0;
            }
            slotPending[i] = false;
        }
        pboInitialized = false;
        synchronized (this) {
            freeBuffers.clear();
            pooledBytes = 0L;
        }
    }
}
