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

package io.homo.superresolution.common.gui.options;

import io.homo.superresolution.core.gui.core.UIInputState;
import io.homo.superresolution.core.gui.core.backends.render.LiquidGlassColorControls;
import io.homo.superresolution.core.gui.core.backends.render.LiquidGlassParameters;
import io.homo.superresolution.core.gui.core.backends.render.LiquidGlassTint;
import io.homo.superresolution.core.gui.core.backends.render.RenderContext;
import io.homo.superresolution.core.gui.core.impl.Rectangle;
import io.homo.superresolution.core.gui.widgets.glass.LiquidGlassStyle;
import io.homo.superresolution.core.utils.Color;
import io.homo.superresolution.thirdparty.yoga.appliedenergistics.yoga.YogaEdge;
import io.homo.superresolution.thirdparty.yoga.appliedenergistics.yoga.YogaGutter;

public class LiquidGlassOptionsContainer extends OptionBuilder.OptionsContainer {
    public LiquidGlassOptionsContainer() {
        layout().setPadding(YogaEdge.VERTICAL, 20f);
        layout().setGap(YogaGutter.ALL, 5f);
    }

    @Override
    protected void renderSelf(RenderContext ctx, UIInputState inputState) {
        Rectangle bounds = getBounds();
        ctx.roundedRectLiquidGlass(
                bounds.x, bounds.y, bounds.width, bounds.height,
                24f, 24f, 24f, 24f,
                LiquidGlassStyle.getPanelLiquidGlassParameters(),
                LiquidGlassColorControls.DEFAULT,
                LiquidGlassTint.from(Color.rgba(27, 27, 27, 0.4f), 0f)
        );
    }
}
