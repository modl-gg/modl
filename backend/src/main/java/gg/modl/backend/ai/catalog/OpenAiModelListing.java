package gg.modl.backend.ai.catalog;

import gg.modl.backend.ai.capability.CapabilityDigest;
import gg.modl.backend.ai.model.AiDeadline;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.model.AiModelListing;
import gg.modl.backend.ai.protocol.AiCallFailedException;
import gg.modl.backend.ai.protocol.AiProviderCall;
import gg.modl.backend.ai.protocol.OpenAiModels;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
public class OpenAiModelListing {
    private static final Duration FETCH_DEADLINE = Duration.ofSeconds(20);

    private final AiProviderCall call;
    private final ModelListings listings;

    public OpenAiModelListing(AiProviderCall call, Clock clock) {
        this.call = call;
        this.listings = new ModelListings(clock);
    }

    public AiModelCatalog unsupported() {
        return AiModelCatalog.failed(AiFailureKind.LIST_UNSUPPORTED);
    }

    public AiModelCatalog list(URI baseUrl, @Nullable String apiKey, boolean refresh) {
        return listings.list(CapabilityDigest.of(baseUrl.toString(), apiKey == null ? "" : apiKey), refresh, () -> fetch(baseUrl, apiKey));
    }

    private AiModelListing fetch(URI baseUrl, @Nullable String apiKey) {
        try {
            AiModelListing listed = OpenAiModels.list(call, baseUrl, apiKey, AiDeadline.after(FETCH_DEADLINE));
            return new AiModelListing(listed.models().stream().map(model -> model.withChatCapable(true)).toList(), null,
                listed.complete());
        } catch (AiCallFailedException failed) {
            return AiModelListing.failed(failed.failure().kind());
        }
    }
}
