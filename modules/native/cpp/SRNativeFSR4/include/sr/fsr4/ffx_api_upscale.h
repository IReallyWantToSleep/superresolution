#pragma once

#include "sr/sr_api.h"

#ifdef __cplusplus
extern "C" {
    #endif

    // Vulkan loader 的绝对路径，upscaler DLL 必须放在同一目录。
    #define SR_FFX_API_DLL_PATH_PARAM "ffxApiDllPath"

    SR_API SRUpscaleContextCallbacks srGetFfxApiUpscaleCallbacks();

    #ifdef __cplusplus
}
#endif
