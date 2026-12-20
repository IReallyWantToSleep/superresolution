/*
 * Super Resolution
 * Copyright (c) 2026. 187J3X1-114514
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

package io.homo.superresolution.neoforge.mixin.compat.tacz;

import io.homo.superresolution.api.SuperResolutionAPI;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(targets = "com.tacz.guns.client.renderer.scope.ScopeLensRenderer")
public class ScopeLensRendererMixin {
    //
    // When running an SR-compatible shaderpack, SR does not scale the main render target, so `main.width` and `main.height` remain unchanged.
    // However, TACZ's scope lens is rendered using the scaled viewport, which also causes the stencil buffer of the main render target to be written at the scaled resolution.
    // Therefore, we need to modify the arguments of the `_glBlitFrameBuffer` call to upsample the stencil buffer and ensure subsequent shaders work correctly.
    //

    @ModifyArg(
            method = "capture",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/platform/GlStateManager;_glBlitFrameBuffer(IIIIIIIIII)V"
            ),
            index = 2,
            require = 0
    )
    private static int sr$fixWrongBlitFrameBufferRegionW(int w){
        return SuperResolutionAPI.getRenderWidth();
    }

    @ModifyArg(
            method = "capture",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/platform/GlStateManager;_glBlitFrameBuffer(IIIIIIIIII)V"
            ),
            index = 3,
            require = 0
    )
    private static int sr$fixWrongBlitFrameBufferRegionH(int h){
        return SuperResolutionAPI.getRenderHeight();
    }
}
