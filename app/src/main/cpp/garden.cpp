#include <android/native_window_jni.h>
#include <android/log.h>
#include <vulkan/vulkan.h>
#include <algorithm>
#include <memory>
#include <vector>

namespace {
constexpr uint32_t vertex[] =
#include "vert.inc"
;
constexpr uint32_t fragment[] =
#include "frag.inc"
;
constexpr uint32_t stride = 10*sizeof(float);
constexpr size_t capacity = 4096*stride;
#define CHECK(call) do { VkResult r = call; if(r != VK_SUCCESS) { \
    __android_log_print(ANDROID_LOG_WARN,"GardenVK","%s: %d", #call, r); return false; } } while(0)

struct Frame {
    VkImageView view{};
    VkFramebuffer framebuffer{};
    VkSemaphore ready{};
};

// One producer thread owns the window, command buffer and mapped instance stream.
struct Garden {
    ANativeWindow* window{};
    VkInstance instance{};
    VkSurfaceKHR surface{};
    VkDevice device{};
    VkQueue queue{};
    VkSwapchainKHR chain{};
    VkRenderPass pass{};
    VkPipelineLayout layout{};
    VkPipeline pipeline{};
    VkShaderModule shaders[2]{};
    VkCommandPool pool{};
    VkCommandBuffer commands{};
    VkSemaphore acquired{};
    VkFence fence{};
    VkBuffer buffer{};
    VkDeviceMemory memory{};
    void* mapped{};
    VkExtent2D extent{};
    std::vector<Frame> frames;

    ~Garden() {
        if(device) {
            vkDeviceWaitIdle(device);
            if(mapped) vkUnmapMemory(device,memory);
            vkDestroyBuffer(device,buffer,nullptr);
            vkFreeMemory(device,memory,nullptr);
            vkDestroyCommandPool(device,pool,nullptr);
            vkDestroyFence(device,fence,nullptr);
            vkDestroySemaphore(device,acquired,nullptr);
            for(auto& f:frames) {
                vkDestroySemaphore(device,f.ready,nullptr);
                vkDestroyFramebuffer(device,f.framebuffer,nullptr);
                vkDestroyImageView(device,f.view,nullptr);
            }
            vkDestroyPipeline(device,pipeline,nullptr);
            vkDestroyPipelineLayout(device,layout,nullptr);
            for(auto shader:shaders) vkDestroyShaderModule(device,shader,nullptr);
            vkDestroyRenderPass(device,pass,nullptr);
            vkDestroySwapchainKHR(device,chain,nullptr);
            vkDestroyDevice(device,nullptr);
        }
        if(surface) vkDestroySurfaceKHR(instance,surface,nullptr);
        if(instance) vkDestroyInstance(instance,nullptr);
        if(window) ANativeWindow_release(window);
    }

    bool init() {
        const char* extensions[]={"VK_KHR_surface","VK_KHR_android_surface"};
        VkInstanceCreateInfo info{VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO};
        info.enabledExtensionCount=2;
        info.ppEnabledExtensionNames=extensions;
        CHECK(vkCreateInstance(&info,nullptr,&instance));
        VkAndroidSurfaceCreateInfoKHR android{VK_STRUCTURE_TYPE_ANDROID_SURFACE_CREATE_INFO_KHR};
        android.window=window;
        CHECK(vkCreateAndroidSurfaceKHR(instance,&android,nullptr,&surface));
        uint32_t n=0;
        CHECK(vkEnumeratePhysicalDevices(instance,&n,nullptr));
        if(!n) return false;
        std::vector<VkPhysicalDevice> devices(n);
        CHECK(vkEnumeratePhysicalDevices(instance,&n,devices.data()));
        auto gpu=devices.front();
        vkGetPhysicalDeviceQueueFamilyProperties(gpu,&n,nullptr);
        std::vector<VkQueueFamilyProperties> families(n);
        vkGetPhysicalDeviceQueueFamilyProperties(gpu,&n,families.data());
        uint32_t family=0;
        for(;family<n;++family) {
            VkBool32 present=false;
            CHECK(vkGetPhysicalDeviceSurfaceSupportKHR(gpu,family,surface,&present));
            if(present && (families[family].queueFlags&VK_QUEUE_GRAPHICS_BIT)) break;
        }
        if(family==n) return false;
        float priority=1;
        VkDeviceQueueCreateInfo qi{VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO};
        qi.queueFamilyIndex=family;
        qi.queueCount=1;
        qi.pQueuePriorities=&priority;
        const char* swap="VK_KHR_swapchain";
        VkDeviceCreateInfo di{VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO};
        di.queueCreateInfoCount=1;
        di.pQueueCreateInfos=&qi;
        di.enabledExtensionCount=1;
        di.ppEnabledExtensionNames=&swap;
        CHECK(vkCreateDevice(gpu,&di,nullptr,&device));
        vkGetDeviceQueue(device,family,0,&queue);
        VkSurfaceCapabilitiesKHR caps{};
        CHECK(vkGetPhysicalDeviceSurfaceCapabilitiesKHR(gpu,surface,&caps));
        extent=caps.currentExtent;
        if(!extent.width || !extent.height || extent.width==UINT32_MAX) return false;
        CHECK(vkGetPhysicalDeviceSurfaceFormatsKHR(gpu,surface,&n,nullptr));
        std::vector<VkSurfaceFormatKHR> formats(n);
        CHECK(vkGetPhysicalDeviceSurfaceFormatsKHR(gpu,surface,&n,formats.data()));
        auto format=std::find_if(formats.begin(),formats.end(),[](auto f){
            return f.format==VK_FORMAT_R8G8B8A8_UNORM || f.format==VK_FORMAT_B8G8R8A8_UNORM;
        });
        if(format==formats.end()) return false;
        VkSwapchainCreateInfoKHR ci{VK_STRUCTURE_TYPE_SWAPCHAIN_CREATE_INFO_KHR};
        ci.surface=surface;
        ci.minImageCount=caps.minImageCount;
        ci.imageFormat=format->format;
        ci.imageColorSpace=format->colorSpace;
        ci.imageExtent=extent;
        ci.imageArrayLayers=1;
        ci.imageUsage=VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT;
        ci.preTransform=caps.currentTransform;
        ci.compositeAlpha=(caps.supportedCompositeAlpha&VK_COMPOSITE_ALPHA_PRE_MULTIPLIED_BIT_KHR)
            ? VK_COMPOSITE_ALPHA_PRE_MULTIPLIED_BIT_KHR : VK_COMPOSITE_ALPHA_INHERIT_BIT_KHR;
        if(!(caps.supportedCompositeAlpha&ci.compositeAlpha)) return false;
        ci.presentMode=VK_PRESENT_MODE_FIFO_KHR;
        CHECK(vkCreateSwapchainKHR(device,&ci,nullptr,&chain));
        VkAttachmentDescription color{};
        color.format=ci.imageFormat;
        color.samples=VK_SAMPLE_COUNT_1_BIT;
        color.loadOp=VK_ATTACHMENT_LOAD_OP_CLEAR;
        color.storeOp=VK_ATTACHMENT_STORE_OP_STORE;
        color.finalLayout=VK_IMAGE_LAYOUT_PRESENT_SRC_KHR;
        VkAttachmentReference ref{0,VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL};
        VkSubpassDescription sub{};
        sub.colorAttachmentCount=1;
        sub.pColorAttachments=&ref;
        VkRenderPassCreateInfo rp{VK_STRUCTURE_TYPE_RENDER_PASS_CREATE_INFO};
        rp.attachmentCount=1;
        rp.pAttachments=&color;
        rp.subpassCount=1;
        rp.pSubpasses=&sub;
        CHECK(vkCreateRenderPass(device,&rp,nullptr,&pass));
        CHECK(vkGetSwapchainImagesKHR(device,chain,&n,nullptr));
        std::vector<VkImage> images(n);
        CHECK(vkGetSwapchainImagesKHR(device,chain,&n,images.data()));
        frames.resize(n);
        VkSemaphoreCreateInfo sem{VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO};
        CHECK(vkCreateSemaphore(device,&sem,nullptr,&acquired));
        for(uint32_t i=0;i<n;i++) {
            auto& f=frames[i];
            VkImageViewCreateInfo vi{VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO};
            vi.image=images[i];
            vi.viewType=VK_IMAGE_VIEW_TYPE_2D;
            vi.format=color.format;
            vi.subresourceRange={VK_IMAGE_ASPECT_COLOR_BIT,0,1,0,1};
            CHECK(vkCreateImageView(device,&vi,nullptr,&f.view));
            VkFramebufferCreateInfo fb{VK_STRUCTURE_TYPE_FRAMEBUFFER_CREATE_INFO};
            fb.renderPass=pass;
            fb.attachmentCount=1;
            fb.pAttachments=&f.view;
            fb.width=extent.width;
            fb.height=extent.height;
            fb.layers=1;
            CHECK(vkCreateFramebuffer(device,&fb,nullptr,&f.framebuffer));
            CHECK(vkCreateSemaphore(device,&sem,nullptr,&f.ready));
        }
        VkCommandPoolCreateInfo pi{VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO};
        pi.queueFamilyIndex=family;
        pi.flags=VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT;
        CHECK(vkCreateCommandPool(device,&pi,nullptr,&pool));
        VkCommandBufferAllocateInfo alloc{VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO};
        alloc.commandPool=pool;
        alloc.commandBufferCount=1;
        CHECK(vkAllocateCommandBuffers(device,&alloc,&commands));
        VkFenceCreateInfo fi{VK_STRUCTURE_TYPE_FENCE_CREATE_INFO};
        fi.flags=VK_FENCE_CREATE_SIGNALED_BIT;
        CHECK(vkCreateFence(device,&fi,nullptr,&fence));
        VkBufferCreateInfo bi{VK_STRUCTURE_TYPE_BUFFER_CREATE_INFO};
        bi.size=capacity;
        bi.usage=VK_BUFFER_USAGE_VERTEX_BUFFER_BIT;
        CHECK(vkCreateBuffer(device,&bi,nullptr,&buffer));
        VkMemoryRequirements req{};
        vkGetBufferMemoryRequirements(device,buffer,&req);
        VkPhysicalDeviceMemoryProperties properties{};
        vkGetPhysicalDeviceMemoryProperties(gpu,&properties);
        VkMemoryAllocateInfo ma{VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO};
        ma.allocationSize=req.size;
        const auto flags=VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT|VK_MEMORY_PROPERTY_HOST_COHERENT_BIT;
        for(uint32_t i=0;i<properties.memoryTypeCount;i++) {
            if((req.memoryTypeBits&(1u<<i)) && (properties.memoryTypes[i].propertyFlags&flags)==flags) {
                ma.memoryTypeIndex=i;
                CHECK(vkAllocateMemory(device,&ma,nullptr,&memory));
                CHECK(vkBindBufferMemory(device,buffer,memory,0));
                CHECK(vkMapMemory(device,memory,0,capacity,0,&mapped));
                return buildPipeline();
            }
        }
        return false;
    }

    bool buildPipeline() {
        VkPipelineShaderStageCreateInfo stages[2]{};
        for(int i=0;i<2;i++) {
            VkShaderModuleCreateInfo info{VK_STRUCTURE_TYPE_SHADER_MODULE_CREATE_INFO};
            info.pCode=i ? fragment : vertex;
            info.codeSize=i ? sizeof(fragment) : sizeof(vertex);
            CHECK(vkCreateShaderModule(device,&info,nullptr,&shaders[i]));
            stages[i].sType=VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO;
            stages[i].stage=i ? VK_SHADER_STAGE_FRAGMENT_BIT : VK_SHADER_STAGE_VERTEX_BIT;
            stages[i].module=shaders[i];
            stages[i].pName="main";
        }
        VkVertexInputBindingDescription binding{0,stride,VK_VERTEX_INPUT_RATE_INSTANCE};
        VkVertexInputAttributeDescription attrs[]={
            {0,0,VK_FORMAT_R32G32B32A32_SFLOAT,0},{1,0,VK_FORMAT_R32G32B32A32_SFLOAT,16},
            {2,0,VK_FORMAT_R32G32_SFLOAT,32}};
        VkPipelineVertexInputStateCreateInfo input{VK_STRUCTURE_TYPE_PIPELINE_VERTEX_INPUT_STATE_CREATE_INFO};
        input.vertexBindingDescriptionCount=1;
        input.pVertexBindingDescriptions=&binding;
        input.vertexAttributeDescriptionCount=3;
        input.pVertexAttributeDescriptions=attrs;
        VkPipelineInputAssemblyStateCreateInfo ia{VK_STRUCTURE_TYPE_PIPELINE_INPUT_ASSEMBLY_STATE_CREATE_INFO};
        ia.topology=VK_PRIMITIVE_TOPOLOGY_TRIANGLE_STRIP;
        VkViewport vp{0,0,float(extent.width),float(extent.height),0,1};
        VkRect2D rect{{0,0},extent};
        VkPipelineViewportStateCreateInfo viewport{VK_STRUCTURE_TYPE_PIPELINE_VIEWPORT_STATE_CREATE_INFO};
        viewport.viewportCount=viewport.scissorCount=1;
        viewport.pViewports=&vp;
        viewport.pScissors=&rect;
        VkPipelineRasterizationStateCreateInfo raster{VK_STRUCTURE_TYPE_PIPELINE_RASTERIZATION_STATE_CREATE_INFO};
        raster.lineWidth=1;
        VkPipelineMultisampleStateCreateInfo ms{VK_STRUCTURE_TYPE_PIPELINE_MULTISAMPLE_STATE_CREATE_INFO};
        ms.rasterizationSamples=VK_SAMPLE_COUNT_1_BIT;
        VkPipelineColorBlendAttachmentState blend{};
        blend.blendEnable=true;
        blend.srcColorBlendFactor=blend.srcAlphaBlendFactor=VK_BLEND_FACTOR_ONE;
        blend.dstColorBlendFactor=blend.dstAlphaBlendFactor=VK_BLEND_FACTOR_ONE_MINUS_SRC_ALPHA;
        blend.colorWriteMask=15;
        VkPipelineColorBlendStateCreateInfo bs{VK_STRUCTURE_TYPE_PIPELINE_COLOR_BLEND_STATE_CREATE_INFO};
        bs.attachmentCount=1;
        bs.pAttachments=&blend;
        VkPipelineLayoutCreateInfo li{VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO};
        CHECK(vkCreatePipelineLayout(device,&li,nullptr,&layout));
        VkGraphicsPipelineCreateInfo gp{VK_STRUCTURE_TYPE_GRAPHICS_PIPELINE_CREATE_INFO};
        gp.stageCount=2;
        gp.pStages=stages;
        gp.pVertexInputState=&input;
        gp.pInputAssemblyState=&ia;
        gp.pViewportState=&viewport;
        gp.pRasterizationState=&raster;
        gp.pMultisampleState=&ms;
        gp.pColorBlendState=&bs;
        gp.layout=layout;
        gp.renderPass=pass;
        CHECK(vkCreateGraphicsPipelines(device,VK_NULL_HANDLE,1,&gp,nullptr,&pipeline));
        return true;
    }

    bool draw(JNIEnv* env,jfloatArray data) {
        int count=env->GetArrayLength(data);
        if(count%10 || count*sizeof(float)>capacity) return false;
        CHECK(vkWaitForFences(device,1,&fence,true,1000000000));
        uint32_t index;
        CHECK(vkAcquireNextImageKHR(device,chain,1000000000,acquired,VK_NULL_HANDLE,&index));
        if(count) env->GetFloatArrayRegion(data,0,count,static_cast<float*>(mapped));
        auto& f=frames[index];
        CHECK(vkResetFences(device,1,&fence));
        VkCommandBufferBeginInfo begin{VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO};
        CHECK(vkBeginCommandBuffer(commands,&begin));
        VkClearValue clear{};
        VkRenderPassBeginInfo rp{VK_STRUCTURE_TYPE_RENDER_PASS_BEGIN_INFO};
        rp.renderPass=pass;
        rp.framebuffer=f.framebuffer;
        rp.renderArea.extent=extent;
        rp.clearValueCount=1;
        rp.pClearValues=&clear;
        vkCmdBeginRenderPass(commands,&rp,VK_SUBPASS_CONTENTS_INLINE);
        vkCmdBindPipeline(commands,VK_PIPELINE_BIND_POINT_GRAPHICS,pipeline);
        VkDeviceSize offset=0;
        vkCmdBindVertexBuffers(commands,0,1,&buffer,&offset);
        vkCmdDraw(commands,4,count/10,0,0);
        vkCmdEndRenderPass(commands);
        CHECK(vkEndCommandBuffer(commands));
        VkPipelineStageFlags wait=VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
        VkSubmitInfo submit{VK_STRUCTURE_TYPE_SUBMIT_INFO};
        submit.waitSemaphoreCount=submit.signalSemaphoreCount=submit.commandBufferCount=1;
        submit.pWaitSemaphores=&acquired;
        submit.pWaitDstStageMask=&wait;
        submit.pCommandBuffers=&commands;
        submit.pSignalSemaphores=&f.ready;
        CHECK(vkQueueSubmit(queue,1,&submit,fence));
        VkPresentInfoKHR present{VK_STRUCTURE_TYPE_PRESENT_INFO_KHR};
        present.waitSemaphoreCount=present.swapchainCount=1;
        present.pWaitSemaphores=&f.ready;
        present.pSwapchains=&chain;
        present.pImageIndices=&index;
        CHECK(vkQueuePresentKHR(queue,&present));
        return true;
    }
};
}

extern "C" JNIEXPORT jlong JNICALL Java_com_cacayue_car_NativeGarden_create(JNIEnv* env,jobject,jobject surface) {
    auto g=std::make_unique<Garden>();
    g->window=ANativeWindow_fromSurface(env,surface);
    return g->window && g->init() ? reinterpret_cast<jlong>(g.release()) : 0;
}
extern "C" JNIEXPORT jboolean JNICALL Java_com_cacayue_car_NativeGarden_render(JNIEnv* env,jobject,jlong handle,jfloatArray data) {
    return reinterpret_cast<Garden*>(handle)->draw(env,data);
}
extern "C" JNIEXPORT void JNICALL Java_com_cacayue_car_NativeGarden_close(JNIEnv*,jobject,jlong handle) {
    delete reinterpret_cast<Garden*>(handle);
}
