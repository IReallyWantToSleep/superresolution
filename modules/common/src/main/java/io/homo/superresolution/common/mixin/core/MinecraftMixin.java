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

package io.homo.superresolution.common.mixin.core;

import com.mojang.blaze3d.platform.Window;
import io.homo.superresolution.common.SuperResolution;
import io.homo.superresolution.common.framegeneration.FrameGeneration;
import io.homo.superresolution.common.lowlatency.LowLatency;
import io.homo.superresolution.common.debug.GpuHangWatchdog;
import io.homo.superresolution.common.lowlatency.FrameStartScheduler;
import io.homo.superresolution.common.minecraft.B3DVulkanBridge;
import io.homo.superresolution.common.minecraft.GameFrameIndex;
import io.homo.superresolution.common.minecraft.MinecraftUtils;
import io.homo.superresolution.common.minecraft.MinecraftWindow;
import io.homo.superresolution.common.minecraft.handler.RenderHandlerManager;
import io.homo.superresolution.common.perf.PerformanceTracker;
import io.homo.superresolution.common.presentation.PresentationBackendManager;
import io.homo.superresolution.core.gui.core.backends.nanovg.NanoVGBackend;
import io.homo.superresolution.core.gui.b3d.B3DGuiVulkanUiRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import javax.annotation.Nullable;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    @Shadow
    public abstract Window getWindow();

    @Shadow
    @Nullable
    public ClientLevel level;

    @Unique
    private int super_resolution$cacheWidth = 0;
    @Unique
    private int super_resolution$cacheHeight = 0;
    @Unique
    private boolean super_resolution$b3dVulkanFrame = false;
    #if MC_VER >= MC_26_3
    @Unique
    private boolean super_resolution$stoppedBorrowedVulkan = false;
    #endif

    #if !(MC_VER <= MC_1_20_1)
    #if MC_VER <= MC_1_20_1
    @Inject(at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;setOverlay(Lnet/minecraft/client/gui/screens/Overlay;)V", unsafe = true), method = "<init>")
    #elif MC_VER > MC_26_1_2
    @Inject(at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V", unsafe = true), method = "<init>")
    #else
    @Inject(at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V"), method = "<init>")
    #endif
    private void onClientStarted(net.minecraft.client.main.GameConfig data, CallbackInfo ci) {
        SuperResolution.onClientStarted();
    }
    #endif

    @Inject(at = @At(value = "RETURN"), method = "onGameLoadFinished")
    private void onLoadDone(CallbackInfo ci) {
        SuperResolution.gameIsLoaded = true;
        SuperResolution.onGameLoadFinished();
    }

    #if MC_VER == MC_26_4
    @Unique
    private boolean super_resolution$startedBeforePoll;

    // 26.4 polls SDL immediately before runTick. Wait first so that input arriving
    // during the frame cap and Reflex sleep can still affect this frame.
    @Inject(method = "run", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/systems/RenderSystem;pollEvents(Lcom/mojang/blaze3d/platform/SDLEventHandler;)V"))
    private void super_resolution$paceBeforeInput(CallbackInfo ci) {
        super_resolution$startedBeforePoll = SuperResolution.gameIsLoaded && level != null
                && B3DVulkanBridge.isB3DVulkanBackend()
                && FrameGeneration.isStreamlineActive()
                && FrameGeneration.externalPacingMode(GameFrameIndex.current()).isEnabled();
        if (super_resolution$startedBeforePoll) {
            super_resolution$beginFrame();
        }
    }
    #endif

    @Unique
    private void super_resolution$beginFrame() {
        // Include Reflex pacing in the CPU frame delta used by GUI animations.
        PerformanceTracker.beginFrame();
        // Vulkan timestamps land a few frames after the work was recorded, so drain
        // whatever is ready once per frame on the render thread.
        PresentationBackendManager.collectGpuTimestamps();
        if (SuperResolution.gameIsLoaded) {
            int frameIndex = GameFrameIndex.beginFrame();
            LowLatency.beginFrame(frameIndex);
            FrameStartScheduler.awaitFrameStart();
            // Tracked on its own so the Frame chart's variance can be attributed. The
            // sleep stays inside the Frame sample by design (see above), but it is a
            // latency control loop rather than render cost, and when the GPU is
            // saturated it dominates the frame and hunts.
            PerformanceTracker.push("Reflex Sleep");
            LowLatency.sleep();
            PerformanceTracker.pop("Reflex Sleep");
            FrameStartScheduler.onSimulationStart();
            LowLatency.beginSimulation();
        }
    }

    @Inject(at = @At(value = "HEAD"), method = "runTick")
    private void onRenderBegin(CallbackInfo ci) {
        #if MC_VER == MC_26_4
        if (!super_resolution$startedBeforePoll) {
            super_resolution$beginFrame();
        }
        super_resolution$startedBeforePoll = false;
        #else
        super_resolution$beginFrame();
        #endif
        if (B3DVulkanBridge.isB3DVulkanBackend()) {
            super_resolution$b3dVulkanFrame = true;
            PerformanceTracker.push("Frame");
            RenderHandlerManager.onFrameBegin();
            return;
        }
        if (super_resolution$cacheWidth != RenderHandlerManager.getScreenWidth() || super_resolution$cacheHeight != RenderHandlerManager.getScreenHeight()) {
            super_resolution$cacheWidth = RenderHandlerManager.getScreenWidth();
            super_resolution$cacheHeight = RenderHandlerManager.getScreenHeight();
            MinecraftUtils.resize();
        }
        GL11.glViewport(0, 0, RenderHandlerManager.getScreenWidth(), RenderHandlerManager.getScreenHeight());
        PerformanceTracker.push("Frame");
        RenderHandlerManager.onFrameBegin();
    }

    @Inject(at = @At(value = "RETURN"), method = "runTick")
    private void onRenderEnd(CallbackInfo ci) {
        if (super_resolution$b3dVulkanFrame) {
            super_resolution$b3dVulkanFrame = false;
        }
        RenderHandlerManager.onFrameEnd();
        PerformanceTracker.pop("Frame");
        SuperResolution.onClientTickEnd();
    }

    #if MC_VER >= MC_26_2
    @Inject(method = "renderFrame", at = @At(value = "INVOKE",
            #if MC_VER >= MC_26_3
            target = "Lcom/mojang/renderpearl/api/commands/CommandEncoder;submit()V",
            #else
            target = "Lcom/mojang/blaze3d/systems/CommandEncoder;submit()V",
            #endif
            shift = At.Shift.AFTER))
    private void super_resolution$onUiCommandsSubmitted(CallbackInfo ci) {
        B3DGuiVulkanUiRenderer.onGameSubmission();
    }
    #endif

    #if MC_VER <= MC_1_21_11
    @Inject(method = "resizeDisplay", at = @At(value = "HEAD"), cancellable = true)
    private void onResize(CallbackInfo ci) {
        if (
                MinecraftWindow.getWindowSourceWidth() <= 1 ||
                        MinecraftWindow.getWindowSourceHeight() <= 1
        ) {
            ci.cancel();
        }
    }
    #else
    @Inject(method = "resizeGui", at = @At(value = "HEAD"), cancellable = true)
    private void onResize(CallbackInfo ci) {
        if (
                MinecraftWindow.getWindowSourceWidth() <= 1 ||
                        MinecraftWindow.getWindowSourceHeight() <= 1
        ) {
            ci.cancel();
        }
    }
    #endif
    #if MC_VER >= MC_26_3
    @Inject(method = "close", at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/device/GpuSurface;close()V"))
    private void super_resolution$stopBorrowedVulkan(CallbackInfo ci) {
        if (B3DVulkanBridge.isB3DVulkanBackend()) {
            super_resolution$stoppedBorrowedVulkan = true;
            SuperResolution.onClientStopping();
            SuperResolution.onClientStopped();
        }
    }
    #endif
    #if MC_VER > MC_26_1_2
    // close() destroys the GL context (RenderSystem.shutdownRenderer) and then the window
    // (Window.close) before onDestroy below runs Super Resolution's teardown. Stop presenting
    // first, while both still exist, so the frame-generation workers do not present queued
    // frames into the surface of a destroyed window (VK_ERROR_SURFACE_LOST_KHR).
    @Inject(method = "close", at = @At("HEAD"))
    private void super_resolution$retirePresentation(CallbackInfo ci) {
        GpuHangWatchdog.shutdown();
        PresentationBackendManager.retirePresentation();
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void super_resolution$closeNanoVG(CallbackInfo ci) {
        NanoVGBackend.destroy();
    }

    //just like fabric's invoke point
    @Inject(method = "close",at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/Window;close()V",shift = At.Shift.AFTER))
    public void onDestroy(CallbackInfo ci) {
        #if MC_VER >= MC_26_3
        if (super_resolution$stoppedBorrowedVulkan) {
            return;
        }
        #endif
        SuperResolution.onClientStopping();
        SuperResolution.onClientStopped();
    }
    #else

    // Resource cleanup runs early (at the "Stopping!" log) while the interop OpenGL
    // context is still current. The OpenGL context and Vulkan device are torn down at
    // destroy() TAIL, after Minecraft has finished its own shutdown rendering (disconnect
    // progress screen) and GL cleanup. Tearing them down early left that rendering
    // without a current GL context and aborted the JVM on exit.
    @Inject(method = "destroy",at = @At(value = "INVOKE", target = "Lorg/slf4j/Logger;info(Ljava/lang/String;)V"))
    public void onDestroy(CallbackInfo ci) {
        SuperResolution.onClientStopping();
    }

    @Inject(method = "destroy",at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;close()V",shift = At.Shift.AFTER))
    public void super_resolution$onDestroyTail(CallbackInfo ci) {
        SuperResolution.onClientStopped();
    }
    #endif

}
