package gg.modl.backend.transcription.settings;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record TranscriptionConnectionInput(@Nullable String baseUrl, @Nullable String apiKey, @Nullable String model,
                                           List<String> languages, boolean activate) {
    public TranscriptionConnectionInput {
        languages = List.copyOf(languages);
    }

    @Override
    public String toString() {
        return "TranscriptionConnectionInput[baseUrl=" + baseUrl + ", apiKey=" + (apiKey == null ? "absent" : "given") + ", model="
            + model + ", languages=" + languages + ", activate=" + activate + "]";
    }
}
