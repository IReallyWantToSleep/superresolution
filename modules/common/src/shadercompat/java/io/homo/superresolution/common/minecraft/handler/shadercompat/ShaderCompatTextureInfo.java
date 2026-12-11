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

package io.homo.superresolution.common.minecraft.handler.shadercompat;

import io.homo.superresolution.common.minecraft.handler.RenderHandlerManager;
import io.homo.superresolution.core.graphics.impl.texture.ITexture;
import io.homo.superresolution.core.graphics.impl.texture.TextureDescription;
import io.homo.superresolution.core.graphics.impl.texture.TextureType;
import io.homo.superresolution.core.graphics.impl.texture.TextureUsages;
import io.homo.superresolution.core.graphics.opengl.texture.GlTexture2D;
#if MC_VER >= MC_26_3
import io.homo.superresolution.common.debug.VulkanHangBisect;
import io.homo.superresolution.common.minecraft.B3DVulkanBridge;
import io.homo.superresolution.core.graphics.vulkan.VulkanExternalTexture;
#endif

import java.util.List;
import java.util.function.Supplier;

import static org.lwjgl.opengl.GL11.GL_TEXTURE_2D;
import static org.lwjgl.opengl.GL43.glCopyImageSubData;

public class ShaderCompatTextureInfo {
    private final Supplier<ITexture> sourceTextureSupplier;
    private final TextureRegion region;
    private final boolean isOutput;
    private final String name;
    #if MC_VER >= MC_26_3
    private ITexture internalTexture;
    private ITexture processedTexture;
    /** The Iris image limited to the input region, when the region starts at the origin. */
    private VulkanExternalTexture regionView;
    private VulkanExternalTexture regionViewSource;
    /** Whether this frame's input is {@link #regionView}, read in place instead of copied. */
    private boolean readInPlace;
    #else
    private GlTexture2D internalTexture;
    private GlTexture2D processedTexture;
    #endif

    public ShaderCompatTextureInfo(Supplier<ITexture> sourceTextureSupplier, TextureRegion region, boolean isOutput, String name) {
        this.sourceTextureSupplier = sourceTextureSupplier;
        this.region = region;
        this.isOutput = isOutput;
        this.name = name;
    }

    public static int resolveRegionValue(int value, boolean isWidth) {
        if (value == -1) return isWidth ?
                RenderHandlerManager.getRenderWidth() :
                RenderHandlerManager.getRenderHeight();
        if (value == -2) return isWidth ?
                RenderHandlerManager.getScreenWidth() :
                RenderHandlerManager.getScreenHeight();
        return value;
    }

    public ITexture getSourceTexture() {
        // Iris can replace a buffer's view without replacing the renderer or pass.
        return sourceTextureSupplier.get();
    }

    public int[] getResolvedRegion() {
        ITexture sourceTexture = getSourceTexture();
        if (sourceTexture == null) {
            throw new IllegalStateException("Shader compatibility input is unavailable: " + name);
        }
        return region.resolveChecked(RenderHandlerManager.getRenderSize(), RenderHandlerManager.getScreenSize(),
                sourceTexture.getWidth(), sourceTexture.getHeight());
    }

    public ITexture getInternalTexture() {
        if (!isOutput && canUseSourceTextureDirectly()) {
            return getSourceTexture();
        }
        #if MC_VER >= MC_26_3
        if (readInPlace) {
            return regionView;
        }
        #endif
        return internalTexture;
    }

    public ITexture getPreProcessInputTexture() {
        if (canUseSourceTextureDirectly()) {
            return getSourceTexture();
        }
        return getInternalTexture();
    }

    public ITexture getPreProcessOutputTexture() {
        ensureProcessedTexture();
        return processedTexture;
    }

    public boolean canUseSourceTextureDirectly() {
        ITexture sourceTexture = getSourceTexture();
        if (sourceTexture == null) {
            return false;
        }
        int[] resolvedRegion = getResolvedRegion();
        return resolvedRegion[0] == 0 &&
                resolvedRegion[1] == 0 &&
                resolvedRegion[2] == sourceTexture.getWidth() &&
                resolvedRegion[3] == sourceTexture.getHeight();
    }

    public ITexture getAlgorithmTexture(boolean forceInternalTexture) {
        if (forceInternalTexture && processedTexture != null) {
            return processedTexture;
        }
        if (!forceInternalTexture && canUseSourceTextureDirectly()) {
            return getSourceTexture();
        }
        return getInternalTexture();
    }

    public void updateTexture() {
        updateTexture(false);
    }

    /**
     * Brings this frame's input up to date: copies the region out of the Iris image, unless the
     * input can be read where it is.
     *
     * @param allowReadInPlace whether every reader of this input this frame addresses texels from
     *                         the origin, as the upscale interop and the frame-generation captures
     *                         do. On Minecraft's Vulkan backend such an input with a region that
     *                         starts at the origin is then read through a region-sized view of the
     *                         Iris image instead of a per-frame copy. Pass false when a
     *                         pre-processing pass reads it, since that may sample with normalized
     *                         coordinates, which a view of the larger image would scale.
     */
    public void updateTexture(boolean allowReadInPlace) {
        #if MC_VER >= MC_26_3
        readInPlace = false;
        #endif
        ITexture sourceTexture = getSourceTexture();
        if (sourceTexture == null) return;

        int[] resolvedRegion = getResolvedRegion();
        int width = resolvedRegion[2];
        int height = resolvedRegion[3];
        int sourceX = resolvedRegion[0];
        int sourceY = resolvedRegion[1];

        if (!isOutput && canUseSourceTextureDirectly()) {
            return;
        }
        #if MC_VER >= MC_26_3
        if (allowReadInPlace && VulkanHangBisect.IN_PLACE_INPUTS && !isOutput
                && updateRegionView(sourceTexture, resolvedRegion)) {
            readInPlace = true;
            return;
        }
        #endif

        if (internalTexture == null) {
            createInternalTexture(width, height);
        } else if (internalTexture.getWidth() != width ||
                internalTexture.getHeight() != height ||
                internalTexture.getTextureFormat() != sourceTexture.getTextureFormat()) {
            awaitOwnedTextureUsers();
            internalTexture.destroy();
            destroyProcessedTexture();
            createInternalTexture(width, height);
        }

        if (isOutput) {
            copyTextureRegion(
                    internalTexture, 0, 0, width, height,
                    sourceTexture, sourceX, sourceY
            );
        } else if (!canUseSourceTextureDirectly()) {
            copyTextureRegion(
                    sourceTexture, sourceX, sourceY, width, height,
                    internalTexture, 0, 0
            );
        }
    }

    #if MC_VER >= MC_26_3
    /** Points {@link #regionView} at the region of the current Iris image; false if it can't be. */
    private boolean updateRegionView(ITexture sourceTexture, int[] region) {
        if (region[0] != 0 || region[1] != 0 || !(sourceTexture instanceof VulkanExternalTexture source)) {
            return false;
        }
        if (regionView == null || regionViewSource != source
                || regionView.getWidth() != region[2] || regionView.getHeight() != region[3]) {
            regionView = source.originRegion(region[2], region[3]);
            regionViewSource = source;
        }
        return true;
    }
    #endif

    public void createInternalTexture(int width, int height) {
        ITexture sourceTexture = getSourceTexture();
        if (sourceTexture == null) return;
        internalTexture = createTexture(width, height, "SRIrisCompatInternalTexture-%s".formatted(this.name));
    }

    private void ensureProcessedTexture() {
        ITexture sourceTexture = getSourceTexture();
        if (sourceTexture == null) return;
        int[] resolvedRegion = getResolvedRegion();
        int width = resolvedRegion[2];
        int height = resolvedRegion[3];
        if (processedTexture == null) {
            processedTexture = createTexture(width, height, "SRIrisCompatProcessedTexture-%s".formatted(this.name));
        } else if (processedTexture.getWidth() != width ||
                processedTexture.getHeight() != height ||
                processedTexture.getTextureFormat() != sourceTexture.getTextureFormat()) {
            awaitOwnedTextureUsers();
            processedTexture.destroy();
            processedTexture = createTexture(width, height, "SRIrisCompatProcessedTexture-%s".formatted(this.name));
        }
    }

    #if MC_VER >= MC_26_3
    private ITexture createTexture(int width, int height, String label) {
    #else
    private GlTexture2D createTexture(int width, int height, String label) {
    #endif
        ITexture sourceTexture = getSourceTexture();
        if (sourceTexture == null) return null;
        #if MC_VER >= MC_26_3
        TextureUsages usages = TextureUsages.create().sampler().transferSource().transferDestination();
        if (sourceTexture.getTextureFormat().isDepth()) {
            usages.attachmentDepth();
        } else {
            usages.storage();
        }
        return io.homo.superresolution.core.RenderSystems.current().device().createTexture(
                TextureDescription.create()
                        .width(width).height(height)
                        .type(TextureType.Texture2D).mipmapsDisabled()
                        .usages(usages)
                        .format(sourceTexture.getTextureFormat()).label(label).build());
        #else
        return GlTexture2D.create(
                TextureDescription.create()
                        .width(width)
                        .height(height)
                        .type(TextureType.Texture2D)
                        .mipmapsDisabled()
                        .usages(TextureUsages.create().sampler().storage().transferSource().transferDestination())
                        .format(sourceTexture.getTextureFormat())
                        .label(label)
                        .build()
        );
        #endif
    }

    #if MC_VER >= MC_26_3
    public void replaceInternalTexture(ITexture newTexture) {
    #else
    public void replaceInternalTexture(GlTexture2D newTexture) {
    #endif
        awaitOwnedTextureUsers();
        if (internalTexture != null) {
            internalTexture.destroy();
        }
        destroyProcessedTexture();
        this.internalTexture = newTexture;
    }

    public void destroy() {
        awaitOwnedTextureUsers();
        if (internalTexture != null) {
            internalTexture.destroy();
            internalTexture = null;
        }
        destroyProcessedTexture();
        #if MC_VER >= MC_26_3
        // The view owns nothing; the Iris image belongs to Iris.
        regionView = null;
        regionViewSource = null;
        readInPlace = false;
        #endif
    }

    private void awaitOwnedTextureUsers() {
        #if MC_VER >= MC_26_3
        if ((internalTexture != null || processedTexture != null) && B3DVulkanBridge.isB3DVulkanBackend()) {
            B3DVulkanBridge.awaitIdle();
        }
        #endif
    }

    private void destroyProcessedTexture() {
        if (processedTexture != null) {
            processedTexture.destroy();
            processedTexture = null;
        }
    }

    public void copyTextureRegion(
            ITexture src, int srcX, int srcY, int srcWidth, int srcHeight,
            ITexture dest, int destX, int destY
    ) {
        #if MC_VER >= MC_26_3
        if (B3DVulkanBridge.isB3DVulkanBackend()) {
            B3DVulkanBridge.recordCommands(commandBuffer -> commandBuffer.copyTexture(
                    src, dest, srcX, srcY, srcX + srcWidth, srcY + srcHeight, 0,
                    destX, destY, destX + srcWidth, destY + srcHeight, 0));
            return;
        }
        #endif
        glCopyImageSubData(
                (int) src.handle(), GL_TEXTURE_2D, 0,
                srcX, srcY, 0,
                (int) dest.handle(), GL_TEXTURE_2D, 0,
                destX, destY, 0,
                srcWidth, srcHeight, 1
        );
    }
}
