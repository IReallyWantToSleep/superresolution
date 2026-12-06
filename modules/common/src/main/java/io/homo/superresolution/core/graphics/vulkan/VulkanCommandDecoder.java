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

package io.homo.superresolution.core.graphics.vulkan;

import io.homo.superresolution.core.graphics.impl.buffer.BufferDescription;
import io.homo.superresolution.core.graphics.impl.buffer.BufferUsage;
import io.homo.superresolution.core.graphics.impl.buffer.BufferUsages;
import io.homo.superresolution.core.graphics.impl.buffer.IBuffer;
import io.homo.superresolution.core.graphics.impl.command.*;
import io.homo.superresolution.core.graphics.impl.device.IDevice;
import io.homo.superresolution.core.graphics.impl.pipeline.ComputePipeline;
import io.homo.superresolution.core.graphics.impl.pipeline.GraphicsPipeline;
import io.homo.superresolution.core.graphics.impl.pipeline.PipelineDescriptorSet;
import io.homo.superresolution.core.graphics.impl.pipeline.RenderPass;
import io.homo.superresolution.core.graphics.impl.shader.uniform.ShaderResourceAccess;
import io.homo.superresolution.core.graphics.impl.shader.uniform.ShaderResourceDescription;
import io.homo.superresolution.core.graphics.impl.texture.ITexture;
import io.homo.superresolution.core.graphics.impl.texture.ITextureView;
import io.homo.superresolution.core.graphics.impl.texture.TextureFormat;
import io.homo.superresolution.core.graphics.impl.vertex.IVertexBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.*;

import java.nio.ByteBuffer;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.Map;

import static org.lwjgl.vulkan.KHRDynamicRendering.*;
import static org.lwjgl.vulkan.VK10.*;

public class VulkanCommandDecoder implements ICommandDecoder {
    private VulkanDevice vulkanDevice;
    private final Map<TextureFormat, Integer> optimalTilingFeatures = new EnumMap<>(TextureFormat.class);

    public VulkanCommandDecoder(VulkanDevice vulkanDevice) {
        this.vulkanDevice = vulkanDevice;
    }

    private static int vkLayoutFor(ResourceAccessType access) {
        return switch (access) {
            case UNDEFINED -> VK_IMAGE_LAYOUT_UNDEFINED;
            case SAMPLED_READ -> VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
            case STORAGE_READ, STORAGE_WRITE, STORAGE_READ_WRITE -> VK_IMAGE_LAYOUT_GENERAL;
            case COLOR_ATTACHMENT_WRITE -> VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL;
            case DEPTH_ATTACHMENT_WRITE -> VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL;
            case TRANSFER_SRC -> VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL;
            case TRANSFER_DST -> VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;
        };
    }

    private static int vkStageFor(ResourceAccessType access) {
        return switch (access) {
            case UNDEFINED -> VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT;
            case SAMPLED_READ, STORAGE_READ, STORAGE_WRITE, STORAGE_READ_WRITE ->
                    VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT | VK_PIPELINE_STAGE_VERTEX_SHADER_BIT | VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT;
            case COLOR_ATTACHMENT_WRITE -> VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
            case DEPTH_ATTACHMENT_WRITE ->
                    VK_PIPELINE_STAGE_EARLY_FRAGMENT_TESTS_BIT | VK_PIPELINE_STAGE_LATE_FRAGMENT_TESTS_BIT;
            case TRANSFER_SRC, TRANSFER_DST -> VK_PIPELINE_STAGE_TRANSFER_BIT;
        };
    }

    private static int vkStageFor(ResourceAccessType access, int bindPoint) {
        return switch (access) {
            case SAMPLED_READ, STORAGE_READ, STORAGE_WRITE, STORAGE_READ_WRITE -> {
                if (bindPoint == VK_PIPELINE_BIND_POINT_COMPUTE) {
                    yield VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT;
                }
                yield VK_PIPELINE_STAGE_VERTEX_SHADER_BIT | VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT;
            }
            default -> vkStageFor(access);
        };
    }

    private static int vkAccessFor(ResourceAccessType access) {
        return switch (access) {
            case UNDEFINED -> 0;
            case SAMPLED_READ, STORAGE_READ -> VK_ACCESS_SHADER_READ_BIT;
            case STORAGE_WRITE -> VK_ACCESS_SHADER_WRITE_BIT;
            case STORAGE_READ_WRITE -> VK_ACCESS_SHADER_READ_BIT | VK_ACCESS_SHADER_WRITE_BIT;
            case COLOR_ATTACHMENT_WRITE -> VK_ACCESS_COLOR_ATTACHMENT_READ_BIT | VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT;
            case DEPTH_ATTACHMENT_WRITE -> VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_READ_BIT | VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT;
            case TRANSFER_SRC -> VK_ACCESS_TRANSFER_READ_BIT;
            case TRANSFER_DST -> VK_ACCESS_TRANSFER_WRITE_BIT;
        };
    }

    private static int vkStageFor(BufferUsage usage) {
        return switch (usage) {
            case StaticDraw, DynamicDraw -> VK_PIPELINE_STAGE_VERTEX_INPUT_BIT;
            case Ubo ->
                    VK_PIPELINE_STAGE_VERTEX_SHADER_BIT | VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT | VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT;
            case TransferSrc, TransferDst -> VK_PIPELINE_STAGE_TRANSFER_BIT;
        };
    }

    private static int vkStageFor(BufferUsages usages) {
        int flags = 0;
        for (BufferUsage usage : usages.getUsages()) {
            flags |= vkStageFor(usage);
        }
        return flags;
    }

    private static int vkAccessFor(BufferUsage usage) {
        return switch (usage) {
            case StaticDraw, DynamicDraw -> VK_ACCESS_VERTEX_ATTRIBUTE_READ_BIT | VK_ACCESS_INDEX_READ_BIT;
            case Ubo -> VK_ACCESS_UNIFORM_READ_BIT;
            case TransferSrc -> VK_ACCESS_TRANSFER_READ_BIT;
            case TransferDst -> VK_ACCESS_TRANSFER_WRITE_BIT;
        };
    }

    private static int vkAccessFor(BufferUsages usages) {
        int flags = 0;
        for (BufferUsage usage : usages.getUsages()) {
            flags |= vkAccessFor(usage);
        }
        return flags;
    }

    private static int vkPostTransferStageFor(BufferUsages usages) {
        int flags = 0;
        for (BufferUsage usage : usages.getUsages()) {
            if (usage != BufferUsage.TransferDst && usage != BufferUsage.TransferSrc) {
                flags |= vkStageFor(usage);
            }
        }
        return flags;
    }

    private static int vkPostTransferAccessFor(BufferUsages usages) {
        int flags = 0;
        for (BufferUsage usage : usages.getUsages()) {
            if (usage != BufferUsage.TransferDst && usage != BufferUsage.TransferSrc) {
                flags |= vkAccessFor(usage);
            }
        }
        return flags;
    }

    private static VulkanResourceState vkStateFor(ResourceAccessType access) {
        return new VulkanResourceState(
                vkLayoutFor(access),
                vkAccessFor(access),
                vkStageFor(access),
                access
        );
    }

    private static VulkanResourceState vkStateFor(ResourceAccessType access, int bindPoint) {
        return new VulkanResourceState(
                vkLayoutFor(access),
                vkAccessFor(access),
                vkStageFor(access, bindPoint),
                access
        );
    }

    private void beginLabel(VkCommandBuffer commandBuffer, String label) {
        vulkanDevice.beginDebugLabel(commandBuffer, label);
    }

    private void endLabel(VkCommandBuffer commandBuffer) {
        vulkanDevice.endDebugLabel(commandBuffer);
    }

    private void insertLabel(VkCommandBuffer commandBuffer, String label) {
        vulkanDevice.insertDebugLabel(commandBuffer, label);
    }

    private void withLabel(VkCommandBuffer commandBuffer, String label, Runnable action) {
        beginLabel(commandBuffer, label);
        try {
            action.run();
        } finally {
            endLabel(commandBuffer);
        }
    }

    @Override
    public ResourceStateTracker getStateTracker() {
        return new ResourceStateTracker();
    }

    @Override
    public void declareExternalResource(ITexture texture, ResourceAccessType currentState) {
        if (!(texture instanceof VulkanExternalTexture ext)) {
            throw new IllegalArgumentException(
                    "declareExternalResource: 仅允许外部导入纹理 (VulkanExternalTexture)");
        }
        VulkanResourceState state = vkStateFor(currentState);
        if (ext.isFixedLayout()) {
            state = new VulkanResourceState(ext.getCurrentLayout(), state.accessMask(),
                    state.stageMask(), state.accessType());
        }
        ext.setCurrentResourceState(state);
    }

    @Override
    public void restoreExternalResource(ICommandBuffer commandBuffer, ITexture texture, ResourceAccessType targetState) {
        if (!(texture instanceof VulkanExternalTexture ext)) {
            throw new IllegalArgumentException(
                    "restoreExternalResource: 仅允许外部导入纹理 (VulkanExternalTexture)");
        }
        VulkanCommandBuffer vcb = (VulkanCommandBuffer) commandBuffer;
        VkCommandBuffer cmd = vcb.getNativeCommandBuffer();
        memoryBarrier(vcb, MemoryBarrierType.ALL);
        transitionTexture(cmd, ext, vkStateFor(targetState), "Restore External Resource Barrier");
    }

    @Override
    public void clearTextureRGBA(ICommandBuffer commandBuffer, ITexture texture, float[] color) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkClearColorValue clearColor = VkClearColorValue.calloc(stack);
            clearColor.float32(0, color[0]);
            clearColor.float32(1, color[1]);
            clearColor.float32(2, color[2]);
            clearColor.float32(3, color[3]);
            VulkanTexture vulkanTexture = (VulkanTexture) texture;
            long imageHandle = vulkanTexture.handle();
            VulkanCommandBuffer vulkanCommandBuffer = (VulkanCommandBuffer) commandBuffer;
            VkCommandBuffer commandBufferHandle = vulkanCommandBuffer.getNativeCommandBuffer();
            memoryBarrier(vulkanCommandBuffer, MemoryBarrierType.ALL);
            transitionTexture(commandBufferHandle, texture, ResourceAccessType.TRANSFER_DST);
            VkImageSubresourceRange range = VkImageSubresourceRange.calloc(stack);
            range.aspectMask(VK_IMAGE_ASPECT_COLOR_BIT);
            range.baseMipLevel(0);
            range.levelCount(1);
            range.baseArrayLayer(0);
            range.layerCount(1);
            withLabel(commandBufferHandle, "Clear Texture", () -> vkCmdClearColorImage(
                    commandBufferHandle,
                    imageHandle,
                    copyLayout(texture, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL),
                    clearColor,
                    range
            ));
            markTextureState(texture, ResourceAccessType.TRANSFER_DST);
            memoryBarrier(vulkanCommandBuffer, MemoryBarrierType.ALL);
        }
    }

    @Override
    public void clearTextureDepth(ICommandBuffer commandBuffer, ITexture texture, float depth) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkClearDepthStencilValue clearDepth = VkClearDepthStencilValue.calloc(stack);
            clearDepth.depth(depth);
            clearDepth.stencil(0);
            VulkanTexture vulkanTexture = (VulkanTexture) texture;
            long imageHandle = vulkanTexture.handle();
            VulkanCommandBuffer vulkanCommandBuffer = (VulkanCommandBuffer) commandBuffer;
            VkCommandBuffer commandBufferHandle = vulkanCommandBuffer.getNativeCommandBuffer();
            memoryBarrier(vulkanCommandBuffer, MemoryBarrierType.ALL);
            transitionTexture(commandBufferHandle, texture, ResourceAccessType.TRANSFER_DST);
            VkImageSubresourceRange range = VkImageSubresourceRange.calloc(stack);
            range.aspectMask(VK_IMAGE_ASPECT_DEPTH_BIT);
            range.baseMipLevel(0);
            range.levelCount(1);
            range.baseArrayLayer(0);
            range.layerCount(1);

            withLabel(commandBufferHandle, "Clear Texture Depth", () -> vkCmdClearDepthStencilImage(
                    commandBufferHandle,
                    imageHandle,
                    copyLayout(texture, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL),
                    clearDepth,
                    range
            ));
            markTextureState(texture, ResourceAccessType.TRANSFER_DST);
            memoryBarrier(vulkanCommandBuffer, MemoryBarrierType.ALL);
        }
    }

    @Override
    public void clearTextureStencil(ICommandBuffer commandBuffer, ITexture texture, int stencil) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkClearDepthStencilValue clearStencil = VkClearDepthStencilValue.calloc(stack);
            clearStencil.depth(1.0f);
            clearStencil.stencil(stencil);
            VulkanTexture vulkanTexture = (VulkanTexture) texture;
            long imageHandle = vulkanTexture.handle();
            VulkanCommandBuffer vulkanCommandBuffer = (VulkanCommandBuffer) commandBuffer;
            VkCommandBuffer commandBufferHandle = vulkanCommandBuffer.getNativeCommandBuffer();
            memoryBarrier(vulkanCommandBuffer, MemoryBarrierType.ALL);
            transitionTexture(commandBufferHandle, texture, ResourceAccessType.TRANSFER_DST);
            VkImageSubresourceRange range = VkImageSubresourceRange.calloc(stack);
            range.aspectMask(VK_IMAGE_ASPECT_STENCIL_BIT);
            range.baseMipLevel(0);
            range.levelCount(1);
            range.baseArrayLayer(0);
            range.layerCount(1);

            withLabel(commandBufferHandle, "Clear Texture Stencil", () -> vkCmdClearDepthStencilImage(
                    commandBufferHandle,
                    imageHandle,
                    copyLayout(texture, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL),
                    clearStencil,
                    range
            ));
            markTextureState(texture, ResourceAccessType.TRANSFER_DST);
            memoryBarrier(vulkanCommandBuffer, MemoryBarrierType.ALL);
        }
    }

    @Override
    public void copyTexture(ICommandBuffer commandBuffer, ITexture src, ITexture dst, int srcX0, int srcY0, int srcX1, int srcY1, int srcLevel, int dstX0, int dstY0, int dstX1, int dstY1, int dstLevel) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            long srcHandle = resolveImageHandle(src);
            long dstHandle = resolveImageHandle(dst);
            VulkanCommandBuffer vulkanCommandBuffer = (VulkanCommandBuffer) commandBuffer;
            VkCommandBuffer commandBufferHandle = vulkanCommandBuffer.getNativeCommandBuffer();
            memoryBarrier(vulkanCommandBuffer, MemoryBarrierType.ALL);
            transitionTexture(commandBufferHandle, src, ResourceAccessType.TRANSFER_SRC);
            transitionTexture(commandBufferHandle, dst, ResourceAccessType.TRANSFER_DST);

            VkImageCopy.Buffer copyRegion = VkImageCopy.calloc(1, stack);
            copyRegion.srcSubresource().aspectMask(resolveAspectMask(src));
            copyRegion.srcSubresource().mipLevel(srcLevel);
            copyRegion.srcSubresource().baseArrayLayer(0);
            copyRegion.srcSubresource().layerCount(1);
            copyRegion.srcOffset().set(srcX0, srcY0, 0);
            copyRegion.dstSubresource().aspectMask(resolveAspectMask(dst));
            copyRegion.dstSubresource().mipLevel(dstLevel);
            copyRegion.dstSubresource().baseArrayLayer(0);
            copyRegion.dstSubresource().layerCount(1);
            copyRegion.dstOffset().set(dstX0, dstY0, 0);
            copyRegion.extent().set(
                    Math.max(0, srcX1 - srcX0),
                    Math.max(0, srcY1 - srcY0),
                    1
            );
            int srcLayout = copyLayout(src, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
            int dstLayout = copyLayout(dst, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL);

            withLabel(commandBufferHandle, "Copy Texture", () -> vkCmdCopyImage(
                    commandBufferHandle,
                    srcHandle,
                    srcLayout,
                    dstHandle,
                    dstLayout,
                    copyRegion
            ));
            markTextureState(src, ResourceAccessType.TRANSFER_SRC);
            markTextureState(dst, ResourceAccessType.TRANSFER_DST);
            memoryBarrier(vulkanCommandBuffer, MemoryBarrierType.ALL);
        }
    }

    void blitColor(VulkanCommandBuffer commands, ITexture source, ITexture target, int left, int top) {
        var srcFormat = source.getTextureFormat();
        var dstFormat = target.getTextureFormat();
        if (srcFormat.isDepth() || srcFormat.isStencil() || srcFormat.isInteger()
                || dstFormat.isDepth() || dstFormat.isStencil() || dstFormat.isInteger()) {
            throw new IllegalArgumentException("Expected non-integer Iris color targets, got " + srcFormat + " -> " + dstFormat);
        }
        if (left < 0 || top < 0 || left > target.getWidth() - source.getWidth() || top > target.getHeight() - source.getHeight()) {
            throw new IllegalArgumentException("Iris color output region does not fit the target");
        }
        if ((formatFeatures(srcFormat) & VK_FORMAT_FEATURE_BLIT_SRC_BIT) == 0 || (formatFeatures(dstFormat) & VK_FORMAT_FEATURE_BLIT_DST_BIT) == 0) {
            throw new IllegalArgumentException("Device does not support color blit " + srcFormat + " -> " + dstFormat);
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkCommandBuffer handle = commands.getNativeCommandBuffer();
            memoryBarrier(commands, MemoryBarrierType.ALL);
            transitionTexture(handle, source, ResourceAccessType.TRANSFER_SRC);
            transitionTexture(handle, target, ResourceAccessType.TRANSFER_DST);
            var region = VkImageBlit.calloc(1, stack);
            region.srcSubresource().aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).layerCount(1);
            region.dstSubresource().aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).layerCount(1);
            region.srcOffsets(1).set(source.getWidth(), source.getHeight(), 1);
            region.dstOffsets(0).set(left, top, 0);
            region.dstOffsets(1).set(left + source.getWidth(), top + source.getHeight(), 1);
            vkCmdBlitImage(handle, resolveImageHandle(source), copyLayout(source, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL),
                    resolveImageHandle(target), copyLayout(target, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL), region, VK_FILTER_NEAREST);
            markTextureState(source, ResourceAccessType.TRANSFER_SRC);
            markTextureState(target, ResourceAccessType.TRANSFER_DST);
            memoryBarrier(commands, MemoryBarrierType.ALL);
        }
    }

    private int formatFeatures(TextureFormat format) {
        return optimalTilingFeatures.computeIfAbsent(format, key -> {
            try (var stack = MemoryStack.stackPush()) {
                var properties = VkFormatProperties.malloc(stack);
                vkGetPhysicalDeviceFormatProperties(vulkanDevice.getPhysicalDevice(), key.vk(), properties);
                return properties.optimalTilingFeatures();
            }
        });
    }

    @Override
    public void copyBuffer(ICommandBuffer commandBuffer, IBuffer src, IBuffer dst, long srcOffset, long dstOffset, long size) {
        VulkanCommandBuffer vcb = (VulkanCommandBuffer) commandBuffer;
        VkCommandBuffer cmd = vcb.getNativeCommandBuffer();
        memoryBarrier(vcb, MemoryBarrierType.ALL);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkBufferCopy.Buffer copyRegion = VkBufferCopy.calloc(1, stack)
                    .srcOffset(srcOffset)
                    .dstOffset(dstOffset)
                    .size(size);
            withLabel(cmd, "Copy Buffer", () -> vkCmdCopyBuffer(cmd, src.handle(), dst.handle(), copyRegion));
        }
        memoryBarrier(vcb, MemoryBarrierType.ALL);
    }

    @Override
    public void writeToBuffer(ICommandBuffer commandBuffer, IBuffer dst, long dstOffset, long size, ByteBuffer data) {
        if (!(commandBuffer instanceof VulkanCommandBuffer vcb)) {
            throw new IllegalArgumentException("writeToBuffer: invalid commandBuffer type: " + commandBuffer.getClass().getName());
        }
        if (!(dst instanceof VulkanBuffer vkBuffer)) {
            throw new IllegalArgumentException("writeToBuffer: invalid buffer type: " + dst.getClass().getName());
        }
        if (data == null) {
            throw new IllegalArgumentException("writeToBuffer: data must not be null");
        }
        if (dstOffset < 0) {
            throw new IllegalArgumentException("writeToBuffer: dstOffset must not be negative");
        }

        ByteBuffer src = data.duplicate();
        if (size <= 0) {
            return;
        }
        if (dstOffset + size > dst.getSize()) {
            throw new IllegalArgumentException("writeToBuffer: write range exceeds buffer size");
        }

        if (vkBuffer.getUsages().has(BufferUsage.TransferSrc)) {
            vkBuffer.writeHostVisible(src, Math.toIntExact(dstOffset));
            return;
        }

        VulkanBuffer stagingBuffer = new VulkanBuffer(
                vulkanDevice,
                BufferDescription.create()
                        .size(size)
                        .usage(BufferUsage.TransferSrc)
                        .build()
        );
        stagingBuffer.writeHostVisible(src, 0);
        copyBuffer(commandBuffer, stagingBuffer, vkBuffer, 0, dstOffset, size);
        insertTransferWriteBarrier(vcb.getNativeCommandBuffer(), vkBuffer, dstOffset, size, vkPostTransferStageFor(vkBuffer.getUsages()), vkPostTransferAccessFor(vkBuffer.getUsages()));
        vcb.addTransientResource(stagingBuffer);
    }

    @Override
    public void writeToBuffer(ICommandBuffer commandBuffer, IVertexBuffer dst, long dstOffset, ByteBuffer data) {
        if (!(commandBuffer instanceof VulkanCommandBuffer vcb)) {
            throw new IllegalArgumentException("writeToBuffer(IVertexBuffer): invalid commandBuffer type: " + commandBuffer.getClass().getName());
        }
        if (!(dst instanceof VulkanVertexBuffer vkVertexBuffer)) {
            throw new IllegalArgumentException("writeToBuffer(IVertexBuffer): invalid vertexBuffer type: " + dst.getClass().getName());
        }
        if (data == null) {
            throw new IllegalArgumentException("writeToBuffer(IVertexBuffer): data must not be null");
        }
        if (dstOffset < 0) {
            throw new IllegalArgumentException("writeToBuffer(IVertexBuffer): dstOffset must not be negative");
        }

        ByteBuffer src = data.duplicate();
        int size = src.remaining();
        if (size <= 0) {
            return;
        }
        if (dstOffset + size > dst.getSizeInBytes()) {
            throw new IllegalArgumentException("writeToBuffer(IVertexBuffer): write range exceeds buffer size");
        }

        VulkanBuffer stagingBuffer = new VulkanBuffer(
                vulkanDevice,
                BufferDescription.create()
                        .size(size)
                        .usage(BufferUsage.TransferSrc)
                        .build()
        );
        stagingBuffer.writeHostVisible(src, 0);

        VkCommandBuffer cmd = vcb.getNativeCommandBuffer();
        memoryBarrier(vcb, MemoryBarrierType.ALL);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkBufferCopy.Buffer copyRegion = VkBufferCopy.calloc(1, stack)
                    .srcOffset(0)
                    .dstOffset(dstOffset)
                    .size(size);
            withLabel(cmd, "Write To Vertex Buffer", () -> vkCmdCopyBuffer(cmd, stagingBuffer.handle(), vkVertexBuffer.handle(), copyRegion));
        }

        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkBufferMemoryBarrier.Buffer barrier = VkBufferMemoryBarrier.calloc(1, stack)
                    .sType(VK_STRUCTURE_TYPE_BUFFER_MEMORY_BARRIER)
                    .srcAccessMask(VK_ACCESS_TRANSFER_WRITE_BIT)
                    .dstAccessMask(VK_ACCESS_VERTEX_ATTRIBUTE_READ_BIT)
                    .srcQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED)
                    .dstQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED)
                    .buffer(vkVertexBuffer.handle())
                    .offset(dstOffset)
                    .size(size);
            withLabel(cmd, "Vertex Buffer Upload Barrier", () -> vkCmdPipelineBarrier(
                    cmd,
                    VK_PIPELINE_STAGE_TRANSFER_BIT,
                    VK_PIPELINE_STAGE_VERTEX_INPUT_BIT,
                    0,
                    null,
                    barrier,
                    null
            ));
        }

        memoryBarrier(vcb, MemoryBarrierType.ALL);
        vcb.addTransientResource(stagingBuffer);
    }

    @Override
    public void writeToTexture(ICommandBuffer commandBuffer, ITexture texture, ByteBuffer data, int x, int y, int width, int height, int mipLevel) {
        if (!(commandBuffer instanceof VulkanCommandBuffer vcb)) {
            throw new IllegalArgumentException("writeToTexture: invalid commandBuffer type: " + commandBuffer.getClass().getName());
        }
        if (!(texture instanceof VulkanTexture vkTexture)) {
            throw new IllegalArgumentException("writeToTexture: invalid texture type: " + texture.getClass().getName());
        }
        if (data == null) {
            throw new IllegalArgumentException("writeToTexture: data must not be null");
        }
        if (x < 0 || y < 0 || width <= 0 || height <= 0) {
            throw new IllegalArgumentException("writeToTexture: invalid texture region arguments");
        }

        VkCommandBuffer cmd = vcb.getNativeCommandBuffer();

        memoryBarrier(vcb, MemoryBarrierType.ALL);
        transitionTexture(cmd, texture, ResourceAccessType.TRANSFER_DST);

        VulkanBuffer stagingBuffer = new VulkanBuffer(
                vulkanDevice,
                BufferDescription.create()
                        .size(data.remaining())
                        .usage(BufferUsage.TransferSrc)
                        .build()
        );
        stagingBuffer.writeHostVisible(data, 0);

        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkBufferImageCopy.Buffer copyRegion = VkBufferImageCopy.calloc(1, stack)
                    .bufferOffset(0)
                    .bufferRowLength(0)
                    .bufferImageHeight(0)
                    .imageSubresource(VkImageSubresourceLayers.calloc(stack)
                            .aspectMask(vkTexture.getAspectMask())
                            .mipLevel(mipLevel)
                            .baseArrayLayer(0)
                            .layerCount(1))
                    .imageOffset(VkOffset3D.calloc(stack).set(x, y, 0))
                    .imageExtent(VkExtent3D.calloc(stack).set(width, height, 1));

            withLabel(cmd, "Write To Texture", () -> vkCmdCopyBufferToImage(
                    cmd,
                    stagingBuffer.handle(),
                    vkTexture.handle(),
                    copyLayout(texture, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL),
                    copyRegion
            ));
        }

        vcb.addTransientResource(stagingBuffer);
        markTextureState(texture, ResourceAccessType.TRANSFER_DST);
        memoryBarrier(vcb, MemoryBarrierType.ALL);
        if (!vkTexture.usesGeneralLayout()) {
            transitionTexture(cmd, texture, ResourceAccessType.SAMPLED_READ);
        }
    }

    @Override
    public void setViewport(ICommandBuffer commandBuffer, float x, float y, float width, float height) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkViewport.Buffer viewport = VkViewport.calloc(1, stack);
            viewport.x(x);
            viewport.y(y);
            viewport.width(width);
            viewport.height(height);
            viewport.minDepth(0.0f);
            viewport.maxDepth(1.0f);

            VulkanCommandBuffer vulkanCommandBuffer = (VulkanCommandBuffer) commandBuffer;
            VkCommandBuffer commandBufferHandle = vulkanCommandBuffer.getNativeCommandBuffer();

            insertLabel(commandBufferHandle, "Set Viewport");
            vkCmdSetViewport(
                    commandBufferHandle,
                    0,
                    viewport
            );
        }
    }

    @Override
    public void setScissor(ICommandBuffer commandBuffer, int x, int y, int width, int height) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkRect2D.Buffer scissor = VkRect2D.calloc(1, stack);
            scissor.offset().set(x, y);
            scissor.extent().set(width, height);

            VulkanCommandBuffer vulkanCommandBuffer = (VulkanCommandBuffer) commandBuffer;
            VkCommandBuffer commandBufferHandle = vulkanCommandBuffer.getNativeCommandBuffer();

            insertLabel(commandBufferHandle, "Set Scissor");
            vkCmdSetScissor(
                    commandBufferHandle,
                    0,
                    scissor
            );
        }

    }

    @Override
    public void setLineWidth(ICommandBuffer commandBuffer, float width) {
        VulkanCommandBuffer vulkanCommandBuffer = (VulkanCommandBuffer) commandBuffer;
        VkCommandBuffer commandBufferHandle = vulkanCommandBuffer.getNativeCommandBuffer();

        insertLabel(commandBufferHandle, "Set Line Width");
        vkCmdSetLineWidth(
                commandBufferHandle,
                width
        );
    }

    @Override
    public void setBlendConstants(ICommandBuffer commandBuffer, float r, float g, float b, float a) {
        VulkanCommandBuffer vulkanCommandBuffer = (VulkanCommandBuffer) commandBuffer;
        VkCommandBuffer commandBufferHandle = vulkanCommandBuffer.getNativeCommandBuffer();

        float[] blendConstants = new float[]{r, g, b, a};
        insertLabel(commandBufferHandle, "Set Blend Constants");
        vkCmdSetBlendConstants(
                commandBufferHandle,
                blendConstants
        );
    }

    @Override
    public void beginRenderPass(ICommandBuffer commandBuffer, RenderPass renderPass) {
        if (!(commandBuffer instanceof VulkanCommandBuffer vcb)) {
            throw new IllegalArgumentException("beginRenderPass: invalid commandBuffer type: " + commandBuffer.getClass().getName());
        }
        if (renderPass == null) {
            throw new IllegalArgumentException("beginRenderPass: renderPass must not be null");
        }
        if (!(renderPass instanceof VulkanRenderPass vkRenderPass)) {
            throw new IllegalArgumentException("beginRenderPass: invalid renderPass type: " + renderPass.getClass().getName());
        }

        VkCommandBuffer cmd = vcb.getNativeCommandBuffer();
        memoryBarrier(vcb, MemoryBarrierType.ALL);
        VulkanFramebuffer vkFramebuffer = (VulkanFramebuffer) vkRenderPass.frameBuffer();

        ITexture colorAttachment = vkFramebuffer.getColorAttachmentTexture();
        if (colorAttachment != null) {
            transitionTexture(cmd, colorAttachment, ResourceAccessType.COLOR_ATTACHMENT_WRITE);
        }

        ITexture depthAttachment = vkFramebuffer.getDepthAttachmentTexture();
        if (depthAttachment != null) {
            transitionTexture(cmd, depthAttachment, ResourceAccessType.DEPTH_ATTACHMENT_WRITE);
        }

        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkRenderingInfoKHR renderingInfo = VkRenderingInfoKHR.calloc(stack)
                    .sType(VK_STRUCTURE_TYPE_RENDERING_INFO_KHR)
                    .layerCount(1);
            renderingInfo.renderArea().offset().set(0, 0);
            renderingInfo.renderArea().extent().set(vkFramebuffer.getWidth(), vkFramebuffer.getHeight());

            VkRenderingAttachmentInfoKHR.Buffer colorAttachmentInfo = null;
            if (colorAttachment != null) {
                long colorImageView = vkFramebuffer.resolveColorImageView();
                int loadOp = renderPass.clearState().shouldClearColorOnBegin(0)
                        ? VK_ATTACHMENT_LOAD_OP_CLEAR : VK_ATTACHMENT_LOAD_OP_LOAD;

                colorAttachmentInfo = VkRenderingAttachmentInfoKHR.calloc(1, stack)
                        .sType(VK_STRUCTURE_TYPE_RENDERING_ATTACHMENT_INFO_KHR)
                        .imageView(colorImageView)
                        .imageLayout(VulkanLayoutTracked.layoutFor(colorAttachment, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL))
                        .loadOp(loadOp)
                        .storeOp(VK_ATTACHMENT_STORE_OP_STORE);

                if (loadOp == VK_ATTACHMENT_LOAD_OP_CLEAR) {
                    float[] cc = renderPass.clearState().getColorClearValueOnBegin(0);
                    colorAttachmentInfo.clearValue().color().float32(0, cc[0]).float32(1, cc[1]).float32(2, cc[2]).float32(3, cc[3]);
                }

                renderingInfo.pColorAttachments(colorAttachmentInfo);
                //renderingInfo.colorAttachmentCount(1);
            } else {
                //renderingInfo.colorAttachmentCount(0);
            }

            VkRenderingAttachmentInfoKHR depthAttachmentInfo = null;
            VkRenderingAttachmentInfoKHR stencilAttachmentInfo = null;

            if (depthAttachment != null) {
                long depthImageView = vkFramebuffer.resolveDepthImageView();
                int depthLoadOp = renderPass.clearState().shouldClearDepthOnBegin()
                        ? VK_ATTACHMENT_LOAD_OP_CLEAR : VK_ATTACHMENT_LOAD_OP_LOAD;
                int stencilLoadOp = renderPass.clearState().shouldClearStencilOnBegin()
                        ? VK_ATTACHMENT_LOAD_OP_CLEAR : VK_ATTACHMENT_LOAD_OP_LOAD;

                depthAttachmentInfo = VkRenderingAttachmentInfoKHR.calloc(stack)
                        .sType(VK_STRUCTURE_TYPE_RENDERING_ATTACHMENT_INFO_KHR)
                        .imageView(depthImageView)
                        .imageLayout(VulkanLayoutTracked.layoutFor(depthAttachment, VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL))
                        .loadOp(depthLoadOp)
                        .storeOp(VK_ATTACHMENT_STORE_OP_STORE);

                VkClearDepthStencilValue depthClear = depthAttachmentInfo.clearValue().depthStencil();
                if (renderPass.clearState().shouldClearDepthOnBegin()) {
                    depthClear.depth(renderPass.clearState().getDepthClearValueOnBegin());
                } else {
                    depthClear.depth(1.0f);
                }

                boolean hasStencil = vkFramebuffer.getDepthTextureFormat().isStencil();
                if (hasStencil) {
                    stencilAttachmentInfo = VkRenderingAttachmentInfoKHR.calloc(stack)
                            .sType(VK_STRUCTURE_TYPE_RENDERING_ATTACHMENT_INFO_KHR)
                            .imageView(depthImageView)
                            .imageLayout(VulkanLayoutTracked.layoutFor(depthAttachment, VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL))
                            .loadOp(stencilLoadOp)
                            .storeOp(VK_ATTACHMENT_STORE_OP_STORE);

                    VkClearDepthStencilValue stencilClear = stencilAttachmentInfo.clearValue().depthStencil();
                    if (renderPass.clearState().shouldClearStencilOnBegin()) {
                        stencilClear.stencil(renderPass.clearState().getStencilClearValueOnBegin());
                    } else {
                        stencilClear.stencil(0);
                    }
                }

                renderingInfo.pDepthAttachment(depthAttachmentInfo);
                renderingInfo.pStencilAttachment(stencilAttachmentInfo);
            }

            beginLabel(cmd, "Render Pass:" + vkFramebuffer.getLabel());
            withLabel(cmd, "Begin Render Pass", () -> vkCmdBeginRenderingKHR(cmd, renderingInfo));
        }

        vcb._beginRenderPass(vkRenderPass);
    }

    @Override
    public void endRenderPass(ICommandBuffer commandBuffer) {
        if (!(commandBuffer instanceof VulkanCommandBuffer vcb)) {
            throw new IllegalArgumentException("endRenderPass: invalid commandBuffer type: " + commandBuffer.getClass().getName());
        }
        if (!vcb.isRenderPassActive()) {
            throw new IllegalStateException("endRenderPass: no render pass is active");
        }

        VkCommandBuffer cmd = vcb.getNativeCommandBuffer();
        withLabel(cmd, "End Render Pass", () -> vkCmdEndRenderingKHR(cmd));
        endLabel(cmd);

        vcb._endRenderPass();
        memoryBarrier(vcb, MemoryBarrierType.ALL);
    }

    @Override
    public void bindPipeline(ICommandBuffer commandBuffer, GraphicsPipeline pipeline) {
        if (!(commandBuffer instanceof VulkanCommandBuffer vcb)) {
            throw new IllegalArgumentException("bindPipeline(graphics): invalid commandBuffer type: " + commandBuffer.getClass().getName());
        }
        if (!vcb.isRenderPassActive()) {
            throw new IllegalStateException("bindPipeline(graphics): no render pass is active; call beginRenderPass first");
        }
        if (pipeline == null) {
            throw new IllegalArgumentException("bindPipeline(graphics): pipeline must not be null");
        }
        if (!(pipeline instanceof VulkanGraphicsPipeline vkGraphicsPipeline)) {
            throw new IllegalArgumentException("bindPipeline(graphics): invalid pipeline type: " + pipeline.getClass().getName());
        }

        VkCommandBuffer cmd = vcb.getNativeCommandBuffer();
        vkGraphicsPipeline.ensurePipelineCreated();

        VulkanPipelineDescriptorSet vkDescriptorSet = (VulkanPipelineDescriptorSet) pipeline.descriptorSet();
        prepareDescriptorResources(vcb, vkDescriptorSet, VK_PIPELINE_BIND_POINT_GRAPHICS);
        vcb.graphicsTextureBindings = snapshotTextureBindings(vkDescriptorSet, VK_PIPELINE_BIND_POINT_GRAPHICS);

        long pipelineHandle = vkGraphicsPipeline.getPipeline();
        withLabel(cmd, "Bind Render Pipeline", () -> {
            if (!vcb.isNativePipelineBound(VK_PIPELINE_BIND_POINT_GRAPHICS, pipelineHandle)) {
                vkCmdBindPipeline(cmd, VK_PIPELINE_BIND_POINT_GRAPHICS, pipelineHandle);
                vcb.recordNativePipelineBind(VK_PIPELINE_BIND_POINT_GRAPHICS, pipelineHandle);
            }
            vkDescriptorSet.pushDescriptorsIfNeeded(vcb, cmd, VK_PIPELINE_BIND_POINT_GRAPHICS, vkGraphicsPipeline.getPipelineLayout());
            pipeline.applyDynamicStates(commandBuffer);
            vcb.bindGraphicsPipeline(vkGraphicsPipeline);
        });
    }

    @Override
    public void bindPipeline(ICommandBuffer commandBuffer, ComputePipeline pipeline) {
        if (!(commandBuffer instanceof VulkanCommandBuffer vcb)) {
            throw new IllegalArgumentException("bindPipeline(compute): invalid commandBuffer type: " + commandBuffer.getClass().getName());
        }
        if (vcb.isRenderPassActive()) {
            throw new IllegalStateException("bindPipeline(compute): cannot bind a compute pipeline while a render pass is active");
        }
        if (pipeline == null) {
            throw new IllegalArgumentException("bindPipeline(compute): pipeline must not be null");
        }
        if (!(pipeline instanceof VulkanComputePipeline vkComputePipeline)) {
            throw new IllegalArgumentException("bindPipeline(compute): invalid pipeline type: " + pipeline.getClass().getName());
        }

        VkCommandBuffer cmd = vcb.getNativeCommandBuffer();
        VulkanPipelineDescriptorSet vkDescriptorSet = (VulkanPipelineDescriptorSet) pipeline.descriptorSet();
        prepareDescriptorResources(vcb, vkDescriptorSet, VK_PIPELINE_BIND_POINT_COMPUTE);
        vcb.computeTextureBindings = snapshotTextureBindings(vkDescriptorSet, VK_PIPELINE_BIND_POINT_COMPUTE);

        long pipelineHandle = vkComputePipeline.getPipeline();
        withLabel(cmd, "Bind Compute Pipeline", () -> {
            if (!vcb.isNativePipelineBound(VK_PIPELINE_BIND_POINT_COMPUTE, pipelineHandle)) {
                vkCmdBindPipeline(cmd, VK_PIPELINE_BIND_POINT_COMPUTE, pipelineHandle);
                vcb.recordNativePipelineBind(VK_PIPELINE_BIND_POINT_COMPUTE, pipelineHandle);
            }
            vkDescriptorSet.pushDescriptorsIfNeeded(vcb, cmd, VK_PIPELINE_BIND_POINT_COMPUTE, vkComputePipeline.getPipelineLayout());
            vcb.bindComputePipeline(vkComputePipeline);
        });
    }

    @Override
    public void draw(ICommandBuffer commandBuffer, IVertexBuffer vertexBuffer, int vertexCount, int firstVertex) {
        VulkanCommandBuffer vcb = (VulkanCommandBuffer) commandBuffer;
        if (!vcb.isRenderPassActive()) {
            throw new IllegalStateException("draw: no render pass is active; call beginRenderPass first");
        }
        VulkanGraphicsPipeline vkGraphicsPipeline = vcb.getBoundGraphicsPipeline();
        if (vkGraphicsPipeline == null) {
            throw new IllegalStateException("draw: no graphics pipeline is bound; call bindPipeline(graphics) first");
        }

        VkCommandBuffer cmd = vcb.getNativeCommandBuffer();
        GraphicsPipeline graphicsPipeline = vkGraphicsPipeline;

        if (vertexBuffer == null) {
            throw new IllegalArgumentException("draw: vertexBuffer must not be null");
        }
        if (vertexCount <= 0) {
            throw new IllegalArgumentException("draw: vertexCount must be positive");
        }
        if (firstVertex < 0) {
            throw new IllegalArgumentException("draw: firstVertex must not be negative");
        }

        validateGraphicsTextureAccesses(vcb);
        withLabel(cmd, "Draw", () -> {
            if (vertexBuffer != null) {
                try (MemoryStack stack = MemoryStack.stackPush()) {
                    withLabel(cmd, "Setup Vertex Buffer", () -> vkCmdBindVertexBuffers(cmd, 0, stack.longs(vertexBuffer.handle()), stack.longs(0)));
                }
            }

            vkCmdDraw(cmd, vertexCount, 1, firstVertex, 0);
        });
        markDescriptorResources(vcb, VK_PIPELINE_BIND_POINT_GRAPHICS);
    }

    @Override
    public void dispatch(ICommandBuffer commandBuffer, int groupCountX, int groupCountY, int groupCountZ) {
        VulkanCommandBuffer vcb = (VulkanCommandBuffer) commandBuffer;
        if (vcb.isRenderPassActive()) {
            throw new IllegalStateException("dispatch: cannot execute a compute dispatch while a render pass is active");
        }
        VulkanComputePipeline vkComputePipeline = vcb.getBoundComputePipeline();
        if (vkComputePipeline == null) {
            throw new IllegalStateException("dispatch: no compute pipeline is bound; call bindPipeline(compute) first");
        }
        VkCommandBuffer cmd = vcb.getNativeCommandBuffer();

        memoryBarrier(vcb, MemoryBarrierType.ALL);
        withLabel(cmd, "Compute", () -> vkCmdDispatch(cmd, groupCountX, groupCountY, groupCountZ));
        markDescriptorResources(vcb, VK_PIPELINE_BIND_POINT_COMPUTE);
        memoryBarrier(vcb, MemoryBarrierType.ALL);
    }

    @Override
    public void memoryBarrier(ICommandBuffer commandBuffer, MemoryBarrierType... barriers) {
        VulkanCommandBuffer vcb = (VulkanCommandBuffer) commandBuffer;
        if (vcb.isRenderPassActive()) {
            throw new IllegalStateException("memoryBarrier: barriers must be recorded outside a render pass");
        }
        VkCommandBuffer cmd = vcb.getNativeCommandBuffer();
        boolean all = false;
        for (MemoryBarrierType barrier : barriers) {
            all |= barrier == MemoryBarrierType.ALL;
        }
        int stageMask = all ? VK_PIPELINE_STAGE_ALL_COMMANDS_BIT : VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT;
        int srcAccessMask = all ? VK_ACCESS_MEMORY_READ_BIT | VK_ACCESS_MEMORY_WRITE_BIT : VK_ACCESS_SHADER_WRITE_BIT;
        int dstAccessMask = all ? VK_ACCESS_MEMORY_READ_BIT | VK_ACCESS_MEMORY_WRITE_BIT : VK_ACCESS_SHADER_READ_BIT;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkMemoryBarrier.Buffer memBarrier = VkMemoryBarrier.calloc(1, stack)
                    .sType(VK_STRUCTURE_TYPE_MEMORY_BARRIER)
                    .srcAccessMask(srcAccessMask)
                    .dstAccessMask(dstAccessMask);
            withLabel(cmd, "Memory Barrier", () -> vkCmdPipelineBarrier(
                    cmd,
                    stageMask,
                    stageMask,
                    0,
                    memBarrier,
                    null,
                    null
            ));
        }
    }

    @Override
    public IDevice getDevice() {
        return vulkanDevice;
    }

    void insertTransferWriteBarrier(VkCommandBuffer commandBuffer, VulkanBuffer buffer, long offset, long size, int dstStageMask, int dstAccessMask) {
        if (dstStageMask == 0 || dstAccessMask == 0) {
            return;
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkBufferMemoryBarrier.Buffer barrier = VkBufferMemoryBarrier.calloc(1, stack)
                    .sType(VK_STRUCTURE_TYPE_BUFFER_MEMORY_BARRIER)
                    .srcAccessMask(VK_ACCESS_TRANSFER_WRITE_BIT)
                    .dstAccessMask(dstAccessMask)
                    .srcQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED)
                    .dstQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED)
                    .buffer(buffer.handle())
                    .offset(offset)
                    .size(size);
            withLabel(commandBuffer, "Transfer Write Barrier", () -> vkCmdPipelineBarrier(
                    commandBuffer,
                    VK_PIPELINE_STAGE_TRANSFER_BIT,
                    dstStageMask,
                    0,
                    null,
                    barrier,
                    null
            ));
        }
    }

    private void transitionTexture(VkCommandBuffer cmd, ITexture texture, ResourceAccessType target) {
        transitionTexture(cmd, texture, vkStateFor(target), "Texture Layout Transition");
    }

    private void transitionTexture(VkCommandBuffer cmd, ITexture texture, VulkanResourceState target, String label) {
        if (!(texture instanceof VulkanLayoutTracked vlt)) {
            return;
        }

        VulkanResourceState current = vlt.getCurrentResourceState();
        final VulkanResourceState resolvedTarget = textureStateFor(texture, target);
        if (!current.requiresBarrier(resolvedTarget)) {
            vlt.setCurrentResourceState(resolvedTarget);
            return;
        }

        long imageHandle = resolveImageHandle(texture);
        int aspectMask = resolveAspectMask(texture);

        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkImageMemoryBarrier.Buffer barrier = VkImageMemoryBarrier.calloc(1, stack)
                    .sType(VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER)
                    .srcAccessMask(current.accessMask())
                    .dstAccessMask(resolvedTarget.accessMask())
                    .oldLayout(current.layout())
                    .newLayout(resolvedTarget.layout())
                    .srcQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED)
                    .dstQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED)
                    .image(imageHandle)
                    .subresourceRange(VkImageSubresourceRange.calloc(stack)
                            .aspectMask(aspectMask)
                            .baseMipLevel(0)
                            .levelCount(VK_REMAINING_MIP_LEVELS)
                            .baseArrayLayer(0)
                            .layerCount(1));
            withLabel(cmd, label, () -> vkCmdPipelineBarrier(
                    cmd,
                    current.stageMask(),
                    resolvedTarget.stageMask(),
                    0, null, null, barrier
            ));
        }
        vlt.setCurrentResourceState(resolvedTarget);
    }

    private VulkanResourceState textureStateFor(ITexture texture, VulkanResourceState target) {
        return new VulkanResourceState(
                VulkanLayoutTracked.layoutFor(texture, target.layout()),
                target.accessMask(),
                target.stageMask(),
                target.accessType()
        );
    }

    private void markTextureState(ITexture texture, ResourceAccessType target) {
        if (texture instanceof VulkanLayoutTracked vlt) {
            vlt.setCurrentResourceState(textureStateFor(texture, vkStateFor(target)));
        }
    }

    private void prepareDescriptorResources(VulkanCommandBuffer commands, VulkanPipelineDescriptorSet descriptorSet, int bindPoint) {
        for (Map.Entry<String, PipelineDescriptorSet.ResourceBinding> entry : descriptorSet.getBindings().entrySet()) {
            PipelineDescriptorSet.ResourceBinding binding = entry.getValue();
            ITexture texture = resolveTrackingTarget(binding);
            ResourceAccessType accessType = descriptorAccessFor(descriptorSet, entry.getKey(), binding);
            if (!(texture instanceof VulkanLayoutTracked tracked) || accessType == null) {
                continue;
            }
            VulkanResourceState target = textureStateFor(texture, vkStateFor(accessType, bindPoint));
            if (commands.isRenderPassActive()) {
                if (tracked.getCurrentLayout() != target.layout()) {
                    throw new IllegalStateException("bindPipeline(graphics): texture layout must be prepared outside a render pass");
                }
            } else if (tracked.getCurrentLayout() != target.layout()) {
                transitionTexture(commands.getNativeCommandBuffer(), texture, target, "Prepare Descriptor Resource");
            }
        }
    }

    private Map<ITexture, VulkanResourceState> snapshotTextureBindings(VulkanPipelineDescriptorSet descriptorSet, int bindPoint) {
        Map<ITexture, VulkanResourceState> bindings = new IdentityHashMap<>();
        for (Map.Entry<String, PipelineDescriptorSet.ResourceBinding> entry : descriptorSet.getBindings().entrySet()) {
            ITexture texture = resolveTrackingTarget(entry.getValue());
            ResourceAccessType accessType = descriptorAccessFor(descriptorSet, entry.getKey(), entry.getValue());
            if (texture instanceof VulkanLayoutTracked && accessType != null) {
                bindings.merge(texture, textureStateFor(texture, vkStateFor(accessType, bindPoint)), (first, second) ->
                        new VulkanResourceState(first.layout(), first.accessMask() | second.accessMask(),
                                first.stageMask() | second.stageMask(),
                                first.conflictsWith(second) ? ResourceAccessType.STORAGE_READ_WRITE : ResourceAccessType.SAMPLED_READ));
            }
        }
        return bindings;
    }

    private void validateGraphicsTextureAccesses(VulkanCommandBuffer commands) {
        VulkanFramebuffer framebuffer = (VulkanFramebuffer) commands.getActiveRenderPass().frameBuffer();
        for (Map.Entry<ITexture, VulkanResourceState> entry : commands.graphicsTextureBindings.entrySet()) {
            ITexture texture = entry.getKey();
            VulkanResourceState previous = commands.renderPassTextureAccesses.get(texture);
            if (previous != null && previous.conflictsWith(entry.getValue())) {
                throw new IllegalStateException("draw: storage image dependencies require separate render passes");
            }
            long image = resolveImageHandle(texture);
            if ((framebuffer.getColorAttachmentTexture() != null
                    && image == resolveImageHandle(framebuffer.getColorAttachmentTexture()))
                    || (framebuffer.getDepthAttachmentTexture() != null
                    && image == resolveImageHandle(framebuffer.getDepthAttachmentTexture()))) {
                throw new IllegalStateException("draw: attachment feedback is not supported");
            }
        }
    }

    private void markDescriptorResources(VulkanCommandBuffer commands, int bindPoint) {
        Map<ITexture, VulkanResourceState> bindings = bindPoint == VK_PIPELINE_BIND_POINT_GRAPHICS
                ? commands.graphicsTextureBindings : commands.computeTextureBindings;
        for (Map.Entry<ITexture, VulkanResourceState> entry : bindings.entrySet()) {
            ((VulkanLayoutTracked) entry.getKey()).setCurrentResourceState(entry.getValue());
            if (bindPoint == VK_PIPELINE_BIND_POINT_GRAPHICS) {
                commands.renderPassTextureAccesses.put(entry.getKey(), entry.getValue());
            }
        }
    }

    private ResourceAccessType descriptorAccessFor(VulkanPipelineDescriptorSet descriptorSet, String name,
                                                  PipelineDescriptorSet.ResourceBinding binding) {
        return switch (binding.type()) {
            case SAMPLER_TEXTURE -> ResourceAccessType.SAMPLED_READ;
            case STORAGE_IMAGE -> storageAccessFor(descriptorSet, name);
            default -> null;
        };
    }

    private ResourceAccessType storageAccessFor(VulkanPipelineDescriptorSet descriptorSet, String resourceName) {
        ShaderResourceDescription desc = descriptorSet.getShader()
                .getDescription()
                .resourcesLayout()
                .getResource(resourceName);
        ShaderResourceAccess access = desc != null ? desc.access() : ShaderResourceAccess.Both;
        return switch (access) {
            case Read -> ResourceAccessType.STORAGE_READ;
            case Write -> ResourceAccessType.STORAGE_WRITE;
            case Both -> ResourceAccessType.STORAGE_READ_WRITE;
        };
    }

    private ITexture resolveTrackingTarget(PipelineDescriptorSet.ResourceBinding binding) {
        if (binding.resource() instanceof ITextureView view) {
            return view.getParent();
        }
        if (binding.resource() instanceof ITexture texture) {
            return texture;
        }
        return null;
    }

    private long resolveImageHandle(ITexture texture) {
        if (texture instanceof VulkanTexture vt) {
            return vt.handle();
        }
        if (texture instanceof VulkanExternalTexture vet) {
            return vet.handle();
        }
        throw new IllegalArgumentException("Cannot resolve image handle from: " + texture.getClass());
    }

    private int resolveAspectMask(ITexture texture) {
        if (texture.getTextureFormat().isDepthStencil()) {
            return VK_IMAGE_ASPECT_DEPTH_BIT | VK_IMAGE_ASPECT_STENCIL_BIT;
        } else if (texture.getTextureFormat().isDepth()) {
            return VK_IMAGE_ASPECT_DEPTH_BIT;
        }
        return VK_IMAGE_ASPECT_COLOR_BIT;
    }

    private int copyLayout(ITexture texture, int fallback) {
        return VulkanLayoutTracked.layoutFor(texture, fallback);
    }
}
