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

package io.homo.superresolution.core.gui.core;

import io.homo.superresolution.core.gui.MaterialScheme;
import io.homo.superresolution.core.gui.core.animator.Animator;
import io.homo.superresolution.core.gui.core.animator.BezierInterpolator;
import io.homo.superresolution.core.gui.core.animator.TimeInterpolator;
import io.homo.superresolution.core.gui.core.backends.render.LiquidGlassColorControls;
import io.homo.superresolution.core.gui.core.backends.render.LiquidGlassParameters;
import io.homo.superresolution.core.gui.core.backends.render.LiquidGlassTint;
import io.homo.superresolution.core.gui.core.backends.render.RenderContext;
import io.homo.superresolution.core.gui.core.impl.Rectangle;
import io.homo.superresolution.core.gui.widgets.glass.LiquidGlassStyle;
import io.homo.superresolution.core.utils.Color;

public class LiquidGlassTooltipRenderer extends TooltipRenderer {
    @Override
    protected void animateSize(Animator.FloatAnimator animator, float target) {
        if (animator.targetValue() != null && Float.compare(animator.targetValue(), target) == 0) {
            return;
        }
        animator
                .fromTo(animator.get() == null ? 0f : animator.get(), target)
                .duration(210)
                .timeInterpolator(BezierInterpolator.of(.12,1.25,.2,1.17))
                .start();
    }

    @Override
    protected boolean usesScaleTransition() {
        return true;
    }

    @Override
    protected void drawBackground(RenderContext ctx, MaterialScheme scheme, Rectangle bounds, float radius) {
        ctx.resetScissor();
        ctx.roundedRectLiquidGlass(
                bounds.x,
                bounds.y,
                bounds.width,
                bounds.height,
                radius,
                new LiquidGlassParameters(
                        45f,
                        0.8f,
                        0.8f,
                        80f,
                        0.5f,
                        3f
                ),
                LiquidGlassColorControls.DEFAULT,
                LiquidGlassTint.from(Color.rgba(28, 27, 32, 0.0f), 0f)
        );
    }
}
