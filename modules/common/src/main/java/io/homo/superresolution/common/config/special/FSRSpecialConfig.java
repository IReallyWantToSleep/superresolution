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

package io.homo.superresolution.common.config.special;

import io.homo.superresolution.api.SuperResolutionAPI;
import io.homo.superresolution.api.config.ModConfigSpecBuilder;
import io.homo.superresolution.api.config.values.single.EnumValue;
import io.homo.superresolution.common.SuperResolution;
import io.homo.superresolution.common.config.ConfigSpecType;
import io.homo.superresolution.common.upscale.AlgorithmDescriptions;
import io.homo.superresolution.common.upscale.algo.ffxfsr.FSRVersion;
import net.minecraft.network.chat.Component;

import java.util.Map;
import java.util.Optional;

public class FSRSpecialConfig extends SpecialConfig {
    public EnumValue<FSRVersion> VERSION = specBuilder.defineEnum(
            "special/fsr/version",
            FSRVersion.class,
            () -> FSRVersion.V2
    );

    public FSRSpecialConfig(ModConfigSpecBuilder specBuilder) {
        super(specBuilder);
    }

    @Override
    protected void buildDescriptions(Map<String, SpecialConfigDescription<?>> map) {
        map.put(
                "version",
                new SpecialConfigDescription<FSRVersion>()
                        .setValueSupplier(() -> VERSION.get().resolve())
                        .setDefaultValue(FSRVersion.V2)
                        .setValueNameSupplier(version -> Optional.of(Component.literal(version.displayName)))
                        .setName(Component.translatable("superresolution.screen.config.special.fsr.version.name"))
                        .setTooltip(Component.translatable("superresolution.screen.config.special.fsr.version.tooltip"))
                        .setKey("version")
                        .setSaveConsumer((v) -> {
                            FSRVersion previous = VERSION.get();
                            if (previous == v) {
                                return;
                            }
                            VERSION.set(v);
                            if (SuperResolutionAPI.getCurrentAlgorithmDescription() == AlgorithmDescriptions.FSR
                                    && !SuperResolution.recreateAlgorithm()) {
                                VERSION.set(previous);
                                SuperResolution.recreateAlgorithm();
                            }
                        })
                        .setType(ConfigSpecType.ENUM)
                        .setClazz(FSRVersion.class)
        );
    }
}
