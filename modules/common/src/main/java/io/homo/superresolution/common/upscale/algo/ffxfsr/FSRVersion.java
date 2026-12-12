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

package io.homo.superresolution.common.upscale.algo.ffxfsr;

import io.homo.superresolution.api.registry.ExtraResource;
import io.homo.superresolution.api.registry.ExtraResources;
import io.homo.superresolution.core.NativeLibManager;
import io.homo.superresolution.core.RenderSystems;
import io.homo.superresolution.core.SuperResolutionConstants;

public enum FSRVersion {
    V2(0x8000002, "2.3.3"),
    V3(0x8000003, "3.1.4"),
    V4(0x8000006, "4.1.2");

    static final String LOADER_DLL = "amd_fidelityfx_loader_vk.dll";
    public static final ExtraResources V4_RESOURCES = ExtraResources.builder()
            .add(library(LOADER_DLL))
            .add(library("amd_fidelityfx_upscaler_vk.dll"))
            .build();

    final int providerId;
    public final String displayName;

    FSRVersion(int providerId, String displayName) {
        this.providerId = providerId;
        this.displayName = displayName;
    }

    private static ExtraResource library(String name) {
        return ExtraResource.builder(name)
                .addRemote(() -> "https://raw.githubusercontent.com/GPUOpen-LibrariesAndSDKs/FidelityFX-SDK/v2.4.0/Kits/FidelityFX/signedbin/" + name, "Github")
                .build();
    }

    public boolean supported() {
        return this != V4 || (NativeLibManager.LIB_SUPER_RESOLUTION_FSR4 != null
                && RenderSystems.isSupportVulkan() && RenderSystems.vulkan().hasFsr4Features());
    }

    public FSRVersion resolve() {
        if (this == V4 && (!supported() || !V4_RESOURCES.checkAll(SuperResolutionConstants.NATIVE_LIBRARIES_DIR).isEmpty())) {
            return V2;
        }
        return this;
    }
}
