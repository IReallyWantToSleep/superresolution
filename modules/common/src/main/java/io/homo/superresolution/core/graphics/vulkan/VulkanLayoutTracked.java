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

import io.homo.superresolution.core.graphics.impl.texture.ITexture;
import io.homo.superresolution.core.graphics.impl.texture.ITextureView;

import static org.lwjgl.vulkan.VK10.VK_IMAGE_LAYOUT_GENERAL;

interface VulkanLayoutTracked {
    default boolean usesGeneralLayout() {
        return false;
    }

    default boolean isFixedLayout() {
        return false;
    }

    static int layoutFor(ITexture texture, int preferred) {
        ITexture tracked = texture instanceof ITextureView view ? view.getParent() : texture;
        if (tracked instanceof VulkanLayoutTracked state) {
            if (state.isFixedLayout()) {
                return state.getCurrentLayout();
            }
            if (state.usesGeneralLayout()) {
                return VK_IMAGE_LAYOUT_GENERAL;
            }
        }
        return preferred;
    }

    int getCurrentLayout();

    void setCurrentLayout(int layout);

    VulkanResourceState getCurrentResourceState();

    void setCurrentResourceState(VulkanResourceState state);
}
