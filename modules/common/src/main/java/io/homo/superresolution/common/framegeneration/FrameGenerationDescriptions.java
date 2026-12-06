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

package io.homo.superresolution.common.framegeneration;

import io.homo.superresolution.api.StreamlineDistribution;
import io.homo.superresolution.api.SuperResolutionAPI;
import io.homo.superresolution.api.event.FrameGenerationRegisterEvent;
import io.homo.superresolution.api.registry.framegeneration.FrameGenerationDescription;
import io.homo.superresolution.api.registry.framegeneration.FrameGenerationGroups;
import io.homo.superresolution.api.registry.framegeneration.FrameGenerationRegistry;
import io.homo.superresolution.common.config.SuperResolutionConfig;

public final class FrameGenerationDescriptions {
    public static final String OFF_ID = "superresolution:off";
    public static final String BACKEND_AUTO_ID = "superresolution:auto";
    private static final String WISTERIA_STREAMLINE_ID = "wisteria:streamline";
    private static final String WISTERIA_NGX_ID = "wisteria:ngx";

    private static boolean registered;

    private FrameGenerationDescriptions() {
    }

    public static boolean mayUseStreamline(String providerId) {
        if (!FrameGenerationGroups.DLSS_FG.getId().equals(providerId)) {
            return false;
        }
        String preferredBackend = SuperResolutionConfig.getFrameGenerationBackend();
        if (!BACKEND_AUTO_ID.equals(preferredBackend) && !WISTERIA_STREAMLINE_ID.equals(preferredBackend)) {
            return false;
        }
        return StreamlineDistribution.isProvided();
    }

    /**
     * Idempotent: the registry rejects duplicate ids, and this runs from
     * {@code FrameGeneration}'s static initializer, which several entry points can reach
     * first.
     */
    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;

        FrameGenerationRegistry.register(
                FrameGenerationDescription.builder()
                        .id(OFF_ID)
                        .displayName(net.minecraft.network.chat.Component.translatable("superresolution.algorithm.frame_generation.off"))
                        .algorithmEntry()
                        .build()
        );

        // DLSS Frame Generation group representative. Concrete backends
        // (Streamline / NVNGX) are registered by the Wisteria mod through
        // FrameGenerationRegisterEvent and join this group via .group(DLSS_FG).
        FrameGenerationRegistry.register(
                FrameGenerationDescription.builder()
                        .id(FrameGenerationGroups.DLSS_FG.getId())
                        .displayName(FrameGenerationGroups.DLSS_FG.getDisplayName())
                        .algorithmEntry()
                        .group(FrameGenerationGroups.DLSS_FG)
                        .build()
        );

        SuperResolutionAPI.EVENT_BUS.post(new FrameGenerationRegisterEvent());
    }
}
