package gg.modl.backend.transcription.provider;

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
    @Nullable URI defaultBaseUrl,
    boolean editableBaseUrl,
    KeyPolicy keyPolicy,
    @Nullable URI keyPage,
    TranscriptionCapabilities capabilities,
    TranscriptionInput input,
    TranscriptionResponseShape responseShape,
    TranscriptionHintSupport hintSupport,
    TranscriptionLimitsOfProvider limits,
    boolean listsModels
) {
    public boolean requiresKey() {
        return keyPolicy == KeyPolicy.REQUIRED;
    }

    public Optional<URI> baseUrl() {
        return Optional.ofNullable(defaultBaseUrl);
    }

    public boolean offers(URI url) {
        return url.equals(defaultBaseUrl);
    }
}
