package gg.modl.backend.transcription.settings;

import gg.modl.backend.ai.capability.EndpointInput;
import gg.modl.backend.settings.acknowledgement.AcknowledgementInput;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record TranscriptionConnectionInput(@Nullable String baseUrl, @Nullable String apiKey, @Nullable String model,
                                           List<String> languages, boolean activate, List<AcknowledgementInput> acknowledgements) {
    public TranscriptionConnectionInput {
        languages = List.copyOf(languages);
        acknowledgements = List.copyOf(acknowledgements);
    }

    public TranscriptionConnectionInput(@Nullable String baseUrl, @Nullable String apiKey, @Nullable String model,
                                        List<String> languages, boolean activate) {
        this(baseUrl, apiKey, model, languages, activate, List.of());
    }

    EndpointInput endpoint() {
        return new EndpointInput(baseUrl, apiKey, model);
    }

    @Override
    public String toString() {
        return "TranscriptionConnectionInput[baseUrl=" + baseUrl + ", apiKey=" + (apiKey == null ? "absent" : "given") + ", model="
            + model + ", languages=" + languages + ", activate=" + activate + ", acknowledgements=" + acknowledgements + "]";
    }
}
