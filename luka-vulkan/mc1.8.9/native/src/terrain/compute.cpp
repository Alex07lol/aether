#include "terrain/compute.h"
#include "terrain/culling.h"
#include "core/error.h"
#include "core/log.h"
#include "render/renderer.h"
#include "render/pipelines.h"
#include "vulkan/device.h"
#include "vulkan/memory.h"
#include <algorithm>
#include <cstring>
#include <cstdlib>
#include <numeric>

namespace at::terrain {
    static constexpr u32 capacity = 8u << 20;
    static constexpr const char *names[] = {"terrain_traverse", "terrain_sort", "terrain_mesh", "terrain_merge", "terrain_faces", "terrain_rank", "terrain_portals"};

    Compute::Compute(Context &context) : device(*context.device) {
        probe = std::getenv("AETHER_PROBE") != nullptr;
        if (!device.terrainQueue || std::getenv("ASTATINE_CPU_TERRAIN")) return;
        const auto d = device.handle;
        VkDescriptorSetLayoutBinding binding{0, VK_DESCRIPTOR_TYPE_STORAGE_BUFFER, 1, VK_SHADER_STAGE_COMPUTE_BIT, nullptr};
        VkDescriptorSetLayoutCreateInfo desc{VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO};
        desc.bindingCount = 1;
        desc.pBindings = &binding;
        if (vkCreateDescriptorSetLayout(d, &desc, nullptr, &setLayout)) return;
        VkPushConstantRange push{VK_SHADER_STAGE_COMPUTE_BIT, 0, 8};
        VkPipelineLayoutCreateInfo pl{VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO};
        pl.setLayoutCount = 1;
        pl.pSetLayouts = &setLayout;
        pl.pushConstantRangeCount = 1;
        pl.pPushConstantRanges = &push;
        if (vkCreatePipelineLayout(d, &pl, nullptr, &layout)) return;
        for (u32 i = 0; i < JOBS; ++i) {
            VkComputePipelineCreateInfo info{VK_STRUCTURE_TYPE_COMPUTE_PIPELINE_CREATE_INFO};
            info.layout = layout;
            info.stage.sType = VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO;
            info.stage.stage = VK_SHADER_STAGE_COMPUTE_BIT;
            info.stage.module = context.shaders->terrainJob(names[i]);
            info.stage.pName = "main";
            if (vkCreateComputePipelines(d, VK_NULL_HANDLE, 1, &info, nullptr, &pipelines[i])) return;
        }
        VkDescriptorPoolSize size{VK_DESCRIPTOR_TYPE_STORAGE_BUFFER, 1};
        VkDescriptorPoolCreateInfo pi{VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO};
        pi.maxSets = pi.poolSizeCount = 1;
        pi.pPoolSizes = &size;
        if (vkCreateDescriptorPool(d, &pi, nullptr, &pool)) return;
        VkDescriptorSetAllocateInfo ai{VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO};
        ai.descriptorPool = pool;
        ai.descriptorSetCount = 1;
        ai.pSetLayouts = &setLayout;
        if (vkAllocateDescriptorSets(d, &ai, &set)) return;
        VkCommandPoolCreateInfo ci{VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO};
        ci.queueFamilyIndex = device.queueFamily;
        if (vkCreateCommandPool(d, &ci, nullptr, &commands)) return;
        VkCommandBufferAllocateInfo ca{VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO};
        ca.commandPool = commands;
        ca.commandBufferCount = 1;
        if (vkAllocateCommandBuffers(d, &ca, &cmd)) return;
        VkFenceCreateInfo fi{VK_STRUCTURE_TYPE_FENCE_CREATE_INFO};
        if (vkCreateFence(d, &fi, nullptr, &fence)) return;
        buffer = std::make_unique<GpuBuffer>(device, *context.allocator, capacity, VK_BUFFER_USAGE_STORAGE_BUFFER_BIT,
            VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT, VK_MEMORY_PROPERTY_HOST_CACHED_BIT);
        VkDescriptorBufferInfo bi{buffer->handle, 0, capacity};
        VkWriteDescriptorSet write{VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET};
        write.dstSet = set;
        write.descriptorCount = 1;
        write.descriptorType = VK_DESCRIPTOR_TYPE_STORAGE_BUFFER;
        write.pBufferInfo = &bi;
        vkUpdateDescriptorSets(d, 1, &write, 0, nullptr);
        ready = true;
        log::info("Aether terrain compute worker ready");
        if (probe) {
            std::vector<float> points(4513*3);
            for (u32 i=0; i<points.size(); ++i) points[i] = float((i*57)%137) * 0.25f;
            std::vector<u32> order;
            for (float eye: {-16.0f, 0.0f, 7.5f, 42.0f}) {
                if (!sort(points, eye, 2, 5, order)) {
                    log::warn("Aether compute tiled sort mismatch");
                    ready = false;
                    return;
                }
            }
            log::info("Aether compute tiled sort verified for 4513 quads at four camera positions");
            reports[SORT] = 0;
        }
    }

    bool Compute::traverse(const CullInput &in, CullResult &out) {
        const u32 count = static_cast<u32>(in.nodes.size());
        if (!ready || !count || count > 131072 || in.originY < 0 || in.originY >= 16 ||
            count != u64(in.size) * in.size * 16) return false;
        thread_local std::vector<u32> data, result;
        data.resize(6 + count * 5);
        data[0] = in.size; data[1] = in.viewDistance;
        data[2] = in.originX; data[3] = in.originY; data[4] = in.originZ; data[5] = in.smartCull;
        for (u32 i = 0; i < count; i++) {
            const auto &node = in.nodes[i];
            auto p = data.data() + 6 + i * 5;
            p[0] = u32(node.visibility); p[1] = u32(node.visibility >> 32);
            p[2] = node.x; p[3] = node.z; p[4] = node.state;
        }
        // Only the ordered queue is consumed by the host. Keep both traversal
        // scratch arrays on the device following the queue.
        result.resize(count + 1);
        if (!run(TRAVERSE, data.data(), data.size()*4, result.data(), result.size()*4, 1, count) ||
            !result[0] || result[0] > count) return false;
        out.wide.clear();
        out.regular.clear();
        out.member.assign(count, 0);
        for (u32 i = 0; i < result[0]; ++i) {
            const u32 entry = result[1 + i], slot = entry & 0x7fffffffu;
            if (slot >= count || out.member[slot]) return false;
            out.wide.push_back(slot);
            if (entry >> 31) out.regular.push_back(slot);
            out.member[slot] = 2 | (entry >> 31);
        }
        return true;
    }

    bool Compute::sort(const std::vector<float> &points, float x, float y, float z, std::vector<u32> &order,
                       std::vector<u32> *indices) {
        const auto count = points.size() / 3;
        if (!ready || count < 2 || count > 65536) return false;
        thread_local std::vector<float> input;
        input.resize(points.size()+3);
        input[0]=x; input[1]=y; input[2]=z;
        std::copy(points.begin(), points.end(), input.begin()+3);
        thread_local std::vector<u32> result;
        result.resize(count*7);
        if (!run(SORT, input.data(), input.size()*4, result.data(), count*28, (count+2047)/2048, count)) return false;
        order.assign(result.begin(), result.begin()+count);
        if (std::any_of(order.begin(), order.end(), [count](u32 i) { return i >= count; })) return false;
        if (probe) {
            constexpr u32 corners[] = {0,1,2,0,2,3};
            for (u32 i=0; i<count*6; ++i) {
                if (result[count+i] != order[i/6]*4 + corners[i%6]) {
                    log::warn("Aether compute triangle index mismatch");
                    return false;
                }
            }
            auto distance = [&](u32 i) {
                float a=points[i*3]-x, b=points[i*3+1]-y, c=points[i*3+2]-z;
                return a*a+b*b+c*c;
            };
            for (u32 i=1; i<count; ++i) {
                float a=distance(order[i-1]), b=distance(order[i]);
                if (a < b || (a == b && order[i-1] >= order[i])) {
                    log::warn("Aether compute sort mismatch");
                    return false;
                }
            }
        }
        if (indices) indices->assign(result.begin()+count,result.end());
        return true;
    }

    Compute::~Compute() {
        const auto d = device.handle;
        vkDestroyFence(d, fence, nullptr);
        vkDestroyCommandPool(d, commands, nullptr);
        vkDestroyDescriptorPool(d, pool, nullptr);
        for (auto pipeline : pipelines) vkDestroyPipeline(d, pipeline, nullptr);
        vkDestroyPipelineLayout(d, layout, nullptr);
        vkDestroyDescriptorSetLayout(d, setLayout, nullptr);
    }

    // Called only by background workers. The fence protects the reusable mapped
    // scratch buffer. The render thread never waits for this queue at submission.
    bool Compute::run(Job job, const void *src, u32 bytes, void *dst, u32 outputBytes, u32 groups, u32 count,
                 const void *tail, u32 tailBytes) {
        bool rank = job == SORT && count > 2048;
        const u64 scratchBytes = job == TRAVERSE ? u64(count) * 8 : rank ? outputBytes : 0;
        if (!ready || !groups || groups > 65535 || u64(bytes) + tailBytes + outputBytes + scratchBytes > capacity) return false;
        std::lock_guard guard(lock);
        const auto d = device.handle;
        std::memcpy(buffer->mapped(), src, bytes);
        if (tailBytes) {
            std::memcpy(buffer->mapped()+bytes, tail, tailBytes);
            bytes += tailBytes;
        }
        check(vkResetCommandPool(d, commands, 0), "terrain reset");
        VkCommandBufferBeginInfo begin{VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO};
        begin.flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;
        check(vkBeginCommandBuffer(cmd, &begin), "terrain begin");
        vkCmdBindPipeline(cmd, VK_PIPELINE_BIND_POINT_COMPUTE, pipelines[job]);
        vkCmdBindDescriptorSets(cmd, VK_PIPELINE_BIND_POINT_COMPUTE, layout, 0, 1, &set, 0, nullptr);
        u32 args[] = {bytes / 4, count};
        vkCmdPushConstants(cmd, layout, VK_SHADER_STAGE_COMPUTE_BIT, 0, sizeof(args), args);
        vkCmdDispatch(cmd, groups, 1, 1);
        if (rank || job==FACES) {
            VkMemoryBarrier tiles{VK_STRUCTURE_TYPE_MEMORY_BARRIER};
            tiles.srcAccessMask = VK_ACCESS_SHADER_WRITE_BIT;
            tiles.dstAccessMask = VK_ACCESS_SHADER_READ_BIT;
            vkCmdPipelineBarrier(cmd, VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT, VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT,
                                 0, 1, &tiles, 0, nullptr, 0, nullptr);
            if (rank) {
                vkCmdBindPipeline(cmd, VK_PIPELINE_BIND_POINT_COMPUTE, pipelines[RANK]);
                vkCmdDispatch(cmd, (count+63)/64, 1, 1);
                bytes += count*4;
            } else {
                vkCmdBindPipeline(cmd, VK_PIPELINE_BIND_POINT_COMPUTE, pipelines[PORTALS]);
                vkCmdDispatch(cmd, 6, 1, 1);
            }
        }
        VkMemoryBarrier barrier{VK_STRUCTURE_TYPE_MEMORY_BARRIER};
        barrier.srcAccessMask = VK_ACCESS_SHADER_WRITE_BIT;
        barrier.dstAccessMask = VK_ACCESS_HOST_READ_BIT;
        vkCmdPipelineBarrier(cmd, VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT, VK_PIPELINE_STAGE_HOST_BIT,
                             0, 1, &barrier, 0, nullptr, 0, nullptr);
        check(vkEndCommandBuffer(cmd), "terrain end");
        VkSubmitInfo submit{VK_STRUCTURE_TYPE_SUBMIT_INFO};
        submit.commandBufferCount = 1;
        submit.pCommandBuffers = &cmd;
        check(vkResetFences(d, 1, &fence), "terrain reset fence");
        {
            std::lock_guard queueGuard(device.terrainQueueLock);
            check(vkQueueSubmit(device.terrainQueue, 1, &submit, fence), "terrain submit");
        }
        check(vkWaitForFences(d, 1, &fence, VK_TRUE, UINT64_MAX), "terrain wait");
        std::memcpy(dst, buffer->mapped() + bytes, outputBytes);
        if (probe && count > reports[job]) {
            reports[job] = count;
            log::info("Aether compute %s: %u", names[job], count);
        }
        return true;
    }
}
