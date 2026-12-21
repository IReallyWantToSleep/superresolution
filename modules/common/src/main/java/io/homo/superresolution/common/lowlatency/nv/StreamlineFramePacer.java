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

package io.homo.superresolution.common.lowlatency.nv;

import io.homo.superresolution.common.config.SuperResolutionConfig;
import io.homo.superresolution.common.framegeneration.FrameGeneration;
import io.homo.superresolution.common.framegeneration.FrameGenerationMode;
import io.homo.superresolution.common.minecraft.B3DVulkanBridge;
import io.homo.superresolution.common.minecraft.GameFrameIndex;
import io.homo.superresolution.common.minecraft.MinecraftUtils;
import io.homo.superresolution.common.perf.FrameRateLog;
import io.homo.superresolution.core.streamline.Streamline;
import net.minecraft.client.Minecraft;

/**
 * Render-thread deadlines for Streamline FG. The cap
 * measures real simulation starts, including both the hold and Reflex sleep.
 * Streamline continues to schedule all interpolated presents.
 */
public final class StreamlineFramePacer {
    private final AdaptiveFrameCap cap = new AdaptiveFrameCap();
    private FrameGenerationMode activeMode = FrameGenerationMode.OFF;
    private long deadline;
    private long waitStart;
    private long userInterval;

    public long beginFrame() {
        FrameGenerationMode mode = currentMode();
        int fps = mode.isEnabled() ? MinecraftUtils.getFramerateLimit() : 0;
        return beginFrame(mode, fps, System.nanoTime());
    }

    long beginFrame(FrameGenerationMode mode, int fps, long now) {
        if (mode != activeMode) {
            reset();
            activeMode = mode;
        }
        if (!mode.isEnabled()) {
            return 0L;
        }
        waitStart = now;
        userInterval = fps > 0 ? (1_000_000_000L + fps - 1L) / fps : 0L;
        return deadline;
    }

    public void onSimulationStart(long now) {
        if (!activeMode.isEnabled()) {
            return;
        }
        cap.onFrameStart(now, userInterval, now - waitStart);
        int micros = cap.capMicros();
        FrameRateLog.onFrameLimit(micros);
        deadline = nextDeadline(deadline, now, micros * 1_000L);
    }

    static long nextDeadline(long previous, long now, long period) {
        if (period == 0L) {
            return 0L;
        }
        if (previous == 0L || now - previous >= period) {
            // Start a new schedule after a missed frame. Never replay missed deadlines.
            return now + period;
        }
        // Correct ordinary timer overshoot without shortening a frame by more than 25%.
        return Math.max(previous, now - period / 4L) + period;
    }

    public void reset() {
        cap.reset();
        activeMode = FrameGenerationMode.OFF;
        deadline = 0L;
    }

    private static FrameGenerationMode currentMode() {
        if (Streamline.currentFrame() == null
                || !SuperResolutionConfig.isFrameGenerationStabilizeFrameRate()
                || SuperResolutionConfig.getNVIDIAReflexMode() == NVIDIAReflexMode.OFF
                #if MC_VER != MC_26_4
                || B3DVulkanBridge.isB3DVulkanBackend()
                #endif
                || Minecraft.getInstance().level == null) {
            return FrameGenerationMode.OFF;
        }
        return FrameGeneration.externalPacingMode(GameFrameIndex.current() - 1);
    }
}
