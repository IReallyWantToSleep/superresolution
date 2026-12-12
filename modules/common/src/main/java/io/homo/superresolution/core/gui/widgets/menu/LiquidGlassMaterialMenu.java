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

import io.homo.superresolution.core.gui.MaterialTheme;
import io.homo.superresolution.core.gui.core.UIInputState;
import io.homo.superresolution.core.gui.core.animator.Animator;
import io.homo.superresolution.core.gui.core.animator.TimeInterpolator;
import io.homo.superresolution.core.gui.core.backends.render.LiquidGlassColorControls;
import io.homo.superresolution.core.gui.core.backends.render.LiquidGlassParameters;
import io.homo.superresolution.core.gui.core.backends.render.LiquidGlassTint;
import io.homo.superresolution.core.gui.core.backends.render.RenderContext;
import io.homo.superresolution.core.gui.core.impl.Rectangle;
import io.homo.superresolution.core.gui.core.layout.ILayoutElement;
import io.homo.superresolution.core.utils.Color;

public class LiquidGlassMaterialMenu extends MaterialMenu {
    private final Animator.FloatAnimator selectionAnimator = Animator.ofFloat(1f, 1f)
            .duration(150)
            .timeInterpolator(TimeInterpolator.easeOutExpo());
    private MaterialMenuItem indicatorItem;
    private Rectangle selectionStartBounds;
    private Rectangle selectionBounds;

    public static LiquidGlassMaterialMenu create() {
        return new LiquidGlassMaterialMenu();
    }

    @Override
    protected MaterialMenuGroup createGroup() {
        return new LiquidGlassMaterialMenuGroup(this);
    }

    @Override
    public void render(RenderContext ctx, UIInputState inputState) {
        updateSelectionBounds();
        super.render(ctx, inputState);
    }

    private boolean hasSingleSelection() {
        return getSelectionMode() == MaterialMenuSelectionMode.Single
                || getSelectionMode() == MaterialMenuSelectionMode.SingleAtLeastOne;
    }

    private void updateSelectionBounds() {
        MaterialMenuItem selectedItem = null;
        if (hasSingleSelection()) {
            for (ILayoutElement child : getChildren()) {
                if (child instanceof MaterialMenuGroup group && group.isVisible()) {
                    for (ILayoutElement groupChild : group.getChildren()) {
                        if (groupChild instanceof MaterialMenuItem item
                                && item.isSelectable() && item.isSelected() && item.isVisible()) {
                            selectedItem = item;
                            break;
                        }
                    }
                    if (selectedItem != null) {
                        break;
                    }
                }
            }
        }
        if (selectedItem == null) {
            selectionAnimator.cancel();
            indicatorItem = null;
            selectionBounds = null;
            selectionStartBounds = null;
            return;
        }

        Rectangle target = new Rectangle(selectedItem.getRawBounds());
        if (target.isEmpty()) {
            return;
        }
        Rectangle menuBounds = getRawBounds();
        target.translate(-menuBounds.x, -menuBounds.y);
        if (selectionBounds == null) {
            selectionStartBounds = new Rectangle(target);
            indicatorItem = selectedItem;
            selectionAnimator.fromTo(1f, 1f);
        } else if (indicatorItem != selectedItem) {
            selectionStartBounds = new Rectangle(selectionBounds);
            indicatorItem = selectedItem;
            selectionAnimator.fromTo(0f, 1f).start();
        }
        selectionAnimator.update();
        float progress = selectionAnimator.get();
        selectionBounds = new Rectangle(
                lerp(selectionStartBounds.x, target.x, progress),
                lerp(selectionStartBounds.y, target.y, progress),
                lerp(selectionStartBounds.width, target.width, progress),
                lerp(selectionStartBounds.height, target.height, progress)
        );
    }

    @Override
    protected void drawSelectionBackground(RenderContext ctx, Rectangle groupBounds) {
        if (selectionBounds == null) {
            return;
        }
        Rectangle bounds = new Rectangle(selectionBounds);
        Rectangle menuBounds = getRawBounds();
        bounds.translate(menuBounds.x, menuBounds.y);
        if (!bounds.intersect(groupBounds)) {
            return;
        }
        ctx.save();
        ctx.scissor(groupBounds.x, groupBounds.y, groupBounds.width, groupBounds.height);
        ctx.pushAlpha(indicatorItem.isDisabled() ? 0.15f : 1f);
        drawGlassSelection(ctx, bounds);
        ctx.popAlpha();
        ctx.restore();
    }

    @Override
    protected boolean drawItemSelectionBackground(RenderContext ctx, Rectangle bounds, float alpha) {
        if (!hasSingleSelection()) {
            ctx.pushAlpha(alpha);
            drawGlassSelection(ctx, bounds);
            ctx.popAlpha();
        }
        return true;
    }

    private void drawGlassSelection(RenderContext ctx, Rectangle bounds) {
        Color tint = style().colors().selectedItemBackground(scheme()).copy()
                .alpha(scheme().theme() == MaterialTheme.Dark ? 0.35f : 0.65f);
        ctx.roundedRectLiquidGlass(
                bounds.x, bounds.y, bounds.width, bounds.height,
                12f,
                new LiquidGlassParameters(-45f, 0.5f, 0.7f, 100f, 0.5f, 2f),
                LiquidGlassColorControls.DEFAULT,
                LiquidGlassTint.from(tint, 0f)
        );
    }

    @Override
    public void destroy() {
        selectionAnimator.cancel();
        super.destroy();
    }

    private static float lerp(float start, float end, float progress) {
        return start + (end - start) * progress;
    }
}
