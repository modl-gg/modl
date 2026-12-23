package gg.modl.backend.screening.settings;

import org.jspecify.annotations.Nullable;

public record ScreeningConnectionInput(ScreeningKind kind, @Nullable String moderationApiKey, @Nullable String guardBaseUrl,
                                       @Nullable String guardKey, @Nullable String guardModel) {
    @Override
    public String toString() {
        return "ScreeningConnectionInput[kind=" + kind + ", moderationApiKey=" + (moderationApiKey == null ? "absent" : "given")
            + ", guardBaseUrl=" + guardBaseUrl + ", guardKey=" + (guardKey == null ? "absent" : "given") + ", guardModel=" + guardModel
            + "]";
    }
}
