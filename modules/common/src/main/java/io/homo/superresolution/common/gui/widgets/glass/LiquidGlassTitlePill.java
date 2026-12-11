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

package io.homo.superresolution.common.gui.widgets.glass;

import io.homo.superresolution.common.gui.config.pages.ConfigPageContext;
import io.homo.superresolution.core.gui.MaterialTheme;
import io.homo.superresolution.core.gui.core.backends.render.LiquidGlassColorControls;
import io.homo.superresolution.core.gui.core.backends.render.LiquidGlassParameters;
import io.homo.superresolution.core.gui.core.backends.render.LiquidGlassTint;
import io.homo.superresolution.core.gui.core.backends.render.RenderContext;
import io.homo.superresolution.core.gui.core.impl.Rectangle;
import io.homo.superresolution.core.gui.widgets.glass.LiquidGlassStyle;
import io.homo.superresolution.core.utils.Color;

public class LiquidGlassTitlePill extends ConfigPageContext.TitlePill {
    public LiquidGlassTitlePill(String text, float fontSize, float minHeight, float horizontalPadding, float radius) {
        super(text, fontSize, minHeight, horizontalPadding, radius);
    }

    @Override
    protected void renderBackground(RenderContext ctx, Rectangle bounds) {
        ctx.roundedRectLiquidGlass(
                bounds.x,
                bounds.y,
                bounds.width,
                bounds.height,
                getBackgroundRadius(bounds),
                new LiquidGlassParameters(
                        -45f,
                        0.15f,
                        0.8f,
                        100f,
                        0.0f,
                        2f
                ),
                LiquidGlassColorControls.DEFAULT,
                LiquidGlassTint.from(Color.rgba(30, 30, 30, 0.4f), 0f)
        );
    }
}
