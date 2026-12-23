package gg.modl.backend.transcription.settings;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record TranscriptionDraft(String provider, @Nullable String baseUrl, @Nullable String apiKey, @Nullable String model,
                                 List<String> languages) {
    public TranscriptionDraft {
        languages = List.copyOf(languages);
    }

    @Override
    public String toString() {
        return "TranscriptionDraft[provider=" + provider + ", baseUrl=" + baseUrl + ", apiKey=" + (apiKey == null ? "absent" : "given")
            + ", model=" + model + "]";
    }
}
