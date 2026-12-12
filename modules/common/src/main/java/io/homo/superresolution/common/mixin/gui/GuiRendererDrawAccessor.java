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

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

#if MC_VER > MC_1_21_5
@Mixin(targets = "net.minecraft.client.gui.render.GuiRenderer$Draw")
public interface GuiRendererDrawAccessor {
    @Accessor("pipeline")
#if MC_VER >= MC_26_3
    #if MC_VER > MC_26_3
    com.mojang.blaze3d.pipeline.RenderPipeline getPipeline();
    #else
    com.mojang.renderpearl.api.pipeline.RenderPipeline getPipeline();
    #endif

    @Accessor("textureSetup")
    net.minecraft.client.gui.render.TextureSetup getTextureSetup();
#else
    com.mojang.blaze3d.pipeline.RenderPipeline getPipeline();
#endif
}

#else
@Mixin(targets = "net.minecraft.client.Minecraft")
public interface GuiRendererDrawAccessor {
}
#endif
