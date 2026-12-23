package gg.modl.backend.transcription.provider;

import gg.modl.backend.ai.capability.CapabilityProvider;
import gg.modl.backend.ai.model.AiProviderDefinition.Group;
import gg.modl.backend.ai.model.AiProviderDefinition.KeyPolicy;
import java.net.URI;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public record TranscriptionProviderDefinition(
    String id,
    String displayName,
    Group group,
    TranscriptionProtocol protocol,
    @Nullable URI baseUrlPreset,
    boolean editableBaseUrl,
    KeyPolicy keyPolicy,
    @Nullable URI keyPage,
    TranscriptionCapabilities capabilities,
    TranscriptionInput input,
    TranscriptionResponseShape responseShape,
    TranscriptionHintSupport hintSupport,
    TranscriptionLimitsOfProvider limits,
    boolean listsModels
) implements CapabilityProvider {
    @Override
    public boolean requiresKey() {
        return keyPolicy == KeyPolicy.REQUIRED;
    }

    @Override
    public Optional<URI> defaultBaseUrl() {
        return Optional.ofNullable(baseUrlPreset);
    }

    @Override
    public boolean offers(URI url) {
        return url.equals(baseUrlPreset);
    }
}
