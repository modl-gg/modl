package gg.modl.backend.transcription.protocol;

import com.github.benmanes.caffeine.cache.Cache;
import gg.modl.backend.ai.catalog.AiModelCatalog;
import gg.modl.backend.ai.http.AiHttpRequest;
import gg.modl.backend.ai.model.AiDeadline;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.model.AiModelInfo;
import gg.modl.backend.ai.protocol.AiCallFailedException;
import gg.modl.backend.ai.protocol.AiJson;
import gg.modl.backend.ai.protocol.AiProviderCall;
import gg.modl.backend.infrastructure.util.Caches;
import gg.modl.backend.transcription.provider.TranscriptionConnection;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

@Service
public class TranscriptionModelCatalog {
    static final int MAX_MODELS = 2_000;
    private static final Duration FRESHNESS = Duration.ofHours(6);
    private static final Duration FETCH_DEADLINE = Duration.ofSeconds(20);

    private final AiProviderCall call;
    private final Clock clock;
    private final Cache<String, AiModelCatalog> listings = Caches.newBuilder().maximumSize(32).expireAfterWrite(FRESHNESS).build();

    public TranscriptionModelCatalog(AiProviderCall call, Clock clock) {
        this.call = call;
        this.clock = clock;
    }

    public AiModelCatalog list(TranscriptionConnection connection, boolean refresh) {
        if (!connection.provider().listsModels()) {
            return failed(AiFailureKind.LIST_UNSUPPORTED);
        }
        String key = connection.credentialFingerprint();
        AiModelCatalog cached = listings.getIfPresent(key);
        if (!refresh && cached != null) {
            return cached;
        }
        try {
            AiModelCatalog fetched = new AiModelCatalog(models(connection), false, clock.instant(), null, true);
            listings.put(key, fetched);
            return fetched;
        } catch (AiCallFailedException failure) {
            if (cached != null) {
                return new AiModelCatalog(cached.models(), true, cached.fetchedAt(), failure.failure().kind(), cached.complete());
            }
            return failed(failure.failure().kind());
        }
    }

    private List<AiModelInfo> models(TranscriptionConnection connection) throws AiCallFailedException {
        Map<String, String> headers = new HashMap<>();
        connection.key().ifPresent(apiKey -> headers.put("Authorization", "Bearer " + apiKey));
        JsonNode page = call.listing(AiHttpRequest.get(AiProviderCall.resolve(connection.baseUrl(), "/models"), headers,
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
