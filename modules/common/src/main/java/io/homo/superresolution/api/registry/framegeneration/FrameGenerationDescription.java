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

package io.homo.superresolution.api.registry.framegeneration;

import io.homo.superresolution.api.registry.BackendGroup;
import io.homo.superresolution.api.registry.lowlatency.LowLatencyBinding;
import io.homo.superresolution.api.utils.Requirement;
import io.homo.superresolution.common.config.special.SpecialConfigDescription;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

public final class FrameGenerationDescription {
    private final String id;
    private final Component displayName;
    private final Requirement requirement;
    private final Supplier<FrameGenerationProvider> providerFactory;
    private final boolean algorithmEntry;
    private final @Nullable BackendGroup group;
    private final int priority;
    private final LowLatencyBinding lowLatencyBinding;
    private final FrameGenerationExecutionModel executionModel;
    private final List<SpecialConfigDescription<?>> optionDescriptions;

    private FrameGenerationDescription(Builder builder) {
        this.id = Objects.requireNonNull(builder.id, "id cannot be null");
        this.displayName = Objects.requireNonNull(builder.displayName, "displayName cannot be null");
        this.requirement = Objects.requireNonNull(builder.requirement, "requirement cannot be null");
        this.algorithmEntry = builder.algorithmEntry;
        if (!this.algorithmEntry) {
            Objects.requireNonNull(builder.providerFactory, "providerFactory cannot be null");
        }
        this.providerFactory = builder.providerFactory;
        this.group = builder.group;
        this.priority = builder.priority;
        this.lowLatencyBinding = builder.lowLatencyBinding != null
                ? builder.lowLatencyBinding
                : LowLatencyBinding.none();
        this.executionModel = Objects.requireNonNull(
                builder.executionModel,
                "executionModel cannot be null"
        );
        this.optionDescriptions = List.copyOf(builder.optionDescriptions);
    }

    public static Builder builder() {
        return new Builder();
    }

    public String getId() {
        return id;
    }

    public Component getDisplayName() {
        return displayName;
    }

    public Requirement getRequirement() {
        return requirement;
    }

    public boolean isAlgorithmEntry() {
        return algorithmEntry;
    }

    public Supplier<FrameGenerationProvider> getProviderFactory() {
        return providerFactory;
    }

    public FrameGenerationProvider createProvider() {
        return providerFactory == null ? null : providerFactory.get();
    }

    public @Nullable BackendGroup getGroup() {
        return group;
    }

    /** Negotiation order within a group. Higher wins. Default 0. */
    public int getPriority() {
        return priority;
    }

    public LowLatencyBinding getLowLatencyBinding() {
        return lowLatencyBinding;
    }

    /**
     * Startup-visible ownership declaration. This mirrors the provider's runtime
     * declaration so Vulkan queue requirements can be decided before the provider is
     * initialized.
     */
    public FrameGenerationExecutionModel getExecutionModel() {
        return executionModel;
    }

    public List<SpecialConfigDescription<?>> getOptionDescriptions() {
        return optionDescriptions;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof FrameGenerationDescription that)) return false;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    public static class Builder {
        private String id;
        private Component displayName;
        private Requirement requirement = Requirement.nothing();
        private Supplier<FrameGenerationProvider> providerFactory;
        private boolean algorithmEntry;
        private @Nullable BackendGroup group;
        private int priority;
        private LowLatencyBinding lowLatencyBinding = LowLatencyBinding.none();
        private FrameGenerationExecutionModel executionModel =
                FrameGenerationExecutionModel.EXTERNAL_INTERPOSER;
        private final List<SpecialConfigDescription<?>> optionDescriptions = new ArrayList<>();

        public Builder id(String id) {
            this.id = id;
            return this;
        }

        public Builder displayName(Component displayName) {
            this.displayName = displayName;
            return this;
        }

        public Builder requirement(Requirement requirement) {
            this.requirement = requirement;
            return this;
        }

        public Builder providerFactory(Supplier<FrameGenerationProvider> providerFactory) {
            this.providerFactory = providerFactory;
            return this;
        }

        public Builder algorithmEntry() {
            this.algorithmEntry = true;
            return this;
        }

        public Builder group(BackendGroup group) {
            this.group = group;
            return this;
        }

        public Builder priority(int priority) {
            this.priority = priority;
            return this;
        }

        public Builder lowLatencyBinding(LowLatencyBinding binding) {
            this.lowLatencyBinding = binding != null ? binding : LowLatencyBinding.none();
            return this;
        }

        public Builder executionModel(FrameGenerationExecutionModel executionModel) {
            this.executionModel = Objects.requireNonNull(
                    executionModel,
                    "executionModel cannot be null"
            );
            return this;
        }

        public Builder addOptionDescription(SpecialConfigDescription<?> optionDescription) {
            if (optionDescription != null) {
                this.optionDescriptions.add(optionDescription);
            }
            return this;
        }

        public Builder optionDescriptions(List<SpecialConfigDescription<?>> optionDescriptions) {
            this.optionDescriptions.clear();
            if (optionDescriptions != null) {
                this.optionDescriptions.addAll(optionDescriptions);
            }
            return this;
        }

        public FrameGenerationDescription build() {
            return new FrameGenerationDescription(this);
        }
    }
}
