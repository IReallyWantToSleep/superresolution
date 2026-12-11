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

package io.homo.superresolution.core.gui.widgets.menu;

import io.homo.superresolution.core.gui.core.backends.render.LiquidGlassColorControls;
import io.homo.superresolution.core.gui.core.backends.render.LiquidGlassParameters;
import io.homo.superresolution.core.gui.core.backends.render.LiquidGlassTint;
import io.homo.superresolution.core.gui.core.backends.render.RenderContext;
import io.homo.superresolution.core.gui.core.impl.Rectangle;
import io.homo.superresolution.core.gui.widgets.glass.LiquidGlassStyle;
import io.homo.superresolution.core.utils.Color;

public class LiquidGlassMaterialMenuGroup extends MaterialMenuGroup {
    public LiquidGlassMaterialMenuGroup(MaterialMenu menu) {
        super(menu);
    }

    @Override
    protected void drawBackground(RenderContext ctx, Rectangle bounds, float animatedHeight,
                                  float bottomLeft, float bottomRight, float topLeft, float topRight,
                                  Color backgroundColor) {
        ctx.roundedRectLiquidGlass(
                bounds.x, bounds.y, bounds.width, animatedHeight,
                bottomLeft, bottomRight, topLeft, topRight,
                new LiquidGlassParameters(
                        45f,
                        0.8f,
                        0.6f,
                        60f,
                        0.3f,
                        2f
                ),
                LiquidGlassColorControls.DEFAULT,
                LiquidGlassTint.from(Color.rgba(28, 27, 32, 0.1f), 0f)
        );
    }
}
