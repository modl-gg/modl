package gg.modl.backend.ai.protocol;

import gg.modl.backend.ai.http.AiHttpRequest;
import gg.modl.backend.ai.model.AiDeadline;
import gg.modl.backend.ai.model.AiModelInfo;
import gg.modl.backend.ai.model.AiModelListing;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

public final class OpenAiModels {
    private static final String PATH = "/models";

    private OpenAiModels() {
    }

    public static AiModelListing list(AiProviderCall call, URI baseUrl, @Nullable String apiKey, AiDeadline deadline)
        throws AiCallFailedException {
        JsonNode page = call.listing(AiHttpRequest.get(AiProviderCall.resolve(baseUrl, PATH), headers(apiKey),
            AiHttpRequest.MODEL_PAGE_LIMIT), deadline);
        List<AiModelInfo> models = new ArrayList<>();
        for (JsonNode entry : page.path("data").values()) {
            if (models.size() >= AiProviderCall.MAX_MODELS) {
                return new AiModelListing(models, null, false);
            }
            String id = AiJson.text(entry, "id");
            if (id != null && !id.isBlank()) {
                models.add(model(id, entry));
            }
        }
        return new AiModelListing(models, null, true);
    }

    static Map<String, String> headers(@Nullable String apiKey) {
        return apiKey == null ? Map.of() : Map.of("Authorization", "Bearer " + apiKey);
    }

    private static AiModelInfo model(String id, JsonNode entry) {
        JsonNode modalities = entry.path("architecture").path("output_modalities");
        if (!modalities.isArray()) {
            modalities = entry.path("output_modalities");
        }
        boolean textOutput = !modalities.isArray() || AiJson.arrayContains(modalities, "text");
        JsonNode parameters = entry.path("supported_parameters");
        Boolean structured = parameters.isArray() ? AiJson.arrayContains(parameters, "structured_outputs") : null;
        Instant retiresAt = AiJson.instant(entry.path("shutdown_date"))
            .or(() -> AiJson.instant(entry.path("expiration_date")))
            .orElse(null);
        return new AiModelInfo(id, AiJson.text(entry, "name"), textOutput, false, retiresAt, structured, null);
    }
}
