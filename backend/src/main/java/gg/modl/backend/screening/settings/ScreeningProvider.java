package gg.modl.backend.screening.settings;

import gg.modl.backend.ai.capability.CapabilityProvider;
import java.net.URI;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public record ScreeningProvider(ScreeningKind kind, String displayName, @Nullable URI baseUrlPreset, boolean requiresKey,
                                @Nullable String presetModelId) implements CapabilityProvider {
    @Override
    public String id() {
        return kind.providerId().orElseThrow();
    }

    @Override
    public Optional<URI> defaultBaseUrl() {
        return Optional.ofNullable(baseUrlPreset);
    }

    @Override
    public boolean editableBaseUrl() {
        return baseUrlPreset == null;
    }

    @Override
    public boolean offers(URI baseUrl) {
        return baseUrl.equals(baseUrlPreset);
    }

    @Override
    public Optional<String> presetModel() {
        return Optional.ofNullable(presetModelId);
    }
}
