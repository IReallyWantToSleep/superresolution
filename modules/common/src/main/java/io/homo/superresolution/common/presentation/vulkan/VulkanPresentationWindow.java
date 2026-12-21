/*
 * Super Resolution
 * Copyright (c) 2025-2026. 187J3X1-114514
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

package io.homo.superresolution.common.presentation.vulkan;

import io.homo.superresolution.common.lowlatency.LowLatency;
import io.homo.superresolution.common.minecraft.GameFrameIndex;
import io.homo.superresolution.common.perf.FramePacingTrace;
import io.homo.superresolution.common.presentation.capture.FrameCaptureManager;
import io.homo.superresolution.common.presentation.capture.FrameResources;
import io.homo.superresolution.common.presentation.window.PresentationWindowState;

public final class VulkanPresentationWindow {
    private static VulkanPresentationContext context;
    private static VulkanSurface surface;
    private static boolean initialized;
    private static boolean requestedVsync = false;
    private static Integer requestedNativePresentMode;
    private static final ThreadLocal<FramePacingTrace.Span> REAL_FRAME_TRACE = new ThreadLocal<>();

    private VulkanPresentationWindow() {
    }

    public static synchronized void initialize(
            VulkanPresentationContext presentationContext,
            VulkanSurface presentationSurface
    ) {
        if (context != null) {
            throw new IllegalStateException("Vulkan presentation context is already initialized");
        }
        context = presentationContext;
        surface = presentationSurface;
        presentationContext.setVsync(requestedVsync);
        if (requestedNativePresentMode != null) {
            presentationContext.setPresentMode(requestedNativePresentMode);
        }
        presentationContext.initialize();
        FrameCaptureManager.initialize(
                presentationContext.device(),
                presentationContext.framePacingTiming()
        );
        initialized = true;
    }

    public static synchronized void configureNativeSurface(int width, int height, int presentMode, boolean vsync) {
        requestedVsync = vsync;
        requestedNativePresentMode = presentMode;
        if (surface != null) {
            surface.configureFramebufferSize(width, height);
        }
        if (context != null) {
            context.setVsync(vsync);
            context.setPresentMode(presentMode);
            context.requestRecreate();
        }
    }

    public static void beginRealFrameRendering() {
        VulkanPresentationContext presentationContext = context;
        if (presentationContext != null) {
            REAL_FRAME_TRACE.set(FramePacingTrace.INSTANCE.begin(
                    "real_frame_rendering",
                    GameFrameIndex.current(),
                    -1L,
                    -1L,
                    -1L,
                    -1L,
                    "REAL",
                    ""
            ));
            presentationContext.presentPacer().beginRealFrameRendering();
        }
    }

    public static void endRealFrameRendering() {
        VulkanPresentationContext presentationContext = context;
        if (presentationContext != null) {
            presentationContext.presentPacer().endRealFrameRendering();
            FramePacingTrace.Span span = REAL_FRAME_TRACE.get();
            REAL_FRAME_TRACE.remove();
            if (span != null) {
                span.close();
            }
        }
    }

    public static void endMinecraftFrame() {
        VulkanPresentationContext presentationContext = context;
        VulkanSurface presentationSurface = surface;
        if (presentationContext == null || presentationSurface == null) {
            return;
        }
        PresentationWindowState.requireOwnerThread();

        FrameResources frameResources = FrameCaptureManager.finishFrame();
        LowLatency.endRenderSubmission();

        presentationContext.tickWindow();

        if (frameResources == null) {
            return;
        }
        presentationContext.setVsync(requestedVsync);
        if (!frameResources.hasFinalColor()) {
            consumeRenderedFrame(presentationContext, frameResources);
            throw new IllegalStateException("Vulkan presentation frame is missing final color");
        }
        if (!presentationSurface.shouldClose()
                && !presentationSurface.isMinimized()) {
            // Show on the window owner thread before any worker can acquire the first
            // image. Skipping present after the blit would leave renderFinished signaled.
            presentationSurface.show();
            presentationContext.present(frameResources);
        } else {
            consumeRenderedFrame(presentationContext, frameResources);
        }
    }

    private static void consumeRenderedFrame(
            VulkanPresentationContext presentationContext,
            FrameResources frameResources
    ) {
        presentationContext.consumeWithoutPresent(frameResources);
    }

    public static synchronized void setVsync(boolean enabled) {
        requestedVsync = enabled;
        if (context != null) {
            context.setVsync(requestedVsync);
        }
    }

    public static synchronized void flushCapturedFrame() {
        VulkanPresentationContext presentationContext = context;
        if (presentationContext == null) {
            return;
        }
        FrameResources pending = FrameCaptureManager.finishFrame();
        if (pending != null) {
            presentationContext.consumeWithoutPresent(pending);
        }
    }

    public static boolean shutdownApplicationManagedProvider(
            String providerId,
            Runnable teardown
    ) {
        VulkanPresentationContext presentationContext = context;
        return presentationContext != null
                && presentationContext.shutdownApplicationManagedProvider(providerId, teardown);
    }

    /** Stops presenting before Minecraft destroys the window; see VulkanSwapchain#retirePresentation. */
    public static void retirePresentation() {
        VulkanPresentationContext presentationContext = context;
        if (presentationContext != null) {
            presentationContext.retirePresentation();
        }
    }

    public static synchronized void shutdown() {
        initialized = false;
        VulkanPresentationContext presentationContext = context;
        FrameResources pending = FrameCaptureManager.finishFrame();
        if (presentationContext != null && pending != null) {
            presentationContext.consumeWithoutPresent(pending);
        }
        if (presentationContext != null) {
            presentationContext.device().getMainQueue().waitIdle();
        }
        if (presentationContext != null) {
            presentationContext.destroy();
        }
        FrameCaptureManager.shutdown();
        context = null;
        surface = null;
        requestedNativePresentMode = null;
    }

    public static boolean isInitialized() {
        return initialized;
    }

}
