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

#if MC_VER < MC_26_3
package io.homo.superresolution.shadercompat.mixin.core;

import net.irisshaders.iris.gl.GLDebug;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.io.PrintStream;

@Mixin(value = GLDebug.class,remap = false)
public class MixinTheFuckingStupidGLDebug {
    #if IS_DEV
    @Inject(method = "setupDebugMessageCallback(Ljava/io/PrintStream;)I", at=@At("HEAD"),cancellable = true)
    private static void cancelTheFuckingStupidMessage(PrintStream stream, CallbackInfoReturnable<Integer> cir){
        cir.cancel();
    }
    #endif
}
#else
package io.homo.superresolution.shadercompat.mixin.core;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "net.irisshaders.iris.gl.GLDebug", remap = false)
public class MixinTheFuckingStupidGLDebug {
}
#endif
