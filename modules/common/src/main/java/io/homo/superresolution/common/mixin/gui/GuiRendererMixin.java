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

package io.homo.superresolution.common.mixin.gui;

#if MC_VER >= MC_26_3
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.IndexType;
import io.homo.superresolution.core.gui.b3d.B3DGuiVulkanTarget;
#if MC_VER > MC_26_3
import net.minecraft.client.renderer.pipeline.RenderPipelines;
#else
import net.minecraft.client.renderer.RenderPipelines;
#endif
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;

import java.util.List;
import java.util.function.Supplier;
#elif MC_VER > MC_26_1_2
import com.mojang.blaze3d.IndexType;
#else
import com.mojang.blaze3d.vertex.VertexFormat.IndexType;
#endif
import io.homo.superresolution.common.gui.CustomActionRenderPipeline;
import io.homo.superresolution.core.gui.b3d.B3DGuiVulkanUiRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

#if MC_VER > MC_1_21_5
#if MC_VER >= MC_26_3
import com.mojang.renderpearl.api.commands.RenderPass;
#else
import com.mojang.blaze3d.systems.RenderPass;
#endif
@Mixin(net.minecraft.client.gui.render.GuiRenderer.class)
public class GuiRendererMixin {
    #if MC_VER >= MC_26_3
    @Shadow
    @Final
    private List<?> draws;

    @WrapMethod(method = "executeDrawRange")
    private void superresolution$renderB3DVulkanUiBeforeBlit(
            Supplier<String> label,
            RenderTarget mainRenderTarget,
            GpuBufferSlice dynamicTransforms,
            int startIndex,
            int endIndex,
            Operation<Void> original
    ) {
        if (B3DGuiVulkanUiRenderer.isAvailable() && B3DGuiVulkanUiRenderer.hasPendingJobs()) {
            B3DGuiVulkanTarget target = B3DGuiVulkanUiRenderer.target();
            if (target != null) {
                for (int i = startIndex; i < endIndex; i++) {
                    GuiRendererDrawAccessor draw = (GuiRendererDrawAccessor) draws.get(i);
                    if (
                            #if MC_VER > MC_26_3
                            draw.getPipeline() == net.minecraft.client.gui.GuiPipeline.OPAQUE_TEXTURED_BACKGROUND.pipeline()
                            #else
                            draw.getPipeline() == RenderPipelines.GUI_OPAQUE_TEXTURED_BACKGROUND
                            #endif
                            && draw.getTextureSetup().texure0() == target.textureView()) {
                        if (startIndex < i) {
                            original.call(label, mainRenderTarget, dynamicTransforms, startIndex, i);
                        }
                        B3DGuiVulkanUiRenderer.preRenderAll();
                        original.call(label, mainRenderTarget, dynamicTransforms, i, endIndex);
                        return;
                    }
                }
            }
        }
        original.call(label, mainRenderTarget, dynamicTransforms, startIndex, endIndex);
    }
    #elif MC_VER >= MC_26_2
    @Inject(method = "render", at = @At("HEAD"))
    public void superresolution$preRenderB3DVulkanUi(CallbackInfo ci) {
        if (!B3DGuiVulkanUiRenderer.isAvailable() || !B3DGuiVulkanUiRenderer.hasPendingJobs()) {
            return;
        }
        B3DGuiVulkanUiRenderer.preRenderAll();
    }
    #endif

    @Inject(method = "executeDraw", at = @At("HEAD"), cancellable = true)
    public void executeDraw(
            @Coerce
            Object draw,
            RenderPass renderPass,
            #if MC_VER < MC_26_2
            com.mojang.blaze3d.buffers.GpuBuffer buffer,
            IndexType indexType,
            #endif
            CallbackInfo ci
    ) {
        if (((GuiRendererDrawAccessor) draw).getPipeline() instanceof CustomActionRenderPipeline) {
            ((CustomActionRenderPipeline) ((GuiRendererDrawAccessor) draw).getPipeline()).getAction().run();
            ci.cancel();
        }
    }
}

#else
@Mixin(net.minecraft.client.Minecraft.class)
public class GuiRendererMixin {

}
#endif
