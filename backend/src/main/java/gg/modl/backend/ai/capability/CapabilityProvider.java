package gg.modl.backend.ai.capability;

import java.net.URI;
import java.util.Optional;

public interface CapabilityProvider {
    String id();

    String displayName();

    Optional<URI> defaultBaseUrl();

    boolean editableBaseUrl();

    boolean offers(URI baseUrl);

    boolean requiresKey();

    default Optional<String> presetModel() {
        return Optional.empty();
    }
}
