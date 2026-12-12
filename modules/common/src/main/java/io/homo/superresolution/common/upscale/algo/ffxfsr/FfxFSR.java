/*
 * Super Resolution
 * Copyright (c) 2025-2026. 187J3X1-114514
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package io.homo.superresolution.common.upscale.algo.ffxfsr;

import io.homo.superresolution.api.InitializationDescription;
import io.homo.superresolution.common.SuperResolution;
import io.homo.superresolution.common.config.SuperResolutionConfig;
import io.homo.superresolution.common.upscale.SRApiAlgorithm;
import io.homo.superresolution.common.upscale.interoplayer.InteropDispatchResource;
import io.homo.superresolution.common.upscale.interoplayer.InteropResourceAccess;
import io.homo.superresolution.common.upscale.interoplayer.VulkanCommandContext;
import io.homo.superresolution.core.NativeLibManager;
import io.homo.superresolution.core.RenderSystems;
import io.homo.superresolution.core.SuperResolutionConstants;
import io.homo.superresolution.core.graphics.vulkan.VkReflectionHelper;
import io.homo.superresolution.core.graphics.vulkan.VulkanDevice;
import io.homo.superresolution.srapi.*;
import org.joml.Vector2f;
import org.joml.Vector2i;

import java.nio.file.Path;
import java.util.EnumSet;

import static io.homo.superresolution.api.interop.InteropResourceType.*;

public class FfxFSR extends SRApiAlgorithm {

    private FSRVersion version;

    @Override
    protected void recreateSRApiContext(InitializationDescription desc, InteropResourceAccess resources) {
        FSRVersion configured = SuperResolutionConfig.SPECIAL.FSR.VERSION.get();
        version = configured.resolve();
        if (version != configured) {
            SuperResolution.LOGGER.warn("FSR 4 Vulkan is unavailable or missing runtime libraries; using FSR 2");
        }
        boolean fsr4 = version == FSRVersion.V4;
        var library = fsr4 ? NativeLibManager.LIB_SUPER_RESOLUTION_FSR4 : NativeLibManager.LIB_SUPER_RESOLUTION_FSR;
        if (library == null) {
            throw new IllegalStateException("FSR native library not available");
        }
        Path directory = SuperResolutionConstants.NATIVE_LIBRARIES_DIR.getPath().toAbsolutePath();
        String entry = fsr4 ? "srGetFfxFSR4UpscaleProviders" : "srGetFfxFSRUpscaleProviders";
        SRReturnCode loadCode = SuperResolutionNativeAPI.srLoadUpscaleProvidersFromLibrary(
                library.getTargetPath(directory).toString(), entry, entry + "Count");
        if (loadCode != SRReturnCode.OK) {
            throw new IllegalStateException("Failed to load FSR provider: " + loadCode);
        }

        try (SRUpscaleProvider provider = new SRUpscaleProvider(0)) {
            VulkanDevice vulkanDevice = RenderSystems.vulkan().device();
            vulkanDevice.getMainQueue().waitIdle();
            SRReturnCode providerCode = SuperResolutionNativeAPI.srGetUpscaleProvider(provider, version.providerId);
            if (providerCode != SRReturnCode.OK) {
                throw new IllegalStateException("Failed to acquire FSR provider: " + providerCode);
            }

            EnumSet<SRUpscaleContextCreateFlags> flags = EnumSet.noneOf(SRUpscaleContextCreateFlags.class);
            flags.add(SRUpscaleContextCreateFlags.ENABLE_DEBUG);
            if (desc.isAutoExposure()) {
                flags.add(SRUpscaleContextCreateFlags.ENABLE_AUTO_EXPOSURE);
            }
            if (desc.isHdrInput()) {
                flags.add(SRUpscaleContextCreateFlags.ENABLE_HDR);
            }
            if (desc.isMotionJittered()) {
                flags.add(SRUpscaleContextCreateFlags.ENABLE_MOTION_VECTORS_JITTERED);
            }
            if (desc.isDepthInverted()) {
                flags.add(SRUpscaleContextCreateFlags.ENABLE_DEPTH_INVERTED);
            }
            try (
                    SRCreateUpscaleContextDesc upscaleContextDesc = SRCreateUpscaleContextDesc.createVulkan(
                            new SRVulkanDeviceInfo(
                                    RenderSystems.vulkan().getVulkanInstance(),
                                    vulkanDevice.getPhysicalDevice(),
                                    vulkanDevice.getVkDevice(),
                                    null,
                                    vulkanDevice.getVkDevice().getCapabilities().vkGetDeviceProcAddr,
                                    VkReflectionHelper.getVkGetInstanceProcAddr()
                            ),
                            new Vector2i(resources.outputTexture().getWidth(), resources.outputTexture().getHeight()),
                            new Vector2i(resources.executionTexture(Color).getWidth(), resources.executionTexture(Color).getHeight()),
                            flags
                    )
            ) {
                if (fsr4) {
                    SRReturnCode pathCode = upscaleContextDesc.getExtraParams().setString(
                            "ffxApiDllPath", directory.resolve(FSRVersion.LOADER_DLL).toString());
                    if (pathCode != SRReturnCode.OK) {
                        throw new IllegalStateException("Failed to configure FSR 4 loader: " + pathCode);
                    }
                }
                this.context = new SRUpscaleContext(0);
                SRReturnCode createUpscaleContextCode = SuperResolutionNativeAPI.srCreateUpscaleContext(context, provider, upscaleContextDesc);
                if (createUpscaleContextCode != SRReturnCode.OK) {
                    SuperResolution.LOGGER.error("Failed to create upscale context. Return code: {}", createUpscaleContextCode);
                    context = null;
                    throw new RuntimeException("Failed to create upscale context");
                }
                SRReturnCode initUpscaleContextCode = SuperResolutionNativeAPI.srInitUpscaleContext(context);
                if (initUpscaleContextCode != SRReturnCode.OK) {
                    SuperResolution.LOGGER.error("Failed to initialize upscale context. Return code: {}", initUpscaleContextCode);
                    RuntimeException failure = new RuntimeException("Failed to initialize upscale context");
                    try {
                        destroySRApiContext();
                    } catch (Throwable cleanupFailure) {
                        failure.addSuppressed(cleanupFailure);
                    }
                    throw failure;
                }
            }
        }
    }

    @Override
    protected void destroySRApiContext() {
        if (context == null) {
            return;
        }

        SRReturnCode code = context.destroy();
        if (code != SRReturnCode.OK) {
            SuperResolution.LOGGER.error("Failed to destroy FSR context: {}", code);
            throw new RuntimeException("Failed to destroy FSR context: " + code);
        }
        context = null;
    }

    @Override
    protected boolean dispatchSRApiContext(
            InteropDispatchResource<VulkanCommandContext> resource
    ) {
        try (SRDispatchUpscaleDesc desc = new SRDispatchUpscaleDesc()) {
            desc.setCommandBuffer(SRDispatchCommandBufferInfo.createVulkan(resource.commandContext().nativeCommandBuffer()));
            desc.setColor(new SRTextureResource(resource.resources().get(Color)));
            desc.setDepth(new SRTextureResource(resource.resources().get(Depth)));
            desc.setMotionVectors(new SRTextureResource(resource.resources().get(MotionVectors)));
            if (resource.resources().has(Exposure)) {
                desc.setExposure(new SRTextureResource(resource.resources().get(Exposure)));
            }
            desc.setOutput(new SRTextureResource(resource.resources().get(OutputColor)));
            desc.setJitterOffset(new Vector2f(resource.frameData().jitterOffset()));
            desc.setMotionVectorScale(new Vector2f(resource.frameData().renderSize()));
            desc.setRenderSize(new Vector2i(resource.frameData().renderWidth(), resource.frameData().renderHeight()));
            desc.setUpscaleSize(new Vector2i(resource.frameData().screenWidth(), resource.frameData().screenHeight()));
            desc.setFrameTimeDelta(resource.frameData().frameTimeDelta());
            desc.setEnableSharpening(true);
            desc.setSharpness(SuperResolutionConfig.getSharpness());
            desc.setPreExposure(resource.frameData().preExposure());
            desc.setCameraNear(resource.frameData().cameraNear());
            desc.setCameraFar(resource.frameData().cameraFar());
            desc.setCameraFovAngleVertical((float) Math.toRadians(resource.frameData().verticalFov()));
            desc.setViewSpaceToMetersFactor(1.0f);
            desc.setReset(consumeHistoryReset());
            desc.setFlags(version == FSRVersion.V4 ? 0 : 1);

            SRReturnCode code = SuperResolutionNativeAPI.srDispatchUpscale(context, desc);
            if (code != SRReturnCode.OK) {
                SuperResolution.LOGGER.error("FSR dispatch failed with code: {}", code);
            }
            return code == SRReturnCode.OK;
        }
    }

}
