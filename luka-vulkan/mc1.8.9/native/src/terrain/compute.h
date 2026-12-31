#pragma once
#include "core/common.h"
#include "core/vk.h"
#include <memory>
#include <mutex>
#include <vector>

namespace at {
    struct Context;
    class Device;
    class GpuBuffer;
}
namespace at::terrain {
    struct CullInput;
    struct CullResult;
    class Compute {
    public:
        explicit Compute(Context &context);
        ~Compute();
        enum Job { TRAVERSE, SORT, MESH, MERGE, FACES, RANK, PORTALS, JOBS };
        bool available() const { return ready; }
        bool verify() const { return probe; }
        bool traverse(const CullInput &input, CullResult &result);
        bool sort(const std::vector<float> &points, float x, float y, float z, std::vector<u32> &order,
                  std::vector<u32> *indices = nullptr);
        bool run(Job job, const void *src, u32 bytes, void *dst, u32 outputBytes, u32 groups, u32 count,
                 const void *tail = nullptr, u32 tailBytes = 0);
    private:
        const Device &device;
        std::mutex lock;
        std::unique_ptr<GpuBuffer> buffer;
        VkDescriptorSetLayout setLayout{};
        VkDescriptorPool pool{};
        VkDescriptorSet set{};
        VkPipelineLayout layout{};
        VkPipeline pipelines[JOBS]{};
        VkCommandPool commands{};
        VkCommandBuffer cmd{};
        VkFence fence{};
        bool ready = false, probe = false;
        u32 reports[JOBS]{};
    };
}
