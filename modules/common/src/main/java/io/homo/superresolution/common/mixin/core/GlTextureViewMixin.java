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

import io.homo.superresolution.common.SuperResolution;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

#if MC_VER > MC_1_21_8 && MC_VER < MC_26_4
#if MC_VER >= MC_26_3
@Mixin(com.mojang.renderpearl.backend.opengl.GlTextureView.class)
#else
@Mixin(com.mojang.blaze3d.opengl.GlTextureView.class)
#endif
public abstract class GlTextureViewMixin {
    @Shadow
    public abstract
            #if MC_VER >= MC_26_3
            com.mojang.renderpearl.backend.opengl.GlTexture
            #else
            com.mojang.blaze3d.opengl.GlTexture
            #endif
            texture();
    #if MC_VER < MC_26_2
    @Inject(method = "getFbo", at = @At("HEAD"), cancellable = true)
    public void replaceFbo(
            com.mojang.blaze3d.opengl.DirectStateAccess directStateAccess,
            com.mojang.blaze3d.textures.GpuTexture texture,
            CallbackInfoReturnable<Integer> cir
    ) {
        if (this.texture() instanceof io.homo.superresolution.common.minecraft.GpuTextureAdapter) {
            cir.setReturnValue(
                    (int) ((io.homo.superresolution.common.minecraft.GpuTextureAdapter) this.texture())
                            .frameBuffer.handle()
            );
        }
    }
    #endif

}

#else
@Mixin(net.minecraft.client.Minecraft.class)
public abstract class GlTextureViewMixin {
}
#endif
