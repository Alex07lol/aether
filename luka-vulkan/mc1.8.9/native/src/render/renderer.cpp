#include <cmath>
#include "core/flags.h"
#include "render/renderer.h"

#include "core/error.h"
#include "core/log.h"
#include "core/prof.h"
#include "render/geometry.h"
#include "render/pipeline_key.h"
#include "render/pipelines.h"
#include "render/targets.h"
#include "render/texture.h"
#include "backend/backend.h"
#include "terrain/terrain.h"
#include "vulkan/descriptors.h"
#include "vulkan/device.h"
#include "vulkan/frame.h"
#include "vulkan/instance.h"
#include "vulkan/memory.h"
#include "vulkan/render_pass.h"
#include "vulkan/dxgi_presenter.h"
#include "vulkan/offscreen_presenter.h"
#include "vulkan/swapchain.h"

#include <algorithm>
#include <cstdlib>
#include <bit>
#include <cstring>
#include <optional>

namespace at {
    Renderer *Renderer::instance = nullptr;
    static std::unique_ptr<Instance> vulkanInstance;
    static VkSurfaceKHR windowSurface = VK_NULL_HANDLE;
    static WindowSystem windowSystem;

    const Instance &Renderer::vulkan() {
        return *at::vulkanInstance;
    }

    Context::Context() = default;

    Context::~Context() = default;

    void Renderer::initialize(const WindowSystem &system, bool validation, std::string cacheFile) {
        if (instance) fail("Renderer is already initialized");
        windowSystem = system;
        // luka: headless (no surface functions given): no window to draw into, frames go to offscreen images
        bool headless = !system.createSurface;
        PFN_vkGetInstanceProcAddr getInstanceProcAddr = headless ? loadVulkanLoader() : system.getInstanceProcAddr();
        if (!getInstanceProcAddr) fail(headless ? "No Vulkan loader (vulkan-1 / libvulkan.so.1)" : "SDL has no Vulkan loader");
        std::vector<std::string> extensions;
        if (!headless) {
            u32 count = 0;
            const char *const*names = system.getInstanceExtensions(&count);
            if (!names) fail("SDL has no Vulkan support");
            extensions.assign(names, names + count);
        }
        vulkanInstance = std::make_unique<Instance>(getInstanceProcAddr, extensions, validation);
        if (headless) {
            log::info("Headless: no window surface");
        } else if (!system.createSurface(system.window, vulkanInstance->handle, nullptr, &windowSurface)) {
            fail("Unable to create a Vulkan surface");
        }
        new Renderer(windowSurface, system, std::move(cacheFile));
        instance->startThread();
    }

    void Renderer::shutdown() {
        if (instance) {
            instance->stopThread();
            delete instance;
            instance = nullptr;
        }
        if (vulkanInstance) {
            if (windowSurface) windowSystem.destroySurface(vulkanInstance->handle, windowSurface, nullptr);
            windowSurface = VK_NULL_HANDLE;
            vulkanInstance.reset();
        }
    }

    static std::unique_ptr<Presenter> createPresenter(const Device &device, VkSurfaceKHR surface,
                                                      const WindowSystem &system, MemoryAllocator &allocator) {
        if (surface == VK_NULL_HANDLE) return std::make_unique<OffscreenPresenter>(device, allocator); // luka: headless
#ifdef _WIN32
        // The plain Vulkan swapchain is the default. ASTATINE_PRESENTER=dxgi presents through a DXGI flip swapchain
        // instead, which is what Windows needs to give a borderless window its own overlay plane. That path used to
        // copy every frame and cost a fixed ~0.8 ms (a cap of ~1,250 FPS on an RTX 3070). It now draws straight into
        // the back buffers and presents on its own thread; what is left is the DXGI Present call itself (~0.27 ms on
        // that thread), a cap of ~2,900 FPS against ~5,000 for the plain swapchain on the same scene.
        const char *presenterChoice = std::getenv("ASTATINE_PRESENTER");
        bool useDxgi = presenterChoice && std::strcmp(presenterChoice, "dxgi") == 0;
        if (useDxgi && device.interop && system.nativeWindow) {
            int width = 0, height = 0;
            system.windowSize(system.window, &width, &height);
            try {
                auto presenter = std::make_unique<DxgiPresenter>(device, system.nativeWindow,
                                                                 static_cast<u32>(std::max(width, 1)),
                                                                 static_cast<u32>(std::max(height, 1)));
                log::info("Presenting through a DXGI swapchain");
                return presenter;
            } catch (const std::exception &error) {
                log::warn("DXGI presentation is unavailable, using the Vulkan swapchain: %s", error.what());
            }
        }
#endif
        return std::make_unique<Swapchain>(device, surface);
    }

    Renderer::Renderer(VkSurfaceKHR surfaceHandle, const WindowSystem &system, std::string cacheFile) {
        instance = this;
        contextValue = std::make_unique<Context>();
        Context &context = *contextValue;
        context.device = std::make_unique<Device>(*vulkanInstance, surfaceHandle);
        Device &device = *context.device;
        context.allocator = std::make_unique<MemoryAllocator>(device);
        context.shaders = std::make_unique<ShaderLibrary>(device);
        context.pipelines = std::make_unique<Pipelines>(device, *context.shaders, std::move(cacheFile));
        context.samplers = std::make_unique<Samplers>(device);
        if (device.bindless) {
            context.textures = std::make_unique<BindlessTextureTable>(device, context.pipelines->textureSetLayout);
        } else {
            context.textures = std::make_unique<BoundTextureTable>(device, context.pipelines->textureSetLayout);
        }
        context.geometry = std::make_unique<GeometryArena>(device, *context.allocator);

        for (u32 i = 0; i < FRAMES; i++) frames.push_back(std::make_unique<FrameResources>(device));
        stream = std::make_unique<FrameStream>(device, *context.allocator, STREAM_SIZE, FRAMES,
                                               VK_BUFFER_USAGE_VERTEX_BUFFER_BIT | VK_BUFFER_USAGE_INDEX_BUFFER_BIT |
                                               VK_BUFFER_USAGE_INDIRECT_BUFFER_BIT
                                               |
                                               VK_BUFFER_USAGE_TRANSFER_SRC_BIT);
        records = std::make_unique<FrameStream>(device, *context.allocator, RECORDS_PER_FRAME * sizeof(DrawRecord),
                                                FRAMES,
                                                VK_BUFFER_USAGE_STORAGE_BUFFER_BIT);
        sections = std::make_unique<FrameStream>(device, *context.allocator, SECTIONS_PER_FRAME * sizeof(SectionDraw),
                                                 FRAMES,
                                                 VK_BUFFER_USAGE_STORAGE_BUFFER_BIT | VK_BUFFER_USAGE_INDIRECT_BUFFER_BIT);
        environments = std::make_unique<FrameStream>(device, *context.allocator,
                                                     ENVIRONMENTS_PER_FRAME * sizeof(EnvironmentBlock), FRAMES,
                                                     VK_BUFFER_USAGE_STORAGE_BUFFER_BIT);
        offscreenDepthPass = std::make_unique<RenderPassType>(device, RenderPassType::Kind::Offscreen, 0,
                                                              VK_FORMAT_B8G8R8A8_UNORM,
                                                              device.depthFormat);
        offscreenColorPass = std::make_unique<RenderPassType>(device, RenderPassType::Kind::Offscreen, 1,
                                                              VK_FORMAT_B8G8R8A8_UNORM,
                                                              VK_FORMAT_UNDEFINED);
        // luka: float colour target for mods that accumulate frames (motion blur history, subframe)
        offscreenFloatPass = std::make_unique<RenderPassType>(device, RenderPassType::Kind::Offscreen, 3,
                                                              VK_FORMAT_R16G16B16A16_SFLOAT,
                                                              VK_FORMAT_UNDEFINED);
        presenter = createPresenter(device, surfaceHandle, system, *context.allocator);
        surfacePass = std::make_unique<RenderPassType>(device, RenderPassType::Kind::Surface, 2, presenter->format,
                                                       device.depthFormat, presenter->layout);
        surface = std::make_unique<SurfaceTarget>(device, *context.allocator, system.window, system.windowSize,
                                                  *surfacePass, *presenter);
        target = surface.get();
        requested = target;
        if (const char *split = std::getenv("ASTATINE_SPLIT")) splitAllowed = std::strcmp(split, "0") != 0;
        surface->beforeAcquire = [](void *owner) { static_cast<Renderer *>(owner)->splitSubmit(); };
        surface->beforeAcquireOwner = this;
        const char *directChoice = std::getenv("ASTATINE_DIRECT");
        directAllowed = !directChoice || std::strcmp(directChoice, "0") != 0;
        if (const char *keep = std::getenv("ASTATINE_DIRECT_KEEP_MS")) {
            directKeepNanos = static_cast<u64>(std::strtoull(keep, nullptr, 10)) * 1'000'000;
            directKeepDefault = directKeepNanos.load();
        }
        RenderPassType *passes[3] = {offscreenDepthPass.get(), offscreenColorPass.get(), surfacePass.get()};
        context.pipelines->prewarm(layouts, passes);
        createFrameSet();
        createVisibility();
        writing.data = static_cast<u8 *>(std::calloc(1, CHUNK_SIZE));
        writing.capacity = CHUNK_SIZE;
        streamCellValue = static_cast<u64>(reinterpret_cast<std::uintptr_t>(writing.data));
        quadIndices = std::make_unique<GpuBuffer>(device, *context.allocator, u64(MAX_QUADS) * 6 * 4 * 2,
                                                  VK_BUFFER_USAGE_INDEX_BUFFER_BIT | VK_BUFFER_USAGE_TRANSFER_DST_BIT,
                                                  VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT);
        uploadQuadIndices();
        fallback = std::make_unique<Texture>();
        allocateTexture(fallback.get(), 1, 1, 1);
        u32 white = 0xFFFFFFFFu;
        uploadTexture(fallback.get(), 0, 0, 0, 1, 1, reinterpret_cast<const u8 *>(&white), 1);
        terrain = std::make_unique<Terrain>(*this);
    }

    Renderer::~Renderer() {
        Context &context = *contextValue;
        context.pipelines->stop();
        context.device->waitIdle();
        vkDestroyPipeline(context.device->handle, terrainPipeline, nullptr);
        terrainPipeline = VK_NULL_HANDLE;
        vkDestroyPipeline(context.device->handle, visibilityPipeline, nullptr);
        vkDestroyPipelineLayout(context.device->handle, visibilityLayout, nullptr);
        visibilityPipeline = VK_NULL_HANDLE;
        visibilityLayout = VK_NULL_HANDLE;
        try {
            context.pipelines->save(layouts);
        } catch (const std::exception &error) {
            log::warn("Unable to save the pipeline cache: %s", error.what());
        }
        for (auto &resources: frames) resources->await();
        backend::Backend::shutdown();
        for (auto &resources: frames) resources->await();
        terrain.reset();
        fallback.reset();
        std::vector<Framebuffer *> liveFramebuffers(framebuffers.begin(), framebuffers.end());
        for (Framebuffer *framebuffer: liveFramebuffers) delete framebuffer;
        framebuffers.clear();
        std::vector<Texture *> liveTextures;
        {
            std::lock_guard guard(texturesLock);
            liveTextures.assign(textures.begin(), textures.end());
        }
        for (Texture *texture: liveTextures) texture->detach();
        for (auto &resources: frames) resources->await();
        frames.clear();
        quadIndices.reset();
        stream.reset();
        records.reset();
        sections.reset();
        environments.reset();
        vkDestroyDescriptorPool(context.device->handle, framePool, nullptr);
        surface.reset();
        presenter.reset();
        offscreenDepthPass.reset();
        offscreenColorPass.reset();
        offscreenFloatPass.reset();
        surfacePass.reset();
        // luka: these hold GPU memory, and as members they would otherwise be freed after the allocator is gone
        for (Readback &slot: readbacks) slot.buffer.reset();
        context.geometry.reset();
        context.textures.reset();
        context.samplers.reset();
        context.pipelines.reset();
        context.shaders.reset();
        context.allocator.reset();
        context.device.reset();
        std::free(writing.data);
    }

    void Renderer::defer(std::function<void()> release) {
        FrameResources *owner = recording ? frame : frames[(frameIndex + FRAMES - 1) % FRAMES].get();
        owner->defer(std::move(release));
    }

    void Renderer::track(Texture *texture) {
        ensureRecording();
        if (texture->pendingSerial == serial) return;
        texture->pendingSerial = serial;
        pendingTextures.push_back(texture);
    }

    void Renderer::trackDepth(GpuImage *image) {
        ensureRecording();
        pendingDepth.push_back(image);
    }

    // The game clears the window at the start of every frame, then draws the whole frame into its own picture and
    // copies that over the window. Starting a pass only to clear the window cost a full-screen colour and depth
    // clear per frame for nothing, so a clear that nothing was drawn after is held back until the window is bound
    // again, and dropped when the copy replaces the window anyway.
    void Renderer::holdSurfaceClear() {
        if (target != surface.get() || passActive || externalPass || pendingClear == 0 || !surface->blitTarget()) return;
        heldClear |= pendingClear;
        std::memcpy(heldClearColor, clearColorValue, sizeof(heldClearColor));
        heldClearDepth = clearDepthValue;
        pendingClear = 0;
    }

    void Renderer::restoreSurfaceClear() {
        if (target != surface.get() || heldClear == 0) return;
        pendingClear |= heldClear;
        std::memcpy(clearColorValue, heldClearColor, sizeof(heldClearColor));
        clearDepthValue = heldClearDepth;
        heldClear = 0;
    }

    void Renderer::bindTarget(DrawTarget *next) {
        requested = next;
        // luka: render scale: the world goes into the scaled picture whenever the game binds its main one
        if (scaleSource && next == scaleSource) {
            switchTarget(scaleTarget);
            return;
        }
        switchTarget(next == direct ? surface.get() : next);
    }

    // luka: render scale (luka V2). The game's world pass (GameRenderer.renderWorld) is drawn into scaleTarget, a
    // picture of percent of the main picture's size, and renderScaleEnd stretches it over the main picture before
    // the HUD. Only the main picture is swapped: every other framebuffer the world pass binds (entity outlines, the
    // motion blur hand layer) keeps its size, and viewports and scissors are scaled only while drawing into
    // scaleTarget (currentViewport, currentScissor), so the game and the mods keep using window-sized numbers. While
    // the main picture is drawn straight into the window (updateDirect), the stretch goes straight into the window,
    // so a scaled frame costs one copy and a frame at 100 % (no begin at all) is exactly what it was.
    void Renderer::renderScaleBegin(Framebuffer *picture, u32 percent, bool nearest) {
        renderScaleEnd();
        bool off = !picture || !picture->color || percent == 100 || percent == 0 || externalPass ||
                   replayRendering.load(std::memory_order_relaxed);
        u32 limit = std::max<u32>(contextValue->device->maxImageDimension, 1);
        u32 width = off ? 0 : clamp<u32>((picture->width() * percent + 50) / 100, 1, limit);
        u32 height = off ? 0 : clamp<u32>((picture->height() * percent + 50) / 100, 1, limit);
        if (scaleTarget && (off || scaleTarget->width() != width || scaleTarget->height() != height)) {
            releaseFramebuffer(scaleTarget);
            scaleTarget = nullptr;
        }
        if (off || (width == picture->width() && height == picture->height())) return;
        // the world goes where the game bound before it: not the main picture (framebuffers switched off) = no scale
        if (requested != picture) return;
        if (!scaleTarget) scaleTarget = createFramebuffer(width, height, true);
        scaleSource = picture;
        scaleNearest = nearest && percent < 100;
        switchTarget(scaleTarget);
    }

    void Renderer::renderScaleEnd() {
        Framebuffer *picture = scaleSource;
        if (!picture) return;
        scaleSource = nullptr;
        ensureRecording();
        endPass(); // the world's last draws, and a clear still waiting for the scaled picture
        bool window = picture == direct;
        VkImage destination = VK_NULL_HANDLE;
        VkImageLayout layout = VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
        if (window) {
            if (surface->acquireImage()) {
                destination = surface->image();
                layout = surface->layout();
            }
            // a clear of the window held back from before the world would wipe the picture once the window is bound
            heldClear &= ~CLEAR_COLOR;
        } else if (picture->color) {
            destination = picture->color->handle;
        }
        if (destination && scaleTarget && scaleTarget->color) {
            VkImage image = scaleTarget->color->handle;
            auto sourceWidth = static_cast<i32>(scaleTarget->width()), sourceHeight = static_cast<i32>(scaleTarget->height());
            auto width = static_cast<i32>(window ? surface->width() : picture->width());
            auto height = static_cast<i32>(window ? surface->height() : picture->height());
            imageBarrier(main, image, VK_IMAGE_ASPECT_COLOR_BIT, 1, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                         VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
            // the whole picture is replaced, so what it held does not matter
            imageBarrier(main, destination, VK_IMAGE_ASPECT_COLOR_BIT, 1, VK_IMAGE_LAYOUT_UNDEFINED,
                         VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL);
            VkImageBlit region{};
            region.srcSubresource = {.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT, .mipLevel = 0, .baseArrayLayer = 0, .layerCount = 1};
            region.srcOffsets[0] = {.x = 0, .y = 0, .z = 0};
            region.srcOffsets[1] = {.x = sourceWidth, .y = sourceHeight, .z = 1};
            region.dstSubresource = region.srcSubresource;
            // OpenGL counts rows from the bottom; the window's image is stored top down, framebuffers bottom up
            region.dstOffsets[0] = {.x = 0, .y = window ? height : 0, .z = 0};
            region.dstOffsets[1] = {.x = width, .y = window ? 0 : height, .z = 1};
            vkCmdBlitImage(main, image, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, destination,
                           VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &region,
                           scaleNearest ? VK_FILTER_NEAREST : VK_FILTER_LINEAR);
            imageBarrier(main, image, VK_IMAGE_ASPECT_COLOR_BIT, 1, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                         VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
            imageBarrier(main, destination, VK_IMAGE_ASPECT_COLOR_BIT, 1, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                         layout);
            if (window) surface->markWritten();
        }
        if (target == scaleTarget) switchTarget(requested == direct ? surface.get() : requested);
    }

    // The game draws every frame into its own picture and then copies that over the whole window. At a few
    // thousand frames a second that copy is a sixth of the GPU's frame, so while the picture is the size of the
    // window and nobody reads it, the game's drawing goes straight into the window and the copy is dropped.
    // Decided once per frame, here, from what the frame that just ended did.
    void Renderer::updateDirect() {
        Framebuffer *next = directNext;
        directNext = nullptr;
        // More than one full-window copy in a frame means the pictures are layered: keep copying then
        if (frameBlits != 1) next = nullptr;
        frameBlits = 0;
        if (directHold) {
            directHold--;
            next = nullptr;
        }
        if (!flags::get(flags::DIRECT) || externalPass || directBlocked.load(std::memory_order_relaxed) ||
            replayRendering.load(std::memory_order_relaxed)) next = nullptr;
        if (next && (next->width() != surface->width() || next->height() != surface->height())) next = nullptr;
        // A picture that is still bound as a texture can be sampled without being bound again
        for (int unit = 0; next && unit < RenderState::UNITS; unit++) {
            if (state.boundTexture(unit) == &next->texture) next = nullptr;
        }
        if (next == direct) return;
        direct = next;
        DrawTarget *wanted = requested == direct ? surface.get() : requested;
        if (wanted != target) {
            target = wanted;
            state.dirty |= RenderState::VIEWPORT | RenderState::ENVIRONMENT;
        }
    }

    // Something is about to read the picture that is being drawn straight into the window. Copy what the window
    // holds so far into it, and go back to copying for a while: readers tend to come every frame.
    void Renderer::directResolve() {
        directHold = 240;
        directCopyBack();
    }

    // Copies what the window holds so far into the picture that is drawn straight into it. Only possible while
    // the frame is being drawn: between frames the window's image belongs to the screen.
    void Renderer::directCopyBack() {
        if (!direct || !direct->color) return;
        ensureRecording();
        endPass();
        if (surface->imageIndex < 0) return;
        // a mid-frame resize: the picture still has the old size and the copy would run past its edge. Skip it; the
        // next frame's updateDirect drops direct drawing for a picture that does not match the window.
        if (direct->width() != surface->width() || direct->height() != surface->height()) return;
        VkImage source = surface->image();
        VkImage image = direct->color->handle;
        auto width = static_cast<i32>(surface->width()), height = static_cast<i32>(surface->height());
        imageBarrier(main, source, VK_IMAGE_ASPECT_COLOR_BIT, 1, surface->layout(), VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
        imageBarrier(main, image, VK_IMAGE_ASPECT_COLOR_BIT, 1, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                     VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL);
        VkImageBlit region{};
        region.srcSubresource = {.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT, .mipLevel = 0, .baseArrayLayer = 0, .layerCount = 1};
        region.srcOffsets[0] = {.x = 0, .y = height, .z = 0};
        region.srcOffsets[1] = {.x = width, .y = 0, .z = 1};
        region.dstSubresource = {.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT, .mipLevel = 0, .baseArrayLayer = 0, .layerCount = 1};
        region.dstOffsets[0] = {.x = 0, .y = 0, .z = 0};
        region.dstOffsets[1] = {.x = width, .y = height, .z = 1};
        vkCmdBlitImage(main, source, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, image, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1,
                       &region, VK_FILTER_NEAREST);
        imageBarrier(main, source, VK_IMAGE_ASPECT_COLOR_BIT, 1, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, surface->layout());
        imageBarrier(main, image, VK_IMAGE_ASPECT_COLOR_BIT, 1, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                     VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
        directKeptAt = prof::now();
    }

    void Renderer::switchTarget(DrawTarget *next) {
        if (next == target) return;
        ensureRecording();
        holdSurfaceClear();
        endPass();
        if (next->pass.flipY() != target->pass.flipY()) state.dirty |= RenderState::ENVIRONMENT;
        target = next;
        restoreSurfaceClear();
        state.dirty |= RenderState::VIEWPORT;
    }

    void Renderer::bindSurface() {
        bindTarget(surface.get());
    }

    Framebuffer *Renderer::createFramebuffer(u32 width, u32 height, bool depth, bool floating) {
        Context &context = *contextValue;
        auto *framebuffer = new Framebuffer(*context.device, *context.allocator,
                                            floating ? *offscreenFloatPass : depth ? *offscreenDepthPass : *offscreenColorPass,
                                            width, height);
        framebuffers.insert(framebuffer);
        return framebuffer;
    }

    void Renderer::releaseFramebuffer(Framebuffer *framebuffer) {
        if (scaleSource == framebuffer) {
            scaleSource = nullptr;
            if (target == scaleTarget) bindTarget(surface.get());
        }
        if (direct == framebuffer) direct = nullptr;
        if (directNext == framebuffer) directNext = nullptr;
        if (requested == framebuffer) requested = target;
        if (target == framebuffer) {
            endPass();
            pendingClear = 0;
            bindTarget(surface.get());
        }
        framebuffer->texture.detach();
        framebuffers.erase(framebuffer);
        defer([framebuffer] { delete framebuffer; });
    }

    void Renderer::setVsync(bool enabled) const {
        surface->setVsync(enabled);
    }

    void Renderer::clear(i32 mask) {
        ensureRecording();
        flushBatch();
        if (externalPass) return;
        u32 colorMask = state.colorMaskValue;
        u32 attachments = 0;
        bool masked = false;
        if ((mask & gl::COLOR_BUFFER_BIT) && colorMask != 0 && !target->ignoresColorClear()) {
            if (colorMask == 0xF) attachments |= CLEAR_COLOR;
            else masked = true;
        }
        if ((mask & gl::DEPTH_BUFFER_BIT) && state.depthMaskValue && target->hasDepth())
            attachments |= CLEAR_DEPTH;
        if (attachments != 0) {
            std::memcpy(clearColorValue, state.clearColorValue, sizeof(clearColorValue));
            clearDepthValue = state.clearDepthValue;
            // vkCmdClearAttachments is an internal draw on MoltenVK that clobbers the bindings we cache, so restart the pass
            if (passActive && !contextValue->device->inPassClears) endPass();
            if (passActive) clearAttachments(attachments);
            else pendingClear |= attachments;
        }
        if (masked) {
            // luka: the masked path needs the current clear colour too, not whatever the last unmasked clear left
            std::memcpy(clearColorValue, state.clearColorValue, sizeof(clearColorValue));
            clearMasked();
        }
    }

    bool Renderer::drawBatched(const VertexLayout &layout, const u8 *source) {
        u32 vertices = plan.vertexCount;
        if (vertices == 0 || vertices > REGION_MAX_VERTICES) return false;
        ensureRecording();
        reserve(0);
        ImmediateRegion *region = nullptr;
        u32 grown = REGION_MIN_VERTICES;
        for (ImmediateRegion &candidate: regions) {
            if (candidate.layout != layout.id || candidate.serial != serial) continue;
            if (candidate.capacity - candidate.used >= vertices) {
                region = &candidate;
                break;
            }
            grown = std::max(grown, std::min(candidate.capacity * 2, REGION_MAX_VERTICES));
        }
        if (!region) {
            u32 capacity = std::max(grown, vertices);
            u64 positionBytes = layout.positionBytes(capacity);
            u64 attributeBytes = layout.attributeBytes(capacity);
            reserve(positionBytes + attributeBytes + 64);
            u32 victim = 0;
            for (u32 slot = 0; slot < REGION_SLOTS; slot++) {
                if (regions[slot].serial != serial) {
                    victim = slot;
                    break;
                }
                if (regionUses[slot] < regionUses[victim]) victim = slot;
            }
            region = &regions[victim];
            if (!capturing && batchSource == region) flushBatch();
            u64 positions = positionBytes > 0 ? stream->allocate(positionBytes, 16) : 0;
            u64 attributes = attributeBytes > 0 ? stream->allocate(attributeBytes, 16) : 0;
            if (positions == FrameStream::FAILED || attributes == FrameStream::FAILED) {
                *region = ImmediateRegion{};
                return false;
            }
            *region = ImmediateRegion{layout.id, serial, positions, attributes, capacity, 0};
        }
        regionUses[region - regions] = ++regionClock;
        if (!beginPass()) return true;
        u32 first = region->used;
        u8 *positionAddress = layout.split
                                  ? stream->address(region->positions) + static_cast<u64>(first) * VertexLayout::POSITION_SIZE
                                  : nullptr;
        u8 *attributeAddress = region->attributes || !layout.split
                                   ? stream->address(region->attributes) + static_cast<u64>(first) * layout.attributeStride
                                   : nullptr;
        layout.write(source, positionAddress, attributeAddress, vertices, VertexLayout::NO_TANGENTS);
        region->used += vertices;

        bool flat = state.flatShading;
        if (capturing && !state.customProgramValue && !externalPass) {
            VkBuffer buffer = stream->handle();
            if (layout.split) {
                capture(layout, plan.topology, buffer, region->positions,
                        layout.attributeStride > 0 ? buffer : VK_NULL_HANDLE, region->attributes, first, vertices,
                        flat);
            } else {
                capture(layout, plan.topology, buffer, region->attributes, VK_NULL_HANDLE, 0, first, vertices, flat);
            }
            return true;
        }
        if (capturing) flushBatch();
        if (!bindState(layout, plan.topology)) return true;
        u32 drawRecord = record();
        if (batchSource != region || batchFlat != flat) {
            flushBatch();
            batchSource = region;
            batchFlat = flat;
        }
        VkBuffer buffer = stream->handle();
        if (layout.split) {
            setVertexBuffers(buffer, region->positions, layout.attributeStride > 0 ? buffer : VK_NULL_HANDLE,
                             region->attributes);
        } else {
            setVertexBuffers(buffer, region->attributes, VK_NULL_HANDLE, 0);
        }
        u32 quads = vertices / 4;
        for (u32 quad = 0; quad < quads;) {
            u32 run = std::min(MAX_QUADS, quads - quad);
            if (batchCount == BATCH_SIZE) flushBatch();
            appendQuads(run * 6, first + quad * 4, drawRecord);
            quad += run;
        }
        return true;
    }

    void Renderer::draw(u32 layoutId, i32 mode, const u8 *source, u32 count) {
        const VertexLayout &layout = layouts[layoutId];
        if (!plan.plan(mode, count, state.flatShading, contextValue->device->triangleFans)) return;
        if (!externalPass && plan.indexing == PrimitivePlan::QUADS && drawBatched(layout, source)) return;
        u32 vertices = plan.vertexCount;
        u64 positionBytes = layout.positionBytes(vertices);
        u64 attributeBytes = layout.attributeBytes(vertices);
        u64 indexBytes = plan.indexing == PrimitivePlan::GENERATED ? u64(plan.indexCount) * 4 : 0;
        if (!prepare(positionBytes + attributeBytes + indexBytes + 64)) return;
        u64 positions = positionBytes > 0 ? stream->allocate(positionBytes, 16) : 0;
        u64 attributes = attributeBytes > 0 ? stream->allocate(attributeBytes, 16) : 0;
        layout.write(source, stream->address(positions), stream->address(attributes), vertices,
                     !externalPass ? VertexLayout::NO_TANGENTS : plan.mode == gl::QUADS ? 4 : plan.mode == gl::TRIANGLES ? 3 : 0);
        u64 indices = writeIndices(indexBytes);
        if (!bindState(layout, plan.topology)) return;
        u32 drawRecord = record();
        VkBuffer buffer = stream->handle();
        if (layout.split) {
            setVertexBuffers(buffer, positions, attributeBytes > 0 ? buffer : VK_NULL_HANDLE, attributes);
        } else {
            setVertexBuffers(buffer, attributes, VK_NULL_HANDLE, 0);
        }
        issue(drawRecord, 0, buffer, indices);
    }

    void Renderer::drawMesh(const Mesh *mesh, i32 mode) {
        bool flat = state.flatShading;
        if (!plan.plan(mode, mesh->count, flat, contextValue->device->triangleFans)) return;
        u64 indexBytes = plan.indexing == PrimitivePlan::GENERATED ? u64(plan.indexCount) * 4 : 0;
        if (plan.indexing != PrimitivePlan::QUADS) {
            if (!prepare(indexBytes)) return;
            u64 indices = writeIndices(indexBytes);
            if (!bindState(*mesh->layout, plan.topology)) return;
            u32 drawRecord = record();
            bindMesh(mesh->pool);
            issue(drawRecord, mesh->firstVertex, stream->handle(), indices);
            return;
        }
        ensureRecording();
        weighted = !skinData.empty() && !externalPass && !state.customProgramValue && mesh->count == skinVertices;
        const u64 skinBytes = weighted ? skinData.size() * sizeof(u32) : 0;
        reserve(0, skinBytes);
        if (!beginPass()) return;
        if (weighted) {
            const u64 offset = sections->allocate(skinBytes, 16);
            if (offset == FrameStream::FAILED) fail("Skin palette exceeds the section ring");
            std::memcpy(sections->address(offset), skinData.data(), skinBytes);
            skinBase = static_cast<u32>(offset / 16);
            skinFirst = mesh->firstVertex;
            static bool report = std::getenv("AETHER_PROBE") != nullptr;
            if (report) {
                log::info("Aether Vulkan weighted skin: %u joints, %u vertices", jointCount, skinVertices);
                report = false;
            }
        }
        if (capturing && !externalPass && !state.customProgramValue) {
            const GeometryPool *pool = mesh->pool;
            if (pool->positions) {
                capture(*mesh->layout, plan.topology, pool->positions->handle, 0,
                        pool->attributes ? pool->attributes->handle : VK_NULL_HANDLE, 0, mesh->firstVertex,
                        plan.vertexCount, flat, mesh->radius);
            } else {
                capture(*mesh->layout, plan.topology, pool->attributes->handle, 0, VK_NULL_HANDLE, 0,
                        mesh->firstVertex, plan.vertexCount, flat, mesh->radius);
            }
            return;
        }
        if (capturing) flushBatch();
        if (!bindState(*mesh->layout, plan.topology)) return;
        u32 drawRecord = record();
        if (batchSource != mesh->pool || batchFlat != flat) {
            flushBatch();
            batchSource = mesh->pool;
            batchFlat = flat;
        }
        bindMesh(mesh->pool);
        u32 quads = plan.vertexCount / 4;
        for (u32 quad = 0; quad < quads;) {
            u32 run = std::min(MAX_QUADS, quads - quad);
            if (batchCount == BATCH_SIZE) flushBatch();
            appendQuads(run * 6, mesh->firstVertex + quad * 4, drawRecord);
            quad += run;
        }
    }

    void Renderer::uploadMesh(Mesh *mesh, const u8 *source) {
        const VertexLayout &layout = *mesh->layout;
        const u32 count = mesh->count;
        if (layout.split && visibilityPipeline) {
            float squared = 0;
            for (u32 i = 0; i < count; ++i) {
                float v[3];
                std::memcpy(v, source + u64(i) * layout.stride, sizeof(v));
                float d = v[0]*v[0] + v[1]*v[1] + v[2]*v[2];
                if (!std::isfinite(d)) { squared = 0; break; }
                squared = std::max(squared, d);
            }
            mesh->radius = std::sqrt(squared) * 1.0001f;
        }
        contextValue->geometry->allocate(*mesh);
        u64 positionBytes = layout.positionBytes(count);
        u64 attributeBytes = layout.attributeBytes(count);
        VkBuffer buffer;
        u64 offset;
        u8 *address = stage(positionBytes + attributeBytes, buffer, offset);
        layout.write(source, address, address + positionBytes, count, count % 4 == 0 ? 4 : 0);
        GeometryPool *pool = mesh->pool;
        if (pool->positions && positionBytes > 0) {
            VkBufferCopy region{.srcOffset = offset, .dstOffset = static_cast<u64>(mesh->firstVertex) * VertexLayout::POSITION_SIZE, .size = positionBytes};
            vkCmdCopyBuffer(setup, buffer, pool->positions->handle, 1, &region);
        }
        if (pool->attributes && attributeBytes > 0) {
            VkBufferCopy region{offset + positionBytes, u64(mesh->firstVertex) * pool->attributeStride, attributeBytes};
            vkCmdCopyBuffer(setup, buffer, pool->attributes->handle, 1, &region);
        }
        setupTransfers = true;
    }

    void Renderer::releaseMesh(Mesh *mesh) {
        GeometryArena *geometry = contextValue->geometry.get();
        defer([geometry, mesh] { GeometryArena::release(mesh); });
    }

    void Renderer::allocateTexture(Texture *texture, u32 levels, u32 width, u32 height) {
        Context &context = *contextValue;
        auto *image = new GpuImage(*context.device, *context.allocator, std::max(width, 1u), std::max(height, 1u),
                                   std::clamp(levels, 1u, static_cast<u32>(std::bit_width(std::max({width, height, 1u})))),
                                   VK_FORMAT_B8G8R8A8_UNORM, VK_IMAGE_ASPECT_COLOR_BIT,
                                   VK_IMAGE_USAGE_SAMPLED_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT |
                                   VK_IMAGE_USAGE_TRANSFER_SRC_BIT);
        texture->attach(image, false);
        state.texturesChanged();
    }

    void Renderer::uploadTexture(Texture *texture, u32 level, i32 x, i32 y, u32 width, u32 height, const u8 *source,
                                 u32) {
        if (!texture->image || level >= texture->image->levels || width == 0 || height == 0) return;
        u64 bytes = u64(width) * height * 4;
        VkBuffer buffer;
        u64 offset;
        u8 *address = stage(bytes, buffer, offset);
        std::memcpy(address, source, bytes);
        copyStaged(texture, level, x, y, width, height, buffer, offset);
    }

    void Renderer::copyStaged(Texture *texture, u32 level, i32 x, i32 y, u32 width, u32 height, VkBuffer buffer,
                              u64 offset) {
        GpuImage *image = texture->image;
        if (!image) return;
        bool inlineCopy = texture->usedSerial == serial;
        if (inlineCopy) endPass();
        VkCommandBuffer commands = inlineCopy ? main : setup;
        if (VkImageLayout oldLayout = inlineCopy ? VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL : texture->layout; oldLayout != VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL) {
            imageBarrier(commands, image->handle, VK_IMAGE_ASPECT_COLOR_BIT, image->levels, oldLayout,
                         VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL);
        }
        VkBufferImageCopy region{};
        region.bufferOffset = offset;
        region.imageSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, level, 0, 1};
        region.imageOffset = {x, y, 0};
        region.imageExtent = {width, height, 1};
        vkCmdCopyBufferToImage(commands, buffer, image->handle, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &region);
        if (inlineCopy) {
            imageBarrier(main, image->handle, VK_IMAGE_ASPECT_COLOR_BIT, image->levels,
                         VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                         VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
        } else {
            texture->layout = VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;
            track(texture);
        }
    }

    void Renderer::copyFromTarget(Texture *texture, u32 level, i32 destinationX, i32 destinationY, i32 x, i32 y,
                                  u32 width, u32 height) {
        GpuImage *image = texture->image;
        if (!image || level >= image->levels) return;
        ensureRecording();
        endPass();
        if (target == surface.get()) {
            copyFromSurface(image, level, destinationX, destinationY, x, y, width, height);
            texture->usedSerial = serial;
            return;
        }
        auto *source = static_cast<Framebuffer *>(target);
        imageBarrier(main, source->color->handle, VK_IMAGE_ASPECT_COLOR_BIT, 1,
                     VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                     VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
        imageBarrier(main, image->handle, VK_IMAGE_ASPECT_COLOR_BIT, image->levels,
                     VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                     VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL);
        if (source->color->format != image->format) {
            // luka: a copy into a texture of another format (an RGBA8 scene into a 16-bit float history, say)
            // converts, as glCopyTexSubImage2D does; vkCmdCopyImage needs formats of the same size.
            VkImageBlit blit{};
            blit.srcSubresource = {.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT, .mipLevel = 0, .baseArrayLayer = 0, .layerCount = 1};
            blit.srcOffsets[0] = {.x = x, .y = y, .z = 0};
            blit.srcOffsets[1] = {.x = x + static_cast<i32>(width), .y = y + static_cast<i32>(height), .z = 1};
            blit.dstSubresource = {.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT, .mipLevel = level, .baseArrayLayer = 0, .layerCount = 1};
            blit.dstOffsets[0] = {.x = destinationX, .y = destinationY, .z = 0};
            blit.dstOffsets[1] = {.x = destinationX + static_cast<i32>(width), .y = destinationY + static_cast<i32>(height), .z = 1};
            vkCmdBlitImage(main, source->color->handle, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, image->handle,
                           VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &blit, VK_FILTER_NEAREST);
        } else {
            VkImageCopy region{};
            region.srcSubresource = {.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT, .mipLevel = 0, .baseArrayLayer = 0, .layerCount = 1};
            region.srcOffset = {.x = x, .y = y, .z = 0};
            region.dstSubresource = {.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT, .mipLevel = level, .baseArrayLayer = 0, .layerCount = 1};
            region.dstOffset = {.x = destinationX, .y = destinationY, .z = 0};
            region.extent = {.width = width, .height = height, .depth = 1};
            vkCmdCopyImage(main, source->color->handle, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, image->handle,
                           VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                           1, &region);
        }
        imageBarrier(main, source->color->handle, VK_IMAGE_ASPECT_COLOR_BIT, 1, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                     VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
        imageBarrier(main, image->handle, VK_IMAGE_ASPECT_COLOR_BIT, image->levels,
                     VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                     VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
        texture->usedSerial = serial;
    }

    void Renderer::copyFromSurface(const GpuImage *image, u32 level, i32 destinationX, i32 destinationY, i32 x, i32 y,
                                   u32 width, u32 height) const {
        if (surface->imageIndex < 0) return;
        VkImage source = surface->image();
        i32 top = static_cast<i32>(surface->height()) - y;
        imageBarrier(main, source, VK_IMAGE_ASPECT_COLOR_BIT, 1, surface->layout(),
                     VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
        imageBarrier(main, image->handle, VK_IMAGE_ASPECT_COLOR_BIT, image->levels,
                     VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                     VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL);
        VkImageBlit region{};
        region.srcSubresource = {.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT, .mipLevel = 0, .baseArrayLayer = 0, .layerCount = 1};
        region.srcOffsets[0] = {.x = x, .y = top, .z = 0};
        region.srcOffsets[1] = {.x = x + static_cast<i32>(width), .y = top - static_cast<i32>(height), .z = 1};
        region.dstSubresource = {.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT, .mipLevel = level, .baseArrayLayer = 0, .layerCount = 1};
        region.dstOffsets[0] = {.x = destinationX, .y = destinationY, .z = 0};
        region.dstOffsets[1] = {.x = destinationX + static_cast<i32>(width), .y = destinationY + static_cast<i32>(height), .z = 1};
        vkCmdBlitImage(main, source, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, image->handle,
                       VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &region,
                       VK_FILTER_NEAREST);
        imageBarrier(main, source, VK_IMAGE_ASPECT_COLOR_BIT, 1, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                     surface->layout());
        imageBarrier(main, image->handle, VK_IMAGE_ASPECT_COLOR_BIT, image->levels,
                     VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                     VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
    }

    void Renderer::read(const Texture *texture, u8 *destination) {
        GpuImage *image = texture->image;
        if (!image) return;
        if (direct && texture == &direct->texture) directResolve();
        Context &context = *contextValue;
        u64 bytes = static_cast<u64>(image->width) * image->height * 4;
        GpuBuffer readback(*context.device, *context.allocator, bytes, VK_BUFFER_USAGE_TRANSFER_DST_BIT,
                           VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT,
                           VK_MEMORY_PROPERTY_HOST_CACHED_BIT);
        ensureRecording();
        endPass();
        imageBarrier(main, image->handle, VK_IMAGE_ASPECT_COLOR_BIT, image->levels,
                     VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                     VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
        VkBufferImageCopy region{};
        region.imageSubresource = {.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT, .mipLevel = 0, .baseArrayLayer = 0, .layerCount = 1};
        region.imageExtent = {.width = image->width, .height = image->height, .depth = 1};
        vkCmdCopyImageToBuffer(main, image->handle, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, readback.handle, 1, &region);
        imageBarrier(main, image->handle, VK_IMAGE_ASPECT_COLOR_BIT, image->levels,
                     VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                     VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
        submitWhy = "flush:readback-sync"; flush();
        std::memcpy(destination, readback.mapped(), bytes);
    }

    u64 Renderer::readbackBegin(const Texture *texture, i32 x, i32 y, i32 width, i32 height) {
        u64 ticket = ++readbackTicket;
        command(op::READBACK, op::Readback{ticket, reinterpret_cast<u64>(texture), x, y, width, height});
        return ticket;
    }

    void Renderer::recordReadback(u64 ticket, const Texture *texture, i32 x, i32 y, i32 width, i32 height) {
        Readback &slot = readbacks[ticket % READBACK_SLOTS];
        slot.ticket = 0;
        if (direct && texture == &direct->texture) directResolve();
        GpuImage *image = texture->image;
        if (!image || image->format == VK_FORMAT_R16G16B16A16_SFLOAT) return;
        i32 left = clamp(x, 0, static_cast<i32>(image->width));
        i32 top = clamp(y, 0, static_cast<i32>(image->height));
        i32 right = clamp(x + width, left, static_cast<i32>(image->width));
        i32 bottom = clamp(y + height, top, static_cast<i32>(image->height));
        if (right == left || bottom == top) return;
        Context &context = *contextValue;
        u64 bytes = static_cast<u64>(right - left) * (bottom - top) * 4;
        if (!slot.buffer || slot.buffer->size < bytes) {
            std::shared_ptr<GpuBuffer> old = std::move(slot.buffer);
            if (old) defer([old] {});
            slot.buffer = std::make_shared<GpuBuffer>(*context.device, *context.allocator, bytes,
                                                      VK_BUFFER_USAGE_TRANSFER_DST_BIT,
                                                      VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT |
                                                      VK_MEMORY_PROPERTY_HOST_COHERENT_BIT,
                                                      VK_MEMORY_PROPERTY_HOST_CACHED_BIT);
        }
        ensureRecording();
        flushBatch();
        endPass();
        imageBarrier(main, image->handle, VK_IMAGE_ASPECT_COLOR_BIT, image->levels,
                     VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                     VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
        VkBufferImageCopy region{};
        region.imageSubresource = {.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT, .mipLevel = 0, .baseArrayLayer = 0, .layerCount = 1};
        region.imageOffset = {left, top, 0};
        region.imageExtent = {.width = static_cast<u32>(right - left), .height = static_cast<u32>(bottom - top), .depth = 1};
        vkCmdCopyImageToBuffer(main, image->handle, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, slot.buffer->handle, 1, &region);
        imageBarrier(main, image->handle, VK_IMAGE_ASPECT_COLOR_BIT, image->levels,
                     VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                     VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
        VkMemoryBarrier toHost{VK_STRUCTURE_TYPE_MEMORY_BARRIER};
        toHost.srcAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT;
        toHost.dstAccessMask = VK_ACCESS_HOST_READ_BIT;
        vkCmdPipelineBarrier(main, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_HOST_BIT, 0, 1, &toHost, 0, nullptr, 0,
                             nullptr);
        slot.ticket = ticket;
        slot.submission = submissions;
        slot.frame = frameIndex;
        slot.width = width;
        slot.copiedWidth = static_cast<u32>(right - left);
        slot.copiedHeight = static_cast<u32>(bottom - top);
        slot.skipColumns = static_cast<u32>(left - x);
        slot.skipRows = static_cast<u32>(top - y);
    }

    // The source is BGRA. The three-component loops write one byte too many on purpose (it is overwritten by the next
    // pixel), which is why the last pixel of a row is handled apart.
    static void convertRow(i32 format, const u8 *in, u8 *out, u32 count) {
        constexpr i32 RGB = 0x1907, RGBA = 0x1908, BGR = 0x80E0, BGRA = 0x80E1;
        u32 value;
        switch (format) {
            case RGB:
                for (u32 i = 0; i + 1 < count; i++, in += 4, out += 3) {
                    std::memcpy(&value, in, 4);
                    value = (value >> 16 & 0xFF) | (value & 0xFF00) | (value & 0xFF) << 16;
                    std::memcpy(out, &value, 4);
                }
                out[0] = in[2];
                out[1] = in[1];
                out[2] = in[0];
                break;
            case BGR:
                for (u32 i = 0; i + 1 < count; i++, in += 4, out += 3) std::memcpy(out, in, 4);
                std::memcpy(out, in, 3);
                break;
            case RGBA:
                for (u32 i = 0; i < count; i++, in += 4, out += 4) {
                    std::memcpy(&value, in, 4);
                    value = (value & 0xFF00FF00) | (value & 0xFF) << 16 | (value >> 16 & 0xFF);
                    std::memcpy(out, &value, 4);
                }
                break;
            case BGRA:
                std::memcpy(out, in, static_cast<u64>(count) * 4);
                break;
            default:
                for (u32 i = 0; i < count; i++, in += 4) *out++ = in[2];
                break;
        }
    }

    bool Renderer::readbackFinish(u64 ticket, i32 format, i32 alignment, u8 *destination) {
        Readback &slot = readbacks[ticket % READBACK_SLOTS];
        if (slot.ticket != ticket) return false;
        if (slot.submission == submissions) {
            submitWhy = "flush:readback-finish"; flush();
        } else if (slot.frame != frameIndex) {
            waitFence(*contextValue->device, frames[slot.frame]->fence, "a frame being read back");
        }
        u32 components = format == 0x1907 || format == 0x80E0 ? 3 : format == 0x1908 || format == 0x80E1 ? 4 : 1;
        u64 rowBytes = static_cast<u64>(slot.width) * components;
        u64 padding = (alignment - rowBytes % alignment) % alignment;
        const u8 *source = slot.buffer->mapped();
        for (u32 row = 0; row < slot.copiedHeight; row++) {
            convertRow(format, source + static_cast<u64>(row) * slot.copiedWidth * 4,
                       destination + (static_cast<u64>(row) + slot.skipRows) * (rowBytes + padding) +
                       static_cast<u64>(slot.skipColumns) * components, slot.copiedWidth);
        }
        slot.ticket = 0;
        return true;
    }

    void Renderer::copyFramebuffer(Framebuffer *source, Framebuffer *destination, const i32 (&sourceRect)[4],
                                   const i32 (&destinationRect)[4], bool linear) {
        // A copy that reads or writes the picture being drawn straight into the window: bring the picture up to date
        // and draw into it again from here on, as a texture read of it does (directResolve), so the rest of the
        // frame lands in the picture with the copy.
        if (direct && (source == direct || destination == direct)) {
            Framebuffer *picture = direct;
            directResolve();
            direct = nullptr;
            if (requested == picture && target == surface.get()) switchTarget(picture);
        }
        DrawTarget *from = source ? static_cast<DrawTarget *>(source) : surface.get();
        DrawTarget *to = destination ? static_cast<DrawTarget *>(destination) : surface.get();
        if (from == to) return;
        ensureRecording();
        endPass(); // also applies a clear still waiting for the bound target
        struct Side {
            VkImage image;
            VkImageLayout layout;
            bool window;
            i32 height;
        };
        auto side = [&](DrawTarget *drawTarget, bool write) -> std::optional<Side> {
            if (drawTarget == surface.get()) {
                if (write ? !surface->acquireImage() : surface->imageIndex < 0) return std::nullopt;
                return Side{surface->image(), surface->layout(), true, static_cast<i32>(surface->height())};
            }
            auto *framebuffer = static_cast<Framebuffer *>(drawTarget);
            if (!framebuffer->color) return std::nullopt;
            return Side{framebuffer->color->handle, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL, false,
                        static_cast<i32>(framebuffer->height())};
        };
        std::optional<Side> read = side(from, false), write = side(to, true);
        if (!read || !write) return;
        // OpenGL counts rows from the bottom; the window's image is stored top down, framebuffers bottom up
        auto offsets = [](const Side &at, const i32 (&rect)[4], VkOffset3D (&out)[2]) {
            out[0] = {.x = rect[0], .y = at.window ? at.height - rect[1] : rect[1], .z = 0};
            out[1] = {.x = rect[2], .y = at.window ? at.height - rect[3] : rect[3], .z = 1};
        };
        VkImageBlit region{};
        region.srcSubresource = {.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT, .mipLevel = 0, .baseArrayLayer = 0, .layerCount = 1};
        region.dstSubresource = region.srcSubresource;
        offsets(*read, sourceRect, region.srcOffsets);
        offsets(*write, destinationRect, region.dstOffsets);
        imageBarrier(main, read->image, VK_IMAGE_ASPECT_COLOR_BIT, 1, read->layout, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
        imageBarrier(main, write->image, VK_IMAGE_ASPECT_COLOR_BIT, 1, write->layout, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL);
        vkCmdBlitImage(main, read->image, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, write->image,
                       VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &region, linear ? VK_FILTER_LINEAR : VK_FILTER_NEAREST);
        imageBarrier(main, read->image, VK_IMAGE_ASPECT_COLOR_BIT, 1, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, read->layout);
        imageBarrier(main, write->image, VK_IMAGE_ASPECT_COLOR_BIT, 1, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, write->layout);
        if (write->window) surface->markWritten();
    }

    bool Renderer::blitToSurface(Framebuffer *source, u32 width, u32 height) {
        frameBlits++;
        if (source && source == direct) {
            // Already drawn into the window
            directNext = source;
            // A reader that comes between frames (a one-shot screenshot, a test tool) cannot get the window back:
            // its image already belongs to the screen. So the picture is brought up to date at the end of a frame
            // whenever it is older than ASTATINE_DIRECT_KEEP_MS (4 ms by default). Below 250 FPS that is every
            // frame; at thousands of frames a second it is one frame in many and costs little.
            if (prof::now() - directKeptAt >= directKeepNanos.load(std::memory_order_relaxed)) directCopyBack();
            return true;
        }
        if (target != surface.get() || !source || !source->color || !surface->blitTarget()) return false;
        ensureRecording();
        // The copy replaces the whole window, so a colour clear that is still waiting has nothing left to clear
        if (!passActive && !externalPass) pendingClear &= ~CLEAR_COLOR;
        endPass();
        if (!surface->acquireImage()) return true;
        width = surface->width();
        height = surface->height();
        VkImage destination = surface->image();
        VkImage image = source->color->handle;
        imageBarrier(main, image, VK_IMAGE_ASPECT_COLOR_BIT, 1, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                     VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
        imageBarrier(main, destination, VK_IMAGE_ASPECT_COLOR_BIT, 1, VK_IMAGE_LAYOUT_UNDEFINED,
                     VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL);
        auto sourceWidth = static_cast<i32>(source->width()), sourceHeight = static_cast<i32>(source->height());
        VkImageBlit region{};
        region.srcSubresource = {.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT, .mipLevel = 0, .baseArrayLayer = 0, .layerCount = 1};
        region.srcOffsets[0] = {.x = 0, .y = 0, .z = 0};
        region.srcOffsets[1] = {.x = sourceWidth, .y = sourceHeight, .z = 1};
        region.dstSubresource = {.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT, .mipLevel = 0, .baseArrayLayer = 0, .layerCount = 1};
        region.dstOffsets[0] = {.x = 0, .y = static_cast<i32>(height), .z = 0};
        region.dstOffsets[1] = {.x = static_cast<i32>(width), .y = 0, .z = 1};
        bool scaled = source->width() != width || source->height() != height;
        vkCmdBlitImage(main, image, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, destination,
                       VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &region, scaled ? VK_FILTER_LINEAR : VK_FILTER_NEAREST);
        imageBarrier(main, image, VK_IMAGE_ASPECT_COLOR_BIT, 1, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                     VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
        imageBarrier(main, destination, VK_IMAGE_ASPECT_COLOR_BIT, 1, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                     surface->layout());
        surface->markWritten();
        if (!scaled && surface->readSource() && &source->pass == offscreenDepthPass.get()) directNext = source;
        return true;
    }

    VkRect2D Renderer::currentScissor() const {
        i32 targetWidth = static_cast<i32>(target->width());
        i32 targetHeight = static_cast<i32>(target->height());
        if (!state.scissorTest) {
            return {.offset = {.x = 0, .y = 0}, .extent = {.width = target->width(), .height = target->height()}};
        }
        i32 scissorX = state.scissorX, scissorY = state.scissorY;
        i32 scissorWidth = state.scissorWidth, scissorHeight = state.scissorHeight;
        if (scaleSource && target == scaleTarget) {
            // luka: render scale; the game's numbers are for the main picture
            auto scaleEdge = [](i32 at, u32 to, u32 from) {
                return static_cast<i32>((static_cast<i64>(at) * to + from / 2) / from);
            };
            i32 right = scaleEdge(scissorX + scissorWidth, target->width(), scaleSource->width());
            i32 top = scaleEdge(scissorY + scissorHeight, target->height(), scaleSource->height());
            scissorX = scaleEdge(scissorX, target->width(), scaleSource->width());
            scissorY = scaleEdge(scissorY, target->height(), scaleSource->height());
            scissorWidth = right - scissorX;
            scissorHeight = top - scissorY;
        }
        i32 y = target->pass.flipY() ? targetHeight - (scissorY + scissorHeight) : scissorY;
        i32 left = clamp(scissorX, 0, targetWidth);
        i32 top = clamp(y, 0, targetHeight);
        i32 right = clamp(scissorX + scissorWidth, left, targetWidth);
        i32 bottom = clamp(y + scissorHeight, top, targetHeight);
        return {.offset = {.x = left, .y = top},
                .extent = {.width = static_cast<u32>(right - left), .height = static_cast<u32>(bottom - top)}};
    }

    VkViewport Renderer::currentViewport() const {
        float x = static_cast<float>(state.viewportX), y = static_cast<float>(state.viewportY);
        float width = static_cast<float>(std::max(state.viewportWidth, 1));
        float height = static_cast<float>(std::max(state.viewportHeight, 1));
        if (scaleSource && target == scaleTarget) {
            // luka: render scale; the game's numbers are for the main picture
            float scaleX = static_cast<float>(target->width()) / static_cast<float>(scaleSource->width());
            float scaleY = static_cast<float>(target->height()) / static_cast<float>(scaleSource->height());
            x *= scaleX;
            y *= scaleY;
            width *= scaleX;
            height *= scaleY;
        }
        if (target->pass.flipY()) y = static_cast<float>(target->height()) - (y + height);
        return {x, y, width, height, 0.0f, 1.0f};
    }

    void Renderer::zone(int kind) {
        if (!prof::enabled || !recording || !frame->zones || kind == zoneKind) return;
        if (frame->zoneCount >= FrameResources::ZONE_CAPACITY) return;
        vkCmdWriteTimestamp(main, VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT, frame->zones, frame->zoneCount);
        frame->zoneKinds[frame->zoneCount++] = static_cast<u8>(zoneKind);
        zoneKind = kind;
    }

    void Renderer::present() {
        renderScaleEnd(); // luka: a world pass that never finished (it threw)
        ensureRecording();
        if (externalPass && std::getenv("ASTATINE_PASS_DEBUG")) log::warn("present while a shader pack pass is open");
        // The window's depth does not live past the frame, so clearing it now would be a pass for nothing
        if (target == surface.get() && !passActive && !externalPass) pendingClear &= ~CLEAR_DEPTH;
        heldClear = 0;
        endPass();
        bool acquired = surface->imageIndex >= 0;
        SubmitSync sync;
        surface->sync(sync, main, true);
        submitWhy = "present";
        submit(sync);
        if (acquired) {
            // Submit first so the GPU can already work on this frame. Retire the previous
            // submission before entering the immediate present path, without changing the
            // swapchain image count, submitting dummy work or waiting on this frame.
            if (presenter->paceImmediate && !surface->vsyncEnabled()) {
                {
                    prof::Scope waiting(prof::FENCE_WAIT);
                    frames[(frameIndex + FRAMES - 1) % FRAMES]->awaitFence("the prior presentation");
                }
                // The GPU has retired the previous frame. The game can sample fresh input
                // while this frame is being presented instead of queueing another frame early.
                if (threaded) {
                    {
                        std::lock_guard guard(queueLock);
                        inputReadyThrough = framesPresented + 1;
                    }
                    queueIdle.notify_all();
                }
            }
            prof::Scope timed(prof::QUEUE_PRESENT);
            surface->present();
        }
        surface->endFrame();
        updateDirect();
        frameIndex = (frameIndex + 1) % FRAMES;
        const u64 ended = prof::now();
        if (lastFrameEnd) frameNanos = (frameNanos * 7 + (ended - lastFrameEnd)) / 8;
        lastFrameEnd = ended;
    }

    void Renderer::flush() {
        if (!recording) return;
        bool resume = externalPass && externalResume;
        SubmitSync sync;
        surface->sync(sync, main, false);
        try {
            submit(sync);
            frame->await();
            beginRecording();
        } catch (const std::exception &e) {
            if (std::getenv("ASTATINE_PASS_DEBUG")) log::warn("flush: starting to record again failed: %s", e.what());
            throw;
        } catch (...) {
            if (std::getenv("ASTATINE_PASS_DEBUG")) log::warn("flush: starting to record again failed (non-std exception)");
            throw;
        }
        if (std::getenv("ASTATINE_PASS_DEBUG")) log::warn("flush: recording again, resume=%d externalPass=%d", resume ? 1 : 0, externalPass ? 1 : 0);
        if (resume) {
            if (std::getenv("ASTATINE_PASS_DEBUG")) log::warn("shader pack pass resumed after a mid-frame submit");
            forgetBindings();
            externalResume(main); // luka: the shader pack's pass goes on where it was
        }
    }

    /*
     * luka (2026-12-02, owner: "buffer swapping is 100% a bottleneck"). A frame used to go to the GPU in one submission
     * that waits for the window image (at colour output), so none of its drawing could start until the screen gave an
     * image back: at thousands of frames a second the GPU sat idle about 190 us a frame while busy 71. Now, just before
     * the window image is first asked for, everything recorded so far is sent on its own, with no wait; the rest of the
     * frame (the copy into the window, or the drawing into it) goes in the frame's second pair of command buffers and is
     * the part that waits for the image. The frame's fence still comes with the last submission, which covers both
     * (a fence signal waits for every earlier submission on the queue). Only once a frame, never with a shader pack's
     * pass open. ASTATINE_SPLIT=0 is the old single submission.
     */
    void Renderer::splitSubmit() {
        if (!flags::get(flags::SPLIT) || !recording || frame->split || externalPass || passActive || !frame->tailMain) return;
        if (batchCount || !packets.empty()) return; // draws still waiting belong to a pass: keep the frame whole
        prof::Scope timed(prof::SUBMIT);
        finishSetup();
        SubmitSync sync;
        if (frame->transferRecording) {
            check(vkEndCommandBuffer(frame->transfer), "vkEndCommandBuffer");
            VkSubmitInfo transferInfo{VK_STRUCTURE_TYPE_SUBMIT_INFO};
            transferInfo.commandBufferCount = 1;
            transferInfo.pCommandBuffers = &frame->transfer;
            transferInfo.signalSemaphoreCount = 1;
            transferInfo.pSignalSemaphores = &frame->transferDone;
            check(vkQueueSubmit(contextValue->device->transferQueue, 1, &transferInfo, VK_NULL_HANDLE), "vkQueueSubmit");
            frame->transferRecording = false;
            frame->transferSubmitted = true;
            sync.wait(frame->transferDone, VK_PIPELINE_STAGE_VERTEX_INPUT_BIT);
        }
        check(vkEndCommandBuffer(setup), "vkEndCommandBuffer");
        check(vkEndCommandBuffer(main), "vkEndCommandBuffer");
        VkCommandBuffer buffers[2] = {setup, main};
        VkSubmitInfo info{VK_STRUCTURE_TYPE_SUBMIT_INFO};
        info.commandBufferCount = 2;
        info.pCommandBuffers = buffers;
        info.waitSemaphoreCount = sync.waitCount;
        info.pWaitSemaphores = sync.waits;
        info.pWaitDstStageMask = sync.waitStages;
        check(vkQueueSubmit(contextValue->device->queue, 1, &info, VK_NULL_HANDLE), "vkQueueSubmit");
        submissions++;
        frame->split = true;
        setup = frame->tailSetup;
        main = frame->tailMain;
        VkCommandBufferBeginInfo begin{VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO};
        begin.flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;
        check(vkBeginCommandBuffer(setup, &begin), "vkBeginCommandBuffer");
        check(vkBeginCommandBuffer(main, &begin), "vkBeginCommandBuffer");
        vkCmdPushConstants(main, contextValue->pipelines->layout, VK_SHADER_STAGE_FRAGMENT_BIT,
                           4, sizeof(fogIndices), fogIndices);
        // a new command buffer has nothing bound: start its state as beginRecording does
        fogSerial = ~0ull;
        fixedSetsBound = true;
        boundPipeline = VK_NULL_HANDLE;
        recordIndex = -1;
        boundSets[0] = boundSets[1] = 0;
        boundVertexBuffers[0] = boundVertexBuffers[1] = VK_NULL_HANDLE;
        boundIndexBuffer = VK_NULL_HANDLE;
        boundIndexOffset = ~0ull;
        batchCount = 0;
        batchSource = nullptr;
        state.dirty = RenderState::ALL;
        Context &context = *contextValue;
        vkCmdBindDescriptorSets(main, VK_PIPELINE_BIND_POINT_GRAPHICS, context.pipelines->layout, 0, 1, &frameSet, 0,
                                nullptr);
        if (context.textures->bindless()) {
            VkDescriptorSet set = static_cast<BindlessTextureTable *>(context.textures.get())->set;
            vkCmdBindDescriptorSets(main, VK_PIPELINE_BIND_POINT_GRAPHICS, context.pipelines->layout, 1, 1, &set, 0,
                                    nullptr);
        }
    }

    void Renderer::ensureRecording() {
        if (!recording) beginRecording();
    }

    VkCommandBuffer Renderer::setupCommands() {
        ensureRecording();
        return setup;
    }

    VkCommandBuffer Renderer::transferCommands() {
        ensureRecording();
        if (!frame->transfer || frame->transferSubmitted) { // already sent with the first half of a split frame
            markSetupTransfers();
            return setup;
        }
        if (!frame->transferRecording) {
            VkCommandBufferBeginInfo info{VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO};
            info.flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;
            check(vkBeginCommandBuffer(frame->transfer, &info), "vkBeginCommandBuffer");
            frame->transferRecording = true;
        }
        return frame->transfer;
    }

    void Renderer::beginRecording() {
        frame = frames[frameIndex].get();
        {
            prof::Scope timed(prof::FENCE_WAIT);
            frame->await();
            // luka: slow frames keep the old two-in-flight pacing (see LOW_DELAY_NANOS). The slots after this one
            // hold the frames three back, two back, ... one back; all but the newest are waited for.
            if (frameNanos > LOW_DELAY_NANOS)
                for (u32 ahead = 1; ahead + 1 < FRAMES; ahead++)
                    frames[(frameIndex + ahead) % FRAMES]->awaitFence("an earlier frame");
        }
        frame->reset();
        frame->split = false;
        frame->transferSubmitted = false;
        stream->begin(frameIndex);
        records->begin(frameIndex);
        sections->begin(frameIndex);
        environments->begin(frameIndex);
        setup = frame->setup;
        main = frame->main;
        surface->acquireSemaphore = frame->imageAvailable;
        VkCommandBufferBeginInfo info{VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO};
        info.flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;
        check(vkBeginCommandBuffer(setup, &info), "vkBeginCommandBuffer");
        check(vkBeginCommandBuffer(main, &info), "vkBeginCommandBuffer");
        // Generic variants share the module and statically reference this
        // range even before the first fogged draw in a command buffer.
        vkCmdPushConstants(main, contextValue->pipelines->layout, VK_SHADER_STAGE_FRAGMENT_BIT,
                           4, sizeof(fogIndices), fogIndices);
        if (frame->timestamps) {
            vkCmdResetQueryPool(setup, frame->timestamps, 0, 2);
            vkCmdWriteTimestamp(setup, VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT, frame->timestamps, 0);
        }
        if (frame->zones) {
            vkCmdResetQueryPool(setup, frame->zones, 0, FrameResources::ZONE_CAPACITY);
            vkCmdWriteTimestamp(main, VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT, frame->zones, 0);
            frame->zoneCount = 1;
            zoneKind = prof::ZONE_OTHER;
        }
        recording = true;
        serial++;
        fixedSetsBound = true;
        boundPipeline = VK_NULL_HANDLE;
        recordIndex = -1;
        boundSets[0] = boundSets[1] = 0;
        boundVertexBuffers[0] = boundVertexBuffers[1] = VK_NULL_HANDLE;
        boundIndexBuffer = VK_NULL_HANDLE;
        boundIndexOffset = ~0ull;
        batchCount = 0;
        batchSource = nullptr;
        state.dirty = RenderState::ALL;
        Context &context = *contextValue;
        vkCmdBindDescriptorSets(main, VK_PIPELINE_BIND_POINT_GRAPHICS, context.pipelines->layout, 0, 1, &frameSet, 0,
                                nullptr);
        if (context.textures->bindless()) {
            VkDescriptorSet set = static_cast<BindlessTextureTable *>(context.textures.get())->set;
            vkCmdBindDescriptorSets(main, VK_PIPELINE_BIND_POINT_GRAPHICS, context.pipelines->layout, 1, 1, &set, 0,
                                    nullptr);
        }
    }

    void Renderer::submit(const SubmitSync &submitted) {
        prof::Scope timed(prof::SUBMIT);
        submissions++;
        endPass();
        if (externalPass && std::getenv("ASTATINE_PASS_DEBUG"))
            log::warn("submit %llu (%s) with a shader pack pass open, resume %s", (unsigned long long) submissions, submitWhy, externalResume ? "set" : "missing");
        if (externalPass && externalResume) vkCmdEndRenderPass(main); // luka: suspended, see flush()
        finishSetup();
        SubmitSync sync = submitted;
        if (frame->transferRecording) {
            check(vkEndCommandBuffer(frame->transfer), "vkEndCommandBuffer");
            VkSubmitInfo transferInfo{VK_STRUCTURE_TYPE_SUBMIT_INFO};
            transferInfo.commandBufferCount = 1;
            transferInfo.pCommandBuffers = &frame->transfer;
            transferInfo.signalSemaphoreCount = 1;
            transferInfo.pSignalSemaphores = &frame->transferDone;
            check(vkQueueSubmit(contextValue->device->transferQueue, 1, &transferInfo, VK_NULL_HANDLE),
                  "vkQueueSubmit");
            frame->transferRecording = false;
            sync.wait(frame->transferDone, VK_PIPELINE_STAGE_VERTEX_INPUT_BIT);
        }
        if (frame->zones && frame->zoneCount < FrameResources::ZONE_CAPACITY) {
            vkCmdWriteTimestamp(main, VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT, frame->zones, frame->zoneCount);
            frame->zoneKinds[frame->zoneCount++] = static_cast<u8>(zoneKind);
            frame->zoned = true;
        }
        if (frame->timestamps) {
            vkCmdWriteTimestamp(main, VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT, frame->timestamps, 1);
            frame->timed = true;
        }
        check(vkEndCommandBuffer(setup), "vkEndCommandBuffer");
        check(vkEndCommandBuffer(main), "vkEndCommandBuffer");
        VkCommandBuffer buffers[2] = {setup, main};
        VkSubmitInfo info{VK_STRUCTURE_TYPE_SUBMIT_INFO};
        info.commandBufferCount = 2;
        info.pCommandBuffers = buffers;
        info.waitSemaphoreCount = sync.waitCount;
        info.pWaitSemaphores = sync.waits;
        info.pWaitDstStageMask = sync.waitStages;
        info.signalSemaphoreCount = sync.signalCount;
        info.pSignalSemaphores = sync.signals;
        VkTimelineSemaphoreSubmitInfoKHR timeline{.sType = VK_STRUCTURE_TYPE_TIMELINE_SEMAPHORE_SUBMIT_INFO_KHR};
        if (sync.timeline) {
            timeline.waitSemaphoreValueCount = sync.waitCount;
            timeline.pWaitSemaphoreValues = sync.waitValues;
            timeline.signalSemaphoreValueCount = sync.signalCount;
            timeline.pSignalSemaphoreValues = sync.signalValues;
            info.pNext = &timeline;
        }
        check(vkQueueSubmit(contextValue->device->queue, 1, &info, frame->fence), "vkQueueSubmit");
        if (prof::enabled) frame->submitNanos = prof::now();
        recording = false;
    }

    void Renderer::finishSetup() {
        if (visibilityPending) {
            VkMemoryBarrier barrier{.sType = VK_STRUCTURE_TYPE_MEMORY_BARRIER};
            barrier.srcAccessMask = VK_ACCESS_SHADER_WRITE_BIT;
            barrier.dstAccessMask = VK_ACCESS_INDIRECT_COMMAND_READ_BIT;
            vkCmdPipelineBarrier(setup, VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT, VK_PIPELINE_STAGE_DRAW_INDIRECT_BIT,
                                 0, 1, &barrier, 0, nullptr, 0, nullptr);
            visibilityPending = false;
        }
        for (Texture *texture: pendingTextures) {
            GpuImage *image = texture->image;
            if (!image) continue;
            imageBarrier(setup, image->handle, VK_IMAGE_ASPECT_COLOR_BIT, image->levels, texture->layout,
                         VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
            texture->layout = VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
        }
        pendingTextures.clear();
        for (GpuImage *image: pendingDepth) {
            imageBarrier(setup, image->handle, image->aspect, 1, VK_IMAGE_LAYOUT_UNDEFINED,
                         VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL);
        }
        pendingDepth.clear();
        if (setupTransfers) {
            VkMemoryBarrier barrier{.sType = VK_STRUCTURE_TYPE_MEMORY_BARRIER};
            barrier.srcAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT;
            barrier.dstAccessMask = VK_ACCESS_VERTEX_ATTRIBUTE_READ_BIT | VK_ACCESS_INDEX_READ_BIT;
            vkCmdPipelineBarrier(setup, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_VERTEX_INPUT_BIT, 0, 1,
                                 &barrier, 0, nullptr, 0, nullptr);
            setupTransfers = false;
        }
    }

    void Renderer::reserve(u64 bytes, u64 sectionBytes) {
        ensureRecording();
        u64 room = bytes + 64ull * INDIRECT_STRIDE * 4 + 64;
        if (stream->remaining(16) < room || records->remaining(sizeof(DrawRecord)) < sizeof(DrawRecord) * 2 ||
            sections->remaining(sizeof(SectionDraw)) < sectionBytes ||
            environments->remaining(sizeof(EnvironmentBlock)) < sizeof(EnvironmentBlock) * (2 + programBlocks())) {
            submitWhy = stream->remaining(16) < room ? "flush:rings-full(stream)" : records->remaining(sizeof(DrawRecord)) < sizeof(DrawRecord) * 2 ? "flush:rings-full(records)" : sections->remaining(sizeof(SectionDraw)) < sectionBytes ? "flush:rings-full(sections)" : "flush:rings-full(environments)"; flush();
        }
    }

    bool Renderer::prepare(u64 bytes, u64 sectionBytes) {
        reserve(bytes, sectionBytes);
        flushBatch();
        return beginPass();
    }

    u8 *Renderer::stage(u64 bytes, VkBuffer &buffer, u64 &offset) {
        ensureRecording();
        if (bytes <= STREAM_SIZE / 2) {
            if (stream->remaining(16) < bytes) { submitWhy = "flush:stream-full"; flush(); }
            offset = stream->allocate(bytes, 16);
            buffer = stream->handle();
            stagingBuffer = buffer;
            stagingOffset = offset;
            return stream->address(offset);
        }
        Context &context = *contextValue;
        auto *temporary = new GpuBuffer(*context.device, *context.allocator, bytes, VK_BUFFER_USAGE_TRANSFER_SRC_BIT,
                                        VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT);
        defer([temporary] { delete temporary; });
        buffer = temporary->handle;
        offset = 0;
        stagingBuffer = buffer;
        stagingOffset = 0;
        return temporary->mapped();
    }

    bool Renderer::beginPass() {
        if (passActive || externalPass) return true;
        VkFramebuffer framebuffer = target->framebuffer();
        if (!framebuffer) {
            pendingClear = 0;
            return false;
        }
        VkAttachmentLoadOp colorLoad = (pendingClear & CLEAR_COLOR) ? VK_ATTACHMENT_LOAD_OP_CLEAR : target->loadOp();
        VkAttachmentLoadOp depthLoad = (pendingClear & CLEAR_DEPTH) ? VK_ATTACHMENT_LOAD_OP_CLEAR : target->depthLoadOp();
        VkClearValue clearValues[18]{};
        std::memcpy(clearValues[0].color.float32, clearColorValue, sizeof(clearColorValue));
        u32 depthIndex = std::min(target->depthAttachmentIndex(), 17u);
        clearValues[depthIndex].depthStencil = {clearDepthValue, 0};
        VkRenderPassBeginInfo info{.sType = VK_STRUCTURE_TYPE_RENDER_PASS_BEGIN_INFO};
        info.renderPass = target->renderPass(colorLoad, depthLoad);
        info.framebuffer = framebuffer;
        info.renderArea.extent = {.width = target->width(), .height = target->height()};
        info.clearValueCount = depthIndex + 1;
        info.pClearValues = clearValues;
        vkCmdBeginRenderPass(main, &info, VK_SUBPASS_CONTENTS_INLINE);
        target->passStarted();
        pendingClear = 0;
        passActive = true;
        VkRect2D scissor{.offset = {.x = 0, .y = 0}, .extent = {.width = target->width(), .height = target->height()}};
        vkCmdSetScissor(main, 0, 1, &scissor);
        state.dirty |= RenderState::VIEWPORT;
        return true;
    }

    void Renderer::endPass() {
        if (externalPass) {
            flushBatch();
            return;
        }
        if (!passActive && pendingClear != 0) beginPass();
        if (!passActive) return;
        flushBatch();
        vkCmdEndRenderPass(main);
        passActive = false;
    }

    void Renderer::clearAttachments(u32 attachments) const {
        VkClearAttachment clears[2]{};
        u32 count = 0;
        if (attachments & CLEAR_COLOR) {
            clears[count].aspectMask = VK_IMAGE_ASPECT_COLOR_BIT;
            clears[count].colorAttachment = 0;
            std::memcpy(clears[count].clearValue.color.float32, clearColorValue, sizeof(clearColorValue));
            count++;
        }
        if (attachments & CLEAR_DEPTH) {
            clears[count].aspectMask = VK_IMAGE_ASPECT_DEPTH_BIT;
            clears[count].clearValue.depthStencil = {.depth = clearDepthValue, .stencil = 0};
            count++;
        }
        VkClearRect rect{
            .rect = {.offset = {.x = 0, .y = 0}, .extent = {.width = target->width(), .height = target->height()}},
            .baseArrayLayer = 0, .layerCount = 1
        };
        vkCmdClearAttachments(main, count, clears, 1, &rect);
    }

    void Renderer::clearMasked() {
        const VertexLayout &layout = layouts.position();
        if (!prepare(48)) return;
        u64 positions = stream->allocate(48, 16);
        constexpr float corners[12] = {-1, -1, 0, 1, -1, 0, -1, 1, 0, 1, 1, 0};
        std::memcpy(stream->address(positions), corners, sizeof(corners));
        EnvironmentBlock *block;
        i32 environment = allocateEnvironment(block);
        std::memset(block, 0, sizeof(EnvironmentBlock));
        constexpr float identity[16] = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0.5f, 0, 0, 0, 0.5f, 1};
        std::memcpy(block->projection, identity, sizeof(identity));
        u64 recordOffset = records->allocate(sizeof(DrawRecord), sizeof(DrawRecord));
        auto *drawRecord = reinterpret_cast<DrawRecord *>(records->address(recordOffset));
        std::memset(drawRecord, 0, sizeof(DrawRecord));
        mat4::identity(drawRecord->modelView);
        std::memcpy(drawRecord->color, clearColorValue, sizeof(clearColorValue));
        drawRecord->textures[3] = environment;
        u64 pipelineKey = key::draw(
            (static_cast<u64>(VK_COMPARE_OP_ALWAYS) << key::COMPARE_SHIFT) | (
                static_cast<u64>(state.colorMaskValue) << key::COLOR_MASK_SHIFT),
            VK_PRIMITIVE_TOPOLOGY_TRIANGLE_STRIP, target->pass.id, layout.id);
        resolveTextures();
        bindPipeline(contextValue->pipelines->get(pipelineKey, layout, target->pass));
        VkViewport viewport{0, 0, static_cast<float>(target->width()), static_cast<float>(target->height()), 0, 1};
        vkCmdSetViewport(main, 0, 1, &viewport);
        setVertexBuffers(stream->handle(), positions, VK_NULL_HANDLE, 0);
        vkCmdDraw(main, 4, 1, 0, static_cast<u32>(recordOffset / sizeof(DrawRecord)));
        state.dirty |= RenderState::VIEWPORT | RenderState::LINE_WIDTH |
                RenderState::DEPTH_BIAS;
    }

    u64 Renderer::writeIndices(u64 bytes) const {
        if (bytes == 0) return 0;
        u64 offset = stream->allocate(bytes, 4);
        plan.generate(reinterpret_cast<u32 *>(stream->address(offset)));
        return offset;
    }

    void Renderer::useFixedSets() {
        if (!fixedSetsBound) bindFixedSets();
    }

    void Renderer::bindFixedSets() {
        Context &context = *contextValue;
        flushBatch();
        vkCmdBindDescriptorSets(main, VK_PIPELINE_BIND_POINT_GRAPHICS, context.pipelines->layout, 0, 1, &frameSet, 0,
                                nullptr);
        if (context.textures->bindless()) {
            VkDescriptorSet set = static_cast<BindlessTextureTable *>(context.textures.get())->set;
            vkCmdBindDescriptorSets(main, VK_PIPELINE_BIND_POINT_GRAPHICS, context.pipelines->layout, 1, 1, &set, 0,
                                    nullptr);
        }
        boundSets[0] = boundSets[1] = 0;
        fixedSetsBound = true;
    }

    void Renderer::forgetBindings() {
        fogSerial = ~0ull;
        boundPipeline = VK_NULL_HANDLE;
        boundVertexBuffers[0] = boundVertexBuffers[1] = VK_NULL_HANDLE;
        boundIndexBuffer = VK_NULL_HANDLE;
        boundIndexOffset = ~0ull;
        fixedSetsBound = false;
        state.dirty |= RenderState::VIEWPORT | RenderState::LINE_WIDTH | RenderState::DEPTH_BIAS;
    }

    bool Renderer::bindState(const VertexLayout &layout, u32 topology) {
        Context &context = *contextValue;
        if (state.dirty & RenderState::TEXTURES) resolveTextures();
        if (state.dirty & RenderState::ENVIRONMENT) {
            EnvironmentBlock *block;
            currentEnvironment = allocateEnvironment(block, programBlocks());
            writeEnvironment(block, !externalPass && target->pass.flipY());
            writeProgramData(block, !externalPass && target->pass.flipY());
            recordIndex = -1;
            state.dirty &= ~RenderState::ENVIRONMENT;
        }
        if (externalPass) {
            flushBatch();
            return true;
        }
        u64 pipelineKey = key::draw(state.pipelineState(), topology, target->pass.id, layout.id);
        if (layout.terrain) {
            // terrain ignores custom programs; their bits carry the greedy flag instead (key::TERRAIN_GREEDY)
            pipelineKey &= ~(((1ull << key::CUSTOM_PROGRAM_BITS) - 1) << key::CUSTOM_PROGRAM_SHIFT);
            if (terrainGreedy) pipelineKey |= key::TERRAIN_GREEDY;
        }
        // Fogged single-texture draws share their sampler and environment
        // across adjacent cloud cells. Never change push state mid-batch.
        if (!layout.terrain && context.device->bindless && state.fogEnabled &&
            !state.programKind && !state.customProgramValue && !state.overlayEnabled &&
            !key::has(pipelineKey, key::LOGIC_OP) && glintPhase < 0.0f &&
            (textureFlags & (ff::TEXTURE0 | ff::TEXTURE1)) == ff::TEXTURE0) {
            pipelineKey |= key::FOG_TEXTURE;
            const i32 sampler = static_cast<i32>(textureHandles[0]);
            if (fogSerial != serial || fogIndices[0] != currentEnvironment || fogIndices[1] != sampler) {
                flushBatch();
                fogSerial = serial;
                fogIndices[0] = currentEnvironment;
                fogIndices[1] = sampler;
                vkCmdPushConstants(main, context.pipelines->layout, VK_SHADER_STAGE_FRAGMENT_BIT,
                                   4, sizeof(fogIndices), fogIndices);
            }
        }
        bindPipeline(context.pipelines->get(pipelineKey, layout, target->pass));
        useFixedSets();
        if (state.dirty & RenderState::VIEWPORT) {
            flushBatch();
            VkViewport viewport = currentViewport();
            vkCmdSetViewport(main, 0, 1, &viewport);
            VkRect2D scissor = currentScissor();
            vkCmdSetScissor(main, 0, 1, &scissor);
        }
        if (state.dirty & RenderState::LINE_WIDTH) {
            flushBatch();
            Device &device = *context.device;
            vkCmdSetLineWidth(main, device.wideLines ? clamp(state.lineWidthValue, 1.0f, device.lineWidthMax) : 1.0f);
        }
        if (state.dirty & RenderState::DEPTH_BIAS) {
            flushBatch();
            vkCmdSetDepthBias(main, state.offsetUnits, 0.0f, state.offsetFactor);
        }
        state.dirty &= ~(RenderState::VIEWPORT | RenderState::LINE_WIDTH | RenderState::DEPTH_BIAS |
                         RenderState::PIPELINE);
        return true;
    }

    void Renderer::resolveTextures() {
        Context &context = *contextValue;
        u32 flags = 0;
        // luka: a mod's GLSL program samples what is bound to a unit whether or not GL_TEXTURE_2D is enabled there
        bool custom = state.customProgramValue != 0 && context.textures->bindless();
        int units = custom ? 6 : 2;
        for (int unit = 0; unit < units; unit++) {
            if (Texture *texture = state.boundTexture(unit);
                texture && (custom || state.textureEnabled(unit)) && texture->complete()) {
                texture->usedSerial = serial;
                if (unit < 2) flags |= (1u << unit) | (texture->clampFlags() << (2 + unit * 2));
                textureHandles[unit] = texture->handle();
            } else {
                textureHandles[unit] = fallback->handle();
            }
        }
        textureFlags = flags;
        recordIndex = -1;
        state.dirty &= ~RenderState::TEXTURES;
        if (!context.textures->bindless() && (boundSets[0] != textureHandles[0] || boundSets[1] != textureHandles[1])) {
            flushBatch();
            boundSets[0] = textureHandles[0];
            boundSets[1] = textureHandles[1];
            VkDescriptorSet sets[2] = {
                reinterpret_cast<VkDescriptorSet>(textureHandles[0]),
                reinterpret_cast<VkDescriptorSet>(textureHandles[1])
            };
            vkCmdBindDescriptorSets(main, VK_PIPELINE_BIND_POINT_GRAPHICS, context.pipelines->layout, 1, 2, sets, 0,
                                    nullptr);
        }
    }

    u32 Renderer::record(DrawRecord *staged) {
        i32 blend[4] = {0, 0, 0, 0};
        if (state.blending() && externalPass) state.blendFactors(blend);
        bool fogOff = irisFogOff && externalPass;
        i32 stage = externalPass ? irisRenderStage : 0;
        bool blendChanged = std::memcmp(blend, recordBlend, sizeof(blend)) != 0 || fogOff != recordFogOff || stage != recordStage;
        if (!staged && recordIndex >= 0 && !blendChanged && !(state.dirty & RenderState::TRANSFORM)) return static_cast<u32>(recordIndex);
        std::memcpy(recordBlend, blend, sizeof(blend));
        recordFogOff = fogOff;
        recordStage = stage;
        u64 offset = records->allocate(sizeof(DrawRecord), sizeof(DrawRecord));
        bool bindless = contextValue->textures->bindless();
        writeRecord(staged ? staged : reinterpret_cast<DrawRecord *>(records->address(offset)), textureFlags | (fogOff ? FOG_OFF_FLAG : 0u),
                    bindless ? static_cast<i32>(textureHandles[0]) : 0,
                    bindless ? static_cast<i32>(textureHandles[1]) : 0);
        const u32 slot = static_cast<u32>(offset / sizeof(DrawRecord));
        // Staged records may move at emission and cannot be reused by uncaptured draws.
        recordIndex = staged ? -1 : static_cast<i64>(slot);
        state.dirty &= ~RenderState::TRANSFORM;
        return slot;
    }

    i32 Renderer::allocateEnvironment(EnvironmentBlock *&block, u32 extraBlocks) {
        u64 offset = environments->allocate(sizeof(EnvironmentBlock) * (1 + extraBlocks), sizeof(EnvironmentBlock));
        block = reinterpret_cast<EnvironmentBlock *>(environments->address(offset));
        return static_cast<i32>(offset / sizeof(EnvironmentBlock));
    }

    void Renderer::bindPipeline(VkPipeline pipeline) {
        if (pipeline == boundPipeline) return;
        flushBatch();
        vkCmdBindPipeline(main, VK_PIPELINE_BIND_POINT_GRAPHICS, pipeline);
        boundPipeline = pipeline;
    }

    void Renderer::bindMesh(const GeometryPool *pool) {
        if (pool->positions) {
            setVertexBuffers(pool->positions->handle, 0, pool->attributes ? pool->attributes->handle : VK_NULL_HANDLE,
                             0);
        } else {
            setVertexBuffers(pool->attributes->handle, 0, VK_NULL_HANDLE, 0);
        }
    }

    void Renderer::setVertexBuffers(VkBuffer first, u64 firstOffset, VkBuffer second, u64 secondOffset) {
        u32 count = second ? 2 : 1;
        if (boundVertexBuffers[0] == first && boundVertexOffsets[0] == firstOffset &&
            (count == 1 || (boundVertexBuffers[1] == second && boundVertexOffsets[1] == secondOffset))) {
            return;
        }
        flushBatch();
        VkBuffer buffers[2] = {first, second};
        VkDeviceSize offsets[2] = {firstOffset, secondOffset};
        vkCmdBindVertexBuffers(main, 0, count, buffers, offsets);
        boundVertexBuffers[0] = first;
        boundVertexOffsets[0] = firstOffset;
        boundVertexBuffers[1] = second;
        boundVertexOffsets[1] = secondOffset;
    }

    void Renderer::bindIndices(VkBuffer buffer, u64 offset) {
        if (boundIndexBuffer == buffer && boundIndexOffset == offset) return;
        vkCmdBindIndexBuffer(main, buffer, offset, VK_INDEX_TYPE_UINT32);
        boundIndexBuffer = buffer;
        boundIndexOffset = offset;
    }

    void Renderer::bindQuadIndices(bool flat) {
        bindIndices(quadIndices->handle, flat ? u64(MAX_QUADS) * 6 * 4 : 0);
    }

    void Renderer::issue(u32 drawRecord, u32 firstVertex, VkBuffer indexBuffer, u64 indexOffset) {
        switch (plan.indexing) {
            case PrimitivePlan::DIRECT:
                vkCmdDraw(main, plan.vertexCount, 1, firstVertex, drawRecord);
                break;
            case PrimitivePlan::GENERATED:
                bindIndices(indexBuffer, indexOffset);
                vkCmdDrawIndexed(main, plan.indexCount, 1, 0, static_cast<i32>(firstVertex), drawRecord);
                break;
            default: {
                bindQuadIndices(state.flatShading);
                u32 quads = plan.vertexCount / 4;
                for (u32 quad = 0; quad < quads;) {
                    u32 run = std::min(MAX_QUADS, quads - quad);
                    vkCmdDrawIndexed(main, run * 6, 1, 0, static_cast<i32>(firstVertex + quad * 4), drawRecord);
                    quad += run;
                }
                break;
            }
        }
    }

    void Renderer::beginCapture() {
        ensureRecording();
        flushBatch();
        capturing = !externalPass && contextValue->textures->bindless();
    }

    void Renderer::endCapture() {
        if (!capturing) return;
        flushBatch();
        capturing = false;
    }

    Renderer::DynamicState Renderer::currentDynamicState() const {
        DynamicState dynamic{};
        dynamic.viewport = currentViewport();
        dynamic.scissor = currentScissor();
        Device &device = *contextValue->device;
        dynamic.lineWidth = device.wideLines ? clamp(state.lineWidthValue, 1.0f, device.lineWidthMax) : 1.0f;
        dynamic.biasUnits = state.offsetUnits;
        dynamic.biasFactor = state.offsetFactor;
        return dynamic;
    }

    void Renderer::capture(const VertexLayout &layout, u32 topology, VkBuffer first, u64 firstOffset, VkBuffer second,
                           u64 secondOffset, u32 firstVertex, u32 vertices, bool flat, float radius) {
        Context &context = *contextValue;
        if (state.dirty & RenderState::TEXTURES) resolveTextures();
        if (state.dirty & RenderState::ENVIRONMENT) {
            EnvironmentBlock *block;
            currentEnvironment = allocateEnvironment(block, programBlocks());
            writeEnvironment(block, target->pass.flipY());
            writeProgramData(block, target->pass.flipY());
            recordIndex = -1;
            state.dirty &= ~RenderState::ENVIRONMENT;
        }
        u64 pipelineState = state.pipelineState();
        // Captured instances can have different textures. Keep both indices
        // nonuniform and only specialize the shared texture-unit configuration.
        if (context.device->bindless && !layout.terrain && !state.overlayEnabled &&
            !state.programKind && !state.customProgramValue && glintPhase < 0.0f &&
            !key::has(pipelineState, key::LOGIC_OP) &&
            (textureFlags & 3u) == (ff::TEXTURE0 | ff::TEXTURE1))
            pipelineState |= key::LIGHTMAPPED_MESH;
        VkPipeline pipeline = context.pipelines->get(key::draw(pipelineState, topology, target->pass.id, layout.id), layout,
                                                     target->pass);
        constexpr u32 DYNAMIC = RenderState::VIEWPORT | RenderState::LINE_WIDTH | RenderState::DEPTH_BIAS;
        if (dynamicStates.empty() || (state.dirty & DYNAMIC)) {
            DynamicState dynamic = currentDynamicState();
            if (dynamicStates.empty() || std::memcmp(&dynamicStates.back(), &dynamic, sizeof(DynamicState)) != 0) {
                dynamicStates.push_back(dynamic);
            }
        }
        state.dirty &= ~(DYNAMIC | RenderState::PIPELINE);
        u32 compare = static_cast<u32>(pipelineState >> key::COMPARE_SHIFT) & 7;
        bool ordered = guiItems || (pipelineState & (key::BLEND | key::LOGIC_OP)) != 0 ||
                       (pipelineState & key::DEPTH_TEST) == 0 || (pipelineState & key::DEPTH_WRITE) == 0 ||
                       compare == static_cast<u32>(0x0202 - gl::NEVER);
        u32 dynamicIndex = static_cast<u32>(dynamicStates.size() - 1);
        u32 quads = vertices / 4;
        if (!quads) return;
        // A persistent mesh can recur across many entities, including animated block entities.
        // Reserve the ring slot now so normal frame capacity checks still apply.
        u32 instance = ~0u;
        u32 drawRecord;
        if (!ordered && first != stream->handle() && quads <= MAX_QUADS && !state.customProgramValue) {
            instance = static_cast<u32>(instances.size());
            MeshInstance &item = instances.emplace_back();
            item.slot = record(&item.data);
            drawRecord = item.slot;
        } else {
            drawRecord = record();
        }
        for (u32 quad = 0; quad < quads;) {
            u32 run = std::min(MAX_QUADS, quads - quad);
            packets.push_back({
                pipeline, {first, second}, {firstOffset, second ? secondOffset : 0}, run * 6, firstVertex + quad * 4,
                drawRecord, dynamicIndex, flat, ordered, instance, instance == ~0u || weighted ? 0.f : radius
            });
            quad += run;
        }
    }

    void Renderer::emitPackets() {
        emitting = true;
        submitBatch();
        u32 count = static_cast<u32>(packets.size());
        packetOrder.resize(count);
        u32 sortable = 0, tail = count;
        if (guiItems) {
            for (u32 i = 0; i < count; ++i) packetOrder[i] = i;
        } else {
            for (u32 i = 0; i < count; i++) {
                if (packets[i].ordered) packetOrder[--tail] = i;
                else packetOrder[sortable++] = i;
            }
            std::reverse(packetOrder.begin() + sortable, packetOrder.end());
        }
        auto split = packetOrder.begin() + sortable;
        auto less = [this](u32 left, u32 right) {
            const Packet &a = packets[left];
            const Packet &b = packets[right];
            auto handle = [](auto value) { return reinterpret_cast<std::uintptr_t>(value); };
            if (a.pipeline != b.pipeline) return handle(a.pipeline) < handle(b.pipeline);
            if (a.dynamic != b.dynamic) return a.dynamic < b.dynamic;
            if (a.buffers[0] != b.buffers[0]) return handle(a.buffers[0]) < handle(b.buffers[0]);
            if (a.offsets[0] != b.offsets[0]) return a.offsets[0] < b.offsets[0];
            if (a.buffers[1] != b.buffers[1]) return handle(a.buffers[1]) < handle(b.buffers[1]);
            if (a.offsets[1] != b.offsets[1]) return a.offsets[1] < b.offsets[1];
            if (a.flat != b.flat) return a.flat < b.flat;
            if ((a.instance == ~0u) != (b.instance == ~0u)) return a.instance != ~0u;
            if (a.instance != ~0u) {
                if (a.vertexOffset != b.vertexOffset) return a.vertexOffset < b.vertexOffset;
                if (a.indexCount != b.indexCount) return a.indexCount < b.indexCount;
            }
            return left < right;
        };
        if (!std::is_sorted(packetOrder.begin(), split, less)) std::sort(packetOrder.begin(), split, less);
        u32 boundDynamic = ~0u;
        u32 nextInstance = 0;
        for (u32 index: packetOrder) {
            const Packet &packet = packets[index];
            if (packet.pipeline != boundPipeline) {
                submitBatch();
                vkCmdBindPipeline(main, VK_PIPELINE_BIND_POINT_GRAPHICS, packet.pipeline);
                boundPipeline = packet.pipeline;
                useFixedSets();
            }
            if (packet.dynamic != boundDynamic) {
                submitBatch();
                const DynamicState &dynamic = dynamicStates[packet.dynamic];
                vkCmdSetViewport(main, 0, 1, &dynamic.viewport);
                vkCmdSetScissor(main, 0, 1, &dynamic.scissor);
                vkCmdSetLineWidth(main, dynamic.lineWidth);
                vkCmdSetDepthBias(main, dynamic.biasUnits, 0.0f, dynamic.biasFactor);
                boundDynamic = packet.dynamic;
            }
            u32 bufferCount = packet.buffers[1] ? 2 : 1;
            if (boundVertexBuffers[0] != packet.buffers[0] || boundVertexOffsets[0] != packet.offsets[0] ||
                (bufferCount == 2 && (boundVertexBuffers[1] != packet.buffers[1] ||
                                      boundVertexOffsets[1] != packet.offsets[1]))) {
                submitBatch();
                VkDeviceSize offsets[2] = {packet.offsets[0], packet.offsets[1]};
                vkCmdBindVertexBuffers(main, 0, bufferCount, packet.buffers, offsets);
                boundVertexBuffers[0] = packet.buffers[0];
                boundVertexOffsets[0] = packet.offsets[0];
                boundVertexBuffers[1] = packet.buffers[1];
                boundVertexOffsets[1] = packet.offsets[1];
            }
            if (batchCount > 0 && batchFlat != packet.flat) submitBatch();
            if (batchCount == BATCH_SIZE) submitBatch();
            batchFlat = packet.flat;
            u32 slot = packet.record;
            if (packet.instance != ~0u) {
                // Sequential writes only. Never read back the GPU-visible ring.
                slot = instances[nextInstance++].slot;
                static bool traceShuffle = std::getenv("AETHER_PROBE") != nullptr;
                if (traceShuffle && slot != packet.record && batchCount &&
                    batchCommands[batchCount - 1].vertexOffset == static_cast<i32>(packet.vertexOffset) &&
                    batchCommands[batchCount - 1].indexCount == packet.indexCount &&
                    batchCommands[batchCount - 1].firstInstance + batchCommands[batchCount - 1].instanceCount == slot) {
                    log::info("Aether Vulkan regrouped mesh instances");
                    traceShuffle = false;
                }
                std::memcpy(records->address(u64(slot) * sizeof(DrawRecord)),
                            &instances[packet.instance].data, sizeof(DrawRecord));
            }
            appendQuads(packet.indexCount, packet.vertexOffset, slot, packet.radius);
        }
        submitBatch();
        packets.clear();
        instances.clear();
        dynamicStates.clear();
        batchSource = nullptr;
        state.dirty |= RenderState::VIEWPORT | RenderState::LINE_WIDTH | RenderState::DEPTH_BIAS;
        emitting = false;
    }

    void Renderer::flushBatch() {
        if (!packets.empty() && !emitting) emitPackets();
        submitBatch();
    }

    void Renderer::appendQuads(u32 indices, u32 vertex, u32 record, float radius) {
        // Callers flush on state changes. Merge instances or adjacent geometry, never both.
        if (batchCount) {
            auto &last = batchCommands[batchCount - 1];
            // fixed_function.vert reads draws[gl_InstanceIndex]. Adjacent records
            // can reuse one mesh without reordering transparent geometry.
            if (last.vertexOffset == static_cast<i32>(vertex) && last.indexCount == indices &&
                last.firstInstance + last.instanceCount == record) {
                static bool report = std::getenv("AETHER_PROBE") != nullptr;
                if (report) {
                    log::info("Aether Vulkan shared mesh instancing active");
                    report = false;
                }
                if (batchRadii[batchCount - 1] != radius) batchRadii[batchCount - 1] = 0;
                ++last.instanceCount;
                return;
            }
            if (last.instanceCount == 1 && last.firstInstance == record && last.indexCount + indices <= MAX_QUADS * 6 &&
                static_cast<u32>(last.vertexOffset) + last.indexCount / 6 * 4 == vertex) {
                batchRadii[batchCount - 1] = 0;
                last.indexCount += indices;
                return;
            }
        }
        batchRadii[batchCount] = radius;
        batchCommands[batchCount++] = {indices, 1, 0, static_cast<i32>(vertex), record};
    }

    void Renderer::createVisibility() {
        Context &context = *contextValue;
        Device &device = *context.device;
        if (!device.computeQueue || !device.multiDrawIndirect || !device.bindless) return;
        VkPushConstantRange range{VK_SHADER_STAGE_COMPUTE_BIT, 0, 32};
        VkPipelineLayoutCreateInfo layout{.sType = VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO};
        layout.setLayoutCount = 1;
        layout.pSetLayouts = &context.pipelines->frameSetLayout;
        layout.pushConstantRangeCount = 1;
        layout.pPushConstantRanges = &range;
        if (vkCreatePipelineLayout(device.handle, &layout, nullptr, &visibilityLayout) != VK_SUCCESS) return;
        VkComputePipelineCreateInfo info{.sType = VK_STRUCTURE_TYPE_COMPUTE_PIPELINE_CREATE_INFO};
        info.stage.sType = VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO;
        info.stage.stage = VK_SHADER_STAGE_COMPUTE_BIT;
        info.stage.module = context.shaders->visibility();
        info.stage.pName = "main";
        info.layout = visibilityLayout;
        if (vkCreateComputePipelines(device.handle, VK_NULL_HANDLE, 1, &info, nullptr, &visibilityPipeline) != VK_SUCCESS)
            log::warn("Visibility pipeline unavailable, retaining CPU draw submission");
        if (device.drawIndirectCount && vkCmdDrawIndexedIndirectCount && device.maxDrawIndirectCount >= 256 &&
            !std::getenv("ASTATINE_CPU_TERRAIN")) {
            info.stage.module = context.shaders->terrainSubmit();
            if (vkCreateComputePipelines(device.handle, VK_NULL_HANDLE, 1, &info, nullptr, &terrainPipeline) != VK_SUCCESS)
                log::warn("Terrain compute unavailable, retaining CPU draw submission");
        }
    }

    void Renderer::submitTerrain(u32 input, u32 output, u32 counts, u32 count, u32 table, bool translucent, bool facing) {
        // All offsets here are in words. Each independent workgroup compacts
        // up to 64 sections in source order, including the back-to-front pass.
        const u32 width = translucent ? 1u : 4u;
        const u32 params[] = {input, output, counts, count, table, width, u32(facing), 0};
        vkCmdBindPipeline(setup, VK_PIPELINE_BIND_POINT_COMPUTE, terrainPipeline);
        vkCmdBindDescriptorSets(setup, VK_PIPELINE_BIND_POINT_COMPUTE, visibilityLayout, 0, 1, &frameSet, 0, nullptr);
        vkCmdPushConstants(setup, visibilityLayout, VK_SHADER_STAGE_COMPUTE_BIT, 0, sizeof(params), params);
        vkCmdDispatch(setup, (count + 63) / 64, 1, 1);
        visibilityPending = true;
        for (u32 i = 0; i < count; i += 64) {
            vkCmdDrawIndexedIndirectCount(main, sections->handle(), u64(output + i * width * 5) * 4,
                sections->handle(), u64(counts + i / 64) * 4, std::min(64u, count - i) * width, 20);
        }
        static bool probeTerrain = std::getenv("AETHER_PROBE") != nullptr;
        static u32 largest[2]{};
        if (probeTerrain && count > largest[translucent]) {
            // Test only: inspect generated commands after the frame fence. Never
            // block a live frame or read GPU-visible memory during normal play.
            VkMemoryBarrier readback{.sType = VK_STRUCTURE_TYPE_MEMORY_BARRIER};
            readback.srcAccessMask = VK_ACCESS_SHADER_WRITE_BIT;
            readback.dstAccessMask = VK_ACCESS_HOST_READ_BIT;
            vkCmdPipelineBarrier(setup, VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT, VK_PIPELINE_STAGE_HOST_BIT,
                                 0, 1, &readback, 0, nullptr, 0, nullptr);
            defer([this, count, width, counts, output, table, translucent, input] {
                u32 total = 0, invalid = 0;
                const auto *sizes = reinterpret_cast<const u32 *>(sections->address(u64(counts) * 4));
                const auto *commands = reinterpret_cast<const VkDrawIndexedIndirectCommand *>(sections->address(u64(output) * 4));
                for (u32 i = 0; i < count; i += 64) {
                    const u32 n = sizes[i / 64];
                    if (n > std::min(64u, count - i) * width) { ++invalid; continue; }
                    total += n;
                    u32 next = i;
                    for (u32 j = 0; j < n; ++j) {
                        const auto &cmd = commands[i * width + j];
                        if (translucent) {
                            // Sorted slices must remain a subsequence even when
                            // the frustum drops a whole section.
                            const u32 limit = std::min(count, i + 64);
                            while (next < limit) {
                                const auto *src = reinterpret_cast<const u32 *>(sections->address(u64(input + next * 12) * 4));
                                if (src[1] == u32(cmd.vertexOffset) && src[2] == cmd.firstIndex && src[3] == cmd.indexCount)
                                    break;
                                ++next;
                            }
                            if (next == limit) ++invalid;
                            else ++next;
                        }
                        if (cmd.instanceCount != 1 || cmd.firstInstance != table || !cmd.indexCount ||
                            cmd.indexCount % 6 || (!translucent && (cmd.firstIndex || cmd.indexCount > MAX_QUADS * 6)))
                        {
                            if (invalid == 0) {
                                auto *src = reinterpret_cast<const u32 *>(sections->address(u64(input) * 4));
                                log::warn("GPU terrain bad command %u %u %u %d %u expected table %u src %u %u %u %u",
                                    cmd.indexCount, cmd.instanceCount, cmd.firstIndex, cmd.vertexOffset, cmd.firstInstance,
                                    table, src[0], src[1], src[2], src[3]);
                            }
                            ++invalid;
                        }
                    }
                }
                log::info("Aether GPU terrain %s: %u candidates, %u draws, %u invalid",
                          translucent ? "translucent" : "opaque", count, total, invalid);
            });
            largest[translucent] = count;
        }
    }

    bool Renderer::submitVisibility(u32 count) {
        // The setup command buffer runs before main. Only use immutable records
        // and a fresh slice of the per-frame storage ring for every dispatch.
        if (std::none_of(batchRadii, batchRadii + count, [](float radius) { return radius > 0; })) return false;
        struct Command { VkDrawIndexedIndirectCommand draw; float radius; };
        static_assert(sizeof(Command) == 24);
        const u64 offset = sections->allocate(count * sizeof(Command), 16);
        if (offset == FrameStream::FAILED) return false;
        auto *commands = reinterpret_cast<Command *>(sections->address(offset));
        for (u32 i = 0; i < count; ++i) commands[i] = {batchCommands[i], batchRadii[i]};
        u32 constants[] = {static_cast<u32>(offset / 4), count};
        vkCmdBindPipeline(setup, VK_PIPELINE_BIND_POINT_COMPUTE, visibilityPipeline);
        vkCmdBindDescriptorSets(setup, VK_PIPELINE_BIND_POINT_COMPUTE, visibilityLayout, 0, 1, &frameSet, 0, nullptr);
        vkCmdPushConstants(setup, visibilityLayout, VK_SHADER_STAGE_COMPUTE_BIT, 0, sizeof(constants), constants);
        vkCmdDispatch(setup, (count + 63) / 64, 1, 1);
        visibilityPending = true;
        for (u32 first = 0; first < count;) {
            u32 draws = std::min(count - first, contextValue->device->maxDrawIndirectCount);
            vkCmdDrawIndexedIndirect(main, sections->handle(), offset + first * sizeof(Command), draws, sizeof(Command));
            first += draws;
        }
        static bool report = std::getenv("AETHER_PROBE") != nullptr;
        if (report) { log::info("Aether Vulkan compute visibility dispatched"); report = false; }
        return true;
    }

    void Renderer::submitBatch() {
        u32 count = batchCount;
        if (count == 0) return;
        batchCount = 0;
        bindQuadIndices(batchFlat);
        Device &device = *contextValue->device;
        if (emitting && visibilityPipeline && count >= 4 && submitVisibility(count)) return;
        u64 offset = device.multiDrawIndirect && count > 1
                         ? stream->allocate(static_cast<u64>(count) * INDIRECT_STRIDE, 4)
                         : FrameStream::FAILED;
        if (offset == FrameStream::FAILED) {
            for (u32 i = 0; i < count; i++) {
                const auto &cmd = batchCommands[i];
                vkCmdDrawIndexed(main, cmd.indexCount, cmd.instanceCount, 0, cmd.vertexOffset, cmd.firstInstance);
            }
            return;
        }
        static_assert(sizeof(VkDrawIndexedIndirectCommand) == INDIRECT_STRIDE);
        std::memcpy(stream->address(offset), batchCommands, count * INDIRECT_STRIDE);
        for (u32 first = 0; first < count;) {
            u32 draws = std::min(count - first, device.maxDrawIndirectCount);
            vkCmdDrawIndexedIndirect(main, stream->handle(), offset + static_cast<u64>(first) * INDIRECT_STRIDE, draws,
                                     INDIRECT_STRIDE);
            first += draws;
        }
    }

    void Renderer::uploadQuadIndices() {
        u64 bytes = static_cast<u64>(MAX_QUADS) * 6 * 4;
        VkBuffer buffer;
        u64 offset;
        auto *indices = reinterpret_cast<u32 *>(stage(bytes * 2, buffer, offset));
        u32 *flat = indices + MAX_QUADS * 6;
        for (u32 quad = 0; quad < MAX_QUADS; quad++) {
            u32 base = quad * 4;
            u32 *smooth = indices + quad * 6;
            smooth[0] = base;
            smooth[1] = base + 1;
            smooth[2] = base + 2;
            smooth[3] = base;
            smooth[4] = base + 2;
            smooth[5] = base + 3;
            u32 *leading = flat + quad * 6;
            leading[0] = base + 3;
            leading[1] = base;
            leading[2] = base + 1;
            leading[3] = base + 3;
            leading[4] = base + 1;
            leading[5] = base + 2;
        }
        VkBufferCopy region{offset, 0, bytes * 2};
        vkCmdCopyBuffer(setup, buffer, quadIndices->handle, 1, &region);
        setupTransfers = true;
    }

    void Renderer::createFrameSet() {
        Context &context = *contextValue;
        VkDevice device = context.device->handle;
        VkDescriptorPoolSize sizes[1] = {
            {.type = VK_DESCRIPTOR_TYPE_STORAGE_BUFFER, .descriptorCount = 3}
        };
        VkDescriptorPoolCreateInfo poolInfo{.sType = VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO};
        poolInfo.maxSets = 1;
        poolInfo.poolSizeCount = 1;
        poolInfo.pPoolSizes = sizes;
        check(vkCreateDescriptorPool(device, &poolInfo, nullptr, &framePool), "vkCreateDescriptorPool");
        VkDescriptorSetAllocateInfo allocateInfo{.sType = VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO};
        allocateInfo.descriptorPool = framePool;
        allocateInfo.descriptorSetCount = 1;
        allocateInfo.pSetLayouts = &context.pipelines->frameSetLayout;
        check(vkAllocateDescriptorSets(device, &allocateInfo, &frameSet), "vkAllocateDescriptorSets");
        VkDescriptorBufferInfo environment{.buffer = environments->handle(), .offset = 0, .range = VK_WHOLE_SIZE};
        VkDescriptorBufferInfo draws{.buffer = records->handle(), .offset = 0, .range = VK_WHOLE_SIZE};
        VkDescriptorBufferInfo terrainSections{.buffer = sections->handle(), .offset = 0, .range = VK_WHOLE_SIZE};
        VkWriteDescriptorSet writes[3]{};
        for (u32 i = 0; i < 3; i++) {
            writes[i].sType = VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET;
            writes[i].dstSet = frameSet;
            writes[i].dstBinding = i;
            writes[i].descriptorCount = 1;
        }
        writes[0].descriptorType = VK_DESCRIPTOR_TYPE_STORAGE_BUFFER;
        writes[0].pBufferInfo = &environment;
        writes[1].descriptorType = VK_DESCRIPTOR_TYPE_STORAGE_BUFFER;
        writes[1].pBufferInfo = &draws;
        writes[2].descriptorType = VK_DESCRIPTOR_TYPE_STORAGE_BUFFER;
        writes[2].pBufferInfo = &terrainSections;
        vkUpdateDescriptorSets(device, 3, writes, 0, nullptr);
    }

    static VkAccessFlags access(VkImageLayout layout) {
        switch (layout) {
            case VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL: return VK_ACCESS_TRANSFER_WRITE_BIT;
            case VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL: return VK_ACCESS_TRANSFER_READ_BIT;
            case VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL: return VK_ACCESS_SHADER_READ_BIT;
            case VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL:
                return VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_READ_BIT | VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT;
            case VK_IMAGE_LAYOUT_GENERAL:
            case VK_IMAGE_LAYOUT_PRESENT_SRC_KHR: return VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT;
            default: return 0;
        }
    }

    static VkPipelineStageFlags pipelineStage(VkImageLayout layout) {
        switch (layout) {
            case VK_IMAGE_LAYOUT_UNDEFINED: return VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT;
            case VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL:
            case VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL: return VK_PIPELINE_STAGE_TRANSFER_BIT;
            case VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL: return VK_PIPELINE_STAGE_VERTEX_SHADER_BIT | VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT;
            case VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL:
                return VK_PIPELINE_STAGE_EARLY_FRAGMENT_TESTS_BIT | VK_PIPELINE_STAGE_LATE_FRAGMENT_TESTS_BIT;
            case VK_IMAGE_LAYOUT_GENERAL:
            case VK_IMAGE_LAYOUT_PRESENT_SRC_KHR: return VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
            default: return VK_PIPELINE_STAGE_ALL_COMMANDS_BIT;
        }
    }

    void Renderer::imageBarrier(VkCommandBuffer commands, VkImage image, VkImageAspectFlags aspect, u32 levels,
                                VkImageLayout oldLayout,
                                VkImageLayout newLayout) {
        VkImageMemoryBarrier barrier{.sType = VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER};
        barrier.srcAccessMask = access(oldLayout);
        barrier.dstAccessMask = access(newLayout);
        barrier.oldLayout = oldLayout;
        barrier.newLayout = newLayout;
        barrier.srcQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
        barrier.dstQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
        barrier.image = image;
        barrier.subresourceRange = {
            .aspectMask = aspect, .baseMipLevel = 0, .levelCount = levels, .baseArrayLayer = 0, .layerCount = VK_REMAINING_ARRAY_LAYERS
        };
        vkCmdPipelineBarrier(commands, pipelineStage(oldLayout), pipelineStage(newLayout), 0, 0, nullptr, 0, nullptr, 1,
                             &barrier);
    }

    static i32 colorMaterialMode(i32 mode) {
        switch (mode) {
            case gl::AMBIENT: return 1;
            case gl::DIFFUSE: return 2;
            case gl::EMISSION: return 3;
            case gl::SPECULAR: return 4;
            default: return 0;
        }
    }

    void Renderer::writeEnvironment(EnvironmentBlock *block, bool flipY) {
        float matrix[16];
        std::memcpy(matrix, state.projection.top(), 64);
        for (int column = 0; column < 4; column++) {
            float *c = matrix + column * 4;
            if (flipY) c[1] = -c[1];
            c[2] = 0.5f * (c[2] + c[3]);
        }
        std::memcpy(block->projection, matrix, 64);
        std::memcpy(block->textureMatrix0, state.texture(0).top(), 64);
        std::memcpy(block->textureMatrix1, state.texture(1).top(), 64);
        for (int light = 0; light < 2; light++) {
            std::memcpy(block->lightPosition[light], state.lightPositions + light * 4, 16);
            std::memcpy(block->lightDiffuse[light], state.lightDiffuse + light * 4, 16);
        }
        float ambient[4];
        std::memcpy(ambient, state.lightModelAmbientValue, 16);
        for (int light = 0; light < 8; light++) {
            if (!state.lights[light]) continue;
            for (int i = 0; i < 3; i++) ambient[i] += state.lightAmbient[light * 4 + i];
        }
        std::memcpy(block->sceneAmbient, ambient, 16);
        constexpr float materialAmbient[4] = {0.2f, 0.2f, 0.2f, 1.0f};
        constexpr float materialDiffuse[4] = {0.8f, 0.8f, 0.8f, 1.0f};
        constexpr float materialEmission[4] = {0.0f, 0.0f, 0.0f, 1.0f};
        std::memcpy(block->materialAmbient, materialAmbient, 16);
        std::memcpy(block->materialDiffuse, materialDiffuse, 16);
        std::memcpy(block->materialEmission, materialEmission, 16);
        std::memcpy(block->fogColor, state.fogColorValue, 16);
        float range = state.fogEndValue - state.fogStartValue;
        block->fogParams[0] = state.fogStartValue;
        block->fogParams[1] = state.fogEndValue;
        block->fogParams[2] = state.fogDensityValue;
        block->fogParams[3] = range != 0.0f ? 1.0f / range : 0.0f;
        std::memcpy(block->overlayColor, state.overlayColor, 16);
        i32 modes = 0;
        for (int coordinate = 0; coordinate < 4; coordinate++) {
            bool eye = state.texGenModes[coordinate] == gl::EYE_LINEAR;
            std::memcpy(block->texGenPlanes[coordinate], (eye ? state.eyePlanes : state.objectPlanes) + coordinate * 4,
                        16);
            if (eye) modes |= 1 << (coordinate * 2);
        }
        i32 flags = 0;
        if (state.lighting) flags |= ff::LIGHTING;
        for (int light = 0; light < 2; light++) if (state.lights[light]) flags |= ff::LIGHT0 << light;
        if (state.colorMaterialEnabled) flags |= ff::COLOR_MATERIAL;
        flags |= colorMaterialMode(state.colorMaterialMode) << ff::COLOR_MATERIAL_SHIFT;
        if (state.fogEnabled && !(externalPass && irisFogDisabled)) flags |= ff::FOG;
        if (state.fogRadialValue) flags |= ff::FOG_RADIAL;
        if (state.alphaTest) flags |= ff::ALPHA_TEST;
        if (state.overlayEnabled) flags |= ff::OVERLAY;
        if (state.normalizeEnabled) flags |= ff::NORMALIZE;
        for (int coordinate = 0; coordinate < 4; coordinate++)
            if (state.texGenEnabled[coordinate])
                flags |= ff::TEXGEN_S << coordinate;
        i32 fogMode = state.fogModeValue == gl::LINEAR ? 0 : (state.fogModeValue == gl::EXP ? 1 : 2);
        block->flags[0] = flags;
        block->flags[1] = state.alphaFunctionValue - gl::NEVER;
        block->flags[2] = fogMode;
        block->flags[3] = modes;
        block->alphaReference[0] = state.alphaReference;
        // luka: the spare components carry the uniforms of a mod's built-in program
        block->alphaReference[1] = state.programValues[0];
        block->alphaReference[2] = state.programValues[1];
        block->alphaReference[3] = state.programValues[2];
    }

    // luka: what a mod's GLSL program reads behind its environment block, in 16-byte slots (CustomProgram.java):
    // 0-3 the projection as OpenGL has it, 4 (flip y, target height, 0, 0), then the program's uniforms.
    static constexpr u32 PROGRAM_HEADER_WORDS = 20;

    u32 Renderer::programBlocks() const {
        if (state.customProgramValue == 0) return 0;
        u64 bytes = (PROGRAM_HEADER_WORDS + state.programWords.size()) * 4;
        return static_cast<u32>((bytes + sizeof(EnvironmentBlock) - 1) / sizeof(EnvironmentBlock));
    }

    void Renderer::writeProgramData(EnvironmentBlock *block, bool flipY) {
        if (state.customProgramValue == 0) return;
        auto *words = reinterpret_cast<u32 *>(block + 1);
        std::memcpy(words, state.projection.top(), 64);
        float header[4] = {flipY ? 1.0f : 0.0f, static_cast<float>(target->height()), 0.0f, 0.0f};
        std::memcpy(words + 16, header, 16);
        if (!state.programWords.empty()) {
            std::memcpy(words + PROGRAM_HEADER_WORDS, state.programWords.data(), state.programWords.size() * 4);
        }
    }

    void Renderer::writeRecord(DrawRecord *drawRecord, u32 flags, i32 texture0, i32 texture1) {
        const float *modelView = state.modelView.top();
        std::memcpy(drawRecord->modelView, modelView, 64);
        if (state.lighting || externalPass) {
            mat4::normalMatrix(modelView, state.rescaleNormal, &drawRecord->normalMatrix[0][0]);
        }
        std::memcpy(drawRecord->color, state.colorValue, 16);
        drawRecord->normal[0] = state.normalValue[0];
        drawRecord->normal[1] = state.normalValue[1];
        drawRecord->normal[2] = state.normalValue[2];
        drawRecord->normal[3] = 0.0f;
        std::memcpy(drawRecord->texCoord0, state.texCoords, 16);
        std::memcpy(drawRecord->texCoord1, state.texCoords + 4, 16);
        if (externalPass && !(state.textureEnabled(1) && state.boundTexture(1))) {
            drawRecord->texCoord1[0] = 240.0f;
            drawRecord->texCoord1[1] = 240.0f;
            drawRecord->texCoord1[2] = 0.0f;
            drawRecord->texCoord1[3] = 1.0f;
        }
        drawRecord->textures[0] = texture0;
        drawRecord->textures[1] = texture1;
        drawRecord->textures[2] = static_cast<i32>(flags);
        drawRecord->textures[3] = currentEnvironment;
        drawRecord->ids[0] = state.drawIdValues[0];
        drawRecord->ids[1] = state.drawIdValues[1];
        drawRecord->ids[2] = state.drawIdValues[2];
        drawRecord->ids[3] = recordStage;
        drawRecord->pbr[0] = 0;
        drawRecord->pbr[1] = 0;
        drawRecord->pbr[2] = 0;
        drawRecord->pbr[3] = 0;
        if (state.customProgramValue != 0 && !externalPass && contextValue->textures->bindless()) {
            // luka: a mod's GLSL program reads units 2 to 5 from here (units 0 and 1 are in textures)
            for (int unit = 2; unit < 6; unit++) drawRecord->pbr[unit - 2] = static_cast<i32>(textureHandles[unit]);
        }
        drawRecord->blend[0] = recordBlend[0];
        drawRecord->blend[1] = recordBlend[1];
        drawRecord->blend[2] = recordBlend[2];
        drawRecord->blend[3] = recordBlend[3];
        // The fixed shader does not otherwise consume PBR or blend fields.
        if (!externalPass && !state.customProgramValue) {
            if (weighted) {
                drawRecord->textures[2] |= 1 << 14;
                drawRecord->pbr[0] = skinBase;
                drawRecord->pbr[1] = skinBase + jointCount * 8;
                drawRecord->pbr[2] = skinFirst;
                drawRecord->pbr[3] = jointCount;
            } else if (boneActive) {
                drawRecord->textures[2] |= 1 << 12;
                std::memcpy(drawRecord->pbr, bonePose, 3 * sizeof(float));
                std::memcpy(drawRecord->blend, bonePose + 3, 3 * sizeof(float));
            }
            if (glintPhase >= 0.0f) {
                drawRecord->textures[2] |= 1 << 13;
                drawRecord->blend[3] = std::bit_cast<i32>(glintPhase);
            }
        }
        if (externalPass && contextValue->textures->bindless()) {
            Texture *albedo = state.textureEnabled(0) ? state.boundTexture(0) : nullptr;
            drawRecord->pbr[0] = companionHandle(albedo ? albedo->normals : nullptr, defaultNormals);
            drawRecord->pbr[1] = companionHandle(albedo ? albedo->specular : nullptr, defaultSpecular);
            drawRecord->pbr[2] = albedo ? static_cast<i32>(albedo->width()) : 0;
            drawRecord->pbr[3] = albedo ? static_cast<i32>(albedo->height()) : 0;
        }
    }

    i32 Renderer::companionHandle(Texture *companion, Texture *fallbackCompanion) {
        Texture *chosen = companion && companion->complete() ? companion : fallbackCompanion;
        if (!chosen || !chosen->complete()) chosen = fallback.get();
        chosen->usedSerial = serial;
        return static_cast<i32>(chosen->handle());
    }
} // namespace at
