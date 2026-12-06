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

package io.homo.superresolution.common.mixin.presentation.v26_3;

import io.homo.superresolution.common.SuperResolution;
import io.homo.superresolution.common.presentation.PresentationBackendManager;
import io.homo.superresolution.core.streamline.Streamline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.main.GameConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

#if MC_VER == MC_26_3
@Mixin(Minecraft.class)
public class MinecraftVulkanStreamline {
    @Inject(
            method = "<init>",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/systems/RenderSystem;initBackendSystem()Lnet/minecraft/util/TimeSource$NanoTimeSource;",
                    unsafe = true
            )
    )
    private void loadStreamline(GameConfig gameConfig, CallbackInfo ci){
        #if IS_VULKAN == 1
        if (PresentationBackendManager.shouldInitializeStreamline() && !Streamline.prepareEarly()) {
            SuperResolution.LOGGER.warn("Streamline is unavailable; falling back to non-Streamline backends.");
        }
        #endif
    }
}
#else
@Mixin(Minecraft.class)
public class MinecraftVulkanStreamline {
}
#endif
