package gg.modl.backend.ai.catalog;

import com.github.benmanes.caffeine.cache.Cache;
import gg.modl.backend.ai.capability.CapabilityDigest;
import gg.modl.backend.ai.http.AiHttpRequest;
import gg.modl.backend.ai.model.AiDeadline;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.model.AiModelInfo;
import gg.modl.backend.ai.protocol.AiCallFailedException;
import gg.modl.backend.ai.protocol.AiJson;
import gg.modl.backend.ai.protocol.AiProviderCall;
import gg.modl.backend.infrastructure.util.Caches;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

@Service
public class OpenAiModelListing {
    static final int MAX_MODELS = 2_000;
    private static final Duration FRESHNESS = Duration.ofHours(6);
    private static final Duration FETCH_DEADLINE = Duration.ofSeconds(20);

    private final AiProviderCall call;
    private final Clock clock;
    private final Cache<String, AiModelCatalog> listings = Caches.newBuilder().maximumSize(32).expireAfterWrite(FRESHNESS).build();

    public OpenAiModelListing(AiProviderCall call, Clock clock) {
        this.call = call;
        this.clock = clock;
    }

    public AiModelCatalog unsupported() {
        return failed(AiFailureKind.LIST_UNSUPPORTED);
    }

    public AiModelCatalog list(URI baseUrl, @Nullable String apiKey, boolean refresh) {
        String key = CapabilityDigest.of(baseUrl.toString(), apiKey == null ? "" : apiKey);
        AiModelCatalog cached = listings.getIfPresent(key);
        if (!refresh && cached != null) {
            return cached;
        }
        try {
            AiModelCatalog fetched = new AiModelCatalog(models(baseUrl, apiKey), false, clock.instant(), null, true);
            listings.put(key, fetched);
            return fetched;
        } catch (AiCallFailedException failure) {
            if (cached != null) {
                return new AiModelCatalog(cached.models(), true, cached.fetchedAt(), failure.failure().kind(), cached.complete());
            }
            return failed(failure.failure().kind());
        }
    }

    private List<AiModelInfo> models(URI baseUrl, @Nullable String apiKey) throws AiCallFailedException {
        Map<String, String> headers = new HashMap<>();
        if (apiKey != null) {
            headers.put("Authorization", "Bearer " + apiKey);
        }
        JsonNode page = call.listing(AiHttpRequest.get(AiProviderCall.resolve(baseUrl, "/models"), headers,
            AiHttpRequest.MODEL_PAGE_LIMIT), AiDeadline.after(FETCH_DEADLINE));
        List<AiModelInfo> models = new ArrayList<>();
        for (JsonNode entry : page.path("data").values()) {
            String id = AiJson.text(entry, "id");
            if (id != null && !id.isBlank() && models.size() < MAX_MODELS) {
                models.add(new AiModelInfo(id, null, true, false, null, null, null));
            }
        }
        models.sort(Comparator.comparing(model -> model.id().toLowerCase(Locale.ROOT)));
        return models;
    }

    private static AiModelCatalog failed(AiFailureKind kind) {
        return new AiModelCatalog(List.of(), false, null, kind, false);
    }
}
