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

package io.homo.superresolution.common.mixin.core;

import org.spongepowered.asm.mixin.Mixin;


#if MC_VER == MC_1_21_1 || MC_VER == MC_1_20_1
import org.lwjgl.opengl.GL30;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
@Mixin(targets = "com.mojang.blaze3d.pipeline.RenderTarget")
public class RenderTargetMixin {
    @ModifyArg(
            method = "createBuffers",
            at = @At(
            value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/platform/GlStateManager;_texImage2D(IIIIIIIILjava/nio/IntBuffer;)V",
                    ordinal = 0
            ),
            index = 2
    )
    private int modifyDepthBufferFormat(int internalFormat){
        return GL30.GL_DEPTH_COMPONENT24;
    }
}
#else
@Mixin(targets = "net.minecraft.client.Minecraft")
public class RenderTargetMixin {

}
#endif