package gg.modl.backend.screening.settings;

import gg.modl.backend.ai.capability.EndpointInput;
import org.jspecify.annotations.Nullable;

public record ScreeningConnectionInput(ScreeningKind kind, @Nullable String moderationApiKey, @Nullable String guardBaseUrl,
                                       @Nullable String guardKey, @Nullable String guardModel, @Nullable String aiModel) {
    public EndpointInput endpoint() {
        return switch (kind) {
            case NONE -> EndpointInput.UNCHANGED;
            case MODERATION_API -> new EndpointInput(null, moderationApiKey, null);
            case GUARD_MODEL -> new EndpointInput(guardBaseUrl, guardKey, guardModel);
            case AI_MODEL -> new EndpointInput(null, null, aiModel);
        };
    }

    @Override
    public String toString() {
        return "ScreeningConnectionInput[kind=" + kind + ", moderationApiKey=" + (moderationApiKey == null ? "absent" : "given")
            + ", guardBaseUrl=" + guardBaseUrl + ", guardKey=" + (guardKey == null ? "absent" : "given") + ", guardModel=" + guardModel
            + ", aiModel=" + aiModel + "]";
    }
}
