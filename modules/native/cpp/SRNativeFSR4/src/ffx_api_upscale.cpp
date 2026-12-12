#include "sr/fsr4/ffx_api_upscale.h"

#if defined(ON_WIN64)

#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>

#include <ffx_api_loader.h>
#include <vk/ffx_api_vk.h>
#include <ffx_upscale.h>

#include <cstdio>
#include <new>
#include <string>

namespace {
    struct SRFfxApiPrivateData {
        HMODULE module = nullptr;
        ffxFunctions functions = {};
        ffxContext context = nullptr;
        SRQueryVersionResult version = {};
    };

    std::wstring utf8ToWide(const char *value) {
        if (!value || !*value) {
            return {};
        }
        const int length = MultiByteToWideChar(CP_UTF8, MB_ERR_INVALID_CHARS, value, -1, nullptr, 0);
        if (length <= 0) {
            return {};
        }
        std::wstring result(static_cast<size_t>(length), L'\0');
        MultiByteToWideChar(CP_UTF8, MB_ERR_INVALID_CHARS, value, -1, result.data(), length);
        result.pop_back();
        return result;
    }

    void report(
        const SRCreateUpscaleContextDesc *desc,
        SRMessageType type,
        const wchar_t *message) {
        if (desc && desc->messageCallback) {
            desc->messageCallback(type, message);
        }
    }

    uint32_t toFfxCreateFlags(uint32_t flags) {
        uint32_t result = 0;
        if (flags & SR_UPSCALE_CONTEXT_CREATE_FLAG_ENABLE_DEBUG) {
            result |= FFX_UPSCALE_ENABLE_DEBUG_CHECKING;
        }
        if (flags & SR_UPSCALE_CONTEXT_CREATE_FLAG_ENABLE_AUTO_EXPOSURE) {
            result |= FFX_UPSCALE_ENABLE_AUTO_EXPOSURE;
        }
        if (flags & SR_UPSCALE_CONTEXT_CREATE_FLAG_ENABLE_DEPTH_INVERTED) {
            result |= FFX_UPSCALE_ENABLE_DEPTH_INVERTED;
        }
        if (flags & SR_UPSCALE_CONTEXT_CREATE_FLAG_ENABLE_MOTION_VECTORS_JITTERED) {
            result |= FFX_UPSCALE_ENABLE_MOTION_VECTORS_JITTER_CANCELLATION;
        }
        if (flags & SR_UPSCALE_CONTEXT_CREATE_FLAG_ENABLE_HDR) {
            result |= FFX_UPSCALE_ENABLE_HIGH_DYNAMIC_RANGE;
        }
        return result;
    }

    FfxApiSurfaceFormat toFfxSurfaceFormat(SRTextureFormat format) {
        switch (format) {
            case (SR_TEXTURE_FORMAT_UNKNOWN):
                return FFX_API_SURFACE_FORMAT_UNKNOWN;
            case (SR_TEXTURE_FORMAT_R32G32B32A32_TYPELESS):
                return FFX_API_SURFACE_FORMAT_R32G32B32A32_TYPELESS;
            case (SR_TEXTURE_FORMAT_R32G32B32A32_UINT):
                return FFX_API_SURFACE_FORMAT_R32G32B32A32_UINT;
            case (SR_TEXTURE_FORMAT_R32G32B32A32_FLOAT):
                return FFX_API_SURFACE_FORMAT_R32G32B32A32_FLOAT;
            case (SR_TEXTURE_FORMAT_R16G16B16A16_FLOAT):
                return FFX_API_SURFACE_FORMAT_R16G16B16A16_FLOAT;
            case (SR_TEXTURE_FORMAT_R32G32B32_FLOAT):
                return FFX_API_SURFACE_FORMAT_R32G32B32_FLOAT;
            case (SR_TEXTURE_FORMAT_R32G32_FLOAT):
                return FFX_API_SURFACE_FORMAT_R32G32_FLOAT;
            case (SR_TEXTURE_FORMAT_R8_UINT):
                return FFX_API_SURFACE_FORMAT_R8_UINT;
            case (SR_TEXTURE_FORMAT_R32_UINT):
                return FFX_API_SURFACE_FORMAT_R32_UINT;
            case (SR_TEXTURE_FORMAT_R8G8B8A8_TYPELESS):
                return FFX_API_SURFACE_FORMAT_R8G8B8A8_UNORM;
            case (SR_TEXTURE_FORMAT_R8G8B8A8_UNORM):
                return FFX_API_SURFACE_FORMAT_R8G8B8A8_UNORM;
            case (SR_TEXTURE_FORMAT_R8G8B8A8_SNORM):
                return FFX_API_SURFACE_FORMAT_R8G8B8A8_SNORM;
            case (SR_TEXTURE_FORMAT_R8G8B8A8_SRGB):
                return FFX_API_SURFACE_FORMAT_R8G8B8A8_SRGB;
            case (SR_TEXTURE_FORMAT_B8G8R8A8_TYPELESS):
                return FFX_API_SURFACE_FORMAT_B8G8R8A8_UNORM;
            case (SR_TEXTURE_FORMAT_B8G8R8A8_UNORM):
                return FFX_API_SURFACE_FORMAT_B8G8R8A8_UNORM;
            case (SR_TEXTURE_FORMAT_B8G8R8A8_SRGB):
                return FFX_API_SURFACE_FORMAT_B8G8R8A8_SRGB;
            case (SR_TEXTURE_FORMAT_R11G11B10_FLOAT):
                return FFX_API_SURFACE_FORMAT_R11G11B10_FLOAT;
            case (SR_TEXTURE_FORMAT_R10G10B10A2_UNORM):
                return FFX_API_SURFACE_FORMAT_R10G10B10A2_UNORM;
            case (SR_TEXTURE_FORMAT_R16G16_FLOAT):
                return FFX_API_SURFACE_FORMAT_R16G16_FLOAT;
            case (SR_TEXTURE_FORMAT_R16G16_UINT):
                return FFX_API_SURFACE_FORMAT_R16G16_UINT;
            case (SR_TEXTURE_FORMAT_R16G16_SINT):
                return FFX_API_SURFACE_FORMAT_R16G16_SINT;
            case (SR_TEXTURE_FORMAT_R16_FLOAT):
                return FFX_API_SURFACE_FORMAT_R16_FLOAT;
            case (SR_TEXTURE_FORMAT_R16_UINT):
                return FFX_API_SURFACE_FORMAT_R16_UINT;
            case (SR_TEXTURE_FORMAT_R16_UNORM):
                return FFX_API_SURFACE_FORMAT_R16_UNORM;
            case (SR_TEXTURE_FORMAT_R16_SNORM):
                return FFX_API_SURFACE_FORMAT_R16_SNORM;
            case (SR_TEXTURE_FORMAT_R8_UNORM):
                return FFX_API_SURFACE_FORMAT_R8_UNORM;
            case (SR_TEXTURE_FORMAT_R8G8_UNORM):
                return FFX_API_SURFACE_FORMAT_R8G8_UNORM;
            case (SR_TEXTURE_FORMAT_R8G8_UINT):
                return FFX_API_SURFACE_FORMAT_R8G8_UINT;
            case (SR_TEXTURE_FORMAT_R32_FLOAT):
                return FFX_API_SURFACE_FORMAT_R32_FLOAT;
            case (SR_TEXTURE_FORMAT_R9G9B9E5_SHAREDEXP):
                return FFX_API_SURFACE_FORMAT_R9G9B9E5_SHAREDEXP;
            case (SR_TEXTURE_FORMAT_D32_SFLOAT):
                return FFX_API_SURFACE_FORMAT_R32_FLOAT;
            default:
                return FFX_API_SURFACE_FORMAT_UNKNOWN;
        }
    }


    FfxApiResource toFfxResource(
        const SRTextureResource &resource,
        FfxApiResourceState state) {
        if (!resource.exist) {
            return {};
        }

        FfxApiResource result = {};
        result.resource = resource.handle;
        result.description.type = FFX_API_RESOURCE_TYPE_TEXTURE2D;
        result.description.format = toFfxSurfaceFormat(resource.desc.format);
        result.description.width = resource.desc.width;
        result.description.height = resource.desc.height;
        result.description.depth = 1;
        result.description.mipCount = resource.desc.mipmapCount;
        result.description.flags = FFX_API_RESOURCE_FLAGS_NONE;
        result.description.usage = state == FFX_API_RESOURCE_STATE_UNORDERED_ACCESS
                                       ? FFX_API_RESOURCE_USAGE_UAV : FFX_API_RESOURCE_USAGE_READ_ONLY;
        result.state = state;
        return result;
    }

    SRReturnCode fromFfxReturnCode(ffxReturnCode_t code) {
        switch (code) {
            case FFX_API_RETURN_OK:
                return SR_RETURN_CODE_OK;
            case FFX_API_RETURN_ERROR_PARAMETER:
                return SR_RETURN_CODE_INVALID_ARGUMENT;
            case FFX_API_RETURN_NO_PROVIDER:
            case FFX_API_RETURN_PROVIDER_NO_SUPPORT_NEW_DESCTYPE:
                return SR_RETURN_CODE_UNSUPPORTED;
            default:
                return SR_RETURN_CODE_ERROR;
        }
    }
}

extern "C" {
    SR_API SRReturnCode srFfxApiCreateUpscaleContext(
        SRUpscaleContext *context,
        const SRCreateUpscaleContextDesc *desc) {
        if (!context || !desc) {
            return SR_RETURN_CODE_NULL_POINTER;
        }
        if (desc->renderApiType != SR_RENDER_API_TYPE_VULKAN) {
            return SR_RETURN_CODE_UNSUPPORTED_RENDER_API;
        }
        const auto &vk = desc->renderDeviceInfo.vulkan;
        if (!vk.device || !vk.physicalDevice || !vk.deviceProcAddr) {
            return SR_RETURN_CODE_INVALID_ARGUMENT;
        }
        context->desc = *desc;
        context->userContext = new(std::nothrow) SRFfxApiPrivateData();
        return context->userContext ? SR_RETURN_CODE_OK : SR_RETURN_CODE_ERROR;
    }

    SR_API SRReturnCode srFfxApiInitUpscaleContext(SRUpscaleContext *context) try {
        if (!context || !context->userContext) {
            return SR_RETURN_CODE_NULL_POINTER;
        }
        auto &data = *static_cast<SRFfxApiPrivateData *>(context->userContext);
        if (data.module) {
            return SR_RETURN_CODE_INVALID_ARGUMENT;
        }
        const auto &desc = context->desc;
        const char *dllPath = nullptr;
        srParamsGetString(&desc.extraParams, SR_FFX_API_DLL_PATH_PARAM, &dllPath, nullptr);
        const auto path = utf8ToWide(dllPath);
        if (path.empty()) {
            return SR_RETURN_CODE_INVALID_ARGUMENT;
        }
        data.module = LoadLibraryExW(path.c_str(), nullptr,
                                     LOAD_LIBRARY_SEARCH_DLL_LOAD_DIR | LOAD_LIBRARY_SEARCH_DEFAULT_DIRS);
        if (!data.module) {
            report(&desc, SR_MESSAGE_TYPE_ERROR, L"无法加载 amd_fidelityfx_loader_vk.dll");
            return SR_RETURN_CODE_CANNOT_FIND_LIBRARY;
        }
        ffxLoadFunctions(&data.functions, data.module);
        if (!data.functions.CreateContext || !data.functions.DestroyContext ||
            !data.functions.Query || !data.functions.Dispatch) {
            return SR_RETURN_CODE_INVALID_PROVIDER_LIBRARY;
        }

        const auto &vk = desc.renderDeviceInfo.vulkan;
        ffxCreateContextDescUpscaleVersion version = {};
        version.header.type = FFX_API_CREATE_CONTEXT_DESC_TYPE_UPSCALE_VERSION;
        version.version = FFX_UPSCALER_VERSION;
        ffxCreateBackendVKDesc backend = {};
        backend.header.type = FFX_API_CREATE_CONTEXT_DESC_TYPE_BACKEND_VK;
        backend.header.pNext = &version.header;
        backend.deviceContext = {vk.device, vk.physicalDevice, reinterpret_cast<PFN_vkGetDeviceProcAddr>(vk.deviceProcAddr)};
        ffxCreateContextDescUpscale create = {};
        create.header.type = FFX_API_CREATE_CONTEXT_DESC_TYPE_UPSCALE;
        create.header.pNext = &backend.header;
        create.flags = toFfxCreateFlags(desc.flags);
        create.maxRenderSize = {desc.renderSize.x, desc.renderSize.y};
        create.maxUpscaleSize = {desc.upscaledSize.x, desc.upscaledSize.y};
        create.fpMessage = reinterpret_cast<ffxApiMessage>(desc.messageCallback);

        ffxContext created = nullptr;
        auto code = data.functions.CreateContext(&created, &create.header, nullptr);
        if (code != FFX_API_RETURN_OK) {
            report(&desc, SR_MESSAGE_TYPE_ERROR, (L"创建 FSR4 Vulkan 上下文失败，错误码：" + std::to_wstring(code)).c_str());
            return fromFfxReturnCode(code);
        }
        data.context = created;

        // 同一 DLL 也提供 FSR 2/3。检查实际选中的版本，不能用 SDK 头文件版本代替。
        ffxQueryGetProviderVersion query = {};
        query.header.type = FFX_API_QUERY_DESC_TYPE_GET_PROVIDER_VERSION;
        code = data.functions.Query(&data.context, &query.header);
        if (code != FFX_API_RETURN_OK) {
            return fromFfxReturnCode(code);
        }
        unsigned major, minor, patch;
        if (!query.versionName || std::sscanf(query.versionName, "%u.%u.%u", &major, &minor, &patch) != 3 || major != 4) {
            report(&desc, SR_MESSAGE_TYPE_ERROR, L"当前 Vulkan 设备未选中 FSR 4 provider");
            return SR_RETURN_CODE_UNSUPPORTED;
        }
        data.version.versionId = query.versionId;
        data.version.versionNumber = FFX_UPSCALER_MAKE_VERSION(major, minor, patch);
        report(&desc, SR_MESSAGE_TYPE_INFO, (L"FSR Vulkan provider: " + utf8ToWide(query.versionName)).c_str());
        return SR_RETURN_CODE_OK;
    } catch (...) {
        return SR_RETURN_CODE_UNEXPECTED_ERROR;
    }

    SR_API SRReturnCode srFfxApiDestroyUpscaleContext(SRUpscaleContext *context) {
        if (!context || !context->userContext) {
            return SR_RETURN_CODE_NULL_POINTER;
        }

        auto *privateData = static_cast<SRFfxApiPrivateData *>(context->userContext);
        if (privateData->context) {
            const ffxReturnCode_t code = privateData->functions.DestroyContext(
                &privateData->context,
                nullptr);
            if (code != FFX_API_RETURN_OK) {
                return fromFfxReturnCode(code);
            }
            privateData->context = nullptr;
        }
        if (privateData->module && !FreeLibrary(privateData->module)) {
            return SR_RETURN_CODE_UNEXPECTED_ERROR;
        }
        privateData->module = nullptr;
        delete privateData;
        context->userContext = nullptr;
        return SR_RETURN_CODE_OK;
    }

    SR_API SRReturnCode srFfxApiQueryUpscale(
        SRUpscaleContext *context,
        SRUpscaleContextQueryResult *result,
        SRUpscaleContextQueryType queryType) {
        if (!context || !context->userContext || !result) {
            return SR_RETURN_CODE_NULL_POINTER;
        }
        auto *privateData = static_cast<SRFfxApiPrivateData *>(context->userContext);
        if (!privateData->version.versionNumber) {
            return SR_RETURN_CODE_UNSUPPORTED;
        }

        switch (queryType) {
            case SR_UPSCALE_CONTEXT_QUERY_VERSION_INFO: {
                result->type = queryType;
                result->data = &privateData->version;
                return SR_RETURN_CODE_OK;
            }
            case SR_UPSCALE_CONTEXT_QUERY_GPU_MEMORY_INFO: {
                static thread_local SRQueryGpuMemoryResult memoryResult = {};
                FfxApiEffectMemoryUsage usage = {};
                ffxQueryDescUpscaleGetGPUMemoryUsage query = {};
                query.header.type =
                        FFX_API_QUERY_DESC_TYPE_UPSCALE_GPU_MEMORY_USAGE;
                query.gpuMemoryUsageUpscaler = &usage;
                const ffxReturnCode_t code = privateData->functions.Query(
                    &privateData->context,
                    &query.header);
                if (code != FFX_API_RETURN_OK) {
                    return fromFfxReturnCode(code);
                }
                memoryResult.gpuMemory = usage.totalUsageInBytes;
                result->type = queryType;
                result->data = &memoryResult;
                return SR_RETURN_CODE_OK;
            }
            case SR_UPSCALE_CONTEXT_QUERY_AVAILABLE: {
                static thread_local SRQueryAvailabilityResult availabilityResult = {};
                availabilityResult.isAvailable = true;
                result->type = queryType;
                result->data = &availabilityResult;
                return SR_RETURN_CODE_OK;
            }
            default:
                return SR_RETURN_CODE_UNSUPPORTED;
        }
    }

    SR_API SRReturnCode srFfxApiDispatchUpscale(
        SRUpscaleContext *context,
        const SRDispatchUpscaleDesc *desc) {
        if (!context || !context->userContext || !desc) {
            return SR_RETURN_CODE_NULL_POINTER;
        }
        if (desc->commandList.renderApiType != SR_RENDER_API_TYPE_VULKAN) {
            return SR_RETURN_CODE_UNSUPPORTED_RENDER_API;
        }
        if (!desc->commandList.apiCommandBuffer.vulkan.commandBuffer) {
            return SR_RETURN_CODE_INVALID_ARGUMENT;
        }

        auto *privateData = static_cast<SRFfxApiPrivateData *>(context->userContext);
        if (!privateData->version.versionNumber) {
            return SR_RETURN_CODE_UNSUPPORTED;
        }
        ffxDispatchDescUpscale dispatchDesc = {};
        dispatchDesc.header.type = FFX_API_DISPATCH_DESC_TYPE_UPSCALE;
        dispatchDesc.commandList = desc->commandList.apiCommandBuffer.vulkan.commandBuffer;
        dispatchDesc.color = toFfxResource(desc->color, FFX_API_RESOURCE_STATE_COMPUTE_READ);
        dispatchDesc.depth = toFfxResource(desc->depth, FFX_API_RESOURCE_STATE_COMPUTE_READ);
        dispatchDesc.motionVectors = toFfxResource(desc->motionVectors, FFX_API_RESOURCE_STATE_COMPUTE_READ);
        dispatchDesc.exposure = toFfxResource(desc->exposure, FFX_API_RESOURCE_STATE_COMPUTE_READ);
        dispatchDesc.reactive = toFfxResource(desc->reactive, FFX_API_RESOURCE_STATE_COMPUTE_READ);
        dispatchDesc.transparencyAndComposition = toFfxResource(
            desc->transparencyAndComposition,
            FFX_API_RESOURCE_STATE_COMPUTE_READ);
        dispatchDesc.output = toFfxResource(desc->output, FFX_API_RESOURCE_STATE_UNORDERED_ACCESS);
        dispatchDesc.jitterOffset = {desc->jitterOffset.x, desc->jitterOffset.y};
        dispatchDesc.motionVectorScale = {desc->motionVectorScale.x, desc->motionVectorScale.y};
        dispatchDesc.renderSize = {desc->renderSize.x, desc->renderSize.y};
        dispatchDesc.upscaleSize = {desc->upscaleSize.x, desc->upscaleSize.y};
        dispatchDesc.enableSharpening = desc->enableSharpening;
        dispatchDesc.sharpness = desc->sharpness;
        dispatchDesc.frameTimeDelta = desc->frameTimeDelta;
        dispatchDesc.preExposure = desc->preExposure;
        dispatchDesc.reset = desc->reset;
        dispatchDesc.cameraNear = desc->cameraNear;
        dispatchDesc.cameraFar = desc->cameraFar;
        dispatchDesc.cameraFovAngleVertical = desc->cameraFovAngleVertical;
        dispatchDesc.viewSpaceToMetersFactor = desc->viewSpaceToMetersFactor;
        dispatchDesc.flags = desc->flags;

        return fromFfxReturnCode(privateData->functions.Dispatch(
            &privateData->context,
            &dispatchDesc.header));
    }

    SR_API SRUpscaleContextCallbacks srGetFfxApiUpscaleCallbacks() {
        static SRUpscaleContextCallbacks callbacks = {
            .pCreate = srFfxApiCreateUpscaleContext,
            .pInit = srFfxApiInitUpscaleContext,
            .pDestroy = srFfxApiDestroyUpscaleContext,
            .pQuery = reinterpret_cast<SRQueryFunc>(srFfxApiQueryUpscale),
            .pDispatchUpscale = srFfxApiDispatchUpscale,
            .pShutdown = nullptr,
        };
        return callbacks;
    }
}

#endif
